import com.buddyapps.discflight.FlightModel;
import com.buddyapps.discflight.FlightModel.Spec;
import com.buddyapps.discflight.Recommender;
import com.buddyapps.discflight.ThrowMeasure;
import java.util.*;

/** Run: see test/run.sh. Plain JVM checks of the flight model; no Android needed. */
public class FlightModelTest {
    static int failures=0;

    static void check(String name,boolean ok) {
        System.out.println((ok?"PASS ":"FAIL ")+name);
        if(!ok)failures++;
    }

    static Spec disc(double speed,double glide,double turn,double fade) { return new Spec(175,speed,glide,turn,fade,0); }

    public static void main(String[] a) {
        double air=FlightModel.airDensityFactor(750);
        Spec driver=disc(12,5,-1,3),mid=disc(5,5,-1,1),putter=disc(2,3,0,2);
        int mph=60;
        int d=FlightModel.estimateFeet(driver,mph,air),m=FlightModel.estimateFeet(mid,mph,air),p=FlightModel.estimateFeet(putter,mph,air);
        System.out.println("60 mph: driver "+d+" ft, mid "+m+" ft, putter "+p+" ft");
        check("faster discs fly farther at the same arm speed",d>m&&m>p);
        check("carry rises with arm speed",FlightModel.estimateFeet(driver,70,air)>FlightModel.estimateFeet(driver,50,air));
        int mid47=FlightModel.estimateFeet(mid,47,air);
        System.out.println("47 mph midrange "+mid47+" ft");
        check("midrange at a 285 ft driver speed is 210-250 ft",mid47>=210&&mid47<=250);
        check("higher elevation adds carry",FlightModel.estimateFeet(driver,mph,FlightModel.airDensityFactor(5000))>d);
        int speed=FlightModel.armSpeedForDriverFeet(285,air);
        System.out.println("285 ft driver -> "+speed+" mph");
        check("arm speed inversion round-trips within 1 ft/mph step",
            Math.abs(FlightModel.estimateFeet(FlightModel.referenceDriver(),speed,air)-285)<=8);
        check("hyzer release is shorter than flat",FlightModel.releaseFeet(driver,mph,1f,air)<d);
        float[][] path=FlightModel.flightPoints(disc(7,5,-1,2),mph,false,0f,air,1f,450f);
        check("path starts at origin",path[0][0]==0&&path[0][1]==0);
        check("path moves forward monotonically",path[90][1]>path[45][1]&&path[45][1]>0);
        float[][] left=FlightModel.flightPoints(disc(7,5,-1,2),mph,true,0f,air,1f,450f);
        check("left hand mirrors right hand",Math.abs(path[90][0]+left[90][0])<1e-3);
        float[][] over=FlightModel.flightPoints(disc(9,4,0,4),mph,false,0f,air,1f,450f);
        check("overstable disc finishes left for a righty",over[90][0]<0);
        recommenderChecks(air);
        System.out.println(failures==0?"ALL PASSED":failures+" FAILED");
        System.exit(failures==0?0:1);
    }

    static Recommender.Item item(String id,double speed,double glide,double turn,double fade) {
        return new Recommender.Item(id,id,disc(speed,glide,turn,fade));
    }

    static void recommenderChecks(double air) {
        List<Recommender.Item> catalog=Arrays.asList(
            item("mid-a",5,5,-1,1),item("mid-b",5,5,-1,1.5),item("fairway",9,5,-2,2),
            item("driver",13,5,-1,4),item("putter",2,3,0,2),item("owned",12,5,-1,3));
        List<Recommender.Item> bag=Arrays.asList(item("owned",12,5,-1,3));
        Set<String> owned=new HashSet<>(Arrays.asList("owned"));
        List<Recommender.Suggestion> r=Recommender.recommend(catalog,bag,owned,new HashSet<String>(),new HashSet<String>(),47,air,5);
        for(Recommender.Suggestion s:r)System.out.println(" suggest "+s.item.id+" "+Math.round(s.score)+" "+s.carryFeet+"ft: "+s.reason);
        boolean hasOwned=false;for(Recommender.Suggestion s:r)if(s.item.id.equals("owned"))hasOwned=true;
        check("never suggests an owned disc",!hasOwned);
        check("does not list two near-identical midranges",r.stream().filter(s->s.item.id.startsWith("mid")).count()<=1);
        Set<String> hidden=new HashSet<>(Arrays.asList(r.get(0).item.id));
        List<Recommender.Suggestion> r2=Recommender.recommend(catalog,bag,owned,new HashSet<String>(),hidden,47,air,5);
        check("hidden discs are not suggested",r2.stream().noneMatch(s->s.item.id.equals(r.get(0).item.id)));

        // GPS throw measurement
        java.util.List<ThrowMeasure.Fix> fs=new ArrayList<>();
        for(int i=0;i<7;i++)fs.add(new ThrowMeasure.Fix(41.6820+i*1e-7,-85.9767,4+i%3));
        fs.add(new ThrowMeasure.Fix(41.6900,-85.9000,40)); // wild outlier
        ThrowMeasure.Mark start=ThrowMeasure.markFromFixes(fs);
        ThrowMeasure.Mark land=ThrowMeasure.markFromFixes(java.util.Arrays.asList(new ThrowMeasure.Fix(41.6820+91.44/111195.0,-85.9767,5)));
        double ft=ThrowMeasure.distanceFeet(start,land);
        check("30 yd north reads about 300 ft despite an outlier fix",Math.abs(ft-300)<3);
        check("uncertainty combines both ends",Math.abs(ThrowMeasure.uncertaintyFeet(start,land)-Math.sqrt(16+25)*3.28084)<2);
        check("too few throws never calibrate",ThrowMeasure.typicalRatio(Arrays.asList(1.2,1.2))==0);
        check("ratio is the median, clamped",Math.abs(ThrowMeasure.typicalRatio(Arrays.asList(.9,.95,3.0))-.95)<1e-9&&ThrowMeasure.typicalRatio(Arrays.asList(5.0,6.0,7.0))==1.5);
        check("noisy or short throws are not used",!ThrowMeasure.usableForCalibration(12,300,40)&&!ThrowMeasure.usableForCalibration(5,200,5)&&ThrowMeasure.usableForCalibration(12,300,10));
    }
}
