#!/usr/bin/env python3
"""校验 docs/parity/M0-audit.md 里所有 `Xxx.kt:NNN` 引用的行号是否真的非空。

由来：M0-S10 审核发现审计报告的 6 处行号里错了 3 处（50%）——
「读点」全写成了 ReaderRoot.kt:57~62，实际是 122~127。
靠人肉核对不可靠，做成脚本每次都能跑。

用法：python3 scripts/verify-audit-refs.py [--doc PATH]
退出码：0 = 全部通过，1 = 有问题
"""
import re
import sys
import pathlib

ROOT = pathlib.Path(__file__).resolve().parent.parent
DOC = ROOT / "docs/parity/M0-audit.md"
SRC = ROOT / "android/app/src/main/java/com/ayanami/reader"


def main() -> int:
    doc_path = DOC
    if "--doc" in sys.argv:
        doc_path = pathlib.Path(sys.argv[sys.argv.index("--doc") + 1])
    if not doc_path.exists():
        print(f"FAIL: 找不到 {doc_path}")
        return 1

    doc = doc_path.read_text(encoding="utf-8")
    refs = sorted(set(re.findall(r"([A-Za-z]+\.kt):(\d+)", doc)))
    if not refs:
        print("FAIL: 文档里没有任何 `Xxx.kt:NNN` 引用 —— 是不是格式变了？")
        return 1

    # 每条引用都要求「该行包含某个关键词」，否则只判非空行太弱 ——
    # 实测：把 ReaderRoot.kt:122 错写成 :57（那是 `AndroidView(`），
    # 只判非空会让它通过。所以必须验内容。
    EXPECT_KEYWORD = {
        # 显示抽屉的 6 个读点
        "ReaderRoot.kt": "styleState[.]",
        # 阅读器的生效点
        "ReadActivity.kt": "ReadBookConfig|ReadBook[.]|applyConfig|clearTextChapter|applyReaderTheme",
        # 书源仓库
        "SourceRepository.kt": "bookSourceDao|fun setEnabled|suspend fun",
    }

    bad = []
    for name, line_s in refs:
        line = int(line_s)
        hits = list(SRC.rglob(name))
        if not hits:
            bad.append(f"{name}:{line} —— 源文件不存在")
            continue
        lines = hits[0].read_text(encoding="utf-8").split("\n")
        if not 1 <= line <= len(lines):
            bad.append(f"{name}:{line} —— 行号越界（共 {len(lines)} 行）")
            continue
        content = lines[line - 1]
        if not content.strip():
            bad.append(f"{name}:{line} —— 该行是空行（行号错位）")
            continue
        kw = EXPECT_KEYWORD.get(name)
        if kw and not __import__("re").search(kw, content):
            bad.append(f"{name}:{line} —— 内容不含预期关键词（行号可能错位）：{content.strip()[:50]}")

    if bad:
        print(f"VERDICT: FAIL  (引用 {len(refs)} 处，问题 {len(bad)} 处)")
        for b in bad:
            print(f"  ✗ {b}")
        return 1

    print(f"VERDICT: PASS  (引用 {len(refs)} 处，全部有效)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
