# Incremental semantic memory index — isolated Android shadow prototype

## Observed issue
The existing E5 MemoryVectorStore holds at most 50,000 entries. In the 30-Dec PC synthetic run with 60,000 vectors it evicted old candidates; MindRuntime.indexMissing starts from id 0, so repeatedly regenerating evicted vectors is possible. Original Room memories are not deleted. No evidence that this has yet occurred on the real device.

## Candidate
Standalone Android SQLite table, explicit synthetic file namespace, no production caller, no Room reads/writes or migration, no pCloud. Source id, revision, content fingerprint, generation, per-observation stamp, pending bit, quantized vector and row checksum. One indexed dirty query, bounded 256 item write batches, 128 row scan pages, top k <=16, model/dimension namespace guard, finite input checks, stale or cross-instance token rejection, no partial rankings when cancelled, pending or corrupt. Original file and existing E5 store remain untouched. Local transaction serializes writes during a search; benchmark blocking and memory before any live adoption. SHA checksum detects accidental corruption but is not authentication. Real use would require an authorized source adapter, exact reread, revocation/deletion reconciliation, cloud snapshot verification, owner privacy boundary, physical latency/heap and retrieval A/B; not currently implemented.

## Evidence and gate
- Local Android SDK 36 Java compile passed. Three pure JVM tests passed, including rank parity with actual MemoryVectorStore on 2,000 synthetic 384-dimensional vectors and five top-8 queries.
- Added five native SQLite Robolectric tests (1025 rows/read pages, exact top-8, rollback, stale receipts, deletion, restart, cancellation, corruption, model mismatch).
- Added a device instrumentation test on 60,001 fabricated vectors, six retrievals including oldest, page bound and timing logs; not run yet.
- Existing PC prototype independently retained 60,000 rows, 8/8 top-8 matches; 1000 idle queue checks inspected zero rows. Not a real memory or Android result.
- Do not use this experiment in conversation, merge as a production index, or claim improved recall until gated real tests pass.
