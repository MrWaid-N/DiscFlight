package com.buddyapps.discflight;

/** Pure-Java flight model: no Android classes, so it can be run and tested on any JVM. */
public final class FlightModel {
    private FlightModel() {}

    public static final float DEFAULT_ELEVATION_FT=750f;
    public static final int PATH_STEPS=90;

    /** The disc properties the model needs. */
    public static final class Spec {
        public final double weight,speed,glide,turn,fade;
        public final int stability;
        public Spec(double weight,double speed,double glide,double turn,double fade,int stability) {
            this.weight=weight;this.speed=speed;this.glide=glide;this.turn=turn;this.fade=fade;this.stability=stability;
        }
        // Very understable ratings are rarely seen in real flights: -5 turn typically flies like -3 with more fade.
        public double fieldTurn() { return turn>=-2.5?turn:-2.5+(turn+2.5)*.45; }
        public double fieldFade() { return fade+(turn<=-4?1:turn<=-3?.5:0); }
        public double effectiveTurn() { return Math.max(-5,Math.min(1,fieldTurn()+(stability<0?stability:0))); }
        public double effectiveFade() { return Math.max(0,fieldFade()+(stability>0?1.0:stability*.5)); }
    }

    public static Spec referenceDriver() { return new Spec(175,12,5,-1,3,0); }

    // Reference points (mph, ft) for a distance driver on flat ground. About 7.2 ft per mph from 45 to 70 mph (published release-speed study),
    // 48-52 mph for 300-320 ft recreational drives, and steeper gains (15-20 ft per mph) at touring-pro speeds of 75-85 mph.
    public static final double[][] DRIVER_CARRY={{20,94},{30,166},{40,238},{45,274},{50,310},{55,346},{60,382},{65,418},{70,454},{75,530},{80,625},{85,720}};

    public static double driverCarry(double mph) {
        if(mph<=DRIVER_CARRY[0][0])return DRIVER_CARRY[0][1]*mph/DRIVER_CARRY[0][0];
        for(int i=1;i<DRIVER_CARRY.length;i++) {
            if(mph<=DRIVER_CARRY[i][0]) {
                double t=(mph-DRIVER_CARRY[i-1][0])/(DRIVER_CARRY[i][0]-DRIVER_CARRY[i-1][0]);
                return DRIVER_CARRY[i-1][1]+t*(DRIVER_CARRY[i][1]-DRIVER_CARRY[i-1][1]);
            }
        }
        double[] last=DRIVER_CARRY[DRIVER_CARRY.length-1];
        return last[1]+(mph-last[0])*19.0;
    }

    // Share of a distance driver's carry that a disc of this speed reaches at the same arm speed.
    public static double speedCarryFactor(double speed) {
        double[] f={.40,.50,.58,.68,.78,.84,.89,.92,.95,.97,.99,1.0,1.02,1.04};
        double x=Math.max(1,Math.min(14,speed))-1;
        int i=(int)Math.floor(x);
        if(i>=f.length-1)return f[f.length-1];
        return f[i]+(f[i+1]-f[i])*(x-i);
    }

    public static double airDensityFactor(double elevationFt) {
        return 1+.015*(elevationFt-DEFAULT_ELEVATION_FT)/1000.0;
    }

    // Carry for a distance driver at this arm speed; other discs get a share of it by speed, glide and stability.
    public static int estimateFeet(Spec d,int mph,double airFactor) {
        double driver=driverCarry(mph);
        double shape=1+.012*(d.glide-5)-.015*(d.effectiveFade()-3)+.01*(-d.effectiveTurn()-1);
        shape=Math.max(.85,Math.min(1.12,shape));
        double weightEffect=Math.max(.90,Math.min(1.02,1.05-d.weight/3500.0));
        int feet=(int)Math.round(driver*speedCarryFactor(d.speed)*shape*weightEffect*airFactor);
        return Math.max(55,feet);
    }

    // The arm speed at which a typical distance driver carries the given distance.
    public static int armSpeedForDriverFeet(double feet,double airFactor) {
        Spec ref=referenceDriver();
        int best=20;double bestDiff=Double.MAX_VALUE;
        for(int mph=20;mph<=90;mph++) {
            double diff=Math.abs(estimateFeet(ref,mph,airFactor)-feet);
            if(diff<bestDiff){bestDiff=diff;best=mph;}
        }
        return best;
    }

