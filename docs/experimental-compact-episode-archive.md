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
