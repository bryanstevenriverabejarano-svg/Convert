# Adult avatar continuity — 2026-12-31

Owner chose the exact 832×1248 RGBA frontal illustration on 31 December. The native original is retained in `docs/art/avatar/approved-front-20261231.png`; the gallery front is uniformly resampled without generative reinterpretation onto the existing 1024×1536 canvas. Seven additional authored angles use that frontal and previous orientation references. The angles are illustrations, not a 3D scan. The existing gallery's uniform height, foot anchoring, and eight-direction rotation are reused; the three geometry arrays were measured from alpha bounds of the new images.

## Fixed transition
The screenshot identifies `realistic/bend.png`, especially frame 0, as an inconsistent body. Replace the sheet's five illustrations, reusing two previously approved corrected rise poses (already present in `growth/sleep-preview/adult_08.png` and `adult_09.png`) and three matched poses. Existing frame IDs, manifest frame dimensions, timings and body controls are unchanged; no gesture is removed. The prior sheet remains in Git history. `sleep.png`, `wake.png`, adult preview steps 0–7, adult sleeping endpoint, all four other stage bodies, and all 20 stage expression images are byte-identical to #808. The manifest's SHA is updated.

## Scope and limitations
The new front/360° are in the existing growth gallery. The live bend sheet is corrected. The existing live base body/rig, chronological age, permissions, memory, all language-model code, and other avatar scenes are unchanged. Switching the complete live body to a different stage still requires all approved stage-specific scenes; no automatic change is enabled by this PR. Adult eight-angle geometry is not proof of body continuity in unrelated motions.

Baseline pure JVM suite: 25 tests (growth timeline/catalog, sleep preview, turnaround, live wake and pose transitions). Candidate must pass the same suite, asset manifest verification and physical visual/conversation regression before normal publication. No claim of physical verification before those checks.

Candidate: same 25/25 focused JVM tests pass; 8 distinct 1024×1536 RGBA PNGs, 5 bend frame cells and 35 protected byte hashes checked. The three new source poses are preserved in docs/art/avatar; the two reused rise poses remain byte-identical to #808.
