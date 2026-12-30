package salve.avatar;

/** Experimental body-relative walking keyframe geometry. No rendering, no active asset changes. */
public final class AvatarWalkCycle {
    private AvatarWalkCycle() {}
    public static final double PERIOD_SECONDS = 1.25;
    public static final double STANCE_FRACTION = .62;
    public static final double SPEED_PER_HEIGHT = .32;
    public static final double MAX_LIFT = .045;
    public static final class Foot {
        public final double x, lift;
        public final boolean planted;
        Foot(double x, double lift, boolean planted) { this.x=x;this.lift=lift;this.planted=planted; }
    }
    public static final class Pose {
        public final Foot left, right;
        public final double pelvisLift, leftArmDegrees, rightArmDegrees;
        Pose(Foot l, Foot r, double p, double a) {
            left=l;right=r;pelvisLift=p;leftArmDegrees=a;rightArmDegrees=-a;
        }
    }
    public static Pose at(double elapsedSeconds) {
        if(!Double.isFinite(elapsedSeconds)) throw new IllegalArgumentException("Invalid time");
        double phase = elapsedSeconds / PERIOD_SECONDS;
        double p = phase - Math.floor(phase);
        return new Pose(foot(p),foot((p+.5)%1),.008*(1-Math.cos(4*Math.PI*p))/2,
                -12*Math.cos(2*Math.PI*p));
    }
    private static Foot foot(double p) {
        // The world-space stance foot is stationary when the body moves at SPEED_PER_HEIGHT.
        double stride = SPEED_PER_HEIGHT * PERIOD_SECONDS;
        double range = stride * STANCE_FRACTION;
        if(p < STANCE_FRACTION)
            return new Foot(range/2-stride*p,0,true);
        double u=(p-STANCE_FRACTION)/(1-STANCE_FRACTION);
        double u2=u*u,u3=u2*u;
        double a=-range/2,b=range/2,tangent=-stride*(1-STANCE_FRACTION);
        double x=(2*u3-3*u2+1)*a+(u3-2*u2+u)*tangent+(-2*u3+3*u2)*b+(u3-u2)*tangent;
        double lift=MAX_LIFT*16*u2*(1-u)*(1-u);
        return new Foot(x,lift,false);
    }
}
