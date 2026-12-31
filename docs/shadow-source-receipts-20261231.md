# Source-change receipt protocol (experimental, 2026-12-31)

The existing Room `recuerdos` entity has a creation timestamp but no durable mutation revision. The current `MindRuntime.indexMissing` starts its scan at id 0, and a missing local row during pCloud restoration does not prove a deletion. A source change feed is therefore a prerequisite before the bounded SQLite shadow index (#810) can mirror the real store safely. No production code, existing database, pCloud data or authorization rule is modified here.

## Experiment

* Java protocol (one JUnit test with 23 assertions) validates database epoch, monotonic source sequence, bounded contiguous receipt pages, explicit superseded-event receipts, missing/gap/reordered/rollback cases, clock-independent edits, partial restore and exact-readback release conditions. It cannot itself implement an atomic checkpoint or grant access.
* `scripts/shadow-source-feed-lab.py` creates a temporary PC SQLite database with the existing seven Room fields and synthetic contents. Triggers atomically record only ID, mutation sequence and deletion state, not text. The high-water mark uses SQLite's AUTOINCREMENT sequence, not MAX(id). Snapshot coalescing marks superseded receipts explicitly and verifies the latest original source. First baseline requires a transactional snapshot and revision feed. This lab creates the triggers BEFORE inserting rows; this is not yet a production migration or initial backfill implementation.
* Local Python 13/13 checks, 60,001 fabricated rows, maximum 128 per page, insert+receipt 710.49 ms, full source scan 5,452.93 ms, SQLite total 4,116,480 bytes (including synthetic memory table, change feed and index). Timings are PC only. The Android instrumentation from #810 separately measured 60,001 vectors, all six exact queries, including the oldest and beyond 50k; 36,167,680-byte shadow DB and 1,661–4,030 ms per query.

## Integration prerequisites

1. Room transaction/migration prototype: trustworthy initial high-water baseline and durable epoch on actual restore/recreate; test old database migration, atomicity and source-ID reuse. Journal compaction must retain acknowledged checkpoint boundaries and high-water.
2. Bind atomic mirror mutations and checkpoint to a single durable transaction; re-read generation and exact provenance before any candidate is used. A deleted source or obsolete receipt cannot resurrect an embedding. If checkpoint/generation mismatch, cancel candidate publication and continue normal retrieval; do not erase or lock the original memory.
3. Keep experimental vectors local/protected; real fingerprints require keyed digest/storage, not a plaintext hash of personal text. Recheck owner authorization only for private disclosure and never as an instruction to forget facts. Do not copy real data into tests.
4. Verify identical source selection and embedding space against current stable, both in Android emulator and Galaxy. A real conversation and all existing tool behaviors must pass before any merge that activates a new route. This PR remains an isolated prototype, not an installed memory improvement.
