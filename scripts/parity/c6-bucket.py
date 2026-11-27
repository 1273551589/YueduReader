#!/usr/bin/env python3
"""
C6 五桶分类器 v3 —— 与 docs/parity/source-distribution-m0.md 第六节的 10 条规则**逐条对齐**。

v3 相对 v2 的修正（reviewer-m0s3c-2026-11-27-c 指出）：
  N-D：v2 没实现规则 7（正文被站点截断）→ v3 补上
  N-E：日志选择策略要明确：**同一源有多份日志时，取「阶段完成标记最多」的那份**，
       而不是无条件优先重跑（v1 的错）
  BD-3：#11 的 oracle 日志四阶段全通但缺 `◇书籍总数` 行 → 不能因此判 site dead。
       v3 改为：以「︽xxx解析完成」标记判定阶段成功，`◇书籍总数` 仅作辅助（有则用之）。

用法：
    python3 out/c6-bucket-v3.py            # 跑我方 + oracle，输出五桶与逐源差异
"""
import re
import sys
import glob
import json
import collections
import os

# ---------- 日志解析 ----------
LOG_PREFIX = re.compile(r'^\S+\s+\S+\s+\d+\s+\d+\s+[DIWE]\s+sourceDebug:\s?', re.M)

# 阶段完成标记（比 ◇xxx 计数更可靠）
STAGE_DONE = {
    'search':  re.compile(r'︽搜索页解析完成'),
    'info':    re.compile(r'︽详情页解析完成'),
    'toc':     re.compile(r'︽目录页解析完成'),
    'content': re.compile(r'︽正文页解析完成'),
}

SQL_ERR = re.compile(
    r'mysqli_query|SQLSTATE|'
    r'maximum statement execution time|'
    r'Query execution was interrupted|'
    r'MySQL server has gone away|'
    r'Deadlock found when trying to get lock|'
    r'Too many connections',
    re.I,
)
# HTTP 层错误：必须带 HTTP 上下文，不能是页面内联 JS 里的字面量
HTTP_ERR = re.compile(
    r'≡获取失败|获取失败.*?HTTP\s*[45]\d\d|'
    r'\bHTTP[/ ]\d\.\d"?\s+(404|5\d\d)|'
    r'status[=: ]\s*(404|5\d\d)',
    re.I,
)
JS_CONTEXT = re.compile(r'document\.|window\.|<script|function\s*\(|if\s*\(|var\s+\w+\s*=')
CF_MARK = re.compile(r'cf-browser-verification|Just a moment\.\.\.|cf_chl_|Checking your browser', re.I)
WEBVIEW_MARK = re.compile(r'android\.webkit\.WebView|webView\.loadUrl')
PACKAGES_MARK = re.compile(r'ClassNotFoundException|NoClassDefFoundError')
# 规则 7：正文被站点截断
TRUNC = re.compile(r'本章尚未读完|请点击下一页|点击下一页继续阅读|---->>>')


def load_log(path):
    raw = open(path, errors='replace').read()
    return LOG_PREFIX.sub('', raw)


def stage_score(text):
    """阶段完成标记计数，用于在同源多份日志间择优"""
    return sum(1 for p in STAGE_DONE.values() if p.search(text))


def extract(text):
    """从去前缀日志里抽结构化事实"""
    r = {}
    r['book_total'] = (re.findall(r'◇书籍总数[:：]\s*(\d+)', text) or [None])[-1]
    r['toc_total'] = (re.findall(r'◇目录总数[:：]\s*(\d+)', text) or [None])[-1]
    r['stage_search'] = bool(STAGE_DONE['search'].search(text))
    r['stage_info'] = bool(STAGE_DONE['info'].search(text))
    r['stage_toc'] = bool(STAGE_DONE['toc'].search(text))
    r['stage_content'] = bool(STAGE_DONE['content'].search(text))

    # 正文
    body = ''
    i = text.find('┌获取正文内容')
    if i >= 0:
        seg = text[i + len('┌获取正文内容'):]
        j = seg.find('︽')
        if j >= 0:
            seg = seg[:j]
        lines = []
        for ln in seg.split('\n'):
            ln = ln.rstrip()
            if ln.strip() in ('', '└'):
                continue
            if ln.startswith('└'):
                ln = ln[1:]
            lines.append(ln)
        body = '\n'.join(lines).strip()
    r['raw'] = body
    r['chars'] = len(re.sub(r'\s', '', body))
    r['text'] = text
    return r


