# Keiyoushi Sync (Full Rebase) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Rebase MHExtensions infrastructure onto keiyoushi/extensions-source HEAD and port all 24 extensions to the new KeiSource API, keeping our curated list, MHRepo publish flow, and fork fixes.

**Architecture:** Add upstream as a git remote; take infra paths (`gradle/`, `core/`, `common/`, `compiler/`, `stub/`, `lint-rules/`, `lib/`, `lib-multisrc/`, `docs/`, root build files) wholesale from upstream HEAD on branch `chore/keiyoushi-rebase`. Keep our `settings.gradle.kts` curated list (adapted to upstream repositories), our `src/` extensions (ported per-extension), and our MHRepo publish scripts (adapted for new metadata). Verify each phase with a CI dispatch; verify extensions with MHRepo Helper before merge.

**Tech Stack:** Gradle 9.9.4, AGP 9.5.3, Kotlin 2.4.10, Java 25 (CI), KSP source processor, `keiyoushi.source.KeiSource` v2, `:stub` compile-only API.

**Spec:** `docs/superpowers/specs/2026-12-22-keiyoushi-sync-design.md`

## Global Constraints

- No AI-sounding comments; short factual comments only.
- Branch `chore/keiyoushi-rebase`; merge + publish to MHRepo only on owner's go.
- Curated 24-extension list in `settings.gradle.kts` stays; never `loadAllIndividualExtensions()`.
- Everything builds as extension lib `1.6` (`EXTENSION_LIB_VERSION`); no `libVersion` anywhere in `src/` build files.
- Tester (MHRepo Helper) is the proving ground; phone is reference. One JAR per package in tester data dir per run.
- Fork fixes to preserve/re-apply: Mangalek mirror order + series-page chapters, MangaGo harvest stall bail + stuck-eval watchdog, Kagane/ManhuaRMTL/Toonz UA-strip behavior, MangaFire classpath signer bundle.

## Review Focus

- Themed extension against upstream Madara whose chapter endpoint differs from our fork fix (Mangalek): chapters must still list; tester chapters check pins it.
- Fork-only extension using lib-only APIs removed from `:stub` (e.g. `getMangaDetails` Rx chain): compile fails loudly in CI; fix by porting to suspend API, not by shimming stub.
- WebView harvest extensions (MangaGo, MKissa) against rewritten `WebViewScope`: pages check in tester must pass or fail within timeout (never wedge).
- Version ladder: every extension's android versionCode must exceed its last published code (themed move to `106xxx`); check source-info JSON in CI artifacts.
- Publish script encountering new source-info fields (`module`, `theme`, `contentHash`): must not crash; dry-run publish locally against artifacts before merge.

---

### Task 1: Infra swap from upstream HEAD

**Files:**
- Modify/replace: `gradle/**`, `core/**`, `common/**`, `compiler/**`, `lib/**`, `lib-multisrc/**`, `build.gradle.kts`, `gradle.properties`, `ext-bootstrap.py`, `CONTRIBUTING.md`, `docs/**`
- Create: `stub/**`, `lint-rules/**`, `AGENTS.md`
- Delete: local-only files under replaced dirs (known: `core/.../CloudflareChallengeSolver.kt`, `ActivityLifecycleCallbackProxy.kt`, `ForegroundActivityTracker.kt`, `reactFlight/ReactFlightDate.kt`, `lib/cookieinterceptor`, `lib/cryptoaes`, `lib/randomua`, `lib/secretstream`, `lib/seedrandom`, `lib/zipinterceptor`, `gradle/build-logic/.../GenerateKeepRulesTask.kt`, stale `lib-multisrc/clipstudioreader` theme copy)

**Interfaces:**
- Consumes: upstream remote `keiyoushi/extensions-source` `main` @ `0a06b5f3` (or newer at execution time; record SHA in commit message).
- Produces: working Gradle configuration (`./gradlew projects`) with `:core`, `:stub`, `:lint-rules`, `:compiler`, themes/libs from upstream.

- [ ] **Step 1:** Add remote, fetch, record upstream SHA.
- [ ] **Step 2:** `git checkout <upstream> -- <infra paths>`; remove local-only files listed above (verify each by `git log` usage grep in `src/` first).
- [ ] **Step 3:** Adapt `settings.gradle.kts`: upstream repositories (Google CI mirror) + our explicit `loadIndividualExtension` list with existence guard + `include(":stub")` / `include(":lint-rules")`.
- [ ] **Step 4:** Strip `libVersion = ...` lines from all `src/*/*/build.gradle.kts`.
- [ ] **Step 5:** Run `./gradlew projects` locally (or CI dispatch) — configure-only success is the gate; extension compile errors expected until Task 2.
- [ ] **Step 6:** Commit `chore: rebase build infrastructure onto keiyoushi upstream <sha>`.

### Task 2: Port themed extensions (Madara/Iken/MangaThemesia users)

**Files:**
- Modify: `src/all/manhuarmtl/**`, `src/ar/mangalek/**`, `src/ar/azora/**`, `src/ar/hijala/**` (build files + main source class)

**Interfaces:**
- Consumes: upstream `MadaraBase`/`Iken`/`MangaThemesia` (already KeiSource v2) from Task 1; upstream `src/ar/mangalek` and `src/ar/azora` etc. as reference where present.
- Produces: four extensions compiling against new themes; fork deltas re-applied (Mangalek chapters-from-series-page if upstream Madara lacks it; ManhuaRMTL UA strip).

