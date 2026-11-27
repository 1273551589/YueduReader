#!/usr/bin/env python3
"""
regen-docs.py —— 从分类器的真实输出**重新生成**可派生的文档段落，消灭人工抄写导致的数字漂移。

背景（教训）：
M0-S3c 连续三轮审核都在抓「同一批数字在多个文件里互斥」。
根因是我每次只改「被点名的那一处」，别的文件里的旧数字继续存活。
这个脚本把「可派生的数字」全部从 `scripts/parity/c6-bucket.py` 的输出重新生成，
不再手写。

用法：
    python3 scripts/parity/regen-docs.py          # 重新生成并写盘
    python3 scripts/parity/regen-docs.py --check  # 只检查，不写盘（发现漂移则 exit 1）
"""
import os
import re
import sys
import json
import collections

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

# 从分类器模块导入（避免重复实现）
sys.path.insert(0, os.path.join(ROOT, 'scripts', 'parity'))
import importlib.util
spec = importlib.util.spec_from_file_location(
    'c6bucket', os.path.join(ROOT, 'scripts', 'parity', 'c6-bucket.py'))
c6 = importlib.util.module_from_spec(spec)
spec.loader.exec_module(c6)


def collect():
    logs = os.path.join(ROOT, 'out', 'logs', 'm0s3c')
    if not os.path.isdir(logs):
        print('ERROR: 找不到日志目录 %s' % logs, file=sys.stderr)
        print('       本脚本需要原始日志才能重算。请确认 out/logs/m0s3c/ 存在。', file=sys.stderr)
        return None
    mine = c6.run_quiet('我方', [os.path.join(logs, 'src-*.log')])
    oracle = c6.run_quiet('oracle',
                          [os.path.join(logs, 'orc-src-*.log'), os.path.join(logs, 'orc2-src-*.log')],
                          r'^orc2-src-')
    return mine, oracle


def bucket_counts(rows):
    c = collections.Counter(v['bucket'] for v in rows.values())
    return {
        'READABLE': c.get('READABLE', 0),
        'webview': c.get('needs webView', 0),
        'packages': c.get('needs Packages.*', 0),
        'rule_parse': c.get('rule-parse failure', 0),
        'site_dead': c.get('site dead', 0),
        'total': len(rows),
    }


def rule_counts(rows):
    c = collections.Counter(v['why'].split()[0] for v in rows.values())
    return dict(sorted(c.items()))


def gen_ledger43(mine, oracle):
    """重新生成 43 源逐源台账"""
    names = {}
    # 从 facts 摘要或日志名里没有源名，需要从旧台账/源 JSON 取
    src_json = os.path.join(ROOT, 'sources', 'r18-43.json')
    if os.path.exists(src_json):
        for i, s in enumerate(json.load(open(src_json)), 1):
            names[i] = (s.get('bookSourceName', '?'), s.get('bookSourceUrl', ''))
    return names


RULE_CN = {
    'r1a': 'Cloudflare 挑战',
    'r1b': 'HTTP 层错误',
    'r1c': '站点侧 SQL 错误',
    'r1d': '搜索返回 0 条',
    'r2': '搜索阶段失败',
    'r3': '详情阶段失败',
    'r4': '目录阶段失败',
    'r5': '正文阶段失败',
    'r6': '正文过短',
    'r7': '正文被站点截断',
    'r8': '首章为纯简介页',
    'r9': '段落级插字',
    'r10': '四阶段全通，正文合格',
}




def gen_evidence_c5_tables(mine, oracle):
    """生成 M0-S3c-evidence.md 里 C5 的两张细分表（可派生，不手写）"""
    m = bucket_counts(mine)
    rp = [(n, v) for n, v in mine.items() if v['bucket'] == 'rule-parse failure']
    sd = [(n, v) for n, v in mine.items() if v['bucket'] == 'site dead']

    rp_by = collections.defaultdict(list)
    for n, v in rp:
        rp_by[v['why'].split()[0]].append(int(n))
    sd_by = collections.defaultdict(list)
    for n, v in sd:
        sd_by[v['why'].split()[0]].append(int(n))

    rule7_note = {
        'r6': '正文 ≤50 字',
        'r7': '正文被站点截断',
        'r8': '首章为纯简介页（无正文）',
        'r9': '段落级插字',
        'r2': '搜索阶段失败', 'r3': '详情阶段失败', 'r4': '目录阶段失败', 'r5': '正文阶段失败',
        'r1a': 'Cloudflare 挑战', 'r1b': 'HTTP 层错误', 'r1c': '站点侧 SQL 错误', 'r1d': '搜索返回 0 条',
    }

    a = ['### rule-parse failure %d 条细分' % len(rp), '', '| 原因 | 数量 | 源 |', '|---|---|---|']
    for r in sorted(rp_by, key=lambda x: -len(rp_by[x])):
        ids = sorted(rp_by[r])
        a.append('| %s（%s） | **%d** | %s |' % (
            rule7_note.get(r, r), r, len(ids), ' / '.join('#%d' % i for i in ids)))
    a.append('| **合计** | **%d** | — |' % len(rp))

    b = ['### site dead %d 条细分' % len(sd), '', '| 类型 | 数量 | 源 |', '|---|---|---|']
    for r in sorted(sd_by, key=lambda x: -len(sd_by[x])):
        ids = sorted(sd_by[r])
        b.append('| %s（%s） | **%d** | %s |' % (
            rule7_note.get(r, r), r, len(ids), ' / '.join('#%d' % i for i in ids)))
    b.append('| **合计** | **%d** | — |' % len(sd))

    return '\n'.join(a) + '\n\n' + '\n'.join(b) + '\n'