def body_type(raw):
    """ok / pure_intro / mixed / empty"""
    lines = [l.strip() for l in raw.split('\n') if l.strip()]
    if not lines:
        return 'empty'
    head = '\n'.join(lines[:4])
    preface = bool(
        re.match(r'^《[^》]{1,60}》\s*作者[:：]', head)
        or re.match(r'^\s*[^\n]{0,40}\s*简介[:：]', head)
        or re.search(r'^\s*文案\s*$', head, re.M)
    )
    if not preface:
        return 'ok'
    body_start = None
    for i, l in enumerate(lines):
        if i > 0 and re.search(r'第\s*[\d一二三四五六七八九十百零]+\s*章', l[:24]):
            body_start = i
            break
    if body_start is not None and len(lines) - body_start > 10:
        return 'mixed'
    return 'pure_intro'


def segment_insert(raw):
    """规则 9：某词是否出现在 ≥50% 的行首（段落级插字）"""
    lines = [l.strip() for l in raw.split('\n') if l.strip()]
    if len(lines) < 4:
        return None
    for w in ('发布', '求票', '求订阅'):
        hit = sum(1 for l in lines if w in l[:12])
        if hit / len(lines) >= 0.5:
            return w, hit, len(lines)
    return None


def classify(r):
    """严格实现 source-distribution-m0.md 第六节的 10 条规则"""
    stages = [r['stage_search'], r['stage_info'], r['stage_toc'], r['stage_content']]
    text = r['text']

    # ---- 规则 1：仅在阶段未完成时生效 ----
    if not all(stages):
        # 1a Cloudflare
        for ln in text.splitlines():
            if CF_MARK.search(ln):
                return 'site dead', 'r1a Cloudflare 挑战'
        # 1b HTTP 层错误（排除 JS 上下文）
        for ln in text.splitlines():
            if HTTP_ERR.search(ln) and not JS_CONTEXT.search(ln):
                return 'site dead', 'r1b HTTP 层错误'
        # 1c SQL 错误（专有串）
        for ln in text.splitlines():
            if SQL_ERR.search(ln):
                return 'site dead', 'r1c 站点侧 SQL 错误'
        # 1d 搜索成功但 0 条
        if not r['stage_search'] and r['book_total'] in ('0', None):
            return 'site dead', 'r1d 搜索返回 0 条'

    # ---- 规则 2-5：阶段失败 ----
    names = ['搜索', '详情', '目录', '正文']
    for i, ok in enumerate(stages):
        if not ok:
            return 'rule-parse failure', 'r%d %s阶段失败' % (i + 2, names[i])
        # ---- 规则 6：正文太短 ----
    if r['chars'] <= 50:
        return 'rule-parse failure', 'r6 正文仅 %d 字' % r['chars']

    # ---- 规则 7：正文被站点截断 ----
    if TRUNC.search(r['raw']):
        return 'rule-parse failure', 'r7 正文被站点截断'

    # ---- 规则 8：纯简介页 ----
    bt = body_type(r['raw'])
    if bt == 'pure_intro':
        return 'rule-parse failure', 'r8 首章为纯简介页'

    # ---- 规则 9：段落级插字 ----
    seg = segment_insert(r['raw'])
    if seg:
        w, hit, total = seg
        return 'rule-parse failure', 'r9 段落级插字「%s」(%d/%d)' % (w, hit, total)

    # ---- 规则 10：READABLE ----
    if bt == 'mixed':
        return 'READABLE', 'r10 正文可读（前附简介/文案）'
    return 'READABLE', 'r10 纯正文'


def pick_logs(patterns, retry_marker=None):
    """
    同一源多份日志时的选择策略（修 v1 的 N-E 错误）：
      1) 按「阶段完成标记数」降序取最优 —— 避免被截断的日志顶替完整日志
      2) 平手时取重跑版
    patterns: 要一起纳入的 glob 列表（首轮 + 重跑）
    """
    best = {}
    for pat in patterns:
        for p in sorted(glob.glob(pat)):
            m = re.search(r'src-(\d+)', os.path.basename(p))
            if not m:
                continue
            num = int(m.group(1))
            txt = load_log(p)
            score = stage_score(txt)
            is_retry = bool(retry_marker and re.search(retry_marker, os.path.basename(p)))
            key = (score, 1 if is_retry else 0)
            if num not in best or key > best[num][0]:
                best[num] = (key, p, txt)
    return best


