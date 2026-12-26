package salve.avatar;

/** Regression scenarios for the replacement renderer, executable without an Android SDK. */
public final class SpriteChecks {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        AvatarState state = new AvatarState();
        AvatarMotion motion = new AvatarMotion();
        motion.activate(1); motion.beginTurn(1, 1, "hola");
        motion.speechPending(1, 1, "audio"); motion.speechStart(1, "audio");
        state.walkTo(.9f);
        for (int i = 0; i < 16; i++) {
            RealisticSpriteAnimation.Frame frame = RealisticSpriteAnimation.select(state, motion.snapshot(),
                    (float)((i + .2) / 16 * 2 * Math.PI), 0, false);
            String expected = i % 2 == 0 ? "walk" : "walk_inbetween";
            check(expected.equals(frame.sheet) && frame.index == i / 2 && !frame.mirror,
                    "Speech replaced gait " + i);
        }
        RealisticSpriteAnimation.Frame closing = RealisticSpriteAnimation.select(state,
                motion.snapshot(), (float)(2 * Math.PI * .999), 0, false);
        check("walk_inbetween".equals(closing.sheet) && closing.index == 7, "Walk cycle does not close");
        RealisticSpriteAnimation.Frame restart = RealisticSpriteAnimation.select(state,
                motion.snapshot(), 0, 0, false);
        check("walk".equals(restart.sheet) && restart.index == 0, "Walk cycle does not restart");
        state.walkTo(0);
        check(RealisticSpriteAnimation.select(state, motion.snapshot(), 1, 1, false).mirror, "Left walk is not mirrored");
        for (AvatarState.Pose pose : new AvatarState.Pose[]{AvatarState.Pose.DANCE_POP, AvatarState.Pose.DANCE_URBAN}) {
            state.pose(pose);
            boolean[] seen = new boolean[8];
            for (int i = 0; i < 160; i++) {
                RealisticSpriteAnimation.Frame frame = RealisticSpriteAnimation.select(state, motion.snapshot(), 0, i / 40f, false);
                check("dance".equals(frame.sheet), "Speech replaced dance"); seen[frame.index] = true;
            }
            for (boolean present : seen) check(present, "Missing dance frame");
        }
        for (AvatarState.Pose pose : new AvatarState.Pose[]{AvatarState.Pose.SEATED, AvatarState.Pose.KNEELING, AvatarState.Pose.CROUCHED}) {
            state.pose(pose);
            check("poses".equals(RealisticSpriteAnimation.select(state, motion.snapshot(), 0, 0, false).sheet), "Lost held posture");
        }
        state.wake(); motion.close(1);
        check("base".equals(RealisticSpriteAnimation.select(state, motion.snapshot(), 0, 0, false).sheet), "Stale speech/listening after close");
        state.walkTo(1);
        check(RealisticSpriteAnimation.select(state, motion.snapshot(), Float.NaN, Float.NaN, false).index == 0, "Invalid clock escaped");
        AvatarLocomotion gait = new AvatarLocomotion();
        gait.advance(1000, .3f, true); gait.advance(1033, .31f, true);
        float phase = gait.phase(); gait.advance(1066, .31f, true);
        check(gait.phase() == phase, "Stationary sprite advanced gait");
        for (float[] viewport : new float[][]{{280,420},{360,620},{412,760},{760,220},{280,100}}) {
            for (float x : new float[]{0, .5f, 1}) {
                AvatarStageLayout layout = AvatarStageLayout.fit(viewport[0], viewport[1], x);
                check(layout.centerX - .38f * layout.height >= 0 && layout.centerX + .38f * layout.height <= viewport[0], "Clipped sprite at edge");
            }
        }
        check(RealisticSpriteAnimation.mouthFrame(.25f, 0f, 3) == 0, "H1 low-amplitude");
        check(RealisticSpriteAnimation.mouthFrame(.9f, 0f, 3) == 1, "H2 open vowel");
        check(RealisticSpriteAnimation.mouthFrame(.9f, 4f / 6.5f, 3) == 2, "H3 rounded vowel");
        check(RealisticSpriteAnimation.mouthFrame(.9f, 3f / 6.5f, 2) == 1, "Legacy two-frame mouth");
        check(RealisticSpriteAnimation.mouthFrame(Float.NaN, Float.NaN, 3) == 0, "Nonfinite speech");
        check(RealisticSpriteAnimation.mouthFrame(0.10f, 0f, 4) == 0, "Authored B1 speech closure");
        check(RealisticSpriteAnimation.mouthFrame(0.60f, 0f, 4) == 1, "Authored B2 small opening");
        check(RealisticSpriteAnimation.mouthFrame(0.90f, 0f, 4) == 2, "Authored B3 wide opening");
        check(RealisticSpriteAnimation.mouthFrame(0.90f, 4f / 6.5f, 4) == 3, "Authored B4 rounded opening");
        check(RealisticSpriteAnimation.mouthFrame(Float.NaN, Float.NaN, 4) == 0, "Authored nonfinite input");
        // Sample the real timing signal instead of only isolated amplitude values.
        for (boolean rangePulse : new boolean[]{false,true}) {
            AvatarMotion speech = new AvatarMotion();
            speech.activate(1); speech.beginTurn(1,1,"hola");
            speech.speechPending(1,1,"audio"); speech.speechStart(1,"audio");
            boolean[] seenMouth = new boolean[4];
            for (int i=0; i<600; i++) {
                if (rangePulse && i%20==0) speech.speechRange(1,"audio",0,4);
                speech.advance(1f/60f);
                float normalized = Math.max(0, Math.min(1, speech.snapshot().mouthOpen / .75f));
                if (i>=60) seenMouth[RealisticSpriteAnimation.mouthFrame(normalized,i/60f,4)]=true;
            }
            for (boolean seen : seenMouth) check(seen, "Every authored expression must appear in real speech cadence");
        }
        for (int i=0; i<=100; i++) for (int j=0; j<20; j++) {
            int frame=RealisticSpriteAnimation.mouthFrame(i/100f, j/6.5f, 4);
            check(frame>=0 && frame<4, "Authored mouth out of atlas");
        }
        // Nuevos fotogramas: dos giros genuinos por lado, sin reflejos.
        check(java.util.Arrays.equals(AvatarTurn.RIGHT_PATH, new int[]{0,8,1,9,2}), "Right turn path changed");
        check(java.util.Arrays.equals(AvatarTurn.LEFT_PATH, new int[]{0,10,7,11,6}), "Left turn path changed");
        check(AvatarTurn.fallback(8) == 0 && AvatarTurn.fallback(9) == 1
                && AvatarTurn.fallback(10) == 0 && AvatarTurn.fallback(11) == 7,
                "Legacy body fallback for side turns");
        AvatarTurn turning = new AvatarTurn();
        int[] expectedSpin = {0,8,1,9,2,3,4,5,6,11,7,10};
        for (int i = 0; i < expectedSpin.length; i++)
            check(turning.view(true, false, true, (i + .1f) / expectedSpin.length, 0f) == expectedSpin[i],
                    "Spin order " + i);
        System.out.println("PASS: 16 gait frames, loop closure, directions, both dance tempos, speech/body priority, held poses, close, invalid clocks, stationary gait and narrow stages");
    }
}