def gen_section4(mine):
    """生成 site dead 细分段（§四）"""
    sd = [(n, v) for n, v in mine.items() if v['bucket'] == 'site dead']
    by_rule = collections.defaultdict(list)
    for n, v in sd:
        by_rule[v['why'].split()[0]].append(int(n))
    lines = ['## 四、site dead（%d 条）' % len(sd), '',
             '| 类型 | 数量 | 清单 |', '|---|---|---|']
    total = 0
    for r in sorted(by_rule):
        ids = sorted(by_rule[r])
        total += len(ids)
        lines.append('| %s（%s） | **%d** | %s |' % (
            RULE_CN.get(r, r), r, len(ids), ' / '.join('#%d' % i for i in ids)))
    lines.append('| **合计** | **%d** | — |' % total)
    return '\n'.join(lines) + '\n\n'


def gen_section5(mine, oracle):
    """生成侧对比段（§五）"""
    m, o = bucket_counts(mine), bucket_counts(oracle)
    diffs = [(int(n), mine[n], oracle[n]) for n in sorted(set(mine) & set(oracle), key=int)
             if mine[n]['bucket'] != oracle[n]['bucket']]
    same = len(set(mine) & set(oracle)) - len(diffs)
    lines = [
        '## 五、侧对比（我方 vs oracle，同一套规则）', '',
        '分类器：`scripts/parity/c6-bucket.py`（已入库）。复算：`python3 scripts/parity/c6-bucket.py`', '',
        '| 桶 | 我方 | oracle | 差 |', '|---|---|---|---|',
        '| `READABLE` | **%d** | **%d** | %+d |' % (m['READABLE'], o['READABLE'], o['READABLE'] - m['READABLE']),
        '| `needs webView` | %d | %d | %d |' % (m['webview'], o['webview'], o['webview'] - m['webview']),
        '| `needs Packages.*` | %d | %d | %d |' % (m['packages'], o['packages'], o['packages'] - m['packages']),
        '| `rule-parse failure` | **%d** | **%d** | %+d |' % (m['rule_parse'], o['rule_parse'], o['rule_parse'] - m['rule_parse']),
        '| `site dead` | **%d** | **%d** | %+d |' % (m['site_dead'], o['site_dead'], o['site_dead'] - m['site_dead']),
        '',
        '### 逐源差异：**%d 条**' % len(diffs), '',
        '| # | 我方 | oracle | 我方理由 | oracle 理由 |',
        '|---|---|---|---|---|',
    ]
    for n, mv, ov in diffs:
        lines.append('| %d | %s | %s | %s | %s |' % (
            n, mv['bucket'], ov['bucket'], mv['why'], ov['why']))
    lines.append('')
    lines.append('**%d/%d 一致。**' % (same, same + len(diffs)))
    return '\n'.join(lines) + '\n\n', m, o, diffs


def gen_ledger_file(mine, oracle, names):
    """重新生成 source-ledger-ledger43.md"""
    m = bucket_counts(mine)
    out = ['# 43 源逐源台账（M0-S3c · 2026-11-27）', '',
           '> 本文件由 `scripts/parity/regen-docs.py` 从分类器输出自动生成，不要手改。',
           '> 串行跑（一次一源、独立 logcat 流），无并发串扰。',
           '> 判定规则见 `source-distribution-m0.md` 第六节。', '',
           '| # | 源名 | 站点 | 五桶归类 | 关键理由 | 正文字数 | 原始日志 |',
           '|---|---|---|---|---|---|---|']
    for n in sorted(mine, key=int):
        v = mine[n]
        nm, url = names.get(int(n), ('?', ''))
        out.append('| %d | %s | %s | **%s** | %s | %s | `%s` |' % (
            int(n), nm.replace('|', '\\|')[:24], url.replace('|', '\\|')[:34],
            v['bucket'], v['why'], v['chars'] or '-', v['log']))
    out += ['', '---', '', '## 统计', '',
            '| 桶 | 数量 |', '|---|---|',
            '| `READABLE` | **%d** |' % m['READABLE'],
            '| `needs webView` | %d |' % m['webview'],
            '| `needs Packages.*` | %d |' % m['packages'],
            '| `rule-parse failure` | **%d** |' % m['rule_parse'],
            '| `site dead` | **%d** |' % m['site_dead'],
            '| **合计** | **%d** |' % m['total'], '',
            '> ⚠️ 只测了一个关键词「修真」，43 条是业主精选的 R18 源，**不是随机样本**。',
            '> 任何「通过率」的说法都只在「这 43 条 + 关键词修真」这个固定组合下成立。']
    return '\n'.join(out) + '\n'