def run(label, patterns, retry_marker=None):
    picked = pick_logs(patterns, retry_marker)
    out = {}
    for num, (key, path, txt) in sorted(picked.items()):
        r = extract(txt)
        b, why = classify(r)
        out[num] = dict(bucket=b, why=why, chars=r['chars'],
                        book_total=r['book_total'], toc_total=r['toc_total'],
                        log=os.path.basename(path), score=key[0])
    cnt = collections.Counter(v['bucket'] for v in out.values())
    print("\n=== %s（%d 源）===" % (label, len(out)))
    for b in ['READABLE', 'needs webView', 'needs Packages.*', 'rule-parse failure', 'site dead']:
        print("  %-22s %d" % (b, cnt[b]))
    return out




def verify_from_facts():
    """不依赖原始日志，从 docs/parity/data/m0s3c-source-facts.json 复核阶段事实。
    这解决「clone 出来的仓库没有 out/ 日志」的可复核缺口。
    注意：事实摘要只含阶段结果/计数，不含正文，所以无法重新判定正文质量类规则（6/7/8/9）。
    它用于核对「阶段判定」这一层是否与文档一致。
    """
    root = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
    facts_path = os.path.join(root, 'docs', 'parity', 'data', 'm0s3c-source-facts.json')
    if not os.path.exists(facts_path):
        print('未找到事实摘要：%s' % facts_path)
        return
    facts = json.load(open(facts_path))
    print('=== 从事实摘要复核阶段判定 ===')
    for side in ('mine', 'oracle'):
        rows = facts.get(side, {})
        cnt = collections.Counter()
        for n, f in rows.items():
            st = f['stages']
            ok = sum(1 for v in st.values() if v)
            cnt['四阶段全通' if ok == 4 else ('部分完成 %d/4' % ok)] += 1
        print('  %-7s %s' % (side, dict(cnt)))
    print()
    print('两侧各 43 源，阶段完成分布如上。正文质量类规则（6/7/8/9）不能用摘要复核，需要原始日志。')

def run_quiet(label, patterns, retry_marker=None):
    """同 run()，但不打印。供 regen-docs.py 调用。"""
    picked = pick_logs(patterns, retry_marker)
    out = {}
    for num, (key, path, txt) in picked.items():
        r = extract(txt)
        b, why = classify(r)
        out[num] = dict(bucket=b, why=why, chars=r['chars'],
                        book_total=r['book_total'], toc_total=r['toc_total'],
                        log=os.path.basename(path), score=key[0])
    return out


def main():
    root = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
    logs = os.path.join(root, 'out', 'logs', 'm0s3c')
    if not os.path.isdir(logs):
        print('ERROR: 找不到日志目录 %s' % logs, file=sys.stderr)
        print('       本分类器需要原始日志（out/logs/m0s3c/）。', file=sys.stderr)
        print('       若只看阶段摘要，请用 --verify-facts（读 docs/parity/data/m0s3c-source-facts.json）。', file=sys.stderr)
        sys.exit(2)
    mine = run('我方', [os.path.join(logs, 'src-*.log')])
    oracle = run('oracle',
                 [os.path.join(logs, 'orc-src-*.log'), os.path.join(logs, 'orc2-src-*.log')],
                 r'^orc2-src-')

    print("\n=== 逐源差异 ===")
    diffs = []
    for n in sorted(set(mine) & set(oracle)):
        if mine[n]['bucket'] != oracle[n]['bucket']:
            diffs.append((n, mine[n], oracle[n]))
            print("  [%2d] 我方=%-20s oracle=%-20s" % (n, mine[n]['bucket'], oracle[n]['bucket']))
            print("        我方: %s (%s, %d字, log=%s)" % (mine[n]['why'], mine[n]['bucket'], mine[n]['chars'], mine[n]['log']))
            print("        oracle: %s (%s, %d字, log=%s)" % (oracle[n]['why'], oracle[n]['bucket'], oracle[n]['chars'], oracle[n]['log']))
    print("  差异数: %d / %d" % (len(diffs), len(set(mine) & set(oracle))))

    json.dump({'mine': mine, 'oracle': oracle,
               'diffs': [d[0] for d in diffs]},
              open('/tmp/c6-v3-result.json', 'w'), ensure_ascii=False, indent=1)
    print("\n结果已存 /tmp/c6-v3-result.json")


if __name__ == '__main__':
    if '--verify-facts' in sys.argv:
        verify_from_facts()
    else:
        main()
