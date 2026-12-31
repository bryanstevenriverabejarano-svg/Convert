# Experimental spaced, verified and associative retrieval strength

## Why

Salve already has `MemoryPractice` (one 37-byte row, maximum 256 records, four reviews, six-hour gap, 90-day decay) whose manual useful marks affect narrowly eligible ranking ties. This experiment is a different derived metadata layer with no production caller. It asks whether successful verified retrieval in distinct contexts can strengthen *accessibility* without copying or overwriting original episodes. A durable component remains even if the temporary recency component fades. A correction starts the changed source revision afresh. Frequent recall is not factual truth, and a model claiming it has succeeded is not a verified outcome. No assertion of permanent biological learning or AGI.

Research inspiration, not evidence that the implementation is correct: [Karpicke & Roediger (2008)](https://pubmed.ncbi.nlm.nih.gov/18276894/) repeated retrieval; [variable retrieval experiments (2024)](https://pubmed.ncbi.nlm.nih.gov/39453748/); [retrieval-induced forgetting (1994)](https://pubmed.ncbi.nlm.nih.gov/7931095/). This design deliberately avoids suppressing rarely used originals.

## Prototype

- `RecallStrength`: receipt sequence, exact source revision, verified result, separated practice, diverse context buckets, bounded durable/recency bonus and audited failures. Not a classifier. Base ranking remains intact; an associative union admits at most two nearby strengthened candidates. Candidate metadata is not evidence that they answer the current question. Hash-bucket collisions are possible; they never establish identity or truth.
- `RecallStrengthStore`: separate synthetic-only SQLite file, one row per source version ID, source epoch binding, durable deletion receipt, stale version/duplicate event rejected, gated transaction and restart. Does not read Room or pCloud; verified outcomes/source gates are supplied by test controllers. Future real integration requires an atomic journal/checkpoint and exact read-back (#810/#811), secure metadata, recovery across source epoch changes, and independent verification of actual tool results. Original memories and skill receipts remain separate. No runtime use, no APK installation or production schema change.

## Local evidence (PC)

- 4/4 JVM tests. Python prototype 13/13 checks; 1,000 validated spaced uses update one SQLite row with no database file growth, survive reopen, ignore repeated/invalid/stale receipts and reset practice on corrected version. Android-backed tests are included, pending CI.
- Measured score replay: 27 independent positive questions x 40 artificial practice histories, not actual Salve learning. With EmbeddingGemma the original top 4 found all 1,080 targets; plain frequency found 54, zero rare targets; protected associative union found all 1,080 targets and 821/1,080 assigned nearby associations vs 316/1,080 baseline, mean 4.468 candidates. E5 baseline 1,000/1,080; union 1,020/1,080, no loss of 500 uncommon targets present in original baseline; mean 4.746 candidates. The synthetic associations are not necessarily relevant/factual; this just tests that baseline access survives ranking changes.
- Separate exact-content sharing experiment (`scripts/payload-sharing-lab.py`): 3,000 fabricated episodes per nine profiles, 27,000 total, all original content and timestamps reproduced exactly. With 90% repetitions and ~4 KiB text, 87.74% disk saving; 50% long repetitions, 47.14%. 64-byte records cost more even at 90% repetition. Exact share only long duplicated payload; preserve every distinct episode, provenance and explicit deletion; do not merge merely similar wording. No real data involved. Shared content must be stored under matching privacy/owner scope and deleted only when last authorized reference is removed.

## Decision

Do not activate on conversation or merge as production improvement yet. Use a held-out source/provenance test and verified real task receipts, test errors/fiction/corrected statements/rare facts, speed/RAM and preservation of naturalness. Automatic strengthening should be driven by evidence of actual retrieval or skill transfer, not by repetitive conversation. Keep the existing manual marks and current retrieval available as stable fallback.
