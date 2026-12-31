# Compact episode archive (experimental only)

This draft adds AndroidX SQLite bundled 2.6.2 and a fresh-file, isolated archive implementation.
It never opens the current Room memory database and does not change recall, sync, deletion or
the live application pipeline. No original memories are copied or removed. Production activation
requires full DAO/query parity, permission/provenance checks, synchronization/tombstone tests,
resource measurements and a reversible migration plan.

Evidence (2026-12-31):
- Windows synthetic benchmark 3,600 episodes, 450 same ranked queries, 26.07% storage reduction for
  its specific text corpus with full reversible archives. Not a measurement on real user memories.
- Physical Samsung SM-S928B: platform SQLite 3.50.6 lacks FTS5. Official AndroidX bundled SQLite
  3.50.1 arm64 passed mutable contentless FTS5 Unicode, transaction rollback, delete/reinsert/update
  and integrity tests using an in-memory database.
- Physical shell probe recovered 600/600 compressed synthetic episodes. A shorter probe recovered
  180/180 and passed at least 40 queries; Android terminated both long shell processes before full
  benchmark completion. Full instrumentation test and size/latency are pending.
- The library adds native APK bytes. Gains depend on actual corpus size and compressibility.

Instrumented test: CompactArchiveGalaxyTest (AndroidJUnit4), isolated temporary cache files only.

## Physical diagnostic, 2026-12-31

The signed combined candidate installed successfully. AndroidJUnit4 detected a discrepancy in
the six-query multilingual subset. A targeted Galaxy shell replay confirmed the discrepancy
was exclusively the legacy device FTS4 explicit AND expression:
- FTS4: "biblioteca" AND "cafe" returned no matches; bundled FTS5 returned records containing both.
- Other 20 of 24 direct syntax/eligibility/order comparisons matched.
- All 180 original synthetic episodes recovered exactly. Mutation, transaction rollback and
  integrity succeeded in the targeted diagnostic. File storage: 131072 vs 118784 bytes (9.375%)
  for this small corpus, excluding APK overhead; not the savings on real memories.
- A separate 240-question local test extracted the real MemorySearchQuery parser from this
  revision and generated 989 expressions. PC SQLite 3.53.1: 3956/3956 comparisons matched
  (3546 baseline non-empty), including eligibility and chronological direction.

The test now compares explicit FTS5 AND against the equivalent portable FTS4 implicit
conjunction and records any legacy explicit AND mismatch rather than treating an old false
negative as the desired semantic answer. Further device tests are required before changing
live recall. No real memory files have been migrated.
