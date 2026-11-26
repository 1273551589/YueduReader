# YueduReader Rebuild · Master Prompt (English, v3)

> How to use: **Part 1 (Constitution) + Part 2 (Requirements) + Part 3 (UI Design Spec) + Part 4 (Debugging Playbook)** go to the AI every time, in full.
> **In Part 5, paste exactly one "Module Task Card" at a time** (one module = one AI / one conversation). Move on only after the module passes acceptance.
> Date baseline: 2026-11-27. **v2 changes:** only **two templates** remain (`legado-master` + `pixiv-viewer-app-main`); IReader and every other project are removed; a new **Part 3 — UI design spec and page-by-page guidance** was added.
> **v3 changes:** new **1.8 Orchestration protocol** — the main agent only schedules sub-agents to write code, auto-dispatches a reviewer sub-agent after each step, and on FAIL dispatches a diagnostician sub-agent; the 1.5 report gains items 7/8; each Part 5 task card now opens with a suggested step split.

---

# Part 1 — Constitution (binding for every AI and every module)

## 1.1 The mission in one sentence

**Rebuild YueduReader — an Android novel + Pixiv reader — from scratch, using two open-source projects as the *only* templates. No code, structure, or design from any other reader or app (no IReader, no LNReader, no Tachiyomi, no third-party Pixiv clients).**

| Template | File | Nature | Role here |
|---|---|---|---|
| **Legado** | `/Users/mac/Downloads/Edge/legado-master.zip` | **Native Kotlin/Android** (XML + Fragment + Room), **GPL-3.0**, `minSdk 23 / targetSdk 36`, includes `modules/{book,rhino,web}` | **The main body**: book-source engine, shelf, reader, downloads, purification, TTS, backup — everything about *reading* |
| **pixiv-viewer-app** | `/Users/mac/Downloads/Edge/pixiv-viewer-app-main.zip` | **Vue 2.7 web app + Capacitor 5 (Android/iOS) + Tauri 2 (desktop)**, v1.37.6, **AGPL-3.0-only**; ships 8 custom native Capacitor plugins under `packages/` | **The Pixiv module + the visual language**: API channels, rankings, search, artwork/novel/artist, ugoira, settings, i18n — and the whole page design system |

> Neither zip contains `.git`, so **no commit can be recorded**. M0 step one: write both SHA-256 values into `docs/parity/SOURCES.md` (current: `legado-master.zip` = `14dcb10f54c276e000a007946841efe5c02e4f9fc5770c09d5a4c751da269ba4`; `pixiv-viewer-app-main.zip` = `69ef5740d87952e29afcce86a671a8c6373697501f47537a13e703ceeade3774`). Every parity check refers to these snapshots.
> Note: the older `pixiv-viewer-master.zip` is the same Vue code at the same version (1.37.6). **Use the `app` zip only** — it adds `platform/`, `android/` and `packages/`.

## 1.2 What "follow the template source code completely" means (most important rule — violations get rejected)

**Iron rule: copy and port, do not rewrite; compare, do not improvise from memory. The old build failed precisely because `AnalyzeRule` and friends were re-written instead of taken from Legado.**

