package com.buddyapps.discflight;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Pure-Java helpers for measuring a throw from two GPS marks and calibrating from saved throws. No Android or location-service dependency. */
public final class ThrowMeasure {
    private ThrowMeasure() {}

    public static final double METERS_TO_FEET=3.28084;
    public static final double GOOD_ACCURACY_M=8;      // a reading this good counts toward the burst
    public static final double MAX_USABLE_ERROR_FT=25; // measured throws noisier than this are saved but not used to calibrate
    public static final int MIN_THROWS_TO_CALIBRATE=3;

    public static final class Fix {
        public final double lat,lon,accuracyM;
        public Fix(double lat,double lon,double accuracyM) { this.lat=lat;this.lon=lon;this.accuracyM=accuracyM; }
    }

    /** A mark made from a short burst of readings: median position and an accuracy estimate. */
    public static final class Mark {
        public final double lat,lon,accuracyM;
        public final int readings;
        Mark(double lat,double lon,double accuracyM,int readings) { this.lat=lat;this.lon=lon;this.accuracyM=accuracyM;this.readings=readings; }
    }

    /** Keeps the better half of the readings (by reported accuracy) and takes the median position, which ignores outliers. Null if there are no readings. */
    public static Mark markFromFixes(List<Fix> fixes) {
        if(fixes==null||fixes.isEmpty())return null;
        List<Fix> sorted=new ArrayList<>(fixes);
        Collections.sort(sorted,(a,b)->Double.compare(a.accuracyM,b.accuracyM));
        List<Fix> best=sorted.subList(0,Math.max(1,(sorted.size()+1)/2));
        List<Double> lats=new ArrayList<>(),lons=new ArrayList<>(),accs=new ArrayList<>();
        for(Fix f:best){lats.add(f.lat);lons.add(f.lon);accs.add(f.accuracyM);}
        return new Mark(median(lats),median(lons),median(accs),fixes.size());
    }

    public static double distanceFeet(Mark a,Mark b) { return haversineMeters(a.lat,a.lon,b.lat,b.lon)*METERS_TO_FEET; }

    /** Both ends add error, so the distance error is the two accuracies combined. */
    public static double uncertaintyFeet(Mark a,Mark b) { return Math.sqrt(a.accuracyM*a.accuracyM+b.accuracyM*b.accuracyM)*METERS_TO_FEET; }

    public static double haversineMeters(double lat1,double lon1,double lat2,double lon2) {
        double r=6371008.8,p1=Math.toRadians(lat1),p2=Math.toRadians(lat2);
        double dp=p2-p1,dl=Math.toRadians(lon2-lon1);
        double h=Math.sin(dp/2)*Math.sin(dp/2)+Math.cos(p1)*Math.cos(p2)*Math.sin(dl/2)*Math.sin(dl/2);
        return 2*r*Math.asin(Math.min(1,Math.sqrt(h)));
    }

    public static double median(List<Double> values) {
        List<Double> s=new ArrayList<>(values);
        Collections.sort(s);
        int n=s.size();
        if(n==0)return 0;
        return n%2==1?s.get(n/2):(s.get(n/2-1)+s.get(n/2))/2;
    }

    /** A throw can calibrate the profile when it is a distance-driver throw, long enough to measure, and its error is small. */
    public static boolean usableForCalibration(double discSpeed,double measuredFeet,double uncertaintyFeet) {
        return discSpeed>=9&&measuredFeet>=100&&uncertaintyFeet<=MAX_USABLE_ERROR_FT;
    }

    /** Typical measured/predicted ratio for driver throws, kept within a sane range; 0 when there are too few throws. */
    public static double typicalRatio(List<Double> ratios) {
        if(ratios.size()<MIN_THROWS_TO_CALIBRATE)return 0;
        return Math.max(.6,Math.min(1.5,median(ratios)));
    }
}
