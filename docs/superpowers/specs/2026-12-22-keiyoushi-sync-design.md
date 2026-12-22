# Keiyoushi sync (full rebase) — design

Date: 2026-12-22. Branch: `chore/keiyoushi-rebase`.

## Intent

Our repo is a fork of `keiyoushi/extensions-source` frozen around
2026-11-14. Upstream has since changed its build system and source
API substantially. Rebase the infrastructure onto upstream HEAD so
future syncs are small diffs instead of a growing fork delta.

## Scope

In:

- All infrastructure from upstream HEAD: `gradle/` (wrapper 9.9.4,
  build-logic, version catalogs), `core/`, `common/`, `compiler/`,
  `stub/`, `lint-rules/`, `lib/`, `lib-multisrc/`, `docs/`,
  `CONTRIBUTING.md`, `AGENTS.md`, `ext-bootstrap.py`,
  root `build.gradle.kts`, `gradle.properties`.
- Port our 24 extensions to the new `KeiSource` API (suspend
  `*List` methods, `keiyoushi.source.model.*` types, metadata from
  KSP `source {}` only, no `libVersion` — everything builds as
  extension lib 1.6, versionName `1.6.<code>`).
- For the 17 extensions that still exist upstream, start from
  upstream's converted source and re-apply fork fixes. The 7
  fork-only extensions (Comix, ManhuaRMTL, Kagane, MKissa,
  MangaDot, Toonz, Kawaiimanga) are converted by hand.
- Workflows: upstream `build_push.yml` / `build_pull_request.yml`
  (Java 25, lint + unit-test gates, SHA-pinned actions) with the
  publish job retargeted at MHRepo via our `publish-repo.py`.
  Keep our manual `release_publish.yml` as the publish gate
  (merge-then-publish only on the owner's go), updated to Java 25.

Out (unchanged):

- Our curated extension list in `settings.gradle.kts` (explicit
  `loadIndividualExtension` calls, existence-guarded) — not
  upstream's `loadAllIndividualExtensions()`.
- `publish-repo.py` MHRepo logic (separate repo, signing
  fingerprint, cleanup mode); adapted only for new source-info
  metadata fields (`module`, `theme`, `contentHash`).
- Site files (`update-site.yml`, `generate-site-index.py`).

## Key decisions

- Version codes: adopt upstream scheme uniformly
  (`106000 + extCode`; themed = theme base + ext). Our published
  ladders already sit in that range for standalone extensions;
  themed ones move from small codes to `106xxx`, which is an
  upgrade for every installed device, never a downgrade.
- Lib 1.4 extensions become 1.6-only (upstream dropped 1.4
  entirely; the app checks `extensionLib` against its supported
  version).
- Fork-only core files (`CloudflareChallengeSolver`,
  foreground-activity helpers) are dropped if upstream core has
  equivalents / nothing in `src/` uses them (verified: only core
  itself uses them).
- Fork fixes that upstream already absorbed (Madara post-ID from
  `wp-manga-js-extra`, WebView offscreen fixes) come from upstream;
  remaining fork deltas (Mangalek mirror/chapter fixes, MangaGo
  harvest bail/watchdog, ManhuaRMTL/Kagane UA handling) are
  re-applied on top of the upstream versions and re-verified with
  the tester.

## Execution

Phases (each CI-green before the next):

1. Infra swap + settings/build adaptations; strip `libVersion`
   from extension build files. Tree may not compile yet.
2. Port extensions in batches (themed first: Madara/Iken/
   MangaThemesia users, then fork-only, then upstream-shared),
   CI dispatch per batch.
3. Workflow/scripts adaptation (build_push publish retarget,
   release_publish Java 25).
4. Tester verification per extension (bridged where WebView/CF
   involved), phone retests listed for the owner.
5. Merge to main + publish only on owner's go.

## Risks

- New `KeiSource` is a breaking API: every extension needs real
  porting, not just signature renames (`LibConversions` are
  internal to core, so model construction changes).
- MangaGo/MKissa WebView harvest code depends on `WebViewScope`
  internals that upstream rewrote; verify harvest still works.
- Upstream Madara may not include our Mangalek chapter-listing
  fix (series-page chapters); re-apply if missing.