    // Turn and fade behaviour is tuned on a scale where a 12-speed driver reaches about 303 ft at 63 mph.
    public static double armSpeedRatio(Spec disc,int mph) {
        double effectiveMph=63*Math.pow(Math.max(1,driverCarry(mph))/303.5,1/1.18);
        double recommendedMph=disc.speed*3+27;
        return Math.max(.20,Math.min(1.35,effectiveMph/recommendedMph));
    }

    // Under-powered throws lose speed early and fade harder; overpowered throws hold the line a little longer.
    public static double fadeFactor(double power) {
        return power<1?Math.min(1.5,1+(1-power)*.9):Math.max(.78,1-(power-1)*.6);
    }

    // Lateral finish in feet (positive = turn side, negative = fade side) for a right-handed backhand.
    public static int estimateLateralFeet(Spec d,int mph) {
        double power=armSpeedRatio(d,mph);
        double turnFeet=-d.effectiveTurn()*Math.pow(power,1.2)*8.5;
        double fadeFeet=d.effectiveFade()*fadeFactor(power)*11;
        return (int)Math.round(turnFeet-fadeFeet);
    }

    public static float understableness(Spec d) {
        if(d.stability<0||(d.turn<=-2&&d.fade<=2))return 1f;
        if(d.turn<=-1&&d.fade<=2)return .5f;
        return 0f;
    }

    // Release angle: hyzer > 0 (edge of the disc down on the fade side), anhyzer < 0, range -1..1.
    public static int releaseFeet(Spec disc,int mph,float hyzer,double airFactor) {
        int base=estimateFeet(disc,mph,airFactor);
        if(hyzer>=0)return Math.round(base*(1-.06f*hyzer));
        float a=-hyzer;
        return Math.round(base*(1-a*(.08f+.30f*understableness(disc))));
    }

    // 0 before `from`, 1 after `to`, eased so slope is continuous (straight, then turn, then fade).
    public static float smoothRamp(float t,float from,float to,float power) {
        float u=Math.max(0f,Math.min(1f,(t-from)/(to-from)));
        return power<=1f?u*u*(3f-2f*u):(float)Math.pow(u,power);
    }

    /**
     * Top-down path as {dx, forward} offsets from the release point, in the same units as
     * feetScale (units per foot). heightUnits is the space available for the longest throw.
     * dx is positive to the right; forward is positive away from the thrower.
     */
    public static float[][] flightPoints(Spec disc,int mph,boolean leftHanded,float hyzer,double airFactor,
                                  float feetScale,float heightUnits) {
        int feet=releaseFeet(disc,mph,hyzer,airFactor);
        float hz=Math.max(0f,hyzer),an=Math.max(0f,-hyzer),u=understableness(disc);
        float normalized=Math.min(.96f,feet/450f);
        float travel=heightUnits*normalized;
        double power=armSpeedRatio(disc,mph);
        float handDirection=leftHanded?-1f:1f;
        float turnMul=Math.max(.05f,1f-.8f*hz+.55f*an);
        float fadeMul=Math.max(.1f,1f+.35f*hz-an*(.35f+.4f*u));
        float turnOffset=(float)(-disc.effectiveTurn()*Math.pow(power,1.2)*8.5)*feetScale*handDirection*turnMul;
        float fadeOffset=(float)(-disc.effectiveFade()*fadeFactor(power)*11)*feetScale*handDirection*fadeMul;
        float pull=-handDirection*hyzer*20f*feetScale;
        float lateralScale=Math.min(1f,travel*.38f/(Math.abs(turnOffset)+Math.abs(fadeOffset)+Math.abs(pull)));
        turnOffset*=lateralScale;
        fadeOffset*=lateralScale;
        pull*=lateralScale;
        float fadeStart=.45f-.09f*disc.stability+.12f*an*u;
        float[][] points=new float[PATH_STEPS+1][2];
        for(int i=1;i<=PATH_STEPS;i++) {
            float t=i/(float)PATH_STEPS;
            points[i][0]=turnOffset*smoothRamp(t,.12f,.62f-.07f*disc.stability,1f)
                +fadeOffset*smoothRamp(t,fadeStart,1f,2.2f)
                +pull*smoothRamp(t,.02f,.6f,1f);
            points[i][1]=travel*(t-.1f*t*t*t)/.9f;
        }
        return points;
    }
}
