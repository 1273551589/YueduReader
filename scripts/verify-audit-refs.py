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

    # ★ 先验文档结构：曾经因为一次 `"".join(...)` 把 197 行压成 1 行，
    # 而当时的校验器毫无感觉（它在巨型单行里照样能搜到引用）。
    lines_total = doc.count("\n") + 1
    if lines_total < 20:
        print(f"FAIL: 文档只有 {lines_total} 行 —— 疑似被压成一行，Markdown 已失效")
        return 1
    if "## " not in doc:
        print("FAIL: 文档里没有二级标题 —— Markdown 结构疑似损坏")
        return 1
    if "|" not in doc:
        print("FAIL: 文档里没有表格 —— 结构疑似损坏")
        return 1

    # ★ 两种引用形态都要覆盖：
    #   ① `ReaderRoot.kt:122`（带 .kt）
    #   ② `SourceRepository:41`（裸类名，不带 .kt —— 文档里大量存在）
    refs = set()
    for name, ln in re.findall(r"([A-Za-z]+\.kt):(\d+)", doc):
        refs.add((name, int(ln)))
    for name, ln in re.findall(r"(?<![.A-Za-z])([A-Z][A-Za-z]+):(\d+)", doc):
        # 排除已被 ① 覆盖的（.kt 结尾的类名）
        if not name.endswith(".kt"):
            refs.add((name + ".kt", int(ln)))
    if not refs:
        print("FAIL: 文档里没有任何 `Xxx.kt:NNN` / `Xxx:NNN` 引用")
        return 1

    # 每条引用都要求「该行包含某个关键词」，否则只判非空行太弱 ——
    # 实测：把 ReaderRoot.kt:122 错写成 :57（那是 `AndroidView(`），
    # 只判非空会让它通过。所以必须验内容。
    # 每个文件给出「该行必须命中」的关键词。
    # ★ 审核 N1 指出：原来只约束 3 个文件，其余走「非空行」弱判据 ——
    # 实测把 HostServicesImpl:120 改成 :125（一行 `/**`）仍会 PASS。
    # 所以给**所有会被引用的文件**都配上关键词。
    EXPECT_KEYWORD = {
        # 阅读器
        "ReaderRoot.kt": "styleState[.]",
        "ReadActivity.kt": (
            "ReadBookConfig|ReadBook[.]|applyConfig|clearTextChapter|applyReaderTheme"
            "|cfg[.]|chapterFraction|styleState|seekToProgress|fun set|private fun applyConfig"
            "|currentBgColor|parseThemeColor|subscribeConfigEvents|executeChannels"
        ),
        "ReaderMenu.kt": "MenuEntry|Slider|Surface|fun ReaderMenu|enabled|onValueChange",
        "ReaderMenuState.kt": "const val|val [A-Z_]+|enum class|hasChrome",
        "ReaderStyleModels.kt": "val |data class|object ReaderStyleModels|fun ",
        "ReaderGuide.kt": "Zone|fun |object ReaderGuidePrefs|Composable",
        # 书源
        "SourceRepository.kt": "bookSourceDao|fun setEnabled|suspend fun|fun flowAll",
        "SourceBuckets.kt": "fun of|fun summarize|enum class|Bucket",
        "SourceModels.kt": "data class|object Source|fun |class SourceSelection",
        "SourceScreen.kt": "IconButton|OutlinedCapsuleButton|fun SourceScreen|StateView|SourceTopBar",
        # 宿主
        "HostScaffold.kt": "AppTheme|seed|services|NavForm|Modifier",
        "HostServicesImpl.kt": "ThemeStore|accentSeed|currentSettings|fun |ReadBookConfig",
        "HostInitializer.kt": "fun |class HostInitializer|ReadBookConfig|appDb",
        "HostPrivacy.kt": "val POLICY|object HostPrivacy",
        # MOD
        "ModApplier.kt": "fun apply|fun revert|ThemeStore|ReadBookConfig|private fun",
        "ModManifest.kt": "fun parse|data class|enum class|Result",
        "ModLoader.kt": "fun scan|fun validateSlots|data class|class ModLoader",
        "ModRecords.kt": "fun merge|object ModRecords|JSON",
        # 其它页面
        "HistoryRepository.kt": "fun |class HistoryRepository|readRecord",
        "HistoryModels.kt": "data class|object History|fun ",
        "ShelfScreen.kt": "fun ShelfScreen|AppTheme|Modifier|LazyVerticalGrid",
        # 引擎侧（只验非空即可，不细究）
        "ReadBook.kt": ".",
        "Debug.kt": ".",
        "BookSourceDao.kt": "fun |Query",
        "CheckSource.kt": "suspend fun|fun |object CheckSource",
    }

    bad = []
    for name, line in sorted(refs):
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
