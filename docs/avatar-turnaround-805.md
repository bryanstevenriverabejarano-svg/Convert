# Adult turnaround #805

Eight user-approved clean PNGs, native 1024 x 1536 RGBA, preserved byte-for-byte; source and earlier versions remain in the previous commits. The front is shared with the last gallery wake frame. The old live avatar, sleep/wake sheets, Mecha and four other stages remain unchanged.

Inspected and reused AvatarEvolutionGallery, AvatarGrowthCatalog, AvatarGrowthTimeline, AvatarSleepPreviewSequence, and existing bitmap lifecycle. New gallery-only controls support arrows, swipe, and optional timed rotation. Uniform scale and foot anchoring align the approximately measured alpha bounds; no sprite is mirrored or stretched. No model, permissions, memory or live biography changes.

Native PNG SHA-256:
- 0 deg: f86b51307f22ef659924ea244917c7846cd97ac5b851bc9ffbf132e3ed0f5b00; top 12, bottom 1512, feet centre 512
- 45 deg: 6dbf80a0f7f5f8b9022c0ea904ba2d84151485cf563bc39e36e9be37b84095c1; top 12, bottom 1512, feet centre 520
- 90 deg: de3efe52ee00348a18ba170bc089792e326a856be4edc5871c4b6f544a52f152; top 16, bottom 1508, feet centre 518
- 135 deg: 8e5ce0ebdff34d0046549fde9315bfbf03fa01942e72edec53c79c3f77fb8285; top 12, bottom 1508, feet centre 526
- 180 deg: 41ec7fc223ac580cb2dd702aa23ca6476dca744a0ebe6ec5eed07c85f7a564be; top 12, bottom 1516, feet centre 512
- 225 deg: 8c8164853ae7d5640a983c1bbb9f82ad5e85345c8df4bb8456dbce51dfdd3a1a; top 12, bottom 1504, feet centre 482
- 270 deg: 67ff99badf48c82439c57c2cd410f7f968cdc33edc8d2161ab0226b97f1cd94d; top 12, bottom 1508, feet centre 480
- 315 deg: 051f30f7e3371d6bd96a75c2a57d25ccbbe21ff5f5bd38de795bb8d947cc0c88; top 8, bottom 1512, feet centre 500

Local 24 focused JVM tests pass (including #804 and prior growth/expression contracts), Android UI syntax compiled with SDK36. #804 installed hash 5139f6a7af6678a8e1e2ce91831ecfc6bf7ccff1155512a992bc182c125fc72b; all ten gallery sleep/wake sequences completed, matched conversation count 7 pass,1 partial,2 failures as #803, known choice/naturalness limitation is not claimed solved. Full CI, publication and physical #805 comparison remain required.