def replace_section(text, header_prefix, new_body):
    """按 ## 标题前缀替换整段"""
    lines = text.split('\n')
    start = None
    for i, l in enumerate(lines):
        if l.startswith(header_prefix):
            start = i
            break
    if start is None:
        return None
    end = len(lines)
    for i in range(start + 1, len(lines)):
        if lines[i].startswith('## '):
            end = i
            break
    return '\n'.join(lines[:start]) + '\n' + new_body + '\n'.join(lines[end:])


def fix_paths(text):
    """把所有指向 out/c6-bucket-v3.py 的复算命令改成入库路径"""
    text = text.replace('`out/c6-bucket-v3.py`', '`scripts/parity/c6-bucket.py`')
    text = text.replace('python3 out/c6-bucket-v3.py', 'python3 scripts/parity/c6-bucket.py')
    text = text.replace('out/c6-bucket-v2.py', 'scripts/parity/c6-bucket.py')
    return text


def main():
    check_only = '--check' in sys.argv
    got = collect()
    if got is None:
        sys.exit(2)
    mine, oracle = got
    m, o = bucket_counts(mine), bucket_counts(oracle)

    # 源名从 43 源 JSON 读
    names = {}
    for cand in ('sources/r18-43.json',
                 '/Users/mac/Desktop/AI/日常/开源方案/R18书源-精选43条.json'):
        p = cand if os.path.isabs(cand) else os.path.join(ROOT, cand)
        if os.path.exists(p):
            for i, s in enumerate(json.load(open(p)), 1):
                names[i] = (s.get('bookSourceName', '?'), s.get('bookSourceUrl', ''))
            break

    changed = []

    # 1) 重建 ledger43
    ledger = os.path.join(ROOT, 'docs', 'parity', 'source-ledger-ledger43.md')
    new_ledger = gen_ledger_file(mine, oracle, names)
    if not os.path.exists(ledger) or open(ledger).read() != new_ledger:
        changed.append(ledger)
        if not check_only:
            open(ledger, 'w').write(new_ledger)

    # 2) 重建 source-distribution 的 §四 / §五
    sd = os.path.join(ROOT, 'docs', 'parity', 'source-distribution-m0.md')
    txt = open(sd).read()
    txt = fix_paths(txt)
    txt = replace_section(txt, '## 四、', gen_section4(mine)) or txt
    sec5, _, _, _ = gen_section5(mine, oracle)
    txt = replace_section(txt, '## 五、', sec5) or txt
    if open(sd).read() != txt:
        changed.append(sd)
        if not check_only:
            open(sd, 'w').write(txt)

    # 2b) 重建 evidence 的 C5 两张细分表
    ev = os.path.join(ROOT, 'docs', 'parity', 'steps', 'M0-S3c-evidence.md')
    etxt = open(ev).read()
    etxt = fix_paths(etxt)
    # 用「### rule-parse failure ... 条细分」到「### ⚠️ v1 的 5 类」之间的区域整块替换
    m1 = re.search(r'### rule-parse failure \d+ 条细分.*?(?=### ⚠️ v1 的 5 类)', etxt, re.S)
    if m1:
        etxt = etxt[:m1.start()] + gen_evidence_c5_tables(mine, oracle) + '\n' + etxt[m1.end():]
    if open(ev).read() != etxt:
        changed.append(ev)
        if not check_only:
            open(ev, 'w').write(etxt)

    # 3) 只做路径统一的文档
    for rel in ('docs/parity/oracle-diff-m0c.md', 'docs/parity/steps/M0-S3c-evidence.md'):
        p = os.path.join(ROOT, rel)
        t = open(p).read()
        t2 = fix_paths(t)
        if t != t2:
            changed.append(p)
            if not check_only:
                open(p, 'w').write(t2)

    # 4) 生成一段「权威数字」供人工粘贴
    print('=' * 60)
    print('分类器权威输出')
    print('=' * 60)
    print('我方  : READABLE %d / webView %d / Packages %d / rule-parse %d / site dead %d （合计 %d）'
          % (m['READABLE'], m['webview'], m['packages'], m['rule_parse'], m['site_dead'], m['total']))
    print('oracle: READABLE %d / webView %d / Packages %d / rule-parse %d / site dead %d （合计 %d）'
          % (o['READABLE'], o['webview'], o['packages'], o['rule_parse'], o['site_dead'], o['total']))
    diffs = [n for n in set(mine) & set(oracle) if mine[n]['bucket'] != oracle[n]['bucket']]
    print('逐源差异: %d 条 %s' % (len(diffs), sorted(diffs, key=int)))
    print()
    print('我方规则命中:', rule_counts(mine))
    print('oracle 规则命中:', rule_counts(oracle))
    print()
    if check_only:
        print('--check 模式：%d 个文件需要更新' % len(changed))
        for c in changed:
            print('  ', os.path.relpath(c, ROOT))
        sys.exit(1 if changed else 0)
    else:
        print('已更新 %d 个文件:' % len(changed))
        for c in changed:
            print('  ', os.path.relpath(c, ROOT))
        sys.exit(0)


if __name__ == '__main__':
    main()
