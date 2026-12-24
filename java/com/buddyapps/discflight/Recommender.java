package com.buddyapps.discflight;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Pure-Java, explainable disc suggestions based on gaps in the bag at the player's arm speed. */
public final class Recommender {
    private Recommender() {}

    public static final class Item {
        public final String id;
        public final String label;
        public final FlightModel.Spec spec;
        public Item(String id,String label,FlightModel.Spec spec) { this.id=id;this.label=label;this.spec=spec; }
    }

    public static final class Suggestion {
        public final Item item;
        public final double score;
        public final int carryFeet,finishFeet;
        public final String reason;
        Suggestion(Item item,double score,int carryFeet,int finishFeet,String reason) {
            this.item=item;this.score=score;this.carryFeet=carryFeet;this.finishFeet=finishFeet;this.reason=reason;
        }
    }

    // Distance between two flights: 35 ft of carry or 10 ft of lateral finish each count as 1.0.
    private static double gap(int carryA,int finishA,int carryB,int finishB) {
        double dc=(carryA-carryB)/35.0,dl=(finishA-finishB)/10.0;
        return Math.sqrt(dc*dc+dl*dl);
    }

    public static List<Suggestion> recommend(List<Item> catalog,List<Item> bag,Set<String> owned,
                                             Set<String> liked,Set<String> hidden,
                                             int mph,double airFactor,int limit) {
        int n=bag.size();
        int[] bagCarry=new int[n],bagFinish=new int[n];
        for(int i=0;i<n;i++) {
            bagCarry[i]=FlightModel.estimateFeet(bag.get(i).spec,mph,airFactor);
            bagFinish[i]=FlightModel.estimateLateralFeet(bag.get(i).spec,mph);
        }
        ArrayList<Item> likedItems=new ArrayList<>(),hiddenItems=new ArrayList<>();
        for(Item c:catalog) {
            if(liked.contains(c.id))likedItems.add(c);
            if(hidden.contains(c.id))hiddenItems.add(c);
        }
        ArrayList<Suggestion> pool=new ArrayList<>();
        for(Item c:catalog) {
            if(owned.contains(c.id)||hidden.contains(c.id))continue;
            int carry=FlightModel.estimateFeet(c.spec,mph,airFactor);
            int finish=FlightModel.estimateLateralFeet(c.spec,mph);
            double nearest=Double.MAX_VALUE;
            int nearestIndex=-1;
            for(int i=0;i<n;i++) {
                double g=gap(carry,finish,bagCarry[i],bagFinish[i]);
                if(g<nearest){nearest=g;nearestIndex=i;}
            }
            double gapScore=n==0?1.0:Math.min(1.0,nearest/2.0);
            // A disc that is too fast for the arm falls short and flies unstably.
            double power=FlightModel.armSpeedRatio(c.spec,mph);
            double reach=Math.max(0,Math.min(1,(power-.6)/.3));
            double taste=0;
            for(Item l:likedItems)
                if(gap(carry,finish,FlightModel.estimateFeet(l.spec,mph,airFactor),FlightModel.estimateLateralFeet(l.spec,mph))<1.0)taste+=.5;
            for(Item h:hiddenItems)
                if(gap(carry,finish,FlightModel.estimateFeet(h.spec,mph,airFactor),FlightModel.estimateLateralFeet(h.spec,mph))<1.0)taste-=.5;
            taste=Math.max(-1,Math.min(1,taste));
            double score=100*(.65*gapScore+.25*reach+.10*(taste+1)/2);
            if(nearest<.5)score*=.5;
            String reason;
            if(nearestIndex<0)reason="Gives your bag a starting point, about "+carry+" ft for you.";
            else if(nearest<.8)reason="Flies a lot like your "+bag.get(nearestIndex).label+", so it would mostly overlap.";
            else if(carry>bagCarry[nearestIndex]+10)reason="Fills a distance gap: about "+carry+" ft, past your "+bag.get(nearestIndex).label+" ("+bagCarry[nearestIndex]+" ft).";
            else if(carry<bagCarry[nearestIndex]-10)reason="Fills a shorter gap: about "+carry+" ft, under your "+bag.get(nearestIndex).label+" ("+bagCarry[nearestIndex]+" ft).";
            else reason="Different shape from your "+bag.get(nearestIndex).label+" at a similar "+carry+" ft.";
            if(reach<.4)reason+=" Fast for your arm speed, so expect it to fall short.";
            if(taste>=.5)reason+=" Similar to discs you liked.";
            pool.add(new Suggestion(c,score,carry,finish,reason));
        }
        pool.sort((a,b)->Double.compare(b.score,a.score));
        // Pick greedily and skip near-duplicates of what is already picked, so the list varies.
        ArrayList<Suggestion> picked=new ArrayList<>();
        HashSet<String> seen=new HashSet<>();
        for(Suggestion s:pool) {
            if(picked.size()>=limit)break;
            boolean duplicate=false;
            for(Suggestion p:picked)
                if(gap(s.carryFeet,s.finishFeet,p.carryFeet,p.finishFeet)<.6){duplicate=true;break;}
            if(!duplicate&&seen.add(s.item.id))picked.add(s);
        }
        return picked;
    }
}