### A. Legado: same language, same stack → copy the core **verbatim**
1. Extract into `/tmp/ref/`. **Careful:** the zip contains images with mojibake filenames, so a plain `unzip` aborts part-way. Use Python's `zipfile` to extract selected directories, or let `unzip -qo` fail on `bg/` and carry on.
2. **Copy byte-for-byte, keeping the package `io.legado.app.*`** (so future diffs/merges against upstream stay possible). These layers **must be copied, not reimplemented** (you decide the Gradle module split, but source files stay unchanged; any change goes in the deviation log):
   - `data/entities/*` (`Book`, `BookSource`, `BookChapter`, `BookGroup`, `ReplaceRule`, `Bookmark`, `ReadRecord`, `SearchBook`, `TxtTocRule`, `HttpTTS`, `RuleSub`…), `data/dao/*`, `data/AppDatabase` (**Room**, keep schema and migrations)
   - `model/analyzeRule/*` (`AnalyzeRule`, `AnalyzeByJSoup`, `AnalyzeByXPath`, `AnalyzeByJSonPath`, `AnalyzeByRegex`, `AnalyzeUrl`, `RuleAnalyzer`…), `model/webBook/*` (`WebBook`, `BookList`, `BookInfo`, `BookChapterList`, `BookContent`, `SearchModel`), `model/{CheckSource,Debug,ReadBook,CacheBook,Download,ImageProvider,BookCover,localBook,rss,remote,login,jsSource}`
   - `help/{http,source,book,config,coroutine,storage,…}`, `help/config/ReadBookConfig`, `help/config/ThemeConfig`, `utils/*`, `constant/*`, `lib/*`
   - `modules/rhino` (the JS engine — **pin Legado's own copy**, never swap in upstream Mozilla Rhino), `modules/book` (local-book parsing)
   - **The typography and page-turn engine:** `ui/book/read/page/{ReadView,PageView,ContentTextView,…}`, `page/delegate/*` (**five real turn animations: Cover / Slide / Simulation / Scroll / NoAnim**), `page/provider/*` (`ChapterProvider`, `TextChapterLayout`, `ZhLayout`, `PunctuationCompress`…), `page/entities/*`. Reason: reimplementing simulated page-turns and CJK layout in Compose guarantees another round of "fake animations / fake switches". **Method: embed the original `ReadView` via `AndroidView`, build the menus and panels in Compose on top.**
   - `service/*` (`CacheBookService`, `DownloadService`, `CheckSourceService`, `ExportBookService`, the read-aloud services, `WebService`…)
3. **Legado's UI layer (XML + Fragment/Activity) is the only part you may rewrite** — in Compose — but the **information architecture, fields, options and defaults must match the source** (see Part 3). Legado's `ui/*` tree *is* the feature list; build the parity table directory by directory.
4. **First compile and install the template itself on the emulator** (`./gradlew :app:assembleDebug` in `legado-master`). It is your **oracle**. The owner also has a `legado-3.26.042717-CCSSNE` build — ask for the path, don't guess.

### B. pixiv-viewer-app: Vue → Kotlin/Compose, **port logic file by file, reuse the native plugins directly**
1. It is JS and cannot be compiled into Android. "Following its source" means moving the following into Kotlin, file by file:
   - **API contracts and data flow:** `src/api/index.js`, `http.js`, `user.js`, `api/client/{pixiv-api,pixiv-auth,login,action}.js`, `src/consts/index.js`, `src/store/*`
   - **Page IA and interactions:** `src/views/{Home,Rank,Search,Artwork,Users,Discovery,Spotlights,Collections,Setting,Account,Lives}/*`, `src/layouts/*`, `src/components/*`, `src/router/routes.js`
   - **Utilities:** `utils/novel.js` (`[newpage]` / `[chapter:]` / `[[rb:]]` / `[jump:]` parsing plus TXT/HTML/Markdown/DOC/PDF/EPUB export), `ugoira.js`, `sync.js`, `pximgCache.js`, `theme*.js`, `font.js`, `translate/*`, `filter/*`, `storage/*`, `downloadRecords.js`
   - **Copy:** `src/locales/*.json` (14 languages; `zh-CN.json` is the base, semantic keys)
2. **Reuse the native Android parts as-is** (Java/Kotlin, AGPL — keep the copyright headers): `packages/capacitor-plugin-pixiv-cronet` (Cronet stack), `capacitor-plugin-pixiv-login` (`LocalLoginProxy`, `PixivDnsUpdater`, `PixivHost`, `PixivNetworkConfig`), `capacitor-mediastore` (gallery save), `capacitor-plugin-saf` (SAF folder access), `capacitor-plugin-filedownload`, `capacitor-filesystem`, `capacitor-navigation-bar`, `capacitor-plugin-file-opener`, plus the native config in `android/app/src/main/`. **Strip the Capacitor `@PluginMethod` bridge and keep the network/file logic as plain Kotlin classes.**
3. **Wrapping the website in a WebView is not a port.** The single allowed exception: a JS capability with no native equivalent (e.g. `utils/translate/*`, the ONNX manga translator) — those **must stop and ask the owner**, who picks "native rewrite / embed WebView / defer". Log the decision.
4. Page design follows its **screenshots and styles**: screenshots are `docs/screenshots/{1..4}.jpg`, styles in `src/assets/style/*.styl`, each `.vue`'s `<style>`, and `utils/theme-md.js`.

### C. Mandatory 5-step flow per feature
1. **Locate** the matching file/class in the template; record it in the parity table of `docs/parity/<module>.md` (template file → our file → status).
2. **Read** it fully; extract constants, enums, request parameters, edge-case handling (function names alone don't count).
3. **Port** preserving data structures, naming, layering, defaults; adapt only what Android/Compose requires.
4. **Verify side by side** against the template (Legado: the compiled template APK; Pixiv: a local `pnpm i && npm run dev:web` instance or `pixiv.pictures`). Keep screenshots.
5. **Log deviations** with reasons in `docs/parity/DEVIATIONS.md`. An unlogged deviation = a rejected deliverable.

### D. Coverage and licensing
- Every feature of both templates is **in scope by default** (owner's words: "cover all functions contained in these two files"). Deferral is allowed only as `DEFERRED + reason` in the parity table and **only with the owner's confirmation.**
- **Licensing** (set up `LICENSE`, `NOTICE`, `THIRD_PARTY.md` in M0; keep every file header): Legado = **GPL-3.0**, pixiv-viewer-app = **AGPL-3.0-only**. How the two apply when combined **must be confirmed by the owner** (the conservative practice is to ship the whole thing under AGPL-3.0 and show the source URL on the About screen). Do not make legal calls for the owner — ask.

## 1.3 How to handle "tear it down and redo" (no physical deletion)

1. Legacy project: `/Users/mac/Desktop/AI/阅读软件/android` (v0.8.2, 13 Gradle submodules).
2. `git tag legacy-v0.8.2` first, then branch `rebuild`; move legacy code into `_legacy/` (excluded from the build) as a lessons-learned and fixture source. **Never `rm -rf` legacy code or force-push over `main` without explicit approval.**
3. Reusable **assets** (not code): the source sets `/Users/mac/Desktop/AI/日常/开源方案/R18书源-精选43条.json` (43 curated R18 sources; about 34 confirmed working in Legado) and `/Users/mac/Desktop/AI/阅读软件/sources/`; the GitHub repo `1273551589/YueduReader`. New versions start at **v1.0.0-alpha.1** — the 0.x line is retired.
4. Pitfalls already hit are in **1.6**; the rebuild must be immune to all of them.

## 1.4 Engineering discipline (the owner repeats it constantly; follow literally)

1. **Module by module, stage by stage.** Main body first, then one module at a time. **No module may start before the previous one passes acceptance.**
2. **No fake data, no fake switches, no fake completion:**
   - Any switch/option/button in the UI must be wired to real logic; otherwise delete it.
   - N enum options must mean N real behaviors (counter-example: simulation / cover / slide all behaving the same). → **Solved at the root by reusing Legado's page engine.**
   - Fields that are stored but never read count as unfinished.
   - Without real command output **and** emulator evidence, **never say "done / fixed / verified"**.
3. **At the end of every module paste, verbatim:**
   - `cd /Users/mac/Desktop/AI/阅读软件/android && ./gradlew clean testDebugUnitTest --rerun-tasks` (with the XML summary: suites / tests / failures / skipped)
   - `./gradlew assembleRelease` (**zero new compiler warnings**)
   - Emulator (`emulator-5554` / AVD `reader_test`, create if missing): a **before and after screenshot per feature**, backed by `adb shell uiautomator dump` or `logcat` excerpts.
   - Artifacts: `dist/YueduReader-x.y.z-release.apk`, `releases/vx.y.z.md`, `CHANGELOG.md`, bumped `versionCode/versionName`.
4. **Fixtures must be long, many and real:** ≥30-page articles, ≥100 chapters, ≥8 sources, slow/offline network, dark/light, extreme font sizes, portrait/landscape. **Passing on a 1/1-page fixture does not count.**
5. Per bug: **failing test first (red) → fix → green**, with both outputs pasted.
6. Zero compiler warnings; no leftovers (`*DiagnosticTest`, `println`, fake `TODO`, dead code like `if (x) -1 else -1`); clean `/tmp` extraction debris — **never commit it**.
7. **One-way dependencies:** `app → feature:* → core:*`; `core` never depends on `feature`; the reader module must **not** depend on the Pixiv module. Prove with `./gradlew :module:dependencies`.
8. When uncertain, ask: ambiguity, licensing, WebView trade-offs, missing resources — **stop and list options**. Do not guess and pile on code.
9. **UI acceptance (new):** every screen is screenshotted in **light and dark** against the checklist in 3.8. Status-bar/navigation-bar overlap, clipped text, touch targets <48dp, and dead taps all count as failures.

## 1.5 Report format (end of every module)

```
Module: <name>   Version: <x.y.z>   Template: <legado|pixiv-viewer-app>@<first 8 of zip SHA-256>
1. Parity table: copied/ported N / deviations M / deferred K (link docs/parity/<module>.md)
2. Command evidence: <verbatim gradle summary + XML stats>
3. Device evidence: <screens list: page / light / dark / before / after / dump excerpt>
4. Unfinished & known issues: <honest; never empty>
5. Deviation log: <new DEVIATIONS.md entries>
6. Preconditions for the next module met: yes/no (if no, list)
7. Step ledger: <every step row of this module from docs/parity/STEP-LEDGER.md: reviewer session ID + verdict + rounds; explain where any non-PASS step went>
8. Orchestration self-check: did any of "Director edited code itself / self-reviewed / reviewer read only the summary / retried straight after a FAIL" occur? (if yes, explain and void that step)
```

## 1.6 Incident list (old-build pitfalls; the rebuild must be immune to each)

| # | Incident | Root cause | Immunization |
|---|---|---|---|
| 1 | Body shows only the first sentence | A hand-written `cssValue()` returned the first non-empty hit | **Use Legado's `AnalyzeByJSoup` as-is**; add an "all `<p>` joined" test |
| 2 | "Prev/next chapter" inside the body | `replaceRegex` never ran; no purify rules | Original `ContentProcessor` + `ReplaceRule`; assert no nav words |
| 3 | 34 sources work in Legado, not in ours | Hand-written engine lacked `class./id./tag./text.`, `@` drill-down, relative URLs, POST `{{key}}`, charset, `exploreUrl` JSON/JS, `ruleExplore` fallback | **Copy the engine**; source regression ledger (R-SRC-9) |
| 4 | Store shows only 114 books; category click empty | Category filtered already-loaded results only | A category click = a real request (new URL in logcat) |
| 5 | Sorting does nothing | `remember(...)` missed a key; `parseTime` didn't parse Chinese dates; missing word counts sorted wrong | Derived state instead of hand-written keys; full time parsing; Compose UI tests |
| 6 | Normal books tagged adult | Whole-source blanket rule + "senior/mom/teacher" treated as adult words | R-CLS series; high-confidence scoring |
| 7 | R18 leak after snapshot restore | Snapshot dropped `sourceGroup` | No snapshot first paint when R18 is off + persist the group + red/green test |
| 8 | Pixiv capped at 12; no original ranking | `NOVEL_PAGE_SIZE=12` hard-coded; `week_original` unwired | 30 per page, infinite scroll; ranking enums copied from `views/Rank/index.vue` |
| 9 | R18 rankings require login | Only a login channel existed | The template is login-free by default (`DEF_HIBIAPI_MAIN`); see R-PX-1/2 |
| 10 | Fast switching shows stale data | No cancellation / stale drop | `Job.cancel()` + monotonically increasing `requestToken` |
| 11 | Search/Settings/MOD taps crash | Routes unregistered; `switchTab` unimplemented | Route-registration test + navigation smoke test on the emulator |
| 12 | 6 fake reader switches | UI drawn but unwired; scroll mode missed; stale `pageMode` closure; `pager.value == pager.last` always true | **Reuse Legado's reader engine and config**; fake-switch audit (1.7); test on **>10-page chapters** |
| 13 | User didn't know tapping the middle opens settings | No onboarding | First-run 3×3 tap-zone guide + a permanent settings entry |
| 14 | Chapter end doesn't continue | No continuation/prefetch | Already in `ReadBook`/`PageFactory`; verify both modes |
| 15 | Shelf and history mixed; no favorites | One table, two purposes | Legado separates `Book` (shelf) and `ReadRecord` (history) — copy that |
| 16 | Category area oversized, never hides | Static layout | `NestedScrollConnection` collapse + summary bar (3.5) |
| 17 | Image search froze | Early `return` inside a branch | Mode-switch bar outside the branch |
| 18 | Ranking and search overwrite each other | Shared state | Separate fields |
| 19 | `onClick = {}` | Unfinished work | Dead-click audit |
| 20 | Core depends on Pixiv | Wrong direction | Dependency-direction check |
| 21 | "All passed" while only the outermost layer was tested | Verified scope ≠ claimed scope | Every claim paired with evidence that tests it |
| 22 | **Core re-written from an impression of Legado** | Source never read | **Root fix: copy the core byte-for-byte, rewrite only the UI layer against the source's IA** |

## 1.7 "Fake switch / dead code" audit (mandatory per module; paste the result)

- `grep -rn "onClick = {}" -e "onClick = { }"` → 0 hits (or each explained).
- Settings audit: `setting | storage | read site (file:line) | effect site (file:line) | emulator screenshot`. **Any empty column = fake switch.**
- Data-class audit: fields declared but read nowhere must be used or deleted.
- `if (a) X else X`, identical `when` branches, `// TODO handled by caller` → 0.

## 1.8 Orchestration protocol (mandatory: the main agent schedules, it does not write code)

> The owner's explicit instruction, and every clause is an acceptance item: **the main agent only controls sub-agents that do the code editing and the rest of the work; after every step it automatically calls a sub-agent to review the result; if the review fails it calls a sub-agent to analyse how to fix it. All tools may be called freely.** Violating this = rework.
> This binds **every conversation that builds this project**, including you (the AI reading this).

### A. Roles (never merge them)

| Role | Owns | Forbidden | Notes |
|---|---|---|---|
| Director (main agent) | Splitting steps, writing acceptance criteria, dispatching, collecting evidence, adjudicating, keeping the ledger | **Editing product or test code itself** (not even "while I'm here"); drawing review conclusions on a reviewer's behalf | The only role that advances or rolls back a step; may write specs, ledgers, reports |
| Implementer | Code edits for one step, running the commands, handing over evidence | Self-approving; editing the acceptance criteria; widening its own file whitelist | May run in parallel; one writer per file within a step |
| Reviewer | Independent re-verification of that step's output | **Touching any code**; concluding from the implementer's summary alone | **Fresh context every time** (never resume the implementer's session) |
| Diagnostician | Root-cause analysis after a FAIL | Editing code (design only: options + blast radius) | Outputs ≥2 options + a recommendation + rollback |
| Auditor | Module-level final audit (1.7 fake-switch/dead-code, dependency direction, out-of-scope sources) | Same as above | A separate round at module close, distinct from per-step review |

### B. Fixed loop per step (no next step until blocking defects are zero)

```
0 SPEC    Director: write this step's acceptance criteria (measurable, reproducible, automatable) into docs/parity/STEP-LEDGER.md; record the baseline commit sha
1 IMPL    Director → Implementer: task = criteria + file whitelist + prohibitions + established conventions (never just "implement X")
2 EVID    Implementer: run the real commands and paste the raw output (test XML summary / build result / screenshot paths / logcat lines). No paraphrasing
3 REVIEW  Director → Reviewer (new session): give only "criteria + repo path + reproduction steps" — never the implementer's conclusions or summary
4 VERDICT Reviewer marks PASS/FAIL per item with evidence; Director routes FAILs to 5 or 6
5 FIX     Director → Diagnostician: root cause + options; Director picks one → back to 1 (as a new implementer task, not a resume of the old "I fixed it" context)
6 GATE    Blocking defects = 0 → Director updates the ledger and advances (logging any debt); ≥1 blocking defect → do not advance; go to 5, then re-review at 3. Never retry a FAIL into a PASS
```

- **Definition of "blocking defect" (exhaustive; no widening, no narrowing)** — any one of these blocks:
  1. Breaching any clause of Part 1 (1.2 porting method, 1.3 legacy handling, 1.4 engineering discipline, 1.7 fake-switch audit).
  2. Any acceptance criterion of this step unmet — including "partially met" and "met in only one mode".
  3. Fake switch / empty implementation (`onClick = {}`) / dead tap / stored-but-never-read field / enum branches that behave identically.
  4. **Missing evidence:** ① claiming "done / fixed / verified" without the matching evidence (command output, screenshot, logcat, dump); ② any of the three command evidences required by 1.4-3 (the `clean testDebugUnitTest` XML summary, `assembleRelease`, before/after emulator screenshots) missing, or paraphrased instead of pasted verbatim.
  5. Build failure, red test (including green only on a flaky re-run), crash, ANR, broken dependency direction.
  6. Code or design from outside the two templates; files changed outside the whitelist without a log entry.
  7. A regression of existing behaviour or loss of user data (sources, reading progress, settings).
  8. The criterion itself is unmeasurable or contradicts the template source (`SPEC-DEFECT`).
- **"Non-blocking" is allowed to be only this:** wording and comments, naming and code style, UX polish suggestions that do not affect acceptance, performance suggestions, and `DEFERRED` items the owner has **explicitly confirmed**. Everything else is blocking — **"the feature is not right" may never be rewritten as "a suggestion for improvement".**
- **Verdict rules (the gate only counts blocking defects, never overall "it looks fine"):**
  - `PASS` = every item green, zero blocking and zero non-blocking items → advance.
  - `CONDITIONAL-PASS` = **blocking defects 0, non-blocking items N>0** → **may advance (through the gate), but the debt must be logged**: every non-blocking item goes into `DEVIATIONS.md` and the ledger, and the Director must name a repayment milestone (no later than the module-level audit).
  - `FAIL` = **≥1 blocking defect** → do not advance; go to FIX.
  - Edge case: if non-blocking items could be masking a blocking risk, escalate to FAIL. `CONDITIONAL-PASS` may never be used to route around a blocker.
- **Retry ceiling:** 3 consecutive FAILs on the same step → stop and report to the owner (blocker + at least two options + their costs). No brute-force retry loops.
- **Evidence is not transferable:** the Reviewer must **re-run the commands itself** (tests / build / emulator / `uiautomator dump`) and may not cite the implementer's pasted output as its own. Comparing the two outputs is encouraged; a mismatch is an automatic FAIL.
- **Every step is revertible:** record `git rev-parse HEAD` before starting; if a FAIL has no confirmed diagnosis, revert to that sha — never keep stacking edits on a dirty tree.
- **Parallelism:** steps with no shared files may run implementers in parallel; the **review always happens in a separate round after all implementers for that step have finished**. Never review while writing.
- **Step size:** if a step touches >8 files or >1 Gradle module, the Director must split it first, otherwise review cannot localise anything.

### C. Reviewer output contract (return exactly this structure, no freelancing)

```
STEP: <id> <name>    Reviewer session: <new id>    Baseline commit: <sha>
Verdict: PASS | FAIL | CONDITIONAL-PASS (only when blocking defects = 0; every non-blocking item must be listed and logged)
Per item:
- [C1] <criterion, verbatim> → PASS/FAIL
       Evidence: <summary of the command I ran myself / screenshot path / logcat line>
Blocking defects (must fix; reproduction steps each):
Non-blocking (may defer; must be logged in DEVIATIONS.md):
Scope check: files changed outside the whitelist? a third template's code introduced? fake switches or empty implementations?
Confidence statement: what I actually ran, what I did not run, which conclusions come from reading code only
```

- No "looks fine overall" verdicts. PASS/FAIL only, item by item.
- If the **criterion itself** is defective (unmeasurable / conflicts with the Constitution / contradicts the template source) → mark `SPEC-DEFECT` and explain; the Director rewrites the criterion and re-reviews. The Reviewer may never lower a criterion itself.

### D. Diagnostician output contract

```
Root cause: <one sentence + file:line>
Why the current implementation fails it: <which criterion number it violates>
Options (≥2, including "minimal change" and "correct refactor"): <blast radius / risk / rollback>
Recommendation: <which one + why>
Needs owner decision: <licensing / WebView trade-offs / missing resources → stop and ask per 1.4-8>
```

### E. Forbidden orchestration anti-patterns

| Anti-pattern | Why it is wrong | Do this instead |
|---|---|---|
| Director "just fixes" code itself | Kills independent review; the soil for incidents 21/22 | Always dispatch an implementer |
| One sub-agent both writes and reviews | Self-certification | Reviewer gets a new context |
| Reviewer reads only the implementer's summary | Incident 21: verified scope ≠ claimed scope | Reviewer runs the commands itself |
| Retrying right after a FAIL | Same root cause recurs | Send in the Diagnostician first |
| Stuffing several modules/steps into one big Task | Cannot localise or revert failures | One step, one loop |
| Director declaring "passed" from impression | No evidence | Only a Reviewer PASS + the ledger counts |
| Retrying until FAIL turns into PASS | Masks the real defect | 3-round ceiling + escalate to the owner |
| Reviewing while writing / reviewing the first draft | You are reviewing a half-built thing | One separate round after the step is done |

### F. Tools are free; freedom does not bypass the gates

- The Director and every sub-agent **may call any tool** (Bash, file I/O, emulator/adb, network, skills, search). No tool whitelist.
- But: **any "done / fixed / verified" claim must be backed by the Reviewer's verdict, and that verdict may not be FAIL.** Rules:
  - `PASS` → may claim completion unconditionally.
  - `CONDITIONAL-PASS` → **may claim completion, but the same sentence must disclose the debt** (list every non-blocking item + its repayment milestone). Claiming "done" and omitting it counts as fake completion (1.4-2).
  - `FAIL` → no completion wording of any kind.
  - `git push`, releases, file deletion and global config changes still need the owner's confirmation (1.3, 1.4-8).
- Sub-agents' key commands and outputs must be recorded in the ledger; unrecorded = never ran.

### G. New mandatory artifact: `docs/parity/STEP-LEDGER.md`

One row per step; the 1.5 report at module close must cite it:

| Step | Name | Baseline sha | Implementer session | Rounds | Reviewer session | Verdict | Evidence (command / screenshot / log) | Time |
|---|---|---|---|---|---|---|---|---|

---

# Part 2 — Requirements (merged from every conversation; IDs traceable)

> **P0 = not done if unmet**; P1 = should land this version; P2 = reserve the interface only.

## A. Product & platform

| ID | Requirement | Pri |
|---|---|---|
| R-PLT-1 | **Android APK only**; NAS library, browser reading, server-side work are **shelved** (copy Legado's `WebService`/`modules/web` unchanged; no new server work) | P0 |
| R-PLT-2 | Local-first, **no self-hosted backend**; network only to user-imported sources and Pixiv channels | P0 |
| R-PLT-3 | Kotlin + Compose (new UI) + Legado's View layer (reader); `applicationId = com.ayanami.reader`; `minSdk 26`, `compileSdk` follows Legado's `compile_sdk_version` | P0 |
| R-PLT-4 | **Adaptive icon** (simple modern geometric); real covers (rounded + placeholder) | P0 |
| R-PLT-5 | Sources are **user-imported**, so **no process sandbox / multi-tenancy** (explicitly rejected); MODs stay declarative with zero code execution | P0 |
| R-PLT-6 | Motive: a LightNovelReader replacement — APK, extension capability, Chinese novels incl. R18 male-oriented (owner's thesis research); **no BL/yaoi in default recommendations** | P1 |

## B. Modular architecture ("like Minecraft mods")

| ID | Requirement | Pri |
|---|---|---|
| R-ARC-1 | **Main body + modules.** Main body first (Legado engine + reader + shelf/history + settings), then one module at a time: store, MOD engine, Pixiv, downloads/regression… **More will come later: custom layouts, colors, reading backgrounds.** | P0 |
| R-ARC-2 | Modules implement `FeatureModule(id/name/navTab/routes)`; **the host `:app` only iterates the registry to build the bottom bar and navigation — no hard-coded business screens** | P0 |
| R-ARC-3 | The host exposes a stable contract: `openReader`, `addToBookshelf`, `removeFromBookshelf`, `isInBookshelf`, `currentSettings`, `notifyThemeChanged`… | P0 |
| R-ARC-4 | **Third-party MODs must be possible:** declarative MODs can replace/extend theme colors, layout, reading backgrounds (maps to `ReadBookConfig.bgStr/bgType` and `assets/bg`), sources, purify rules, classification lexicons; ship `docs/mod-dev-guide.md` and an example MOD that really runs | P0 |
| R-ARC-5 | Modules build/test independently with one-way deps; removing any leaves the body compilable and runnable | P0 |
| R-ARC-6 | Mirror Legado's own extension surfaces: `RuleSub` (source subscriptions), `ThemeConfig` (4 app themes), `BottomBarSkin`, `AutoTask`, `jsSource` — align MOD slots with them and log deviations | P1 |

## C. Book sources (Legado as-is)

| ID | Requirement | Pri |
|---|---|---|
| R-SRC-1 | Import: **file / pasted JSON / URL subscription (`RuleSub`) / QR**; export; bulk enable/disable/delete; grouping (see `ui/book/source/manage`, `ui/association`) | P0 |
| R-SRC-2 | **Source model, rule grammar and JS runtime all come from Legado unchanged** (`BookSource`, `AnalyzeRule`, `AnalyzeUrl`, `JsExtensions`, `modules/rhino`) — never re-written. Covers default selectors, indexes/exclusions/ranges, `@` drill-down, `@CSS/@XPath/@Json/@@`, leading-`:` regex AllInOne, `##` replacement, `<js>`, `{{}}`, `%%`, `+/-`, `init`, `jsLib`, `header @js:`, `concurrentRate`, `bookUrlPattern`, `coverDecodeJs`, `loginUrl`, every `exploreUrl` format, `ruleExplore → ruleSearch` fallback, and charset (GBK) for both request encoding and response decoding | P0 |
| R-SRC-3 | Keep Legado's native abilities as-is: cookies (`CookieStore`), WebView fetching (`BackstageWebView`), login (`ui/login`, `model/login`), `CheckSource` | P0 |
| R-SRC-4 | **Visual source editor + debugger** (see `ui/book/source/edit`, `source/debug`): per-field editing, "test this field right after editing", and a debug view showing each stage's input/output | P1 |
| R-SRC-9 | **Real source regression ledger:** put the 43 curated sources in `sources/`; `SourceLedgerTest -DrealSources=true` runs them all and reports `READABLE / needs webView / needs Packages.* / rule-parse failure / site dead`, **with the failing stage per source** (search/bookInfo/toc/content). **No pass rate counts until this ledger is posted** | P0 |
| R-SRC-10 | **Oracle diff:** a source+keyword (e.g. `fate`) returning results in the compiled Legado template must return results here; every difference is traced to a stage and a rule | P0 |

## D. Health checks & background inspection

| ID | Requirement | Pri |
|---|---|---|
| R-CHK-1 | Passing **never means HTTP 200 alone**: ① search/explore parses valid books; ② detail yields a TOC URL; ③ TOC has ≥1 chapter; ④ sampled content >50 chars without "log in / transcoding / VIP" → `READABLE`. Extend Legado's `CheckSource`; log each extension point | P0 |
| R-CHK-2 | Report reachability, readability, latency, and **name the exact field/rule that failed**; failures visible in the UI | P0 |
| R-CHK-3 | **Background auto-inspection, never while reading:** pause while the user is on the reader or fetching chapters; trigger on store pull-to-refresh / source import / app open when the last check is older than the TTL (default 6h); low-concurrency silent sampling, persisted (see `CheckSourceService`) | P0 |
| R-CHK-4 | After N consecutive failures, suggest disabling/removing | P1 |

## E. Reader (Legado engine + this project's UI)

| ID | Requirement | Pri |
|---|---|---|
| R-RDR-1 | Typography, pagination, the five page-turn animations, tap zones, purification, TTS and auto-page all come from **Legado's original engine**; menus/panels are rewritten in Compose with **fields, options and defaults matching** `ReadBookConfig`, `ReadMenu`, `ReadStyleDialog`, `MoreConfigDialog`, `ClickActionConfigDialog`, `TipConfigDialog`, `PaddingConfigDialog` | P0 |
| R-RDR-2 | **Settings must be discoverable:** an obvious "Display/Settings" entry in the reader; a first-run 3×3 tap-zone guide (the 14 actions from `ClickActionConfigDialog`: menu / next page / prev page / next chapter / prev chapter / bookmark / TOC / search content…), dismissed on tap and remembered | P0 |
| R-RDR-3 | Typography (per `ReadBookConfig.Config`): font size, letter spacing, line spacing, paragraph spacing, first-line indent, title position (left/center/hidden/right), title size/weight/spacing, body and title fonts, weight (normal/bold/light), Chinese converter, four margins (header/footer have their own), six header/footer slots (time/battery/chapter/page…) and divider lines | P0 |
| R-RDR-4 | Appearance: **reading theme presets** (the six in `assets/defaultData/readConfig.json`: WeChat Reading `#C0EDC6`/`#0B0B0B`, preset 1 `#FFFFFF`/`#000000`, preset 2 `#DDC090`/`#3E3422`, preset 3 `#C2D8AA`/`#596C44`, preset 4 `#DBB8E2`/`#68516C`, preset 5 `#ABCEE0`/`#3D4C54`) + custom foreground/background/background image + separate day/night palettes + brightness (follow system or independent); **the reading theme is independent of the app theme** | P0 |
| R-RDR-5 | Interaction: five turn modes (**cover / slide / simulation / scroll / none**), volume-key paging, custom tap zones, auto-page, keep screen on, orientation, hide status/navigation bars, text-selection menu, mouse wheel… every reader-related key in Legado's `PreferKey` | P0 |
| R-RDR-6 | **Seamless next chapter** (Legado's native behavior); complete body with no nav noise; images render | P0 |
| R-RDR-7 | Accurate progress restore from any entry point (`BookProgress`) | P0 |
| R-RDR-8 | Every remaining Legado reading feature is DONE or DEFERRED per the parity table: TTS (`TTSReadAloudService`/`HttpReadAloudService`), bookmarks, highlights/notes, in-text search, content editing, replace rules, source/cover switching, manga (`ReadManga`), audio (`AudioPlay`), video (`VideoPlay`), dictionaries (`DictRule`) | P1 |

## F. Shelf / history / downloads

| ID | Requirement | Pri |
|---|---|---|
| R-LIB-1 | **Shelf ≠ reading history** (Legado: `Book`/`BookGroup` vs `ReadRecord`). Shelf: grid/list, groups, pin, unread badge, update check, arrange (`book/manage`). History: auto-recorded, resume, clear. **Clearing history never loses favorites; removing from the shelf never loses progress** | P0 |
| R-LIB-2 | **Favorite loop:** detail, reader menu and store/search/Pixiv-novel cards all have "Add / In shelf"; long-press to favorite in results; empty-state copy never promises features that don't exist | P0 |
| R-LIB-3 | Local import (`book/import`; txt/epub/umd/pdf per `modules/book`) and `TxtTocRule` | P1 |
| R-DLD-1 | Download/cache (`CacheBookService`/`DownloadService`): whole book / next N / range; foreground-service notification progress; throttle; resume; skip cached; retry; the reader prefers cache | P1 |
| R-DLD-2 | Export (`ExportBookService`): TXT/EPUB | P1 |
| R-STO-1 | Persistence = Legado's **Room `AppDatabase`**; no whole-file JSON storage | P0 |
| R-BAK-1 | Backup/restore (`ui/config/BackupConfigFragment`, WebDAV or local), including reading config and sources | P1 |

## G. Store / bookstore (Module 1 — **no direct template**)

There is no template screen for the bookstore. Its UI **reuses the pixiv ranking page + `NovelCard` + collapsing navigation pattern** (see 3.4); data comes from Legado's `exploreUrl`/`BookList`.

| ID | Requirement | Pri |
|---|---|---|
| R-STR-1 | A store page (the owner's phrasing is "like the Fanqie home", meaning the *intent*: all books listed by category for browsing): aggregates **every `READABLE` source**, grouped by category | P0 |
| R-STR-2 | **Card:** cover, title, author, intro, category/attribute tags, **"From: XXX source" badge** (multi-source: primary +N), word count / update status; same book across sources (title+author) merged with metadata filled from siblings; detail offers **source switching** (Legado `changesource`) | P0 |
| R-STR-3 | **Three filter rows + sort:** ① main category (All / Fantasy / Wuxia-Xianxia / Urban-Romance / Sci-Fi-Apocalypse / Mystery-Supernatural / History-Military / Light Novel / Gaming / Fan-fiction / Other); ② rating (All / All-ages / Adult — **Adult appears only with the R18 switch on**, plus R18 sub-categories); ③ source chips (all / single); sort: default / recently updated / word count desc / asc | P0 |
| R-STR-4 | **A category click really fetches that source category URL, with continuous paging** — not filtering loaded results; when no mapping exists, degrade to local filtering and **say so in the UI** | P0 |
| R-STR-5 | **Progressive preload:** on entry fetch page 1 concurrently (4 cross-domain, throttled per domain) and classify; fetch more near the bottom; never crawl everything | P0 |
| R-STR-6 | **Sorting really works:** state and settings persisted together; `parseTime` handles `yyyy-MM-dd HH:mm`, `MM-dd HH:mm`, today/yesterday, N minutes/hours/days ago, timestamps; missing word counts always last; when the whole filtered set lacks the field, show a light hint | P0 |
| R-STR-7 | **The top filter block auto-collapses on scroll**, expands on scroll-up/tap, leaving a one-line summary of active filters; frees ≥80% of the viewport | P0 |
| R-STR-8 | Local snapshot (30 min) for instant first paint + silent refresh; **never use a snapshot for first paint while R18 is off**; the snapshot must store `sourceGroup` | P0 |
| R-STR-9 | The "8 sources, only 114 books" problem must disappear: multi-category polling + deep paging | P0 |

### Smart classification `BookClassifier`

| ID | Requirement | Pri |
|---|---|---|
| R-CLS-1 | Weigh "source `kind` + title + intro"; don't trust sloppy source tags; ship a **large local keyword/regex lexicon (JSON, MOD-extensible)**; e.g. 《仙逆》 → Wuxia-Xianxia; 机甲/星际/末日 → Sci-Fi-Apocalypse | P0 |
| R-CLS-2 | **No whole-source blanket rule:** `isAdult=true` only when "the source is an explicitly pure R18 site" **or** "title/tags/intro hit high-confidence adult words (strong threshold scoring)" | P0 |
| R-CLS-3 | **Purge false positives:** `学生/老师/学姐/学妹/同桌/校服/宿舍/妈妈/母亲/姐姐` must **never trigger adult alone**; they only sub-classify **after `isAdult` is already true** (R18 + mother/stepmother → `mother-son`) | P0 |
| R-CLS-4 | R18 sub-classes and attribute tags (when enabled): mother-son, campus romance, NTR, yuri, BDSM, MILF, interracial, etc.; **with R18 off, nothing leaks anywhere (snapshot, search, Pixiv)** | P0 |
| R-CLS-5 | **Red/green test set:** light novel with "senior" → not adult; R18 book with "stepmother" → adult + mother-son; covers the snapshot path | P0 |

## H. Search

| ID | Requirement | Pri |
|---|---|---|
| R-SCH-1 | Rounded search bar + underline tabs (like the Pixiv search page): `Book-source novels`, `Pixiv illust·manga`, `Pixiv novels`, `Pixiv artists`; **the mode-switch bar always sits outside the conditional branch** | P0 |
| R-SCH-2 | Novels: by title/author; **4-way cross-domain concurrency + per-domain throttle** (Legado `SearchModel`), skipping failed sources; aggregate by title+author; the R18 switch hard-filters; "by author" is either labelled "filter within results" or re-searches by author name with a notice | P0 |
| R-SCH-3 | Pixiv: by title/tag and by artist; with no keyword show a **hot-tag wall** with translated tags (`views/Search/index.vue`, `TagStory.vue`); tapping fills and searches; numeric-ID jump; keyword autocomplete; filter by bookmarks/time (`searchOptions.js`) | P0 |

## I. Pixiv module (pixiv-viewer-app)

| ID | Requirement | Pri |
|---|---|---|
| R-PX-1 | **Networking per `consts/index.js` + `api/*`:** ① the login-free public channel by default (`PXVEAPI_BASE`, default `DEF_HIBIAPI_MAIN = https://api.cocomi.eu.org`, switchable at runtime, user-defined nodes allowed); ② login-enhanced (`api/client/*`: RefreshToken / OAuth / Cookie, direct `app-api.pixiv.net` or a self-hosted `DEF_API_PROXY`); ③ image proxy `imgProxy()` rewriting `i.pximg.net` to `PXIMG_PROXY_BASE` (default `i.pixiv.re`, switchable); ④ reuse the native Cronet, `LocalLoginProxy`, `PixivDnsUpdater` | P0 |
| R-PX-2 | **R18 daily/weekly rankings without login** (gated by the R18 switch): `day_r18/week_r18/day_male_r18/day_female_r18/week_r18g` via the public channel; **test it for real** — if the node refuses, say so honestly and offer switchable nodes or the login fallback, **never fake rankings** (the template's AGENTS.md records that this API returns `Not Accepted`/400 for HeadlessChrome UAs or missing Referer — `curl` the endpoint and read the body before blaming "environment limits") | P0 |
| R-PX-3 | Ranking enums **copied from the `menu` table in `views/Rank/index.vue`**: general `day/week/month/week_rookie/week_original/day_ai/day_male/day_female`; R18 `day_r18/week_r18/day_r18_ai/day_male_r18/day_female_r18/week_r18g`; category boards `*-illust-web / *-ugoira-web / *-manga-web`; **novels have their own `RankNovel.vue` — follow the source, never invent boards for it**; historical date picker | P0 |
| R-PX-4 | **30 items per page**, infinite scroll on every board; first paint shows base fields, tags/bookmark counts back-fill | P0 |
| R-PX-5 | **No cross-talk on fast switching:** `Job.cancel()` + monotonically increasing `requestToken` | P0 |
| R-PX-6 | Home (`views/Home`): `Illust / Manga / Novel / Collections` capsule tabs; sectioned flow — ranking rail / spotlights / popular / recommended / latest / random (see 3.4) | P0 |
| R-PX-7 | Artwork (`views/Artwork`): bookmark/download/comment/share, source link, copy PID/UID, related, **Ugoira** playback and export (ZIP/GIF/WebM/APNG/MP4), multi-image album (zoom / swipe / batch save via `MediaStore`), tag tap-to-search | P0 |
| R-PX-8 | Novels (`Artwork/Novel.vue` + `utils/novel.js`): parse `[newpage]` / `[chapter:]` / `[[rb:]]` / `[jump:]`; reading settings (font/color/**`novelTextConfig.direction` horizontal & vertical**); download/export; **opens in the unified reader and can be added to the shelf** | P0 |
| R-PX-9 | Artist page (`views/Users`): avatar/background/bio, illusts/manga/novels/favorites/series, related users; **artist card taps must respond** | P0 |
| R-PX-10 | Discovery, Spotlights, Collections, Following, History, Download Center, and the full settings set (`ContentsDisplay` with R18/R18G/AI switches + local blocklist, `OtherSetting`, `AccentColor`, `ClearCache`, `SyncDialog`) ported or logged as deferred | P1 |
| R-PX-11 | Manga translation (`utils/translate/*`, ONNX Runtime Web + Worker) **cannot be ported directly → ask the owner** (native ONNX / embedded WebView / defer) | P2 |
| R-PX-12 | The image loader reads proxy/mirror settings **dynamically** (immediate effect); `*.pximg.net` always carries `Referer: https://www.pixiv.net/` | P0 |
| R-PX-13 | With R18 off, **all** adult content is hidden across boards/search/detail/recommendations. The template also has a **censored (blurred) state** via `isCensored`. **Implement R18 as three states — hidden / blurred / shown** aligned with the template's r18/r18g/ai switches, and log the deviation | P0 |

## J. Settings

| ID | Requirement | Pri |
|---|---|---|
| R-SET-1 | **Obvious entry** (bottom tab), reachable as soon as the app opens | P0 |
| R-SET-2 | Sections: **Content display** (R18/R18G/AI switches, blocklist); **Sources & MODs**; **Reading** (global defaults, i.e. `ReadBookConfig`); **Pixiv** (nodes/token/cookie/proxy/DoH/image mirror); **Appearance** (accent color, dark mode, fonts, feed layout); **Data** (backup/cache/download center/history); **About** (version/licenses/source URL) | P0 |
| R-SET-3 | Purify rules: import/add/toggle Legado-format `ReplaceRule` (`ui/replaceRule`) | P0 |

## K. Visual design → see Part 3

| ID | Requirement | Pri |
|---|---|---|
| R-UI-1 | Implement **Part 3**: browsing screens follow pixiv-viewer-app's visual language; the reader follows Legado's menu structure | P0 |
| R-UI-2 | **Every screen uses unified WindowInsets/`StatusBarSpacer`** — no hard-coded dp overlapping the status bar | P0 |
| R-UI-3 | The bottom bar is generated from the module registry; filter blocks are never oversized and collapse on scroll; chapters continue automatically | P0 |

## L. Releases

| ID | Requirement | Pri |
|---|---|---|
| R-REL-1 | Per milestone: bump the version → `dist/YueduReader-x.y.z-release.apk` → `releases/vx.y.z.md` + `CHANGELOG.md` | P0 |
| R-REL-2 | Tag and publish a GitHub Release (`1273551589/YueduReader`) with clear notes; **ask the owner before pushing/publishing** | P0 |
| R-REL-3 | Every release ends with a "what is still not done" list | P0 |

---

# Part 3 — UI design spec and page-by-page guidance

> Sources: `pixiv-viewer-app-main/docs/screenshots/{1..4}.jpg` (home / search / ranking / artwork — I looked at all four), `src/assets/style/md.styl`, `src/utils/theme-md.js`, `components/{Nav,NovelCard,ImageCard}.vue`, `layouts/MainLayout.vue`, `views/*`; Legado's `ui/main`, `ui/book/read/*`, `res/layout/view_read_menu.xml`, `dialog_read_book_style.xml`, `assets/defaultData/{readConfig,themeConfig}.json`.
> **[source]** = read directly from the template's code/screenshots. **[advice]** = my design inference — implementable as described, but deviations must be logged.

## 3.1 Principles

1. **"Pixiv outside, Legado inside":** browsing screens (shelf, store, Pixiv, search, detail, settings) share pixiv-viewer-app's visual language; **the reader** stays minimal and follows Legado's menu structure.
2. **One design system for all modules:** colors, shapes, spacing, type and components live in `:core:design`. No hard-coded colors or dp inside modules.
3. **Content first:** covers and illustrations are the heroes; hierarchy comes from size/weight/lightness, not from extra borders.
4. **Consistent accessibility:** ≥48dp touch targets, ≥4.5:1 contrast, system font scaling, dark/light, landscape, tablets.
5. **Design every state:** loading (skeleton) / empty / error (with reason + retry) / offline / no permission.

## 3.2 Design tokens

**Color**
- **[source]** MD3 token system (`--md-sys-color-*`): `primary / on-primary / primary-container / on-primary-container / secondary / tertiary / error / background / surface / surface-variant / outline / outline-variant` plus five `surface-container-lowest→highest` steps. The static baseline seed is `#6750A4`; **at runtime the user's accent color is expanded into a full tonal palette via `SchemeTonalSpot` (material-color-utilities)**, with a separate dark scheme.
- **[source]** Preset accents (`views/Setting/AccentColor.vue`): Arcana `#88a9f4`, Privaty `#ba6af4`, Miku `#39C5BB`, Teto `#D93A49`, Luka `#FAAFBE`, Rin `#FFA500`, IA `#D6758F`, Luo Tianyi `#66CCFF`, and more.
- **[screenshot]** The screenshots render a **pink** theme (selected capsule = pink fill + white text, page background a very light pink-white `≈#FFF7FA`, white cards). That is the accent the owner had picked; **the template does not hard-code pink**. **[advice]** Default this project's seed to a pink family (e.g. `#FF6F9F` or IA `#D6758F`) and provide the swatch page; **compare against real renders, don't treat my hex values as authoritative.**
- **[advice]** In Compose, use `MaterialTheme(colorScheme = …)` fed by a seed→ColorScheme generator (check that a material-color-utilities port is available; if not, hand-write light/dark from md.styl's static tokens and log the deviation).
- **Badge semantics [source `NovelCard.vue`]:** R-18 `#fb7299`; other ratings red `#ff3f3f`; AI `#536cb8`; **word-count badge bg `#cdeefe` / text `#0b6aaf`**; **like badge bg `#ffe1e1` / text `#ad0000`**; rank badge `#N`. (*Correcting v1: these are blue and red, not "light purple".*)
- Artwork tag pills are **multi-colour pastels** (pink / cream / green / lavender, see screenshot 4). **[advice]** map to `primaryContainer / tertiaryContainer / secondaryContainer / a custom green`, and hash the tag text to a color so the same tag is always the same color.

**Shape [source md.styl]:** `sm 8 / md 12 / xl 28 / full 999` (px → dp). In the screenshots cards are ~16 radius, capsules fully rounded, the bottom bar a rounded capsule.

**Spacing [source MainLayout]:** the page container is `padding 10px 8px 0` on a 750 design width (`pxtorem rootValue 75`). **[advice]** in dp: 12–16dp horizontal page padding, 8–12dp card gaps, 24dp between sections, 4dp grid.

**Type [source]:** a `title-font` for headings; custom page fonts supported (`pageFont`, `utils/font.js`). **[advice]** section titles 20sp/SemiBold, card titles 15–16sp/Medium, meta 12–13sp, badges 11–12sp; body reading size is controlled by the reader settings and independent of UI type.

**Elevation:** cards are **white with a very soft shadow** (`isImageCardBoxShadow` can be off); the bottom bar is **frosted glass** (`backdrop-filter: saturate(200%) blur(10px)`, white at 80%). **[advice]** use `tonalElevation` + a light `shadow`; frosted via `Modifier.blur` on API 31+ with a 90%-opaque fallback.

## 3.3 Navigation & frame ([source Nav.vue / MainLayout.vue / router])

- **The bottom bar is a floating capsule** (screenshots 1–3): inset from the bottom and sides, large radius, frosted; **the selected item turns the accent color and gets a soft tinted pill behind icon+label**; five slots.
- **[advice]** Our five tabs: **Shelf · Store · Pixiv · Search · Settings** (same count as the template's Home/Search/Ranking/Feed/Settings), generated from the `FeatureModule` registry so removing a module removes its tab.
- **Behavior [source]:**
  1. Scrolling down past 160 **slides the bar out** (`hideNavBarOnScroll`, default true, can be disabled); scrolling up brings it back; 0.2s transition; a "back to top" button appears at the bottom-right.
  2. **Tapping the already-selected tab scrolls to top** instead of re-navigating.
  3. Primary pages are `__depth: 1` (with bar); detail pages are `depth ≥ 2` (no bar, with a back affordance). **The reader, artwork detail and book detail are depth 2 — no bottom bar.**
  4. **On wide screens (≥1120px equivalent) the bar becomes a left vertical rail** (`@media min-width: 1120px`, full height). **[advice]** Use `WindowSizeClass`: Compact = bottom bar; Medium/Expanded = `NavigationRail`.
- **Transitions [source]** use the View Transitions API. **[advice]** Compose `SharedTransitionLayout` for the cover/image → detail hero; fall back to a cross-fade.
- **Top area:** primary pages have no traditional AppBar — instead in-page capsule tabs / search bars (screenshots 1–3); sub-pages use floating back/share over the hero image (screenshot 4).

## 3.4 Page specs (with wireframes)

### ① Shelf `Shelf` (see Legado `ui/main/bookshelf/style1·style2`)
```
┌──────────────────────────────┐
│ Shelf              🔍  ⏱  ⋮  │  ← title; ⏱ = reading history (separate page); ⋮ = arrange/import/sources
│ (All)(Recent)(Fantasy)(+group…)│ ← group capsule tabs (Legado groups), horizontally scrollable
│ ▢ grid / ≡ list              │
│ ┌──┐ ┌──┐ ┌──┐               │
│ │cv│ │cv│ │cv│  3-column cover grid
│ │  │ │  │ │  │  unread badge top-right
│ └──┘ └──┘ └──┘               │
│ Title  Title  Title           │
│ Ch.12 · update available      │
└──────────────────────────────┘
        [ floating capsule bar ]
```
- **[source]** Legado's shelf has two styles (style1 = group tabs, style2 = groups as a list/grid), list/grid switching, long-press multi-select, an arrange page (`book/manage`), update checks and unread badges.
- **History is a separate page** (entry: the ⏱ in the shelf header and Settings → History). **Never mixed into the shelf.** Empty-state copy may only reference entries that exist.

### ② Store `Store` (no template → reuse the Pixiv ranking-page pattern)
```
┌──────────────────────────────┐
│ [All Fantasy Wuxia Urban Sci-Fi …]→│ ← row 1: category capsules (selected = accent fill)
│ [All All-ages Adult]  (only when R18 on) │ ← row 2: rating
│ [All sources|Src A|Src B …]   ⇅ ▽ │ ← row 3: source chips; sort/filter icons at right
├──────────────────────────────┤
│ ┌───┐ series name (small)     │
│ │cv │ Title (≤2 lines, bold)  │
│ │   │ by author               │
│ └───┘ #tag #tag #tag          │
│       [From: Src A +2][123k chars]│ ← NovelCard-style badge row
└──────────────────────────────┘
```
- **Collapse behavior [advice, R-STR-7]:** on scroll the three rows collapse into one summary line `Fantasy · All-ages · All sources · Recently updated ▾` (tap to expand) via `NestedScrollConnection`; ≥80% of the viewport remains.
- **Card [source NovelCard.vue order]:** left cover (can be hidden) → right column: **series name (small) / title (h2) / `by author` / tag flow / badge row**. Our badge row: `[From: Src A (+N)] [N words] [updated]`, plus a pink `R-18` badge (`#fb7299`). **This is the template's real hierarchy — don't invent another.**
- **Layouts [advice]:** list (default, NovelCard style) and cover grid, switchable in settings (the template likewise offers several feed layouts).
- **Long press [source]:** the template's cards have an action menu (download / block). Ours: add to shelf / block this book / copy link.

### ③ Pixiv home ([screenshot 1 + `views/Home/index.vue`])
```
┌──────────────────────────────┐
│ (Home)(●Illusts)(Mangas)(Novels)│ ← top capsule tabs, selected = pink fill + white text
│ 👑 Ranking                 ＞ │ ← section row: line icon + title + more chevron
│ ┌────────┐ ┌────────┐ ┌─    │
│ │ large  │ │        │ │     │ ← horizontal rail, square cards ~156dp
│ │rounded │ │        │ │     │
│ │gradient│ │        │ │     │
│ │title   │ │        │ │     │ ← white title + author avatar/name over the bottom gradient
│ └────────┘ └────────┘ └─    │
│ ✦ Pixivision               ＞ │
│ ┌──────────────────────────┐ │
│ │ wide rounded image + gradient + title │
│ └──────────────────────────┘ │
│ 🪐 Popular                 ＞ │
│ ┌───────┐┌───────┐          │ ← "AI" corner badge top-left; title/author bottom-left
└──────────────────────────────┘
```
- **[source Home/index.vue]** module order: `RankCard → SpotlightCard → DiscoveryCard → RecommendIllustCard → RandomIllust → LatestIllustCard`, with different modules for logged-in vs logged-out (`isAppLogin / isWebLogin`). **Follow that order and those branches.**
- **Section header = icon + title + `＞`**; tapping the chevron opens the full list. Icons are **line style** (crown / sparkle / planet in the screenshot).
- **[advice]** Add a "Continue reading" card at the very top (most recent book).

### ④ Ranking ([screenshot 3 + `views/Rank/index.vue`])
```
┌──────────────────────────────┐
│ (Overall) | (●Daily)(Weekly)(Monthly)(Rookie)…│▽ 🖼 📅│ ← left: type capsule + divider + period capsules (scrollable, thin indicator under the active one); right: filter / content type / date
├──────────────────────────────┤
│ ┌─────┐ ┌─────┐              │
│ │#2   │ │#4   │   two-column waterfall │ ← grey rank badge #N top-left; heart button bottom-right (soft pink fill)
│ │     │ └─────┘              │
│ │     │ Title                │ ← below the card: title + author avatar + name
│ └─────┘ ┌─────┐              │
│ Title   │#5   │              │
└──────────────────────────────┘
```
- **Period capsules come from the `menu` table**; R18 periods (`x: true`) appear only when R18 is on; AI boards follow the `ai` switch.
- **The novel board** switches to the NovelCard list (see ②) with a `#rank` badge.
- Beyond the waterfall, the template also ships grid / justified / virtual list / virtual swiper layouts (`ImageLayout.vue`). **[advice]** P0 does waterfall + grid; defer the rest.

### ⑤ Search ([screenshot 2 + `views/Search/*`])
```
┌──────────────────────────────┐
│ ( 🔍 [WutheringWaves ✕] … 🔥 )│ ← rounded search bar; keyword rendered as a pink chip; 🔥 = hot words
│ Partial match ▾ Type ▾ Descending ▾ …│ ← filter row (scrollable): matching / type / order / min bookmarks
│ Illust&Mangas   Novels   User   Collections │ ← underline tabs; active = bold + pink underline
│ ┌─────┐ ┌─────┐              │
│ │ waterfall results           │
└──────────────────────────────┘
```
- **With no keyword:** a hot-tag wall (2-column squares, dark gradient at the bottom, `#tag` + translation centered, see `TagStory.vue` / the search home). Results appear only once there is a keyword.
- Our tabs: `Book-source novels / Pixiv illust·manga / Pixiv novels / Pixiv artists`, **always outside the conditional branch**.
- Artist result card: a wide rounded card whose background is a **diagonal 3-piece collage** of works, with the avatar + name centered; **tapping must open the artist page** (R-PX-9).

### ⑥ Book detail `BookDetail` (Legado `ui/book/info` + screenshot 4's structure)
```
┌──────────────────────────────┐
│ ‹                         ⤴ ⋮│ ← floating back/share/more over the blurred cover
│  ░░ blurred, scaled-up cover as background ░░ │
│    ┌────┐  Title              │
│    │cover│ Author (tappable)  │
│    └────┘  [Ongoing] [From: Src A] │
├──────────────────────────────┤
│ ┌──────────────────────────┐ │ ← white rounded info card
│ │ words · chapters · latest chapter · updated │ │ ← stat row (icon + value, like the 👁 ♥ 💬 row in the screenshot)
│ │ #tag #tag #tag            │ │ ← pastel pills
│ │ ( ♥ Add to shelf)(⬇ Cache)(🔀 Switch source) │ │ ← three outlined capsule buttons (cf. Bookmarked/Download/Comments)
│ └──────────────────────────┘ │
│ Intro (collapsible, Legado BookIntroCollapse) │
│ TOC preview / latest chapter  │
│ More by this author ＞ (rail)  │ ← cf. "XXX's other works" in screenshot 4
├──────────────────────────────┤
│ [ Start / Continue reading · Ch.N ] │ ← pinned primary button
└──────────────────────────────┘
```

### ⑦ Pixiv artwork detail ([screenshot 4 + `views/Artwork/index.vue`])
- **Full-bleed hero image** (~45% of the screen) with floating back/share; below it a **white rounded card**: title (on a soft pink chip) + author (tappable, with avatar), stat row (views / bookmarks / comments / date), source link, dimensions / PID / UID (copyable), **multi-colour tag pills**, three outlined capsule buttons (`Bookmarked / Download / Comments`), a "more by this author" rail (R-18 works carry a pink `R-18` badge), then related works.
- Multi-image: swipe; tap to open the full-screen viewer (zoom / save original); ugoira gets play and frame controls.

### ⑧ Reader (per Legado `ReadMenu` / `view_read_menu.xml`; three states)

**State A — immersive:** body text plus the header/footer micro-text (Legado's six slots; defaults: header left = time, header right = battery, footer left = chapter title, footer right = page/total). **No chrome at all.**

**State B — tap the middle ([elements from view_read_menu.xml])**
```
┌──────────────────────────────┐
│ ‹  Chapter title      🌐source ⋮│ ← title_bar: back / chapter name / chapter URL (optional) / custom button / source actions
│ ☀                         🔍 │ ← vertical brightness strip on the left; floating buttons on the right:
│ │                          ▶ │    search / auto-page / purify / night
│ │                          ⌫ │
│                            🌙│
│ ‹prev ━━━●━━━━━━ next›      │ ← prev / progress seek / next
│  TOC    TTS    Display  Settings │ ← four entries: catalog / read-aloud / font / settings
└──────────────────────────────┘
```
- **[advice]** Visually adopt Pixiv's rounded capsules and frosted glass for the top and bottom bars, **but keep the structure and the exact set of entries**. Dragging the progress bar shows a "Ch. N · 42%" bubble.

**State C — the "Display" drawer ([dialog_read_book_style.xml + ReadBookConfig defaults])**
```
┌──────────────────────────────┐
│ Font  [System default▾]  Weight[Regular▾]│
│ Indent[　　▾]            Chinese[Off▾] │
│ Size ──●────  20                │ ← dsb_text_size, default 20
│ Letter ─●─────  0.1             │ ← default 0.1
│ Line ───●───  12                │ ← default 12
│ Para ─●─────  2                 │ ← default 2
│ [Margins] [Header & footer]      │ ← PaddingConfig / TipConfig sheets
│ Turn: (Cover)(Slide)(Simulation)(Scroll)(None) │ ← rg_page_anim, five real animations
│ Theme: (WeChat)(White)(Sepia)(Green)(Purple)(Blue)(＋custom) │ ← six presets + custom
└──────────────────────────────┘
```
- **The "Settings" drawer** (`MoreConfigDialog`): volume-key paging, keep screen on, orientation, hide status/nav bars, tap zones (→ the 3×3 config with 14 actions), text-selection menu, purification toggle — **item by item against `PreferKey`**.
- **First-run guide [advice]:** a translucent full-screen overlay drawing the 3×3 tap zones (center = menu, left/top = previous page, right/bottom = next page, reflecting the current config), dismissed on any tap and remembered (R-RDR-2).
- **Reading theme is independent of the app theme [source]:** reading uses `ReadBookConfig`'s `bgStr/bgStrNight/textColor…`; the app uses MD3 dynamic color. Status-bar icon lightness follows `darkStatusIcon` while reading.

### ⑨ Source management (Legado `ui/book/source/manage`)
```
┌──────────────────────────────┐
│ Sources (43)         🔍  ＋  ⋮│
│ (All)(R18)(Broken)(group…)    │ ← group/status capsules
│ ☑ Name             [READABLE ✓] ⋮│ ← status badge / failure reason; ⋮ = edit/debug/check/pin/delete
│   https://…   1.2s             │
│   ✗ failed at toc · ruleToc.chapterList empty│ ← names the exact field (R-CHK-2)
└──────────────────────────────┘
 Bottom bar after multi-select: enable / disable / check / export / delete
```
- **Editor** split by stage (basic / search / explore / info / TOC / content), each rule field with a "Test" button (R-SRC-4); **debug page** prints each stage's input and output.

### ⑩ Settings ([source `views/Setting/index.vue`]: grouped cells)
- Top **app title block** (icon + name + subtitle; tapping opens accent-color selection **[source]**), then **grouped rows**: line icon + title + chevron (`van-cell is-link`), groups separated by whitespace rather than dividers.
- Rows here: account/login → history → download center → **Content display** → cache → **Reading** → **Sources & MODs** → **Appearance (accent / dark mode / fonts / feed layout)** → backup → About.
- The `van-notice-bar` treatment (light pink bg `#FEDFE1`, deep pink text `#B5495B`) is for notices/risk warnings.

### ⑪ Universal states
- **Loading:** card skeletons (grey image block + two text bars) with a thin top progress bar (the template uses nprogress).
- **Empty:** illustration/icon + one sentence + **an actionable button** ("Import sources"), never text alone.
- **Error:** reason (HTTP / rule field / network) + **Retry** + "copy diagnostics".
- **Dialogs:** 28dp radius (`shape-xl`).
- **Long-press menus:** haptic feedback; items "add to shelf / download / block / copy".

## 3.5 Motion & feel
1. Bottom bar appears/hides over 200ms translate+opacity (`[source]`); 2. the tab indicator slides; 3. cover → detail shared element; 4. bookmark/like springs; 5. pull-to-refresh uses MD3 `PullToRefresh`; 6. page-turn animation comes **entirely from Legado's engine** — do not wrap it in another Compose animation; 7. respect "reduce motion".

## 3.6 Dark mode & contrast
- **[source]** Dark mode = `body.dark` with a second tonal palette. In dark, card shadows become a 1dp outline; covers drop to ~`alpha 0.92` (**[advice]**).
- The reader has its own day/night palettes (`bgStrNight` default black `#000000`, text `#ADADAD`, accent `#FE4D55`) and they are **independent of app dark mode**.

## 3.7 Accessibility & sizes
≥48dp targets; `contentDescription` on every icon button; no clipping at 200% font scale; 3–4 columns in landscape for store/ranking; `NavigationRail` on tablets; TalkBack reads each card in order (title → author → badges).

## 3.8 Design acceptance checklist (run for every screen, paste screenshots)
- [ ] Light + dark screenshot; one Compact + one wide/landscape
- [ ] No status-bar overlap at the top; no content hidden under the floating bar (lists need bottom padding equal to the bar height)
- [ ] Every tappable element responds; long-press menus work; no empty lambdas
- [ ] No clipped text (titles ellipsize at 2 lines, tags wrap); usable at 150% font scale
- [ ] Loading / empty / error screenshots
- [ ] Side-by-side with the template screenshots: hierarchy, spacing, capsule/card shapes match; deviations logged
- [ ] Colors come from tokens — **no hard-coded colors in code** (`grep -rn "Color(0x"` may only appear inside `:core:design`)

## 3.9 Design anti-patterns
- Inventing a card hierarchy in the store that differs from the template's.
- Replacing whitespace and hierarchy with full-bleed dividers and borders.
- A filter block that permanently eats half the screen and never collapses.
- A reader menu with a different set of entries (missing any of TOC / TTS / Display / Settings).
- Coupling the reading theme to the app theme.
- The bottom bar covering the last list items.
- Reimplementing simulated page turns or CJK layout in Compose (reuse `ReadView` and `ChapterProvider`).

---

# Part 4 — Debugging playbook (how to investigate and fix)

## 4.0 Universal root-cause protocol (every bug)

1. **Reproduce:** minimal repro (source / keyword / screen / device / steps); automate as a test where possible.
2. **Collect evidence:** `adb logcat -s <TAG>`; `adb shell uiautomator dump`; `adb exec-out screencap -p`; `adb shell dumpsys activity top`; capture traffic when needed (`mitmproxy` / OkHttp `HttpLoggingInterceptor`).
3. **Localize to a stage:** source problems first to `search → bookInfo → toc → content`, then to **which rule and field** (Legado's `Debug` already logs each stage — use it); UI problems to state-not-changed / changed-not-recomposed / recomposed-not-rendered.
4. **Compare with the template:** read the matching source file, not memory. The difference is the suspect.
5. **Write a failing test (red)** and paste it.
6. **Fix** minimally, preserving the template's structure. **If a fix requires editing copied Legado/Pixiv source, first check whether your own adapter is at fault, then log the deviation.**
7. **Regress:** green; full suite; before/after emulator screenshots; log deviations; extend 1.6 if it's a new class of bug.

## 4.1 Symptom → route

### Book sources
| Symptom | Prime suspects | How to check |
|---|---|---|
| No results though the Legado template finds them | ① incomplete copy (a missing `help/http`, `utils` or `constant` dependency) ② your adapter changed `AnalyzeUrl`'s inputs ③ UA/Header/Cookie mismatch ④ fields lost during source JSON import | Log the **final outgoing request**; capture traffic from the compiled template APK and diff; read `Debug` stage logs |
| Search OK, detail empty | relative `bookUrl`, `bookUrlPattern`, `init`, `@put/@get` variables | Log each stage's in/out |
| TOC empty/incomplete | `tocUrl`, paginated TOC, reversal `-`, `%%`, JS-generated TOC | Compare chapter count with the site |
| **Body only first sentence** | If you are using the original `AnalyzeByJSoup` this cannot happen → **someone edited or rewrote it** | `git diff` against the template file and find the change |
| Body contains "prev/next chapter" | `replaceRegex` / purify rules not enabled | Inspect `ContentProcessor` in/out |
| "Please log in / transcoding" | anti-bot / login needed / needs WebView | Inspect returned HTML; decide `webView` / Cookie / `loginUrl` |
| Garbled text | charset (GBK); header vs meta conflict | Follow Legado's `AnalyzeUrl` encoding |
| `@js` `ReferenceError` | `jsLib` not injected; missing `JsExtensions` API | Compare with the Legado method of the same name |
| A few sources hang | `concurrentRate`, blocking calls, catastrophic regex | Thread dump; check `help/http` timeouts |
| **34/43 unreadable** | stacks of the above | **Run the ledger** (R-SRC-9), bucket by failing stage, **fix the biggest bucket**, rerun and post before/after |
| Won't compile after copying | missing dependency versions/plugins (Room KSP, splitties, Glide, media3, cronet…) | Copy versions from Legado's `app/build.gradle` / `gradle/libs` — **do not upgrade on your own** |

### Store / classification / sorting
| Symptom | Prime suspects | How to check |
|---|---|---|
| Category or sort click does nothing | ① event unwired ② `remember` missed a key ③ the data lacks the field | ViewModel logs; Compose UI test; `derivedStateOf` |
| Too few books | only the first screen; in-result filtering; `MAX_PAGES` | logcat: was the category URL / page N requested? |
| Normal book tagged adult | lexicon false positives / whole-source rule | Print the score breakdown |
| Adult content visible with R18 off | snapshot / search / Pixiv path missed the filter | Add an assertion test traversing every exit |

### Reader
| Symptom | Prime suspects | How to check |
|---|---|---|
| Setting has no effect | fake switch; the Compose panel doesn't write back to `ReadBookConfig` and trigger relayout | 1.7 audit; see how `ReadStyleDialog` posts `EventBus.UP_CONFIG…` |
| Turn animation doesn't match the selection | adapter overrode `pageAnim` | Compare with `PageAnim` (0 cover / 1 slide / 2 simulation / 3 scroll / 4 none) and `ReadView`'s delegate selection |
| Gestures conflict inside `AndroidView` | Compose vs View touch dispatch | `pointerInteropFilter`; compare with `ReadView.onTouchEvent`'s 3×3 zones |
| Status/nav bars cover text | insets unhandled | Use `WindowInsetsControllerCompat`, mirroring Legado's `hideStatusBar/hideNavigationBar` |
| Progress restore is off | only the chapter is stored | Compare with `BookProgress` / `Book.durChapterPos` |
| Chapter end doesn't continue | prefetch / boundary event | Read to the last page and assert the switch |

### Pixiv
| Symptom | Prime suspects | How to check |
|---|---|---|
| Only 12 items | hard-coded page size | Compare with `api/index.js` paging parameters |
| No original board / novel board shows nonexistent boards | wrong enums | Compare with the `menu` table in `views/Rank/index.vue`; check `RankNovel.vue` |
| Public node returns 400 `Not Accepted` | **the client was rejected** (HeadlessChrome UA, missing Referer), not a server outage | `curl -i` the same endpoint and read the body (the template's AGENTS.md lesson: don't blame the environment first) |
| R18 needs login | node policy / switch state / your request differs from the template | Compare parameters with the template; switch `PXVEAPI_BASE`; record honestly, never fake |
| Images 403/blank | missing `Referer`; mirror down; proxy not applied to the image loader | Capture image headers; switch mirrors; dynamic `ProxySelector` |
| Stale data after fast switching | no cancel / stale drop | `requestToken`; 20 rapid switches |
| Ranking and search overwrite | shared state | Split fields |
| Card tap does nothing | empty lambda | Dead-click audit; assert the route changes |
| Ugoira export fails | incomplete `ugoira.js` port (ZIP → frames → encode) | Follow `utils/ugoira.js` step by step; verify frame extraction first |

### Engineering
| Symptom | Prime suspects | How to check |
|---|---|---|
| Entry point crashes | route unregistered / `switchTab` unimplemented | Route-registration test + `NavigationSmokeTest` on the emulator |
| Reversed/circular module deps | wrong layering | `./gradlew :x:dependencies` + a direction-check script |
| Extraction errors | mojibake filenames in the zip | Selective extraction via Python `zipfile`, skipping `bg/`, `font_preview/` |
| License questions | GPL-3.0 vs AGPL-3.0-only | **Ask the owner**; don't decide |

## 4.2 Side-by-side (oracle) method
1. **Build the templates themselves:** run `legado-master` on the emulator (minSdk 23); for Pixiv run `pnpm i && npm run dev:web` (port 8080, `VUE_APP_PLATFORM=android`) or use `pixiv.pictures`.
2. Same source/keyword/chapter and same board/date/page on both, **stage by stage** (counts / chapters / body length / latency) with screenshots.
3. Diff table: `scenario | template | ours | suspect stage | suspect code | status`.

## 4.3 Anti-patterns (don't)
- Proving page-turn/continuation on a 1-page/1-chapter fixture; substituting "pure-function tests green" for UI verification.
- Fixing one place and declaring "fixed"; drawing switches without wiring; enums whose options behave identically.
- **Rewriting Legado/Pixiv core from an impression instead of copying it.**
- Calling a WebView wrapper a "port".
- Writing "verified" without the evidence that "verified" requires.
- Deleting legacy code / force-pushing `main` / publishing a Release unasked.
- Bringing in code or design from anything outside the two templates.
- **The Director editing code itself, or reviewing its own work** (1.8) — dispatch or it does not count.
- Raising 1.8 above the evidence gates: "the sub-agent said it's done" is not evidence.

---

# Part 5 — Module task cards (paste one at a time)

> Preconditions: Parts 1–4 pasted; branch `rebuild` created and `legacy-v0.8.2` tagged; both zip SHA-256 values recorded in `docs/parity/SOURCES.md`.
> Each module delivers: `docs/parity/<module>.md`, `DEVIATIONS.md` additions, the 1.5 report, evidence, APK.
> **Orchestration (1.8) is mandatory:** decompose each task card into steps, run one step per loop (SPEC → IMPL → EVID → REVIEW → verdict / FIX → GATE), and land every step in `docs/parity/STEP-LEDGER.md`. The step list below is a *suggested* decomposition — the Director must confirm and expand it into measurable criteria before dispatching step 1.

## Module 0 · Main body (Legado copy + design system + Compose shell) → `v1.0.0-alpha.1`

**Goal:** a reader core that **reliably reads the owner's sources**, sharing Legado's engine, with this project's design system and pluggable modules.

**Suggested step split (each step = one loop per 1.8; Director confirms/refines, and splits further if >8 files):**
`M0-S1` extract + SHA-256 + LICENSE/NOTICE/THIRD_PARTY + legacy tag/branch → `M0-S2` build & install the template (oracle) on the emulator → `M0-S3` copy Legado core, get `import source → search → detail → TOC → body` running (log evidence) → `M0-S4` `:core:design` tokens + component library + Design Gallery screen → `M0-S5` host + module registry + floating bar + route-registration test → `M0-S6` shelf/history/source-management/settings screens → `M0-S7` reader (AndroidView `ReadView` + Compose menus + 3×3 tap zones + first-run guide) → `M0-S8` health check + background inspection + 43-source ledger → `M0-S9` minimal MOD SDK + example MOD → `M0-S10` module-level audit (1.7) + release artifacts.

**Steps**
1. **Environment:** selectively extract both zips; **build and install `legado-master` on the emulator first** as the oracle; record SHA-256; create `LICENSE/NOTICE/THIRD_PARTY.md`.
2. **Copy Legado's core** (1.2-A.2), keeping `io.legado.app.*` and the template's dependency versions; **get it compiling and running the full flow inside the new project** (import source → search → detail → TOC → body) before any new UI, verified with a minimal activity/logs.
3. **Design system `:core:design`:** every token in 3.2 plus the component library (capsule tabs, floating bar, section headers, NovelCard, waterfall card, search bar, state pages, badges, tag pills, outlined buttons) and a **Design Gallery debug screen** showing all components in light and dark for screenshot acceptance.
4. **Host + module registry:** `FeatureModule`, `HostServices`, floating bar with scroll-hide, tap-current-tab-scrolls-to-top, wide-screen rail (3.3); route-registration test.
5. **Shelf / history / source management / settings** in Compose, with the IA from Legado's `ui/main/*`, `book/source/*`, `config/*` (screens 3.4 ①⑨⑩).
6. **Reader:** embed the original `ReadView` via `AndroidView`; implement states B/C in Compose (3.4 ⑧), the Settings drawer, the 3×3 tap-zone config and the first-run guide; submit the **1.7 fake-switch audit table**.
7. **Health check + background inspection** (R-CHK-1~3) and the **source regression ledger** (R-SRC-9/10): load the 43 sources, post the five-bucket distribution and each failing stage, and diff against the template APK.
8. **Minimal MOD SDK kernel:** declarative `ModLoader` + an example MOD (reading background + one extension source) that really runs.
9. Parity table: every directory under Legado's `ui/*` marked DONE / DEFERRED + reason.

**Acceptance (all required)**
- The three command evidences, fake-switch audit = 0, dead-click audit = 0, dependency-direction proof.
- Emulator (≥30-page article, ≥8 sources): search → detail → TOC → **complete body without nav noise** → auto-continue at the last page → **screenshot each of the five turn animations and confirm they differ** → before/after screenshot for every setting (in both scroll and paged modes) → add to shelf → shelf/history separation → reopen and restore progress.
- Ledger: among the owner's 43 that work in Legado, the share that is `READABLE` here and each source's failing stage; oracle diff table (target: zero differences, or every difference explained).
- The 3.8 checklist passed screen by screen (light and dark screenshots).
- **Out of scope:** store and Pixiv (placeholder entries whose empty state says "module not enabled").

## Module 1 · Store aggregation + smart classification → `v1.0.0-alpha.2`
**Suggested steps:** `M1-S1` `BookstoreEngine` data layer + tests → `M1-S2` `BookClassifier` lexicon + scoring + red/green → `M1-S3` filter rows + four sorts + real category request → `M1-S4` collapse-on-scroll + progressive preload → `M1-S5` snapshot cache + `sourceGroup` + R18 three states → `M1-S6` module audit + release.
**Basis:** R-STR-1~9, R-CLS-1~5, 3.4 ②. Data from Legado's `exploreUrl` / `BookList` / `changesource`; UI reuses the Pixiv ranking page and `NovelCard` patterns.
**Tasks:** `BookstoreEngine` (cross-source aggregation, dedupe/merge, source switch), `BookClassifier` (JSON lexicon + scoring), three filter rows + sorting, **real category fetching**, deep paging, collapsing filter block, progressive preload, snapshot cache (with `sourceGroup`), R18 isolation (hidden/blurred/shown).
**Acceptance:** R-CLS-5 red/green tests; Compose UI tests (capsule tap → list changes; adult sub-category refresh; tab switch keeps the keyword); logcat proves a category tap issued a new URL; all four sorts screenshotted; traverse every exit with R18 on and off; 8 sources yield far more than 114 books (post the number); collapse before/after screenshots.

## Module 2 · MOD engine & Mod Studio → `v1.0.0-alpha.3`
**Suggested steps:** `M2-S1` slot interfaces + `ModLoader` parse/validate → `M2-S2` theme/background slots wired & screenshotted → `M2-S3` source + purify + lexicon slots → `M2-S4` Mod Studio UI (install/enable/uninstall) → `M2-S5` 3 example MODs + corrupted-MOD isolation + module audit.
**Basis:** R-ARC-4/6. Slots: theme / layout / reading background / source / purify rules / classification lexicon; `docs/mod-dev-guide.md`; **≥3 example MODs** (palette + reading background + an extension source) really installed, enabled and uninstalled.
**Acceptance:** before/after screenshots per action; a corrupted MOD is isolated without crashing the body; with the module removed the body still compiles and runs.

## Module 3 · Pixiv (pixiv-viewer-app port) → `v1.0.0-alpha.4`
**Suggested steps:** `M3-S1` API layer + `consts` + native plugin strip (Cronet/login/DNS) with contract tests → `M3-S2` rankings (all enums, 30/page, `requestToken`) → `M3-S3` home + discovery/spotlights/collections → `M3-S4` artwork detail (ugoira/multi-image/save/related/comments) → `M3-S5` novel parsing → unified reader → `M3-S6` artist page + search → `M3-S7` settings + R18 three states → `M3-S8` oracle diff vs local template instance + module audit.
**Basis:** R-PX-1~13, R-SCH-3, 3.4 ③④⑤⑦; **the parity table is organised around the template's `src` tree, file by file.**
**Tasks:** the API layer (`api/index.js`, `http.js`, `client/*`) and `consts`; reuse Cronet / login proxy / DNS updater / MediaStore / SAF / download native code; all ranking enums; 30/page infinite scroll; `requestToken` anti-crosstalk; sectioned home; artwork page (related/comments/ugoira/multi-image/save); novel parsing (`utils/novel.js`) wired into the unified reader; artist page; search (tag wall / autocomplete / ID jump / filters); settings (nodes / token / proxy / mirror / content display / accent); R18 three states; **ask the owner about R-PX-11** before starting manga translation.
**Acceptance:** `day_r18/week_r18` visible login-free (with R18 on; if the node refuses, report honestly with a fallback); `week_original` visible; any board scrolls >100 items; 20 rapid switches with no stale data (logs + consecutive screenshots); ranking → search → back keeps the ranking; artist cards tappable; tapping a novel opens the reader; **compare counts and order with the local template instance for the same board and date**; the four template screenshots side by side with ours.

## Module 4 · Downloads / backup / regression → `v1.0.0-beta.1`
**Suggested steps:** `M4-S1` download service + notification/foreground tests → `M4-S2` TXT/EPUB export → `M4-S3` backup/restore → `M4-S4` source editor + debugger → `M4-S5` local import + full Compose UI test pass → `M4-S6` final 43-source ledger + DEFERRED confirmation + module audit.
**Basis:** R-DLD-1/2, R-BAK-1, R-SRC-4, R-LIB-3. Foreground downloads (reuse `CacheBookService`), TXT/EPUB export, backup/restore, the source editor + debugger, local book import, complete Compose UI tests, the final 43-source ledger.
**Acceptance:** a download continues for 5 minutes in the background with the screen off; exported files open in an external reader; the final ledger; every DEFERRED item confirmed with the owner.

## Later modules (reserved)
Custom layouts & colors, a reading-background store, NAS library and browser reading (shelved until the owner says otherwise).

---

# Appendix A — Template forensics (facts I verified; the source is authoritative — recheck at M0)

**legado-master.zip**
- License GPL-3.0; `app/build.gradle`: `applicationId com.legado.app`, `minSdk 23`, `targetSdk 36`; `modules/{book,rhino,web}`; ships `api.md` and `CHANGELOG.md`.
- `ui/`: `about association autoTask book browser code config dict file font highlight login main qrcode replace rss video welcome widget`; `ui/book/`: `audio bookmark cache changecover changesource explore group import info manage manga read search searchContent source toc`.
- Bottom nav has four items: Shelf / Discovery / RSS / Mine (`res/menu/main_bnv.xml`).
- Reader: `ui/book/read/page/delegate/{Cover,Slide,Simulation,Scroll,NoAnim}PageDelegate`; `page/provider/{ChapterProvider,TextChapterLayout,ZhLayout,PunctuationCompress,…}`; `PageAnim` = 0 cover / 1 slide / 2 simulation / 3 scroll / 4 none.
- Menu elements (`view_read_menu.xml`): title bar with chapter name/URL, brightness strip, floating buttons (search / auto-page / purify / night), prev / progress seek / next, and four entries — TOC / read-aloud / font / settings — plus memo.
- Six reading presets (`readConfig.json`) and four app themes (`themeConfig.json`: Default / Elegant Blue / Black & White / AMOLED Black). `ReadBookConfig.Config` defaults: size 20, letter spacing 0.1, line spacing 12, paragraph spacing 2, margins 16 left-right and 6 top-bottom, indent of two full-width spaces.
- Services: `CacheBookService DownloadService CheckSourceService ExportBookService TTSReadAloudService HttpReadAloudService WebService McpService AutoTaskScheduler…`.
- The 3×3 tap-zone config with 14 actions (`ClickActionConfigDialog`).

**pixiv-viewer-app-main.zip**
- v1.37.6, AGPL-3.0-only; Vue 2.7 + Vuex 3 + Vue Router 3 + Vant 2 + Stylus; Capacitor 5.6 (`appId org.eu.cocomi.pxvek`) + Tauri 2; pnpm workspace with 8 custom Capacitor plugins in `packages/` (cronet / login / mediastore / saf / filedownload / filesystem / navigation-bar / file-opener).
- Ships `AGENTS.md`, `docs/{Architecture,Features,Development,Deployment,FAQ}.zh-CN.md`, and `docs/screenshots/1–4.jpg`.
- Routes use `__depth`; `MainLayout` is used twice (with and without the nav); `Nav.vue` is a five-slot floating frosted bar that hides after 160px of scroll; `NovelCard.vue` defines the card hierarchy and badge colors; `views/Rank/index.vue` holds the `menu` table of boards (incl. R18/AI/category web boards).
- Defaults: `DEF_HIBIAPI_MAIN = https://api.cocomi.eu.org`, `DEF_PXIMG_MAIN = i.pixiv.re` (both overridable), and `appSetting.hideNavBarOnScroll: true` among others (`store/index.js`).
- Note: the template's `AGENTS.md` is *its own* AI collaboration policy (e.g. "never modify code without an explicit request") — **not** this project's rules. Don't import it.

# Appendix B — Requirement sources (traceable)
`mwvjjqmlhc9hoeiibmk` · `mwviuowwv1fd7zf0bvx` · `mwvqn35q6n0e6lkbji1` · `mww0gy87d4ugfvx9ir9` · `mwx3w05awdbl61zm1l1` · `mwx49yn5jczvgjocqoq` · `mwx4eivwyirp3prcs66` · `mwx9lej770iri092o16` · `mwxixifyjh1bz9qwt0k` · `mwxelx0sa1dz3cnfhku` · `mwxkp3qm4k3hy90ezd5` · `mwxlcjdmp5dhsm777gk` · `mwxtohwcp0pb4cakds3` · `mwxu2fu02jk0zfnumep`, plus this thread `mwxw8r3fyerx2sf2onj` (IReader removed per the owner's instruction; `pixiv-viewer-app-main.zip` used instead).