- [ ] **Step 1:** For each, diff our source class against upstream same-extension class (where upstream has it) and against upstream theme base API.
- [ ] **Step 2:** Convert subclass to thin themed extension: keep only overrides the new theme base requires; remove manual `name/lang/baseUrl` overrides.
- [ ] **Step 3:** CI dispatch `build_push.yml` on branch; fix compile/lint errors.
- [ ] **Step 4:** Tester run each (single-JAR clean); Mangalek chapters check is the acceptance gate.
- [ ] **Step 5:** Commit per extension.

### Task 3: Port fork-only extensions

**Files:**
- Modify: `src/all/comixto/**`, `src/all/mangadot/**`, `src/en/kagane/**`, `src/en/mkissa/**`, `src/en/toonz/**`, `src/ar/kawaiimanga/**`, `src/all/mangaball/**` (MangaBall is upstream-shared; included here if Task 4 timing requires)

**Interfaces:**
- Consumes: new `KeiSource` abstract API — `getPopularMangaList(page): MangasPage`, `getLatestMangaList(page): MangasPage`, `getSearchMangaList(page, query, filters): MangasPage`, `getMangaUpdate(manga, chapters, fetchDetails, fetchChapters): SMangaUpdate`, `getPageList(chapter): List<Page>` — all with `keiyoushi.source.model.*` types; model constructors are plain classes (no `create()`), fields `thumbnailUrl`, `genres: List<String>`, `status: SManga.Status`.
- Produces: seven extensions on KeiSource v2 with parsing logic unchanged except model construction and DTO `data class`→`class` where lint requires.

- [ ] **Step 1:** Rewrite each source class signature-by-signature (keep request/parse bodies; convert model building).
- [ ] **Step 2:** Remove `override val name/lang/baseUrl` (KSP injects from `source {}`); keep `@Source` annotation form the new compiler expects.
- [ ] **Step 3:** CI dispatch; fix errors (incl. stub API gaps — fix extension side, never stub).
- [ ] **Step 4:** Tester run each; bridged for MKissa/Kagane/Toonz WebView/CF paths.
- [ ] **Step 5:** Commit per extension.

### Task 4: Port upstream-shared extensions (start from upstream source)

**Files:**
- Modify: remaining `src/**` (Swarm, XComic, MangaFire, Atsumaru, WeebCentral, MangaTaro, MangaGo, MangaTek, MangaTime, MangaDar, ProComic, TeamX, MangaSwat + any leftovers from Task 3)

**Interfaces:**
- Consumes: upstream `src/<lang>/<name>` at recorded SHA; fork deltas re-applied (MangaGo stall bail/watchdog, MangaFire classpath signer, Toonz/Kagane solver removal already in fork history).
- Produces: extensions byte-equivalent to upstream plus enumerated fork deltas; versionCode keeps our published ladder above upstream's where ours is higher (bump `versionCode` so `106000+code` exceeds last published).

- [ ] **Step 1:** Per extension, diff upstream vs ours; classify each fork delta keep/drop (upstream absorbed = drop).
- [ ] **Step 2:** Take upstream tree, re-apply kept deltas, adjust `versionCode`.
- [ ] **Step 3:** CI dispatch; tester run each.
- [ ] **Step 4:** Commit per extension.

### Task 5: Workflows and publish adaptation

**Files:**
- Modify: `.github/workflows/build_push.yml` (upstream version, publish job retargeted to MHRepo), `.github/workflows/build_pull_request.yml` (upstream wholesale), `.github/workflows/release_publish.yml` (Java 25, pinned actions)
- Modify: `.github/scripts/publish-repo.py` (tolerate/use `contentHash`, `module`, `theme`), add upstream scripts `find-base-sha.py`, `audit-packages.py`, `annotate-lint.py`, `github_utils.py` if referenced

**Interfaces:**
- Consumes: source-info JSON with `module/theme/contentHash` from Task 1 build-logic; artifacts `apk/release/*.apk`, `jar/release/*.jar`, `keiyoushi-source-info.json`.
- Produces: push-to-branch CI (build+lint+test, no auto-publish), PR CI with lint, manual Release & Publish still the only path to MHRepo.

- [ ] **Step 1:** Copy upstream workflows/scripts; retarget publish job (MHRepo checkout + `REPO_PAT`, our publish script invocation).
- [ ] **Step 2:** Update `release_publish.yml` Java 17→25 and action pins.
- [ ] **Step 3:** Dry-run publish locally from CI artifacts (no push to MHRepo).
- [ ] **Step 4:** CI dispatch both workflows on branch; commit.

### Task 6: Full verification

**Files:**
- Modify: `tools/tester-final-report.md` (append round)

- [ ] **Step 1:** Full tester sweep of all 24 (fresh single JARs from branch CI).
- [ ] **Step 2:** Compare vs phone results list; write owner phone-retest list (MangaFire first).
- [ ] **Step 3:** Present merge+publish question to owner; on go, merge branch to main, run Release & Publish, verify MHRepo index.

## Self-review

- Spec coverage: infra swap (T1), themed port (T2), fork-only port (T3), upstream-shared port (T4), workflows/publish (T5), verification + merge gate (T6). Version ladder covered in T4 step 2 and Review Focus. Fork-fix preservation covered in Global Constraints + T2/T4.
- Type consistency: KeiSource v2 signatures quoted once in Task 3 Interfaces and reused by T2/T4; model type names (`keiyoushi.source.model.*`) consistent throughout.
- Review Focus items map to: Mangalek chapters (T2 step 4), stub gaps (T3 step 3), WebView harvest (T3 step 4 / T4 MangaGo), version ladder (T4 step 2), publish metadata (T5 step 3).
