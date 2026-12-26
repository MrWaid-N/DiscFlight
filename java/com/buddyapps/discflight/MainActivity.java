package com.buddyapps.discflight;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.SearchView;
import android.view.MotionEvent;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {
    private static final String PREFS = "discflight";
    private static final String CRASH_FILE = "last_crash.txt";
    private static final String PROFILE_PREFIX = "DISCFLIGHT_PROFILE_V1\n";
    private static boolean crashHandlerInstalled;
    private int BG;
    private int SURFACE;
    private int INK;
    private int MUTED;
    private int SOFT;
    private int GRID;
    private int CENTER_LINE;
    private int MINOR_LINE;
    private SharedPreferences prefs;
    private LinearLayout root, content, nav;
    private ArrayList<Disc> discs = new ArrayList<>();
    private ArrayList<Bag> bags = new ArrayList<>();
    private ArrayList<FriendProfile> friends = new ArrayList<>();
    private String currentBag = "Main Bag";
    private String page = "flight";
    private ArrayList<String> comparisonKeys = new ArrayList<>();
    private boolean compareAll = false;
    private String selectedDiscKey=null;
    private static final float DEFAULT_ELEVATION_FT=750f;
    private boolean leftHanded = false;
    private float releaseSlide = 0f;
    private String focusDiscKey = null;
    private int primary;
    private int primaryText;
    private String appearance = "light";

    private static class FriendBag {
        String name;
        ArrayList<Disc> discs=new ArrayList<>();
        FriendBag(String name) { this.name=name; }
    }

    private static class FriendProfile {
        String username,name;
        double averageFeet,bestFeet;
        int armSpeedMph;
        ArrayList<String> bags;
        ArrayList<FriendBag> bagData=new ArrayList<>();
        long updatedAt;
        FriendProfile(String username,String name,double averageFeet,double bestFeet,int armSpeedMph,
                      ArrayList<String> bags) {
            this.username=username;this.name=name;this.averageFeet=averageFeet;
            this.bestFeet=bestFeet;this.armSpeedMph=armSpeedMph;this.bags=bags;
        }
    }

    private static class Disc {
        String brand, name, plastic, color;
        double weight;
        double speed;
        double glide;
        double turn, fade;
        int stability;
        Disc(String brand, String name, String plastic, String color, double weight,
             double speed, double glide, double turn, double fade) {
            this.brand=brand; this.name=name; this.plastic=plastic; this.color=color;
            this.weight=weight; this.speed=speed; this.glide=glide; this.turn=turn; this.fade=fade;
        }
        FlightModel.Spec spec() { return new FlightModel.Spec(weight,speed,glide,turn,fade,stability); }
        String key() {
            return brand+"|"+name+"|"+plastic+"|"+color+"|"+weight+"|"+
                formatFlightValue(speed)+"|"+formatFlightValue(glide)+"|"+turn+"|"+fade+
                (stability==0?"":"|s"+stability);
        }
        // Stability notch for this plastic: -1 understable, 0 as rated, +1 overstable.
        // Very understable ratings are rarely seen in real flights: -5 turn typically flies like -3 with more fade.
        double fieldTurn() { return turn>=-2.5?turn:-2.5+(turn+2.5)*.45; }
        double fieldFade() { return fade+(turn<=-4?1:turn<=-3?.5:0); }
        boolean ratingAdjusted() { return turn<=-3; }
        // Overstable never adds counter-turn: it keeps the disc's turn and only strengthens (and starts earlier) the fade.
        double effectiveTurn() { return Math.max(-5,Math.min(1,fieldTurn()+(stability<0?stability:0))); }
        double effectiveFade() { return Math.max(0,fieldFade()+(stability>0?1.0:stability*.5)); }
        String stabilityShort() { return stability<0?"US":stability>0?"OS":"S"; }
        String stabilityLabel() {
            return stability<0?"Understable":stability>0?"Overstable":"Neutral";
        }
        String flightNumbers() {
            return formatFlightValue(speed)+" / "+formatFlightValue(glide)+" / "+
                formatFlightValue(turn)+" / "+formatFlightValue(fade);
        }
    }

    private double parseRequiredDecimal(String value,double min,double max,String label,EditText field) {
        try {
            double n=Double.parseDouble(value.trim());
            if(Double.isNaN(n)||Double.isInfinite(n)||n<min||n>max) {
                toast(label+" must be between "+formatFlightValue(min)+" and "+formatFlightValue(max)+".");
                field.requestFocus();
                return Double.NaN;
            }
            return n;
        } catch(NumberFormatException e) {
            toast("Enter "+label.toLowerCase()+".");
            field.requestFocus();
            return Double.NaN;
        }
    }

    private static String formatFlightValue(double value) {
        return value==Math.rint(value)?Long.toString((long)value):Double.toString(value);
    }

    private String catalogPlastics(String brand,String name,String declared) {
        String key=(brand+" "+name).toLowerCase(java.util.Locale.ROOT);
        switch(key) {
            case "innova destroyer": return "DX,Pro,Star,Champion,GStar,Star Halo,Blizzard Champion,Metal Flake,Proto Glow Champion";
            case "innova leopard": return "DX,Pro,Star,Champion";
            case "innova roadrunner": return "Star,Champion,GStar,Halo Star,Glow Champion";
            case "innova teebird": return "DX,Star,Champion,GStar,Halo Star,Metal Flake";
            case "innova firebird": return "DX,Star,Champion,GStar,Halo Star";
            case "innova roc": return "DX,Pro,Star,Proto Glow,KC Pro";
            case "innova mako3": return "DX,Star,Champion,GStar,Halo Star,Proto Glow,Glow Champion,XT";
            case "innova aviar": return "DX,Pro,Star,Champion,GStar,Halo Star,XT,Yeti Pro,R-Pro";
            case "innova shryke": return "Pro,Star,Champion,GStar,Halo Star,Proto Glow,Glow Champion";
            case "innova lynx": return "DX,Champion,Proto Glow,Glow Champion";
            case "innova rollo": return "DX,Star,Champion,Proto Glow,Glow Champion";
            case "innova jay": return "DX,Star,Champion";
            case "innova gorgon": return "Pro,Star,Champion,GStar,Halo Star";
            case "innova racer": return "Star,GStar";
            case "innova charger": return "Star,Champion,GStar,Proto Glow,Glow Champion";
            case "innova hawkeye": return "Star,Champion,GStar";
            case "innova valkyrie": return "DX,Pro,Star,Champion,GStar,Halo Star,Proto Glow,Glow Champion";
            case "innova sidewinder": return "Star,Champion,GStar";
            case "innova eagle": return "DX,Star,Champion";
            case "innova thunderbird": return "Pro,Star,Champion,GStar,Halo Star,Metal Flake";
            case "innova colossus": return "Star,Champion,GStar";
            case "innova tern": return "Pro,Star,Champion,GStar,Halo Star,Proto Glow,Glow Champion";
            case "innova katana": return "DX,Pro,Star,Champion,GStar,Metal Flake,Glow Champion";
            case "innova leopard3": return "Star,Champion,GStar,Proto Glow,Glow Champion";
            case "innova tl3": return "DX,Star,Champion,GStar,Halo Star,Proto Glow,Glow Champion";
            case "innova aviar3": return "DX,Star,XT";
            case "innova pig": return "Pro,R-Pro";
            case "innova roc3": return "DX,Star,Champion,GStar,Halo Star,Metal Flake";
            case "innova gator": return "DX,Star,Metal Flake";
            case "innova manta": return "DX,Star,Champion";
            case "innova dart": return "DX,Pro,Star,Champion,GStar,XT,R-Pro";
            case "innova nova": return "XT";
            case "mvp inertia": return "Neutron,Proton,Plasma,Fission";
            case "mvp tesla": return "Neutron,Cosmic Neutron,Proton,Plasma,Eclipse,Fission";
            case "mvp wave": return "Neutron,Cosmic Neutron,Proton,Plasma,Eclipse,Fission";
            case "mvp deflector": return "Neutron,Proton,Eclipse";
            case "mvp dimension": return "Neutron,Plasma,Fission";
            case "mvp control": return "Neutron,Eclipse";
            case "mvp beam": return "Fission";
            case "mvp mass": return "Neutron";
            case "mvp stasis": return "Neutron";
            case "mvp servo": return "Neutron,Cosmic Neutron,Proton,Plasma,Eclipse,Fission";
            case "mvp resistor": return "Neutron,Proton,Eclipse";
            case "mvp inspire": return "Neutron,Proton";
            case "mvp relay": return "Neutron,Cosmic Neutron";
            case "mvp crave": return "Eclipse,Neutron,Cosmic Neutron,Proton,Plasma,Fission";
            case "mvp volt": return "Neutron,Cosmic Neutron,Proton,Plasma,Fission,Electron";
            case "mvp photon": return "Neutron,Cosmic Neutron,Proton,Plasma,Eclipse,Fission";
            case "mvp octane": return "Neutron,Proton,Plasma,Fission";
            case "mvp trail": return "Neutron,Proton,Fission";
            case "mvp detour": return "Neutron,Eclipse";
            case "mvp uplink": return "Neutron,Eclipse";
            case "mvp nomad": return "Plasma,R2,Electron";
            case "mvp atom": return "Electron,Neutron,Plasma";
            case "mvp impulse": return "Neutron,Proton,Eclipse,Fission";
            case "axiom virus": return "Neutron,Cosmic Neutron,Proton,Plasma,Eclipse,Fission";
            case "axiom hex": return "Eclipse,Neutron,Cosmic Neutron,Proton,Plasma,Fission";
            case "axiom envy": return "Eclipse,Neutron,Cosmic Neutron,Proton,Plasma,Prism, Fission,Electron";
            case "axiom insanity": return "R2,Neutron,Cosmic Neutron,Proton,Plasma,Prism,Eclipse,Fission";
            case "axiom fireball": return "Neutron,Proton,Plasma,Eclipse,Fission";
            case "axiom rhythm": return "Neutron,Cosmic Neutron,Proton,Plasma,Eclipse,Fission";
            case "axiom proxy": return "R2,Eclipse,Neutron,Proton,Plasma,Fission,Electron,Cosmic Neutron";
            case "axiom paradox": return "R2,Neutron";
            case "axiom pitch": return "R2,Neutron,Eclipse";
            case "axiom tempo": return "Neutron,Proton,Eclipse,Electron,Cosmic Neutron";
            case "axiom balance": return "Neutron";
            case "axiom bokeh": return "Neutron";
            case "axiom aspect": return "Eclipse";
            case "axiom pixel": return "Eclipse,Electron,Cosmic Neutron";
            case "axiom time-lapse": return "Neutron,Fission";
            case "axiom mayhem": return "Neutron,Proton,Plasma,Fission";
            case "axiom pyro": return "Neutron,Proton,Prism Proton,Prism Plasma,Fission";
            case "streamline lift": return "Neutron,Cosmic Neutron,Proton,Eclipse";
            case "streamline trace": return "Neutron,Cosmic Neutron,Proton,Plasma";
            case "streamline jet": return "Neutron,Proton";
            case "streamline drift": return "Neutron,Cosmic Neutron,Proton";
            case "streamline flare": return "Neutron,Cosmic Neutron";
            case "streamline pilot": return "Neutron,Cosmic Neutron,Proton,Eclipse,Electron";
            case "streamline stadium": return "Electron";
            case "streamline runway": return "Neutron,Cosmic Neutron";
            case "streamline engine": return "Neutron";
            case "streamline boost": return "Proton";
            case "streamline shift": return "Cosmic Neutron,Proton,Plasma";
            case "streamline turbulence": return "Neutron";
            case "streamline ascend": return "Neutron";
            case "streamline echo": return "Neutron,Eclipse,Plasma";
            case "streamline stabilizer": return "Neutron,Cosmic Neutron,Electron";
            case "streamline autopilot": return "Electron";
            case "streamline range": return "Neutron,Cosmic Neutron,Proton,Eclipse";
            case "streamline parachute": return "Proton,Eclipse";
            default:
                String brandList=brandPlastics(brand);
                if(brandList.isEmpty())brandList=declared==null?"":declared;
                return brandList.trim().isEmpty()?"Unspecified":brandList;
        }
    }

    private String brandPlastics(String brand) {
        switch(brand.toLowerCase(java.util.Locale.ROOT)) {
            case "discmania": return "S-Line,Horizon S-Line,Glow S-Line,C-Line,Horizon C-Line,Glow C-Line,Neo,Horizon Neo,Glow Neo,Exo,Horizon Exo,Flex 1,Flex 2,Flex 3,Active Premium,Active Base,Vapor,Lux";
            case "innova": return "DX,Pro,Star,Champion,GStar,Star Halo,Glow Champion,Proto Glow,Metal Flake,Blizzard Champion,XT,R-Pro,KC Pro,Nexus";
            case "discraft": return "Z,ESP,Big Z,Jawbreaker,Elite Z,Titanium,Pro-D,Pro-D Glo,X,Cryztal,Cryztal FLX,Fuzion,Recycled ESP,UV Z,Glo,Swirly ESP,Z FLX,Z Lite,Z Glo";
            case "dynamic discs": return "Lucid,Lucid Air,Lucid Ice,Lucid Moonshine,Fuzion,Fuzion Ice,Prime,Classic,Classic Blend,Classic Soft,Classic Supreme,Emac,Moonshine,Biofuzion,Hybrid,Getaway";
            case "latitude 64": return "Opto,Opto Air,Opto Ice,Opto X,Gold,Gold Orbit,Zero Hard,Zero Medium,Zero Soft,Retro,Retro Burst,Moonshine,Grip,Frost,Royal Grand";
            case "westside": return "VIP,VIP Ice,VIP-X,Tournament,Origio,Origio Burst,BT Hard,BT Medium,BT Soft,Moonshine,Elasto";
            case "mvp": case "axiom": case "streamline": return "Neutron,Cosmic Neutron,Proton,Plasma,Eclipse,Fission,Electron,R2 Neutron,Total Eclipse,Prism Proton,Prism Plasma";
            case "prodigy": return "300,300 Soft,350G,400,400G,400 Glow,400 Spectrum,400 Glimmer,500,500 Spectrum,750,750G,750 Spectrum,200,Air Spectrum,ION,Flight Foam";
            case "hooligan": return "Primo,Primo Glow,Vision,Flux,Hard,Medium,Soft";
            case "lone star disc": case "lone star": return "Alpha,Bravo,Charlie,Victor,Delta,Glow";
            case "kastaplast": return "K1,K1 Soft,K1 Glow,K1 Hard,K2,K3,K3 Glow,Rubber? ,Tri Metallic".replace("Rubber? ,","");
            case "infinite discs": return "S-Blend,C-Blend,I-Blend,G-Blend,D-Blend,P-Blend,Metal Flake C-Blend,Proto Glow,Swirly";
            case "rpm discs": return "Atomic,Cosmic,Strata,Strata Glow,Magma,Ra,Wing";
            case "dga": return "ProLine,Signature Line,SP Line,Platinum,Stone,Blizzard,Swirl,Recycled";
            case "viking discs": return "Storm,Armor,Rune,Warrior,Ground,Valhalla";
            case "yikun": return "Tiger,Dragon,Kyoto,Glaze,Phoenix,Tapir";
            case "mint discs": return "Apex,Nocturnal,Alpha,Eternal,Sublime,Freshmint";
            default: return "";
        }
    }

    private String plasticCharacteristics(String brand,String plastic) {
        String maker=brand.toLowerCase(java.util.Locale.ROOT);
        String material=plastic.toLowerCase(java.util.Locale.ROOT);
        if(maker.contains("discmania")) {
            if(material.contains("metal flake"))
                return "Discmania notes Metal Flake C-Line can change flight by mold; no universal rating adjustment is published.";
            if(material.contains("c-line"))
                return "Discmania describes C-Line as its most durable and typically most stable blend, retaining its original flight longer.";
            if(material.contains("d-line"))
                return "Discmania says D-Line offers grip and cycles into different stabilities as it wears; wear changes flight over time.";
            if(material.contains("exo"))
                return "Exo is a baseline plastic; wear can change its flight over time. No universal numeric adjustment is published.";
            if(material.contains("s-line"))
                return "Discmania describes S-Line as grippy and durable, with flight changing less after impacts.";
        }
        if(maker.contains("innova")) {
            if(material.contains("champion"))
                return "Innova describes Champion as its highest-durability blend; its published material guide does not give a universal flight-number offset.";
            if(material.contains("star"))
                return "Innova describes Star as combining Champion-like durability with enhanced Pro-like grip; no universal flight-number offset is published.";
            if(material.equals("dx")||material.contains("dx "))
                return "Innova describes DX as a grippy, affordable blend; wear can change a disc's flight, but no universal numeric offset is published.";
            if(material.contains("pro"))
                return "Innova describes Pro as adding durability and a distinct feel; no universal flight-number offset is published.";
        }
        if(maker.contains("mvp")||maker.contains("axiom")||maker.contains("streamline")) {
            if(material.contains("electron"))
                return "MVP says Electron gains glide and a more neutral flight as it wears; the effect depends on wear and is not a fixed rating offset.";
            if(material.contains("eclipse"))
                return "MVP describes Eclipse as having an alternate flight to premium plastics; it does not publish one numeric adjustment for every mold.";
            if(material.contains("fission"))
                return "Fission is a lightweight-core blend; actual weight affects flight, so compare discs at their listed weights.";
            if(material.contains("proton")||material.contains("neutron")||material.contains("plasma"))
                return "MVP describes this as a durable premium blend; it does not publish a universal numeric flight adjustment by plastic.";
        }
        return "Flight numbers are the mold's published ratings. The manufacturer has not published a universal numeric adjustment for this plastic; weight, wear, and individual runs can still affect flight.";
    }

    private View discRow(String brand,String name,String plastic,String ratings,String color) {
        LinearLayout row=new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10),dp(5),dp(10),dp(5));
        DiscThumbnail thumbnail=new DiscThumbnail(this,name,color);
        row.addView(thumbnail,new LinearLayout.LayoutParams(dp(54),dp(40)));
        TextView label=new TextView(this);
        label.setText(brand+" "+name+"  "+ratings);
        label.setTextColor(INK);
        label.setTextSize(14);
        label.setSingleLine(true);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        label.setPadding(dp(10),0,0,0);
        row.addView(label,new LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1));
        row.setContentDescription(brand+" "+name+", "+plastic+", "+ratings);
        return row;
    }

    private static class Bag {
        String name;
        ArrayList<String> discKeys = new ArrayList<>();
        Bag(String name) { this.name=name; }
    }

    private static class CatalogDisc {
        String brand, name, plastics, color;
        double speed;
        double glide;
        double turn, fade;
        CatalogDisc(String brand,String name,String plastics,String color,
                    double speed,double glide,double turn,double fade){
            this.brand=brand;this.name=name;this.plastics=plastics;this.color=color;
            this.speed=speed;this.glide=glide;this.turn=turn;this.fade=fade;
        }
    }

    @Override public void onCreate(Bundle state) {
        SharedPreferences savedPrefs=getSharedPreferences(PREFS,Context.MODE_PRIVATE);
        appearance=savedPrefs.getString("appearance","light");
        setTheme("light".equals(appearance)
            ?android.R.style.Theme_Material_Light_NoActionBar
            :android.R.style.Theme_Material_NoActionBar);
        super.onCreate(state);
        prefs=savedPrefs;
        applyAppearanceColors();
        installCrashHandler();
        trackEvent("app_launch");
        primary=dynamicPrimary();
        primaryText=dynamicPrimaryText();
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(true);
        if (Build.VERSION.SDK_INT >= 29) {
            getWindow().setStatusBarContrastEnforced(false);
            getWindow().setNavigationBarContrastEnforced(false);
        }
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        if (Build.VERSION.SDK_INT >= 23) {
            getWindow().getDecorView().setSystemUiVisibility(
                "light".equals(appearance)
                    ?View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                    :0);
        }
        loadData();
        updateArmSpeedsFromDistances();
        leftHanded=prefs.getBoolean("leftHanded",false);
        if (bags.isEmpty()) bags.add(new Bag("Main Bag"));
        buildShell();
        showPage(state==null?"flight":state.getString("page","flight"));
        if(state==null)handleIncomingIntent(getIntent());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingIntent(intent);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("page",page);
        super.onSaveInstanceState(state);
    }

    private void applyAppearanceColors() {
        if ("amoled".equals(appearance)) {
            BG=Color.BLACK;
            SURFACE=Color.rgb(12,12,12);
            INK=Color.rgb(245,243,248);
            MUTED=Color.rgb(169,165,176);
            SOFT=Color.rgb(30,30,30);
            GRID=Color.rgb(50,50,50);
            CENTER_LINE=Color.rgb(82,82,82);
            MINOR_LINE=Color.rgb(27,27,27);
        } else if ("dark".equals(appearance)) {
            BG=Color.rgb(18,18,18);
            SURFACE=Color.rgb(30,30,30);
            INK=Color.rgb(245,243,248);
            MUTED=Color.rgb(177,172,184);
            SOFT=Color.rgb(48,44,55);
            GRID=Color.rgb(58,55,64);
            CENTER_LINE=Color.rgb(103,97,111);
            MINOR_LINE=Color.rgb(42,39,48);
        } else {
            BG=Color.rgb(246,243,249);
            SURFACE=Color.WHITE;
            INK=Color.rgb(34,30,42);
            MUTED=Color.rgb(99,94,106);
            SOFT=Color.rgb(239,234,244);
            GRID=Color.rgb(224,220,230);
            CENTER_LINE=Color.rgb(180,173,190);
            MINOR_LINE=Color.rgb(237,234,240);
        }
    }

    private int dynamicPrimary() {
        if (Build.VERSION.SDK_INT >= 31) {
            int id=getResources().getIdentifier("system_accent1_600","color","android");
            if (id!=0) {
                try { return getResources().getColor(id); } catch (Exception ignored) {}
            }
        }
        return Color.rgb(103,80,164);
    }

    private int dynamicPrimaryText() {
        if ("light".equals(appearance))return primary;
        if (Build.VERSION.SDK_INT >= 31) {
            int id=getResources().getIdentifier("system_accent1_200","color","android");
            if (id!=0) {
                try { return getResources().getColor(id); } catch (Exception ignored) {}
            }
        }
        return Color.rgb(208,188,255);
    }

    private void buildShell() {
        root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        LinearLayout header=new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(22),dp(40),dp(22),dp(10));
        LinearLayout brandBlock=new LinearLayout(this);
        brandBlock.setOrientation(LinearLayout.VERTICAL);
        TextView brand=new TextView(this);
        brand.setText("DiscFlight");
        brand.setTextColor(INK);
        brand.setTextSize(25);
        brand.setTypeface(null,1);
        brandBlock.addView(brand);
        TextView subtitle=new TextView(this);
        subtitle.setText("YOUR DISC GOLF TOOLKIT");
        subtitle.setTextColor(MUTED);
        subtitle.setTextSize(11);
        subtitle.setLetterSpacing(0.08f);
        brandBlock.addView(subtitle);
        header.addView(brandBlock,new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT,1));
        TextView appearanceControl=new TextView(this);
        appearanceControl.setText("Profile & settings");
        appearanceControl.setTextColor(primaryText);
        appearanceControl.setTextSize(12);
        appearanceControl.setGravity(Gravity.CENTER);
        appearanceControl.setPadding(dp(12),dp(9),dp(12),dp(9));
        appearanceControl.setBackground(round(SOFT,dp(22)));
        appearanceControl.setOnClickListener(v->showPage("profile"));
        header.addView(appearanceControl);
        root.addView(header);

        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(true);
        content=new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18),dp(8),dp(18),dp(24));
        scroll.addView(content);
        root.addView(scroll,new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,0,1));

        nav=new LinearLayout(this);
        nav.setGravity(Gravity.CENTER);
        nav.setPadding(dp(10),dp(7),dp(10),dp(20));
        nav.setBackgroundColor(SURFACE);
        root.addView(nav,new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(root);
        if (!splashShown) {
            splashShown=true;
            final SplashView splash=new SplashView(this);
            addContentView(splash,new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT));
            splash.start();
        }
    }

    private static boolean splashShown;

    private class SplashView extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path trail=new Path();
        private long begin;
        private boolean done;
        private static final float FLY=3000f,TOTAL=4600f,DIST=60f,F_LEN=0.95f;
        SplashView(Context c){super(c);setClickable(true);setOnClickListener(v->finish2());}
        void start(){begin=SystemClock.uptimeMillis();invalidate();}
        private void finish2(){
            if(done)return;done=true;
            animate().alpha(0).setDuration(250).withEndAction(()->{
                ViewParent par=getParent();if(par instanceof ViewGroup)((ViewGroup)par).removeView(this);
            }).start();
        }
        private float ease(float t){t=Math.max(0,Math.min(1,t));return t*t*(3-2*t);}
        private float splashX(float pr){
            if(pr<.5f)return 4.5f*ease(pr/.5f);
            float q=(pr-.5f)/.5f;return 4.5f*(1-q*q);
        }
        private float hitTime=-1;
        private void drawChains(Canvas c,float bx,float topY,float botY,float sc,float t,boolean dark){
            p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(dark?0xFFC3CCD5:0xFF59636E);
            float amp=hitTime>=0?(float)Math.exp(-(t-hitTime)/380f)*.32f:0;
            float lw=Math.max(dp(1)*.8f,.035f*sc);
            p.setStrokeWidth(lw);
            for(int i=0;i<12;i++){
                double ang=i*Math.PI*2/12;
                float tx=bx+(float)Math.cos(ang)*.8f*sc,bx2=bx+(float)Math.cos(ang)*.35f*sc;
                float side=(float)Math.cos(ang);
                int links=9;
                for(int k=0;k<links;k++){
                    float u=(k+.5f)/links;
                    float sway=hitTime>=0?(float)Math.sin((t-hitTime)/55f-u*3f+i)*amp*sc*(float)Math.sin(Math.PI*u)*(.5f+Math.abs(side)):0;
                    float cx=tx+(bx2-tx)*u+sway,cy=topY+(botY-topY)*u;
                    float u2=(k+1f)/links;
                    float sway2=hitTime>=0?(float)Math.sin((t-hitTime)/55f-u2*3f+i)*amp*sc*(float)Math.sin(Math.PI*u2)*(.5f+Math.abs(side)):0;
                    float nx=tx+(bx2-tx)*u2+sway2,ny=topY+(botY-topY)*u2;
                    float ang2=(float)Math.toDegrees(Math.atan2(ny-cy+0f,nx-cx))-90f;
                    float len=(float)Math.hypot(nx-cx,ny-cy)*.62f;
                    float wid=(k%2==0)?Math.max(len*.38f,dp(1)):Math.max(len*.12f,dp(1)*.4f);
                    c.save();c.translate(cx,cy);c.rotate(ang2);
                    c.drawOval(new android.graphics.RectF(-wid,-len,wid,len),p);
                    c.restore();
                }
            }
            p.setStrokeWidth(Math.max(dp(1),.07f*sc));
            float topC=topY;
            c.drawOval(new android.graphics.RectF(bx-.8f*sc,topC-.12f*sc,bx+.8f*sc,topC+.12f*sc),p);
            c.drawArc(new android.graphics.RectF(bx-.8f*sc,topC-.7f*sc,bx+.8f*sc,topC+.7f*sc),180,180,false,p);
            p.setStyle(Paint.Style.FILL);
        }
        private void drawDisc(Canvas c,float x,float y,float rx,float tilt,float t){
            float ry=rx*.30f;
            c.save();c.translate(x,y);c.rotate(tilt);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x33000000);
            c.drawOval(new android.graphics.RectF(-rx,-ry+rx*.12f,rx,ry+rx*.12f),p);
            p.setColor(primary);
            c.drawOval(new android.graphics.RectF(-rx,-ry,rx,ry),p);
            p.setColor(0x55FFFFFF);
            c.drawOval(new android.graphics.RectF(-rx*.72f,-ry*.72f,rx*.72f,ry*.72f),p);
            p.setColor(primary);
            c.drawOval(new android.graphics.RectF(-rx*.5f,-ry*.5f,rx*.5f,ry*.5f),p);
            p.setStyle(Paint.Style.STROKE);p.setColor(0x88FFFFFF);p.setStrokeWidth(Math.max(2,rx*.05f));
            float spin=(t/12f)%360;
            c.drawArc(new android.graphics.RectF(-rx*.9f,-ry*.9f,rx*.9f,ry*.9f),spin,50,false,p);
            p.setStyle(Paint.Style.FILL);
            c.restore();
        }
        @Override protected void onDraw(Canvas c){
            float w=getWidth(),h=getHeight();
            float t=SystemClock.uptimeMillis()-begin;
            boolean dark=!"light".equals(appearance);
            float pr=Math.min(1f,t/FLY);
            float camZ=(DIST-2.6f)*(0.55f*pr+0.45f*(1-(1-pr)*(1-pr)));
            float camX=splashX(pr);
            float camH=1.3f+4.7f*(1-(float)Math.exp(-6*pr))-3.6f*(float)Math.pow(Math.max(0,(pr-.6f)/.4f),2);
            float roll=-1.4f*(splashX(Math.min(1f,pr+.01f))-splashX(Math.max(0f,pr-.01f)))/.02f;
            float f=w*F_LEN;
            float horizon=h*(.60f-.14f*ease(pr/.5f)+.07f*ease((pr-.5f)/.5f));
            float discZ=Math.min(DIST-.05f,camZ+3.2f),discX=camX,discH=camH-.95f;
            boolean atChains=discZ>=DIST-.06f;
            if(atChains&&hitTime<0)hitTime=t;
            float sx0=0,sy0=0;
            if(hitTime>=0){
                float k=Math.max(0,1-(t-hitTime)/500f);
                sx0=(float)Math.sin(t/38f)*dp(4)*k;sy0=(float)Math.cos(t/31f)*dp(3)*k;
                discH=Math.max(1.05f,1.45f-.4f*ease((t-hitTime-120f)/420f));
                discX=camX*(1-ease((t-hitTime)/300f));
                roll*=Math.max(0,1-(t-hitTime)/300f);
            }
            if(t>FLY){camZ=DIST-2.6f;camX=0;camH=2.39f;roll=0;}
            c.save();
            c.translate(sx0,sy0);
            c.rotate(roll,w/2,h/2);
            p.setStyle(Paint.Style.FILL);
            int sky1=dark?0xFF0D1B2E:0xFF8EC9F0,sky2=dark?0xFF22405E:0xFFDCEEFA;
            float big=h*.6f;
            p.setColor(sky1);c.drawRect(-w,-big,2*w,horizon,p);
            p.setColor(sky2);c.drawRect(-w,horizon-h*.12f,2*w,horizon,p);
            p.setColor(dark?0xFF1B3B28:0xFF9ED08F);c.drawRect(-w,horizon,2*w,h+big,p);
            p.setColor(dark?0xFF2A5A3A:0xFFB9E3A8);
            Path fw=new Path();
            float nearD=.6f,farD=DIST+10-camZ;
            fw.moveTo(w/2+(-6f-camX)*f/nearD,horizon+camH*f/nearD);
            fw.lineTo(w/2+(-6f-camX)*f/farD,horizon+camH*f/farD);
            fw.lineTo(w/2+(6f-camX)*f/farD,horizon+camH*f/farD);
            fw.lineTo(w/2+(6f-camX)*f/nearD,horizon+camH*f/nearD);
            fw.close();c.drawPath(fw,p);
            float bd=DIST-camZ;
            float bsc=f/bd,bx=w/2+(0-camX)*bsc,base=horizon+camH*bsc;
            float topY=base-1.9f*bsc,botY=base-1.05f*bsc;
            p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(dark?0xFFB0BAC4:0xFF59636E);
            p.setStrokeWidth(Math.max(dp(1)*1.5f,.12f*bsc));
            c.drawLine(bx,base,bx,base-2.3f*bsc,p);
            p.setStyle(Paint.Style.FILL);p.setColor(primary);
            c.drawOval(new android.graphics.RectF(bx-.4f*bsc,botY-.05f*bsc,bx+.4f*bsc,botY+.13f*bsc),p);
            float dz=discZ-camZ;
            float dsc=f/Math.max(.5f,dz);
            float dx=w/2+(discX-camX)*dsc,dy=horizon+(camH-discH)*dsc;
            float tilt=(hitTime>=0)?(float)Math.sin((t-hitTime)/45f)*14f*Math.max(0,1-(t-hitTime)/450f):-roll*.6f+(float)Math.sin(t/230f)*3f;
            float drx=.45f*dsc;
            if(!atChains){drawChains(c,bx,topY,botY,bsc,t,dark);drawDisc(c,dx,dy,drx,tilt,t);}
            else{drawDisc(c,dx,dy,drx,tilt,t);drawChains(c,bx,topY,botY,bsc,t,dark);}
            c.restore();
            if(t<FLY){
                p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);
                for(int i=0;i<32;i++){
                    float ang=(float)(i*Math.PI*2/32+(i%3)*.11),ph=((t/(180f+(i%4)*40f)+i*.37f)%1f);
                    float r0=w*(.30f+ph*.75f),len=dp(14)+ph*dp(70);
                    p.setColor(0xFFFFFFFF);p.setAlpha((int)(120*Math.sin(Math.PI*ph)));p.setStrokeWidth(dp(1)*(1+(i%2)*.6f));
                    float cx=w/2,cy=h*.52f;
                    c.drawLine(cx+(float)Math.cos(ang)*r0,cy+(float)Math.sin(ang)*r0*1.3f,cx+(float)Math.cos(ang)*(r0+len),cy+(float)Math.sin(ang)*(r0+len)*1.3f,p);
                }
                p.setAlpha(255);p.setStyle(Paint.Style.FILL);
            }
            float ta=ease((t-FLY)/700f);
            if(ta>0){
                p.setStyle(Paint.Style.FILL);p.setColor(0x66000000);p.setAlpha((int)(110*ta));
                c.drawRect(0,h*.80f,w,h*.92f,p);
                p.setColor(0xFFFFFFFF);p.setAlpha((int)(255*ta));
                p.setTextAlign(Paint.Align.CENTER);p.setTextSize(dp(34));p.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                c.drawText("DiscFlight",w/2,h*.88f,p);
                p.setAlpha(255);p.setTextAlign(Paint.Align.LEFT);
            }
            if(t>=TOTAL)finish2();
            if(!done)postInvalidateOnAnimation();
        }
    }

    private void showPage(String next) {
        if ("bags".equals(next)) next="collection";
        if (("training".equals(next)&&!featureOn("training"))||("feedback".equals(next)&&!featureOn("feedback")))
            next="flight";
        page=next;
        trackEvent("screen_"+next);
        updateNavigation();
        if ("collection".equals(next)) showCollection();
        else if ("profile".equals(next)) showProfile();
        else if ("feedback".equals(next)) showDiagnostics();
        else if ("training".equals(next)) showTraining();
        else if ("throws".equals(next)) showThrows();
        else showFlight();
    }

    private boolean featureOn(String feature) { return prefs.getBoolean("feature_"+feature,true); }

    private void updateNavigation() {
        nav.removeAllViews();
        addNav("Flight", "flight");
        if(featureOn("training"))addNav("Training", "training");
        addNav("Throws", "throws");
        addNav("Bag", "collection");
        if(featureOn("feedback"))addNav("Feedback", "feedback");
    }

    private void showProfile() {
        content.removeAllViews();
        String player=prefs.getString("player_name","Player");
        double average=prefs.getFloat("player_average_feet",0);
        double best=prefs.getFloat("player_best_feet",0);
        addTitle("Player profile","Your settings, throwing stats, bag overview, and friends.");
        addSettingsCard();

        LinearLayout stats=card();
        stats.addView(cardLabel("PLAYER"));
        TextView playerName=smallText(player);
        playerName.setTextColor(INK);
        playerName.setTextSize(20);
        playerName.setTypeface(null,1);
        stats.addView(playerName);
        String username=prefs.getString("player_username","");
        stats.addView(smallText(username.isEmpty()?"Username not set":"@"+username));
        stats.addView(smallText("Average distance (distance drivers)   "+formatWeight(average)+" ft"));
        stats.addView(smallText("Personal best (distance driver)   "+formatWeight(best)+" ft"));
        stats.addView(smallText("Elevation   "+formatWeight(prefs.getFloat("player_elevation_ft",DEFAULT_ELEVATION_FT))+" ft  ·  estimated: thinner air at altitude may add a little carry (about 1.5% per 1,000 ft; varies with conditions and disc)"));
        stats.addView(smallText("Distance stats are your measured values; chart carry is an estimate based on your saved arm speed and each disc's flight ratings."));
        Button edit=secondaryButton("Edit profile and stats");
        edit.setOnClickListener(v->editPlayerProfile());
        stats.addView(edit,matchWrap(dp(46)));
        content.addView(stats,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout speedCard=card();
        speedCard.addView(cardLabel("CALCULATED ARM SPEED"));
        int typicalMph=prefs.getInt("player_arm_speed_mph",55);
        int maxMph=prefs.getInt("player_max_arm_speed_mph",0);
        TextView armSpeedLabel=smallText(typicalMph+" mph on a typical distance-driver throw");
        armSpeedLabel.setTextColor(INK);
        armSpeedLabel.setTextSize(18);
        armSpeedLabel.setTypeface(null,1);
        speedCard.addView(armSpeedLabel);
        speedCard.addView(smallText("Likely range "+speedRangeText(typicalMph)+" (distance is only a rough guide to speed; enter a typical controlled flat throw with a distance driver)"));
        if(maxMph>0)speedCard.addView(smallText("About "+maxMph+" mph on your best throw"));
        TextView sliderInfo=smallText("");
        sliderInfo.setTextColor(INK);
        SeekBar armSlider=new SeekBar(this);
        armSlider.setMax(70);
        armSlider.setProgress(Math.max(20,Math.min(90,typicalMph))-20);
        Runnable showDistance=()->{
            int m=armSlider.getProgress()+20;
            sliderInfo.setText("Slide to set speed: "+m+" mph  ·  about "+estimateFeet(referenceDriver(),m)+" ft with a distance driver");
        };
        showDistance.run();
        armSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar,int progress,boolean user) {
                showDistance.run();
                if(user) {
                    int m=progress+20;
                    prefs.edit().putInt("player_arm_speed_mph",m).apply();
                    armSpeedLabel.setText(m+" mph on a typical distance-driver throw");
                }
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        speedCard.addView(sliderInfo);
        speedCard.addView(armSlider,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));
        speedCard.addView(smallText("Worked out from your distances using release-speed and distance data from recreational players and touring pros (about 310 ft at 50 mph, 454 ft at 70 mph, 625 ft at 80 mph). Edit your distances above to recalculate it, or drag the slider to set it yourself."));
        content.addView(speedCard,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout bagCard=card();
        bagCard.addView(cardLabel("MY BAGS"));
        if(bags.isEmpty())bagCard.addView(smallText("No bags yet."));
        for(Bag bag:bags) {
            ArrayList<Disc> contents=discsInBag(bag);
            StringBuilder description=new StringBuilder(bag.name).append("  ·  ")
                .append(contents.size()).append(contents.size()==1?" disc":" discs");
            for(Disc disc:contents)
                description.append("\n").append(disc.brand).append(" ").append(disc.name)
                    .append(" · ").append(disc.plastic).append(" · ").append(disc.flightNumbers());
            TextView line=smallText(description.toString());
            line.setPadding(0,dp(5),0,dp(8));
            bagCard.addView(line);
        }
        content.addView(bagCard,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));

        Button share=primaryButton("Share profile and bags");
        share.setOnClickListener(v->sharePlayerProfile());
        content.addView(share,matchWrap(dp(52)));

        LinearLayout friendsCard=card();
        friendsCard.addView(cardLabel("FRIENDS  ·  "+friends.size()));
        friendsCard.addView(smallText("Add friends by username. Usernames are looked up among profiles already imported on this device; to add someone new, exchange their profile share first."));
        Button addFriend=secondaryButton("Add friend by username");
        addFriend.setOnClickListener(v->promptImportProfile());
        friendsCard.addView(addFriend,matchWrap(dp(46)));
        if(friends.isEmpty())friendsCard.addView(smallText("No friend profiles yet."));
        for(FriendProfile friend:friends) {
            LinearLayout friendCard=new LinearLayout(this);
            friendCard.setOrientation(LinearLayout.VERTICAL);
            friendCard.setPadding(dp(12),dp(10),dp(12),dp(10));
            friendCard.setBackground(round(SOFT,dp(16)));
            TextView title=smallText(friend.name);
            title.setTextColor(INK);
            title.setTypeface(null,1);
            friendCard.addView(title);
            friendCard.addView(smallText("@"+friend.username));
            friendCard.addView(smallText("Average "+formatWeight(friend.averageFeet)+" ft  ·  Best "+
                formatWeight(friend.bestFeet)+" ft  ·  Arm speed "+friend.armSpeedMph+" mph"));
            int friendDiscCount=0;
            for(FriendBag fb:friend.bagData)friendDiscCount+=fb.discs.size();
            friendCard.addView(smallText(friend.bagData.isEmpty()?"Tap to view. Ask them to re-share to see their discs and compare flights.":
                friend.bagData.size()+" bag"+(friend.bagData.size()==1?"":"s")+" · "+friendDiscCount+" discs  ›  tap to view and compare"));
            friendCard.addView(smallText(updatedText(friend)));
            friendCard.setOnClickListener(v->showFriendPage(friend));
            TextView remove=linkButton("Remove friend");
            remove.setOnClickListener(v->new AlertDialog.Builder(this)
                .setTitle("Remove "+friend.name+"?")
                .setMessage("This removes the saved friend profile from this device.")
                .setNegativeButton("Cancel",null)
                .setPositiveButton("Remove",(dialog,which)->{
                    friends.remove(friend);
                    saveFriends();
                    showProfile();
                }).show());
            friendCard.addView(remove,matchWrap(dp(42)));
            LinearLayout.LayoutParams friendParams=matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT);
            friendParams.topMargin=dp(8);
            friendsCard.addView(friendCard,friendParams);
        }
        content.addView(friendsCard,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private String describeFriendChanges(FriendProfile old,FriendProfile next) {
        HashSet<String> before=new HashSet<>();
        for(FriendBag fb:old.bagData)for(Disc d:fb.discs)before.add(d.key());
        StringBuilder added=new StringBuilder();
        int count=0;
        for(FriendBag fb:next.bagData)for(Disc d:fb.discs)
            if(!before.contains(d.key())&&count++<8)added.append("\n+ ").append(d.brand).append(" ").append(d.name);
        if(count==0)return "No new discs. Stats and bags will be refreshed.";
        return count+" new disc"+(count==1?"":"s")+":"+added+(count>8?"\n…and "+(count-8)+" more":"");
    }

    private String updatedText(FriendProfile f) {
        if(f.updatedAt==0)return "Last updated: unknown. Ask them to share again for new discs.";
        return "Last updated "+android.text.format.DateUtils.getRelativeTimeSpanString(f.updatedAt,System.currentTimeMillis(),
            android.text.format.DateUtils.MINUTE_IN_MILLIS)+". New discs show up when they share again.";
    }

    private void showFriendPage(final FriendProfile friend) {
        content.removeAllViews();
        addTitle(friend.name,"@"+friend.username);
        TextView back=linkButton("‹  Profile");
        back.setOnClickListener(v->showProfile());
        content.addView(back,matchWrap(dp(44)));
        LinearLayout stats=card();
        stats.addView(cardLabel("PLAYER CARD"));
        TextView line=new TextView(this);
        line.setTextColor(INK);line.setTextSize(16);line.setTypeface(null,1);
        line.setText("Avg "+formatWeight(friend.averageFeet)+" ft  ·  Best "+formatWeight(friend.bestFeet)+
            " ft  ·  "+friend.armSpeedMph+" mph");
        stats.addView(line);
        stats.addView(smallText("You: avg "+formatWeight(prefs.getFloat("player_average_feet",0))+" ft  ·  best "+
            formatWeight(prefs.getFloat("player_best_feet",0))+" ft  ·  "+prefs.getInt("player_arm_speed_mph",55)+" mph"));
        stats.addView(smallText(updatedText(friend)));
        content.addView(stats,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));
        if(friend.bagData.isEmpty()) {
            LinearLayout old=card();
            old.addView(cardLabel("BAGS"));
            for(String bag:friend.bags)old.addView(smallText(bag));
            old.addView(smallText("This profile was shared by an older version. Ask "+friend.name+" to share again to see full disc cards and compare flight paths."));
            content.addView(old,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));
            return;
        }
        final ArrayList<Disc> all=new ArrayList<>();
        for(FriendBag fb:friend.bagData)for(Disc d:fb.discs)all.add(d);
        ArrayList<String> choices=new ArrayList<>();
        choices.add("All bags ("+all.size()+" discs)");
        for(FriendBag fb:friend.bagData)choices.add(fb.name+" ("+fb.discs.size()+")");
        Spinner bagPick=new Spinner(this);
        bagPick.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,choices));
        LinearLayout pickCard=card();
        pickCard.addView(cardLabel("FLIGHT PATHS FOR"));
        pickCard.addView(bagPick,matchWrap(dp(46)));
        content.addView(pickCard,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));
        final FlightView graph=new FlightView(this);
        graph.setBackground(round(SURFACE,dp(24)));
        LinearLayout.LayoutParams gp=matchWrap(dp(440));
        gp.topMargin=dp(10);
        content.addView(graph,gp);
        content.addView(smallText("Red = release and straight • orange = turn • yellow = fade. Drawn at "+friend.name+"'s arm speed ("+friend.armSpeedMph+" mph)."));
        bagPick.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> parent,View v,int pos,long id) {
                ArrayList<Disc> shown=new ArrayList<>();
                if(pos==0)shown.addAll(all);else shown.addAll(friend.bagData.get(pos-1).discs);
                graph.setDiscs(shown,friend.armSpeedMph,leftHanded);
            }
            public void onNothingSelected(AdapterView<?> parent) {}
        });
        Button compare=primaryButton("Compare flight paths with my discs");
        compare.setOnClickListener(v->showFriendCompare(friend,null));
        LinearLayout.LayoutParams cp=matchWrap(dp(52));
        cp.topMargin=dp(12);
        content.addView(compare,cp);
        for(FriendBag fb:friend.bagData) {
            addSectionHeading(fb.name+"  ·  "+fb.discs.size());
            for(final Disc d:fb.discs) {
                View card=discDetailCard(d,null,()->showFriendCompare(friend,d));
                content.addView(card,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));
            }
        }
        TextView hint=smallText("Tap a disc to compare it against your own discs.");
        hint.setPadding(dp(4),dp(10),dp(4),0);
        content.addView(hint);
    }

    private void showFriendCompare(final FriendProfile friend,Disc start) {
        content.removeAllViews();
        addTitle("Compare with "+friend.name,"Flights are drawn at your arm speed so the discs are compared fairly.");
        TextView back=linkButton("‹  "+friend.name+"'s bags");
        back.setOnClickListener(v->showFriendPage(friend));
        content.addView(back,matchWrap(dp(44)));
        final ArrayList<Disc> theirs=new ArrayList<>();
        for(FriendBag fb:friend.bagData)for(Disc d:fb.discs)theirs.add(d);
        final ArrayList<Disc> mine=new ArrayList<>(discs);
        final ArrayList<Disc> picked=new ArrayList<>();
        if(start!=null)picked.add(start);
        else if(!theirs.isEmpty())picked.add(theirs.get(0));
        final FlightView graph=new FlightView(this);
        graph.setBackground(round(SURFACE,dp(24)));
        LinearLayout.LayoutParams gp=matchWrap(dp(440));
        gp.topMargin=dp(6);
        content.addView(graph,gp);
        final TextView legend=smallText("");
        legend.setPadding(dp(6),dp(6),dp(6),dp(8));
        content.addView(legend);
        final Runnable refresh=()->{
            int mph=activeMph();
            graph.setDiscs(picked,mph,leftHanded);
            SpannableStringBuilder text=new SpannableStringBuilder();
            for(int i=0;i<picked.size();i++) {
                Disc item=picked.get(i);
                if(text.length()>0)text.append("\n");
                int from=text.length();
                text.append("● ");
                text.setSpan(new ForegroundColorSpan(comparisonColor(i)),from,text.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                text.append((theirs.contains(item)?friend.name+": ":"You: ")+item.brand+" "+item.name+"  ·  "+
                    item.flightNumbers()+" "+item.stabilityShort()+"  ·  "+estimateFeet(item,mph)+" ft");
            }
            if(picked.isEmpty())text.append("Tick discs below to draw their flights.");
            legend.setText(text);
        };
        addCompareList(friend.name+"'s discs",theirs,picked,refresh);
        addCompareList("My discs",mine,picked,refresh);
        refresh.run();
    }

    private void addCompareList(String title,ArrayList<Disc> list,final ArrayList<Disc> picked,final Runnable refresh) {
        addSectionHeading(title);
        if(list.isEmpty()) {
            content.addView(smallText("No discs yet."));
            return;
        }
        LinearLayout box=card();
        for(final Disc d:list) {
            CheckBox check=new CheckBox(this);
            check.setText(d.brand+" "+d.name+"  ("+d.flightNumbers()+") "+d.stabilityShort());
            check.setTextColor(INK);
            check.setChecked(picked.contains(d));
            check.setOnCheckedChangeListener((b,on)->{
                if(on&&!picked.contains(d))picked.add(d);
                else if(!on)picked.remove(d);
                refresh.run();
            });
            box.addView(check);
        }
        content.addView(box,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private ArrayList<Disc> discsInBag(Bag bag) {
        ArrayList<Disc> result=new ArrayList<>();
        for(Disc disc:discs)if(bag.discKeys.contains(disc.key()))result.add(disc);
        return result;
    }

    private void editPlayerProfile() {
        EditText name=field("Player name");
        name.setText(prefs.getString("player_name","Player"));
        EditText username=field("Username (3–20 letters, numbers, underscores)");
        username.setText(prefs.getString("player_username",""));
        EditText average=decimalNumberField("Average distance, distance drivers (feet)");
        average.setText(formatWeight(prefs.getFloat("player_average_feet",0)));
        EditText best=decimalNumberField("Personal best, distance driver (feet)");
        best.setText(formatWeight(prefs.getFloat("player_best_feet",0)));
        EditText elevation=decimalNumberField("Elevation where you play (feet above sea level)");
        elevation.setText(formatWeight(prefs.getFloat("player_elevation_ft",DEFAULT_ELEVATION_FT)));
        LinearLayout form=new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20),dp(4),dp(20),dp(8));
        form.addView(formLabel("Player name"));form.addView(name);
        form.addView(formLabel("Username (3–20 letters, numbers, underscores)"));form.addView(username);
        form.addView(formLabel("Average distance, distance drivers (feet)"));form.addView(average);
        form.addView(formLabel("Personal best, distance driver (feet)"));form.addView(best);
        form.addView(formLabel("Elevation where you play (feet above sea level)"));form.addView(elevation);
        new AlertDialog.Builder(this).setTitle("Player profile")
            .setView(form).setNegativeButton("Cancel",null)
            .setPositiveButton("Save",(dialog,which)->{
                String playerName=name.getText().toString().trim();
                String playerUsername=username.getText().toString().trim();
                double avg=parseProfileDistance(average.getText().toString());
                double personalBest=parseProfileDistance(best.getText().toString());
                double elev=parseElevation(elevation.getText().toString());
                if(Double.isNaN(elev)) {
                    toast("Enter an elevation from 0 to 15000 feet.");
                    return;
                }
                if(playerName.isEmpty()||!validUsername(playerUsername)||
                    Double.isNaN(avg)||Double.isNaN(personalBest)) {
                    toast("Enter a player name, a 3–20 character username, and distances from 0 to 2000 feet.");
                    return;
                }
                if(personalBest>0&&personalBest<avg) {
                    toast("Personal best should be at least your average distance.");
                    return;
                }
                prefs.edit().putString("player_name",playerName)
                    .putString("player_username",playerUsername)
                    .putFloat("player_average_feet",(float)avg)
                    .putFloat("player_elevation_ft",(float)elev)
                    .putFloat("player_best_feet",(float)personalBest).apply();
                updateArmSpeedsFromDistances();
                showProfile();
            }).show();
    }

    private TextView formLabel(String text) {
        TextView t=smallText(text);
        t.setTextColor(INK);
        t.setTypeface(null,1);
        t.setPadding(0,dp(10),0,0);
        return t;
    }

    private boolean validUsername(String username) {
            return username!=null&&username.matches("[A-Za-z0-9_]{3,20}");
    }

    private String fallbackUsername(String name) {
            String username=name.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9_]","");
            if(username.length()<3)username="player_"+username;
            if(username.length()>20)username=username.substring(0,20);
            return username;
    }

    private double parseElevation(String value) {
        try {
            double e=Double.parseDouble(value.trim());
            return Double.isNaN(e)||e<0||e>15000?Double.NaN:e;
        } catch(NumberFormatException ex) {
            return Double.NaN;
        }
    }

    private double airDensityFactor() {
        return FlightModel.airDensityFactor(prefs.getFloat("player_elevation_ft",DEFAULT_ELEVATION_FT));
    }

    private double parseProfileDistance(String value) {
        try {
            double distance=Double.parseDouble(value.trim());
            return Double.isNaN(distance)||Double.isInfinite(distance)||distance<0||distance>2000
                ?Double.NaN:distance;
        } catch(NumberFormatException e) {
            return Double.NaN;
        }
    }

    private void sharePlayerProfile() {
        if(!validUsername(prefs.getString("player_username",""))) {
            toast("Set a 3–20 character username in your profile before sharing.");
            return;
        }
        try {
            Intent send=new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_SUBJECT,prefs.getString("player_name","Player")+
                "'s DiscFlight profile");
            send.putExtra(Intent.EXTRA_TEXT,profilePayload());
            startActivity(Intent.createChooser(send,"Share DiscFlight profile"));
        } catch(org.json.JSONException e) {
            toast("Couldn't prepare the profile for sharing.");
        } catch(android.content.ActivityNotFoundException e) {
            toast("No app is available to share the profile.");
        }
    }

    private String profilePayload() throws org.json.JSONException {
        JSONObject profile=new JSONObject();
        profile.put("version",2);
        profile.put("username",prefs.getString("player_username",""));
        profile.put("name",prefs.getString("player_name","Player"));
        profile.put("averageFeet",prefs.getFloat("player_average_feet",0));
        profile.put("bestFeet",prefs.getFloat("player_best_feet",0));
        profile.put("armSpeedMph",prefs.getInt("player_arm_speed_mph",55));
        JSONArray sharedBags=new JSONArray();
        HashSet<String> assigned=new HashSet<>();
        for(Bag bag:bags) {
            JSONObject item=new JSONObject();
            item.put("name",bag.name);
            JSONArray bagDiscs=new JSONArray();
            JSONArray bagDiscData=new JSONArray();
            for(Disc disc:discsInBag(bag)) {
                assigned.add(disc.key());
                bagDiscData.put(discJson(disc));
                bagDiscs.put(disc.brand+" "+disc.name+" · "+disc.plastic+" · "+
                    disc.flightNumbers());
            }
            item.put("discs",bagDiscs);
            item.put("discData",bagDiscData);
            sharedBags.put(item);
        }
        JSONArray unassigned=new JSONArray();
        JSONArray unassignedData=new JSONArray();
        for(Disc disc:discs)if(!assigned.contains(disc.key())) {
            unassigned.put(disc.brand+" "+disc.name+" · "+disc.plastic+" · "+disc.flightNumbers());
            unassignedData.put(discJson(disc));
        }
        if(unassigned.length()>0) {
            JSONObject item=new JSONObject();
            item.put("name","Collection (not assigned to a bag)");
            item.put("discs",unassigned);
            item.put("discData",unassignedData);
            sharedBags.put(item);
        }
        profile.put("bags",sharedBags);
        String name=prefs.getString("player_name","Player");
        String card=name+" (@"+prefs.getString("player_username","")+") on DiscFlight\n"+
            "Average "+formatWeight(prefs.getFloat("player_average_feet",0))+" ft · Best "+
            formatWeight(prefs.getFloat("player_best_feet",0))+" ft · Arm speed "+
            prefs.getInt("player_arm_speed_mph",55)+" mph\n"+
            "Open DiscFlight, tap Profile > Add friend, and paste this message to see their bag and compare flights.\n\n";
        return card+PROFILE_PREFIX+profile.toString();
    }

    private JSONObject discJson(Disc d) throws org.json.JSONException {
        JSONObject o=new JSONObject();
        o.put("brand",d.brand);o.put("name",d.name);o.put("plastic",d.plastic);o.put("color",d.color);
        o.put("weight",d.weight);o.put("speed",d.speed);o.put("glide",d.glide);
        o.put("turn",d.turn);o.put("fade",d.fade);o.put("stability",d.stability);
        return o;
    }

    private Disc discFromJson(JSONObject o) {
        if(o==null)return null;
        double speed=o.optDouble("speed",Double.NaN),glide=o.optDouble("glide",Double.NaN);
        double turn=o.optDouble("turn",Double.NaN),fade=o.optDouble("fade",Double.NaN);
        String brand=o.optString("brand","").trim(),name=o.optString("name","").trim();
        if(brand.isEmpty()||name.isEmpty()||Double.isNaN(speed)||Double.isNaN(glide)||Double.isNaN(turn)||Double.isNaN(fade))return null;
        speed=Math.max(1,Math.min(14.5,speed));glide=Math.max(1,Math.min(7,glide));
        turn=Math.max(-5,Math.min(1,turn));fade=Math.max(0,Math.min(5,fade));
        Disc d=new Disc(brand,name,o.optString("plastic","Unspecified"),o.optString("color","Unknown"),
            o.optDouble("weight",175),speed,glide,turn,fade);
        d.stability=Math.max(-1,Math.min(1,o.optInt("stability",0)));
        return d;
    }

    private void promptImportProfile() {
        EditText username=field("Friend's username");
        EditText input=field("Paste their shared profile if not already imported");
        input.setSingleLine(false);
        input.setMinLines(3);
        TextView hint=smallText("Enter the username they set in their profile. If this device has not received their profile yet, ask them to share it and paste the text below. Usernames are not hosted in an online directory.");
        LinearLayout form=new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20),dp(4),dp(20),dp(8));
        form.addView(hint);
        form.addView(username);
        form.addView(input);
        new AlertDialog.Builder(this).setTitle("Add friend")
            .setView(form).setNegativeButton("Cancel",null)
            .setPositiveButton("Find / add",(dialog,which)->findFriendByUsername(
                username.getText().toString(),input.getText().toString()))
            .show();
    }

    private void findFriendByUsername(String usernameValue,String sharedText) {
        String username=usernameValue==null?"":usernameValue.trim();
        if(!validUsername(username)) {
            toast("Enter a username with 3–20 letters, numbers, or underscores.");
            return;
        }
        if(username.equalsIgnoreCase(prefs.getString("player_username",""))) {
            toast("That is your own username.");
            return;
        }
        FriendProfile pasted=parseFriendProfile(sharedText);
        if(pasted==null||!pasted.username.equalsIgnoreCase(username)) {
            for(FriendProfile friend:friends) {
                if(friend.username.equalsIgnoreCase(username)) {
                    showFriendPage(friend);
                    return;
                }
            }
        }
        FriendProfile profile=pasted;
        if(profile==null) {
            toast("No saved profile for @"+username+". Ask them to share their profile and paste it here.");
            return;
        }
        if(!profile.username.equalsIgnoreCase(username)) {
            toast("The shared profile username doesn't match @"+username+".");
            return;
        }
        saveFriend(profile);
    }

    private void showFriendComparison(FriendProfile friend) {
        StringBuilder text=new StringBuilder("Average distance: ")
            .append(formatWeight(friend.averageFeet)).append(" ft\nPersonal best: ")
            .append(formatWeight(friend.bestFeet)).append(" ft\nArm speed: ")
            .append(friend.armSpeedMph).append(" mph\n\n");
        for(String bag:friend.bags)text.append(bag).append('\n');
        new AlertDialog.Builder(this).setTitle(friend.name+"  ·  @"+friend.username)
            .setMessage(text.toString())
            .setPositiveButton("Done",null)
            .show();
    }

    private void handleIncomingIntent(Intent intent) {
        if(intent==null||!Intent.ACTION_SEND.equals(intent.getAction()))return;
        CharSequence shared=intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if(shared!=null) {
            String text=shared.toString();
            content.post(()->offerIncomingProfile(text));
        }
    }

    private void offerIncomingProfile(String text) {
        FriendProfile profile=parseFriendProfile(text);
        if(profile==null) {
            toast("That text isn't a valid DiscFlight profile.");
            return;
        }
        FriendProfile existing=null;
        for(FriendProfile f:friends)if(f.username.equalsIgnoreCase(profile.username))existing=f;
        if(existing!=null) {
            new AlertDialog.Builder(this).setTitle("Update "+existing.name+"'s profile?")
                .setMessage(describeFriendChanges(existing,profile))
                .setNegativeButton("Cancel",null)
                .setPositiveButton("Update",(dialog,which)->saveFriend(profile))
                .show();
            return;
        }
        new AlertDialog.Builder(this).setTitle("Add "+profile.name+" (@"+profile.username+") as a friend?")
            .setMessage("Average: "+formatWeight(profile.averageFeet)+" ft\nPersonal best: "+
                formatWeight(profile.bestFeet)+" ft\nArm speed: "+profile.armSpeedMph+
                " mph\nBags: "+profile.bags.size())
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Add",(dialog,which)->saveFriend(profile))
            .show();
    }

    private FriendProfile parseFriendProfile(String text) {
        int start=text==null?-1:text.indexOf(PROFILE_PREFIX);
        if(start<0)return null;
        try {
            JSONObject profile=new JSONObject(text.substring(start+PROFILE_PREFIX.length()).trim());
            if(profile.optInt("version")<1||profile.optInt("version")>2)return null;
            String name=profile.optString("name","").trim();
            String username=profile.optString("username","").trim();
            double average=parseProfileDistance(Double.toString(profile.optDouble("averageFeet",Double.NaN)));
            double best=parseProfileDistance(Double.toString(profile.optDouble("bestFeet",Double.NaN)));
            int armSpeed=profile.optInt("armSpeedMph",55);
            if(username.isEmpty())username=fallbackUsername(name);
            if(name.isEmpty()||!validUsername(username)||Double.isNaN(average)||
                Double.isNaN(best)||armSpeed<20||armSpeed>80)return null;
            ArrayList<String> sharedBags=new ArrayList<>();
            ArrayList<FriendBag> sharedBagData=new ArrayList<>();
            JSONArray bags=profile.optJSONArray("bags");
            if(bags!=null)for(int i=0;i<bags.length();i++) {
                JSONObject bag=bags.optJSONObject(i);
                if(bag==null)continue;
                FriendBag friendBag=new FriendBag(bag.optString("name","Bag"));
                JSONArray data=bag.optJSONArray("discData");
                if(data!=null)for(int j=0;j<data.length();j++) {
                    Disc parsed=discFromJson(data.optJSONObject(j));
                    if(parsed!=null)friendBag.discs.add(parsed);
                }
                if(!friendBag.discs.isEmpty())sharedBagData.add(friendBag);
                JSONArray contents=bag.optJSONArray("discs");
                StringBuilder line=new StringBuilder(bag.optString("name","Bag")).append(": ");
                if(contents!=null)for(int j=0;j<contents.length();j++) {
                    if(j>0)line.append(", ");
                    line.append(contents.optString(j,""));
                }
                sharedBags.add(line.toString());
            }
            FriendProfile result=new FriendProfile(username,name,average,best,armSpeed,sharedBags);
            result.bagData=sharedBagData;
            return result;
        } catch(org.json.JSONException e) {
            return null;
        }
    }

    private void saveFriend(FriendProfile profile) {
        if(profile.username.equalsIgnoreCase(prefs.getString("player_username",""))) {
            toast("You can't add your own profile as a friend.");
            return;
        }
        profile.updatedAt=System.currentTimeMillis();
        for(int i=0;i<friends.size();i++) {
            if(friends.get(i).username.equalsIgnoreCase(profile.username)) {
                friends.set(i,profile);
                saveFriends();
                showPage("profile");
                toast("Friend profile updated.");
                return;
            }
        }
        friends.add(profile);
        saveFriends();
        showPage("profile");
        toast("Friend added.");
    }

    private void saveFriends() {
        try {
            JSONArray profiles=new JSONArray();
            for(FriendProfile friend:friends) {
                JSONObject profile=new JSONObject();
                profile.put("name",friend.name);
                profile.put("username",friend.username);
                profile.put("averageFeet",friend.averageFeet);
                profile.put("bestFeet",friend.bestFeet);
                profile.put("armSpeedMph",friend.armSpeedMph);
                profile.put("updatedAt",friend.updatedAt);
                JSONArray bags=new JSONArray();
                for(String bag:friend.bags)bags.put(bag);
                profile.put("bags",bags);
                JSONArray bagData=new JSONArray();
                for(FriendBag fb:friend.bagData) {
                    JSONObject item=new JSONObject();
                    item.put("name",fb.name);
                    JSONArray list=new JSONArray();
                    for(Disc disc:fb.discs)list.put(discJson(disc));
                    item.put("discData",list);
                    bagData.put(item);
                }
                profile.put("bagData",bagData);
                profiles.put(profile);
            }
            prefs.edit().putString("friend_profiles",profiles.toString()).apply();
        } catch(org.json.JSONException e) {
            toast("Couldn't save friend profiles.");
        }
    }

    private void addNav(String label, final String destination) {
        final boolean selected=page.equals(destination);
        TextView item=new TextView(this);
        item.setText(label);
        item.setGravity(Gravity.CENTER);
        item.setTextSize(14);
        item.setTypeface(null,selected?1:0);
        item.setTextColor(selected?primaryText:MUTED);
        item.setPadding(dp(8),dp(12),dp(8),dp(12));
        item.setBackground(round(selected?SOFT:Color.TRANSPARENT,dp(22)));
        item.setOnClickListener(v->showPage(destination));
        nav.addView(item,new LinearLayout.LayoutParams(0,dp(48),1));
    }

    private void installCrashHandler() {
        if(crashHandlerInstalled)return;
        crashHandlerInstalled=true;
        final Context app=getApplicationContext();
        final Thread.UncaughtExceptionHandler previous=Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread,error)->{
            try(FileOutputStream output=app.openFileOutput(CRASH_FILE,Context.MODE_PRIVATE)) {
                StringBuilder report=new StringBuilder()
                    .append("DiscFlight crash report\n")
                    .append("Time: ").append(System.currentTimeMillis()).append('\n')
                    .append("Thread: ").append(thread.getName()).append('\n');
                try {
                    report.append("Version: ").append(app.getPackageManager()
                        .getPackageInfo(app.getPackageName(),0).versionName).append('\n');
                } catch(android.content.pm.PackageManager.NameNotFoundException e) {
                    report.append("Version: unavailable\n");
                }
                appendThrowableFrames(report,error);
                byte[] bytes=report.toString().getBytes(StandardCharsets.UTF_8);
                output.write(bytes,0,Math.min(bytes.length,32000));
            } catch(IOException e) {
                android.util.Log.e("DiscFlight","Could not save crash report",e);
            }
            if(previous!=null)previous.uncaughtException(thread,error);
            else {
                android.os.Process.killProcess(android.os.Process.myPid());
                System.exit(10);
            }
        });
    }

    private void appendThrowableFrames(StringBuilder report,Throwable error) {
        Throwable current=error;
        int causes=0;
        while(current!=null&&causes++<8) {
            report.append("\n").append(current.getClass().getName()).append('\n');
            StackTraceElement[] frames=current.getStackTrace();
            for(int i=0;i<frames.length&&i<80;i++) {
                report.append("  at ").append(frames[i]).append('\n');
            }
            current=current.getCause();
        }
    }

    private void trackEvent(String event) {
        String key="analytics_"+event;
        int current=prefs.getInt(key,0);
        prefs.edit().putInt(key,current==Integer.MAX_VALUE?current:current+1).apply();
    }

    private void showDiagnostics() {
        content.removeAllViews();
        addTitle("Feedback & diagnostics","Suggestions and device details help us diagnose issues.");

        LinearLayout privacy=card();
        TextView privacyText=smallText("Suggestions, crash details, and feature-use counts stay on this device. Nothing is uploaded automatically. When you choose to share, the report includes device model, Android version, screen details, app version, feature counts, your saved suggestion, and any crash stack trace. It excludes device identifiers and your disc or bag contents.");
        privacy.addView(privacyText);
        content.addView(privacy,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout suggestions=card();
        suggestions.addView(cardLabel("SUGGESTIONS"));
        suggestions.addView(smallText("Describe what needs fixing on this device, how to reproduce it, and what you expected. It is saved locally until you choose to share."));
        EditText suggestionInput=field("What should be fixed on this device?");
        suggestionInput.setSingleLine(false);
        suggestionInput.setMinLines(4);
        suggestionInput.setGravity(Gravity.TOP|Gravity.START);
        suggestionInput.setInputType(InputType.TYPE_CLASS_TEXT|
            InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        suggestionInput.setText(prefs.getString("user_suggestion",""));
        suggestions.addView(suggestionInput,matchWrap(dp(120)));
        Button saveSuggestion=secondaryButton("Save suggestion on this device");
        saveSuggestion.setOnClickListener(v->{
            prefs.edit().putString("user_suggestion",
                suggestionInput.getText().toString().trim()).apply();
            trackEvent("suggestion_save");
            toast("Suggestion saved on this device.");
        });
        suggestions.addView(saveSuggestion,matchWrap(dp(46)));
        Button shareSuggestion=primaryButton("Email suggestion + device info");
        shareSuggestion.setOnClickListener(v->shareSuggestion(suggestionInput.getText().toString()));
        suggestions.addView(shareSuggestion,matchWrap(dp(50)));
        content.addView(suggestions,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout deviceCard=card();
        deviceCard.addView(cardLabel("DEVICE INFORMATION"));
        deviceCard.addView(smallText(deviceInfo()));
        content.addView(deviceCard,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout usage=card();
        usage.addView(cardLabel("FEATURE USE (ON THIS DEVICE)"));
        Map<String,?> all=prefs.getAll();
        TreeMap<String,Integer> counts=new TreeMap<>();
        for(Map.Entry<String,?> entry:all.entrySet()) {
            if(entry.getKey().startsWith("analytics_")&&entry.getValue() instanceof Integer) {
                counts.put(entry.getKey().substring("analytics_".length()),(Integer)entry.getValue());
            }
        }
        if(counts.isEmpty())usage.addView(smallText("No usage counts recorded yet."));
        for(Map.Entry<String,Integer> entry:counts.entrySet()) {
            TextView line=smallText(entry.getKey().replace('_',' ')+"  ·  "+entry.getValue());
            line.setPadding(0,dp(5),0,dp(5));
            usage.addView(line);
        }
        content.addView(usage,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));

        File crash=new File(getFilesDir(),CRASH_FILE);
        LinearLayout crashCard=card();
        crashCard.addView(cardLabel("CRASH REPORT"));
        crashCard.addView(smallText(crash.exists()
            ?"A recent app crash was saved locally. Share diagnostics to include its stack trace."
            :"No saved crash report. The app will save a report here if it closes after an uncaught error."));
        content.addView(crashCard,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));

        Button share=primaryButton("Email diagnostics");
        share.setOnClickListener(v->shareDiagnostics());
        content.addView(share,matchWrap(dp(52)));
        Button clear=secondaryButton("Clear local diagnostics");
        clear.setOnClickListener(v->new AlertDialog.Builder(this)
            .setTitle("Clear diagnostics?")
            .setMessage("This deletes saved crash details and feature-use counts from this device.")
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Clear",(dialog,which)->{
                SharedPreferences.Editor editor=prefs.edit();
                for(String key:prefs.getAll().keySet()) {
                    if(key.startsWith("analytics_"))editor.remove(key);
                }
                editor.apply();
                if(crash.exists()&&!crash.delete()) {
                    toast("Could not delete the saved crash report.");
                    return;
                }
                toast("Local diagnostics cleared.");
                showDiagnostics();
            }).show());
        LinearLayout.LayoutParams clearParams=matchWrap(dp(48));
        clearParams.topMargin=dp(8);
        content.addView(clear,clearParams);
    }

    private void addSettingsCard() {
        LinearLayout settings=card();
        settings.addView(cardLabel("SETTINGS"));
        TextView mode=smallText("Appearance: "+appearanceLabel());
        mode.setTextColor(INK);mode.setTextSize(15);
        settings.addView(mode);
        Button change=secondaryButton("Light / Dark / AMOLED black");
        change.setOnClickListener(v->chooseAppearance());
        LinearLayout.LayoutParams cp=matchWrap(dp(46));cp.topMargin=dp(6);cp.bottomMargin=dp(10);
        settings.addView(change,cp);
        TextView shown=smallText("Features to show");
        shown.setTextColor(INK);shown.setTextSize(15);shown.setTypeface(null,1);
        settings.addView(shown);
        settings.addView(smallText("Turn off anything you don't use to keep the app uncluttered."));
        String[][] features={{"training","Training drills tab"},{"compare","Compare flights button"},{"feedback","Feedback tab"}};
        for(final String[] feature:features) {
            final android.widget.Switch toggle=new android.widget.Switch(this);
            toggle.setText(feature[1]);
            toggle.setTextColor(INK);toggle.setTextSize(15);
            toggle.setPadding(0,dp(10),0,dp(10));
            toggle.setChecked(featureOn(feature[0]));
            toggle.setOnCheckedChangeListener((b,checked)->{
                prefs.edit().putBoolean("feature_"+feature[0],checked).apply();
                updateNavigation();
            });
            settings.addView(toggle);
        }
        content.addView(settings,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private String appearanceLabel() {
        if("amoled".equals(appearance))return "AMOLED black";
        if("dark".equals(appearance))return "Dark";
        return "Light";
    }

    private void chooseAppearance() {
        String[] choices={"Light","Dark","AMOLED black"};
        String[] keys={"light","dark","amoled"};
        int selected=0;
        for(int i=0;i<keys.length;i++)if(keys[i].equals(appearance))selected=i;
        new AlertDialog.Builder(this)
            .setTitle("Choose appearance")
            .setSingleChoiceItems(choices,selected,(dialog,which)->{
                appearance=keys[which];
                prefs.edit().putString("appearance",appearance).apply();
                trackEvent("appearance_change");
                dialog.dismiss();
                recreate();
            })
            .setNegativeButton("Cancel",null)
            .show();
    }

    private static final String FEEDBACK_EMAIL="kingjamesnik@tutamail.com";

    private void sendFeedbackEmail(String subject,String body) {
        Intent send=new Intent(Intent.ACTION_SENDTO,android.net.Uri.parse("mailto:"));
        send.putExtra(Intent.EXTRA_EMAIL,new String[]{FEEDBACK_EMAIL});
        send.putExtra(Intent.EXTRA_SUBJECT,subject);
        send.putExtra(Intent.EXTRA_TEXT,body);
        startActivity(send);
    }

    private void shareDiagnostics() {
        try {
            sendFeedbackEmail("DiscFlight diagnostics",diagnosticsReport());
        } catch(android.content.ActivityNotFoundException e) {
            toast("No email app is available to send diagnostics.");
        }
    }

    private void shareSuggestion(String suggestion) {
        String text=suggestion==null?"":suggestion.trim();
        if(text.isEmpty()) {
            toast("Write a suggestion before sharing it.");
            return;
        }
        try {
            sendFeedbackEmail("DiscFlight suggestion","DiscFlight suggestion\n\n"+text+
                "\n\n"+deviceInfo());
            prefs.edit().putString("user_suggestion",text).apply();
            trackEvent("suggestion_share");
        } catch(android.content.ActivityNotFoundException e) {
            toast("No email app is available to send the suggestion.");
        }
    }

    private String deviceInfo() {
        String model=(Build.MANUFACTURER+" "+Build.MODEL).trim();
        if(model.isEmpty())model="Unknown device";
        android.util.DisplayMetrics metrics=getResources().getDisplayMetrics();
        int width=metrics.widthPixels,height=metrics.heightPixels;
        int densityDpi=metrics.densityDpi;
        String appVersion="unavailable";
        long versionCode=-1;
        try {
            android.content.pm.PackageInfo info=getPackageManager().getPackageInfo(getPackageName(),0);
            appVersion=info.versionName==null?"unknown":info.versionName;
            if(Build.VERSION.SDK_INT>=28)versionCode=info.getLongVersionCode();
            else versionCode=info.versionCode;
        } catch(android.content.pm.PackageManager.NameNotFoundException e) {
            android.util.Log.e("DiscFlight","Could not read app version",e);
        }
        return "Device: "+model+"\nManufacturer: "+Build.MANUFACTURER+
            "\nAndroid: "+Build.VERSION.RELEASE+" (API "+Build.VERSION.SDK_INT+")"+
            "\nScreen: "+width+" x "+height+" px, "+densityDpi+" dpi"+
            "\nABIs: "+joinAbis()+"\nDiscFlight: "+appVersion+
            " (versionCode "+versionCode+")";
    }

    private String joinAbis() {
        if(Build.SUPPORTED_ABIS==null||Build.SUPPORTED_ABIS.length==0)return "unknown";
        StringBuilder abis=new StringBuilder();
        for(String abi:Build.SUPPORTED_ABIS) {
            if(abis.length()>0)abis.append(", ");
            abis.append(abi);
        }
        return abis.toString();
    }

    private String diagnosticsReport() {
        StringBuilder report=new StringBuilder("DiscFlight diagnostics\n")
            .append(deviceInfo()).append('\n');
        String suggestion=prefs.getString("user_suggestion","").trim();
        if(!suggestion.isEmpty())
            report.append("\nUser suggestion\n").append(suggestion).append('\n');
        report.append("\nFeature-use counts (local aggregate only)\n");
        TreeMap<String,Integer> counts=new TreeMap<>();
        for(Map.Entry<String,?> entry:prefs.getAll().entrySet()) {
            if(entry.getKey().startsWith("analytics_")&&entry.getValue() instanceof Integer) {
                counts.put(entry.getKey().substring("analytics_".length()),(Integer)entry.getValue());
            }
        }
        for(Map.Entry<String,Integer> entry:counts.entrySet()) {
            report.append(entry.getKey()).append(": ").append(entry.getValue()).append('\n');
        }
        File crash=new File(getFilesDir(),CRASH_FILE);
        if(crash.exists()) {
            report.append("\nMost recent crash report\n");
            try(java.io.FileInputStream input=openFileInput(CRASH_FILE)) {
                byte[] buffer=new byte[32000];
                int length=input.read(buffer);
                if(length>0)report.append(new String(buffer,0,length,StandardCharsets.UTF_8));
            } catch(IOException e) {
                report.append("Could not read the saved crash report.\n");
            }
        }
        return report.toString();
    }

    private static class DrillLevel {
        final int attempts,minFt,maxFt;
        DrillLevel(int attempts,int minFt,int maxFt) {this.attempts=attempts;this.minFt=minFt;this.maxFt=maxFt;}
        int needed() { return (int)Math.ceil(attempts*.75); }
    }

    private static class Drill {
        final String id,category,name,description,noun,hit,miss;
        boolean newDistanceEachAttempt,noDistance;
        double reachFactor;
        String[] lies;
        String liesLabel="Lie: ";
        String tips="";
        DrillLevel[] levels;
        Drill(String id,String category,String name,String description,String noun,String hit,String miss) {
            this.id=id;this.category=category;this.name=name;this.description=description;
            this.noun=noun;this.hit=hit;this.miss=miss;
        }
        Drill each() { newDistanceEachAttempt=true;return this; }
        Drill scaled(double factor) { reachFactor=factor;return this; }
        Drill noDistance() { noDistance=true;return this; }
        Drill lies(String label,String... values) { liesLabel=label;lies=values;return this; }
        Drill tips(String text) { tips=text;return this; }
        Drill levels(DrillLevel... values) { levels=values;return this; }
    }

    private static class DrillRound {
        Drill drill; int level; int[] distances; String[] lies; boolean[] made; int taken;
        int bestRun() {
            int best=0,run=0;
            for(int i=0;i<taken;i++) { run=made[i]?run+1:0; best=Math.max(best,run); }
            return best;
        }
        int currentRun() {
            int run=0;
            for(int i=0;i<taken;i++) run=made[i]?run+1:0;
            return run;
        }
    }

    // A player's driver reach: logged average distance, or an arm-speed estimate when none is saved.
    private int playerReach() {
        double best=prefs.getFloat("player_best_feet",0);
        if(best>=100)return (int)Math.min(550,best);
        double average=prefs.getFloat("player_average_feet",0);
        if(average>=100)return (int)Math.min(500,average);
        return (int)Math.max(120,Math.min(550,estimateFeet(referenceDriver(),prefs.getInt("player_arm_speed_mph",55))));
    }

    private int roundTo5(double value) { return (int)Math.round(value/5.0)*5; }

    private int[] drillRange(Drill d,DrillLevel l) {
        if(d.reachFactor<=0)return new int[]{l.minFt,l.maxFt};
        double reach=playerReach()*d.reachFactor;
        int low=Math.max(20,roundTo5(reach*l.minFt/100.0));
        int high=Math.max(low,roundTo5(reach*l.maxFt/100.0));
        return new int[]{low,high};
    }

    private Drill[] drills() {
        String[] lies={"Behind a tree, need a turnover","Behind a tree, need a hyzer","Tight gap in the woods",
            "Low ceiling, need a skip shot","Off the fairway in the rough","Downhill lie, basket below you",
            "Uphill lie, basket above you","Off-balance lie","Forced roller line",
            "Against an OB edge, no run-up"};
        String[] warmups={"Wrist circles, slow and controlled","Forearm pronation and supination (palm up, palm down)",
            "Wrist flexor stretch, arm straight","Reverse wrist curls with a light weight or band",
            "Forehand shadow swings, no disc","Band pulls to your forehand power pocket","Fingertip pushups on a wall"};
        String proAccuracy="Pro advice: commit to a line before power. Throw at 75-85% effort, pick a small spot instead of the whole fairway, and finish balanced. If you miss, fix the release angle first, not the effort.";
        return new Drill[]{
            new Drill("c1","Putting","C1 putting ladder","Random spot inside the circle (33 ft or less). Make a run of putts in a row.","putts","Made it","Missed")
                .tips("Pro advice: aim at a spot behind the chains, keep your weight balanced, use the same routine every putt, and finish with your hand pointing at the target. Pros repeat their routine so a miss doesn't change the next putt.")
                .levels(new DrillLevel(5,10,15),new DrillLevel(5,15,22),new DrillLevel(8,20,28),
                    new DrillLevel(10,25,33),new DrillLevel(12,28,33)),
            new Drill("c2","Putting","C2 putting ladder","Random spot from 33 to 66 ft. Make a run of putts in a row.","putts","Made it","Missed")
                .tips("Pro advice: from C2, use a step putt or a jump putt to add power, aim for the top of the basket, and give the disc a small hyzer or flat line so it settles into the chains.")
                .levels(new DrillLevel(5,33,40),new DrillLevel(6,40,50),new DrillLevel(8,50,60),new DrillLevel(10,55,66)),
            new Drill("mix","Putting","Random circle gauntlet","A new random distance for every putt, from 10 to 66 ft.","putts","Made it","Missed").each()
                .tips("Pro advice: change your stance and power for the distance each time, and take one deep breath so each putt is its own shot.")
                .levels(new DrillLevel(5,10,33),new DrillLevel(6,10,45),new DrillLevel(8,10,55),new DrillLevel(10,10,66)),
            new Drill("approach","Approach","Approach to the circle","Throw a putter or midrange and land inside the circle (33 ft or less from the basket). Distances scale to your average distance and arm speed.","approaches","In the circle","Missed the circle").each().scaled(1.0)
                .tips("Pro advice: pick the landing spot, not the basket, and leave yourself a stress-free putt (under 20 ft, uphill when possible). A slower, controlled throw beats a hard one you can't repeat.")
                .levels(new DrillLevel(5,30,40),new DrillLevel(6,35,55),new DrillLevel(8,45,70),new DrillLevel(10,55,80)),
            new Drill("scramble","Scramble","Scramble saves","A random bad lie and distance each time. Get the up-and-down: land inside the circle and make the putt to save par. Distances scale to your distance.","scrambles","Saved it","Bogey").each().scaled(1.0)
                .lies("Lie: ",lies)
                .tips("Pro advice: take the safe shot back to the fairway when the risky line is below 50%. Choose the lie and the shot, then commit. Playing it safe and making the putt beats going for the hero throw.")
                .levels(new DrillLevel(5,15,40),new DrillLevel(6,20,55),new DrillLevel(8,30,70),new DrillLevel(10,40,85)),
            new Drill("mid","Distance control","Midrange accuracy","Throw a midrange to a target distance and land inside a 30 ft wide fairway within about 8% of the distance. Distances scale to you.","throws","Hit the target","Missed").scaled(.65)
                .tips(proAccuracy)
                .levels(new DrillLevel(5,55,70),new DrillLevel(5,65,80),new DrillLevel(8,75,90),new DrillLevel(10,85,100)),
            new Drill("fairway","Distance control","Fairway driver control","Throw a fairway driver to a target distance, accurately, inside a 40 ft wide fairway. Example: throw 225 ft 5 times. Distances scale to you.","throws","In the fairway at distance","Missed the fairway").scaled(.85)
                .tips(proAccuracy)
                .levels(new DrillLevel(5,55,70),new DrillLevel(6,65,80),new DrillLevel(8,75,90),new DrillLevel(10,85,100)),
            new Drill("distance","Distance control","Distance driver control","Throw a distance driver to a target distance and finish inside a 60 ft wide fairway. Distances scale to you.","throws","In the fairway at distance","Missed the fairway").scaled(1.0)
                .tips(proAccuracy+" More distance comes from clean timing and hip rotation, not from squeezing the disc harder.")
                .levels(new DrillLevel(5,55,70),new DrillLevel(6,65,80),new DrillLevel(8,75,90),new DrillLevel(10,85,100)),
            new Drill("tee","Distance control","Tee-shot fairway test","Play it like a tee box: a random hole length and shot shape every throw. Pick the disc you would throw on the course. Hit the fairway (about 40 ft wide) and mark it. Your fairway % shows what to expect on the course.","tee shots","Found the fairway","Missed the fairway").each().scaled(1.0)
                .lies("Shot: ","Flat backhand, straight hole","Hyzer line, fade right to left (RHBH)","Turnover line, S-curve (RHBH)","Forehand line","Tight wooded fairway, low ceiling","Open hole, wind in your face","Gentle dogleg")
                .tips("Pro advice: on the course, throw the disc and line you can put in the fairway 8 times out of 10, not the one that goes farthest. Track your fairway % and move toward the shot that scores best.")
                .levels(new DrillLevel(6,50,75),new DrillLevel(8,60,90),new DrillLevel(10,70,100),new DrillLevel(10,80,110)),
            new Drill("flipup","Throw types","Hyzer flip-ups","Throw an understable disc on a slight hyzer so it flips up to flat and lands flat on the line, not on edge. Distances scale to you.","throws","Flipped up & landed flat","Fell over / burned in").scaled(.8)
                .tips("Pro advice: start with 10-15 degrees of hyzer and enough speed to flip the disc. If it never flips, throw harder or use a more understable disc. Too much hyzer makes it fade without flipping.")
                .levels(new DrillLevel(5,55,70),new DrillLevel(6,65,80),new DrillLevel(8,75,90),new DrillLevel(10,85,100)),
            new Drill("flex","Throw types","Anhyzer flex shots","Throw an overstable disc on anhyzer so it turns over, then flexes back to flat and fades. Finish inside the fairway with the S-curve. Distances scale to you.","throws","Flexed & finished in fairway","Turned over / missed").scaled(.9)
                .tips("Pro advice: use a stable or overstable disc, release with 10-20 degrees of anhyzer and good speed. The disc should turn right, hold, then fade back left (reverse for lefties). Too much anhyzer makes it roll.")
                .levels(new DrillLevel(5,55,70),new DrillLevel(6,65,80),new DrillLevel(8,75,90),new DrillLevel(10,85,100)),
            new Drill("spike","Throw types","Spike hyzers","Throw a hard hyzer that drops steeply and stops near the target, so it doesn't skip far. Hit a spot within about 15 ft. Distances scale to you.","throws","Spiked within 15 ft","Skipped long or short").scaled(.6)
                .tips("Pro advice: use an overstable disc, release with about 45 degrees of hyzer and a bit of nose-up, and aim above the landing spot. Slow, loose arm gives a softer landing.")
                .levels(new DrillLevel(5,55,70),new DrillLevel(6,65,80),new DrillLevel(8,75,90),new DrillLevel(10,85,100)),
            new Drill("forehand","Forehand","Forehand accuracy","Throw a forehand (sidearm) to a target distance and land inside a 30 ft wide fairway. Distances scale to you.","throws","Hit the target","Missed").scaled(.75)
                .tips("Pro advice: point your elbow at the target, keep your wrist firm, and snap through with your index and middle finger. Use a smooth flick, not an arm-only throw. Most forehand misses come from the wrist breaking early.")
                .levels(new DrillLevel(5,50,65),new DrillLevel(6,60,75),new DrillLevel(8,70,85),new DrillLevel(10,80,100)),
            new Drill("forearm","Forehand","Forearm warm-up reps","Warm up your forearm and wrist before forehand throws. Each attempt is one slow, clean rep. Do a few before every round.","reps","Clean rep","Sloppy rep").noDistance()
                .lies("Exercise: ",warmups)
                .tips("Pro advice: warm up your forearm, wrist and elbow gently for 5 minutes before forehand throws. Stop if you feel sharp pain. Soreness on the outside of the elbow is a common forehand overuse problem, so build volume slowly.")
                .levels(new DrillLevel(8,0,0),new DrillLevel(10,0,0),new DrillLevel(12,0,0),new DrillLevel(15,0,0))
        };
    }

    private int drillsCompleted(Drill d) { return prefs.getInt("train_"+d.id+"_done",0); }

    private int bucketWidth(String id) { return "c1".equals(id)||"c2".equals(id)||"mix".equals(id)?10:25; }

    private void bump(String key) { prefs.edit().putInt(key,prefs.getInt(key,0)+1).apply(); }

    private void recordStat(String id,int feet,boolean hit) {
        int bucket=bucketWidth(id)==10?feet/10:feet/25;
        bump("stat_"+id+"_att");bump("stat_"+id+"_b"+bucket+"_att");
        if(hit){bump("stat_"+id+"_hit");bump("stat_"+id+"_b"+bucket+"_hit");}
    }

    private void recordAttempt(Drill d,int feet,boolean hit) {
        if(d.noDistance)return;
        recordStat(d.id,feet,hit);
        if("mix".equals(d.id))recordStat(feet<=33?"c1":"c2",feet,hit);
    }

    private String percent(int hit,int att) { return att==0?"–":Math.round(100.0*hit/att)+"%"; }

    private void addStatsCard() {
        LinearLayout c=card();
        c.addView(cardLabel("YOUR PERCENTAGES"));
        boolean any=false;
        for(Drill d:drills()) {
            if(d.noDistance)continue;
            int att=prefs.getInt("stat_"+d.id+"_att",0);
            int rounds=prefs.getInt("train_"+d.id+"_rounds",0);
            if(att==0&&"mix".equals(d.id))continue;
            if(att==0)continue;
            any=true;
            TextView t=new TextView(this);
            t.setTextColor(INK);t.setTextSize(15);t.setTypeface(null,1);t.setPadding(0,dp(8),0,0);
            t.setText(d.name+": "+percent(prefs.getInt("stat_"+d.id+"_hit",0),att)+"  ("+prefs.getInt("stat_"+d.id+"_hit",0)+"/"+att+")");
            c.addView(t);
            int width=bucketWidth(d.id);
            StringBuilder b=new StringBuilder();
            for(int i=0;i<60;i++) {
                int ba=prefs.getInt("stat_"+d.id+"_b"+i+"_att",0);
                if(ba==0)continue;
                if(b.length()>0)b.append("\n");
                b.append(i*width).append("–").append(i*width+width-1).append(" ft: ")
                    .append(percent(prefs.getInt("stat_"+d.id+"_b"+i+"_hit",0),ba)).append("  (")
                    .append(prefs.getInt("stat_"+d.id+"_b"+i+"_hit",0)).append("/").append(ba).append(")");
            }
            c.addView(smallText(b.toString()));
            int first=prefs.getInt("train_"+d.id+"_first",0);
            c.addView(smallText("Goals passed on the first try: "+first+(rounds>0?" of "+rounds+" rounds played":"")));
        }
        if(!any)c.addView(smallText("Play a drill and every attempt is scored here: make % by distance and overall for C1, C2, approach, midrange, fairway, distance and tee shots."));
        content.addView(c,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    // ---- Measured throws: GPS marks at release and landing (foreground only, nothing but the distance is saved) ----
    private static final int LOCATION_REQUEST=77;
    private ThrowMeasure.Mark throwStart,throwLand;
    private int throwDiscIndex=0;
    private android.location.LocationListener gpsListener;
    private final android.os.Handler gpsHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable gpsTimeout;
    private boolean pendingMarkIsStart;
    // Optional flight notes for the throw being measured: indexes into FLIGHT_OPTIONS.
    private final int[] flightSel=new int[9];
    private static final String[] FLIGHT_TITLES={"Release angle","Shot","Power","Early flight","Turn you saw","Fade you saw","Where it finished","Landing","Wind"};
    private static final String[][] FLIGHT_OPTIONS={
        {"Flat","Hyzer ~10°","Hyzer ~20°","Hyzer ~30°","Anhyzer ~10°","Anhyzer ~20°","Anhyzer ~30°"},
        {"Backhand","Forehand"},
        {"Full power","Controlled","Easy"},
        {"Not sure","Flipped up toward flat","Held its angle","Dropped early"},
        {"Not sure","No turn","Slight turn","Big turn"},
        {"Not sure","No fade","Slight fade","Hard fade"},
        {"Not sure","Far to the fade side (~45 ft)","Fade side (~30 ft)","Slightly fade side (~12 ft)","Straight","Slightly turn side (~12 ft)","Turn side (~25 ft)","Far to the turn side (~45 ft)"},
        {"Stuck or slid a little","Skipped or rolled some","Rolled far"},
        {"Calm","Light headwind","Light tailwind","Light crosswind","Strong wind"}};
    private static final double[] HYZER_VALUES={0,.33,.67,1,-.33,-.67,-1};
    private static final double[] FINISH_FEET={Double.NaN,-45,-30,-12,0,12,25,45};

    private ArrayList<Disc> throwDiscChoices() {
        ArrayList<Disc> list=discsInCurrentBag();
        if(list.isEmpty())list=new ArrayList<>(discs);
        return list;
    }

    private org.json.JSONArray throwLog() {
        try { return new org.json.JSONArray(prefs.getString("throw_log","[]")); }
        catch(org.json.JSONException e) { return new org.json.JSONArray(); }
    }

    private FlightModel.Spec throwSpec(JSONObject o) {
        return new FlightModel.Spec(o.optDouble("w",175),o.optDouble("sp"),o.optDouble("gl"),o.optDouble("tu"),o.optDouble("fa"),o.optInt("st"));
    }

    private void showThrows() {
        content.removeAllViews();
        addTitle("Measured throws","Mark where you threw from and where the disc landed. Distances are measured on this phone with GPS, never uploaded, and used to calibrate your flight estimates.");
        final ArrayList<Disc> choices=throwDiscChoices();
        if(choices.isEmpty()) {
            addEmptyCard("No discs yet","Add a disc to a bag first, then measure a throw with it.");
            return;
        }
        if(throwDiscIndex>=choices.size())throwDiscIndex=0;

        LinearLayout c=card();
        c.addView(cardLabel("MEASURE A THROW"));
        Spinner discSpinner=new Spinner(this);
        ArrayList<String> labels=new ArrayList<>();
        for(Disc d:choices)labels.add(d.brand+" "+d.name+" · "+d.flightNumbers());
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        discSpinner.setAdapter(adapter);
        discSpinner.setSelection(throwDiscIndex);
        discSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p,View v,int pos,long id) { throwDiscIndex=pos; }
            public void onNothingSelected(AdapterView<?> p) {}
        });
        c.addView(discSpinner);
        c.addView(smallText("Stand still at your release spot, tap Mark start, and keep the phone out where it can see the sky. Then walk to the disc and tap Mark landing. Location is only read while you are on this screen."));
        final TextView startStatus=smallText(throwStart==null?"Start: not marked":"Start marked  ·  accuracy ±"+Math.round(throwStart.accuracyM*ThrowMeasure.METERS_TO_FEET)+" ft");
        startStatus.setTextColor(INK);
        final TextView landStatus=smallText(throwLand==null?"Landing: not marked":"Landing marked  ·  accuracy ±"+Math.round(throwLand.accuracyM*ThrowMeasure.METERS_TO_FEET)+" ft");
        landStatus.setTextColor(INK);
        c.addView(cardLabel("HOW DID IT FLY? (OPTIONAL)"));
        c.addView(smallText("Fade side is where the disc falls at the end (left for a right-hand backhand). Turn side is the other way. Anything you set here is saved with the throw."));
        for(int k=0;k<FLIGHT_TITLES.length;k++)addFlightSpinner(c,k);
        Button markStart=primaryButton("1. Mark start");
        markStart.setOnClickListener(v->beginMark(true,startStatus));
        c.addView(startStatus);
        c.addView(markStart,matchWrap(dp(48)));
        Button markLand=primaryButton("2. Mark landing");
        markLand.setOnClickListener(v->{
            if(throwStart==null){toast("Mark the start first.");return;}
            beginMark(false,landStatus);
        });
        c.addView(landStatus);
        c.addView(markLand,matchWrap(dp(48)));
        if(throwStart!=null&&throwLand!=null) {
            final double ft=ThrowMeasure.distanceFeet(throwStart,throwLand);
            final double err=ThrowMeasure.uncertaintyFeet(throwStart,throwLand);
            Disc d=choices.get(throwDiscIndex);
            int predicted=estimateFeet(d,activeMph());
            TextView result=smallText("Measured "+Math.round(ft)+" ft  ±"+Math.round(err)+" ft   ·   estimate for this disc "+predicted+" ft"+
                (err>ThrowMeasure.MAX_USABLE_ERROR_FT?"\nThe GPS error is large, so this throw will be saved but not used for calibration. Try again outdoors with a clear sky, or enter a distance by hand.":""));
            result.setTextColor(INK);result.setTextSize(16);result.setPadding(0,dp(8),0,dp(4));
            c.addView(result);
            Button save=primaryButton("Save this throw");
            save.setOnClickListener(v->{saveThrow(d,ft,err,false);throwStart=null;throwLand=null;showThrows();});
            c.addView(save,matchWrap(dp(48)));
        }
        Button manual=secondaryButton("Enter a distance by hand instead");
        manual.setOnClickListener(v->promptManualThrow(choices.get(throwDiscIndex)));
        c.addView(manual,matchWrap(dp(46)));
        if(throwStart!=null||throwLand!=null) {
            Button reset=secondaryButton("Clear marks");
            reset.setOnClickListener(v->{throwStart=null;throwLand=null;showThrows();});
            c.addView(reset,matchWrap(dp(42)));
        }
        content.addView(c,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));

        addCalibrationCard();
        addStabilityCard();
        addThrowHistoryCard();
    }

    private void promptManualThrow(final Disc d) {
        final EditText dist=decimalNumberField("Distance (feet)");
        LinearLayout form=new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20),dp(4),dp(20),dp(8));
        form.addView(formLabel("Distance measured with a tape, rangefinder or by pacing (feet)"));form.addView(dist);
        new AlertDialog.Builder(this).setTitle(d.name).setView(form).setNegativeButton("Cancel",null)
            .setPositiveButton("Save",(dialog,which)->{
                double ft=parseProfileDistance(dist.getText().toString());
                if(Double.isNaN(ft)||ft<10){toast("Enter a distance from 10 to 2000 feet.");return;}
                saveThrow(d,ft,0,true);showThrows();
            }).show();
    }

    private void addFlightSpinner(LinearLayout c,final int k) {
        TextView label=smallText(FLIGHT_TITLES[k]);label.setTextColor(INK);label.setPadding(0,dp(6),0,0);
        c.addView(label);
        Spinner sp=new Spinner(this);
        sp.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,FLIGHT_OPTIONS[k]));
        sp.setSelection(flightSel[k]);
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p,View v,int pos,long id) { flightSel[k]=pos; }
            public void onNothingSelected(AdapterView<?> p) {}
        });
        c.addView(sp,matchWrap(dp(44)));
    }

    // The disc's identity without its stability notch, so saved throws still match after a stability change.
    private String discIdent(Disc d) {
        String key=d.key();
        return d.stability==0?key:key.substring(0,key.lastIndexOf("|s"));
    }

    private void saveThrow(Disc d,double feet,double errFeet,boolean manual) {
        try {
            JSONObject o=new JSONObject();
            o.put("t",System.currentTimeMillis());
            o.put("name",d.brand+" "+d.name);o.put("id",discIdent(d));
            o.put("w",d.weight);o.put("sp",d.speed);o.put("gl",d.glide);o.put("tu",d.turn);o.put("fa",d.fade);o.put("st",d.stability);
            o.put("ft",Math.round(feet));o.put("err",Math.round(errFeet));
            o.put("mph",activeMph());o.put("manual",manual);
            double hyz=HYZER_VALUES[flightSel[0]];
            o.put("hyz",hyz);o.put("rel",flightSel[0]);o.put("shot",flightSel[1]);o.put("pow",flightSel[2]);
            o.put("early",flightSel[3]);o.put("turnSeen",flightSel[4]);o.put("fadeSeen",flightSel[5]);
            o.put("fin",flightSel[6]);o.put("roll",flightSel[7]);o.put("wind",flightSel[8]);o.put("lh",leftHanded);
            o.put("pred",FlightModel.releaseFeet(d.spec(),activeMph(),(float)hyz,airDensityFactor()));
            org.json.JSONArray log=throwLog();
            log.put(o);
            prefs.edit().putString("throw_log",log.toString()).apply();
            for(int k=3;k<=6;k++)flightSel[k]=0;
            toast("Throw saved");
        } catch(org.json.JSONException e) { toast("Couldn't save the throw."); }
    }

    // Strong wind and long rolls don't say much about the disc, so they stay out of calibration.
    private boolean cleanThrow(JSONObject o) {
        return o.optInt("wind")!=4&&o.optInt("roll")!=2;
    }

    // Ratio of measured to estimated carry for every usable driver throw, using today's arm speed and the release angle used.
    private ArrayList<Double> throwRatios() {
        ArrayList<Double> ratios=new ArrayList<>();
        org.json.JSONArray log=throwLog();
        for(int i=0;i<log.length();i++) {
            JSONObject o=log.optJSONObject(i);
            if(o==null||!cleanThrow(o))continue;
            if(!ThrowMeasure.usableForCalibration(o.optDouble("sp"),o.optDouble("ft"),o.optDouble("err")))continue;
            int predicted=FlightModel.releaseFeet(throwSpec(o),activeMph(),(float)o.optDouble("hyz",0),airDensityFactor());
            if(predicted>0)ratios.add(o.optDouble("ft")/predicted);
        }
        return ratios;
    }

    // Disc stability suggestions from where flat backhand throws finished compared with the model, once a disc has enough throws.
    private void addStabilityCard() {
        java.util.LinkedHashMap<String,ArrayList<Double>> diffs=new java.util.LinkedHashMap<>();
        java.util.HashMap<String,Disc> owner=new java.util.HashMap<>();
        for(Disc d:discs)owner.put(discIdent(d),d);
        org.json.JSONArray log=throwLog();
        for(int i=0;i<log.length();i++) {
            JSONObject o=log.optJSONObject(i);
            if(o==null||!cleanThrow(o))continue;
            Disc d=owner.get(o.optString("id"));
            int fin=o.optInt("fin");
            if(d==null||fin<=0||o.optInt("rel")!=0||o.optInt("shot")!=0||o.optInt("pow")==2)continue;
            double expected=FlightModel.estimateLateralFeet(d.spec(),o.optInt("mph",activeMph()));
            if(!diffs.containsKey(d.name))diffs.put(d.name,new ArrayList<Double>());
            diffs.get(d.name).add(FINISH_FEET[fin]-expected);
        }
        LinearLayout c=null;
        for(String name:diffs.keySet()) {
            ArrayList<Double> list=diffs.get(name);
            Disc d=null;
            for(Disc x:discs)if(x.name.equals(name))d=x;
            if(d==null||list.size()<ThrowMeasure.MIN_THROWS_TO_CALIBRATE)continue;
            double diff=ThrowMeasure.median(list);
            int next=diff>12?d.stability-1:diff<-12?d.stability+1:d.stability;
            if(next<-1||next>1||next==d.stability)continue;
            if(c==null){c=card();c.addView(cardLabel("DISC STABILITY SUGGESTIONS"));}
            final Disc target=d;final int newStability=next;
            TextView t=smallText(d.brand+" "+d.name+": in "+list.size()+" flat backhand throws it finished about "+Math.round(Math.abs(diff))+" ft more to the "+
                (diff>0?"turn":"fade")+" side than the chart shows. Mark it "+(next<0?"understable":next>0?"overstable":"neutral")+"?");
            t.setTextColor(INK);t.setPadding(0,dp(4),0,dp(4));
            c.addView(t);
            Button apply=secondaryButton("Mark "+d.name+" "+(next<0?"understable":next>0?"overstable":"neutral"));
            apply.setOnClickListener(v->{
                String oldKey=target.key();
                target.stability=newStability;
                String newKey=target.key();
                for(Bag bag:bags) {
                    int i=bag.discKeys.indexOf(oldKey);
                    if(i>=0){bag.discKeys.remove(i);if(!bag.discKeys.contains(newKey))bag.discKeys.add(i,newKey);}
                }
                saveData();toast("Stability updated. You can change it again from the disc's edit screen.");showThrows();
            });
            c.addView(apply,matchWrap(dp(44)));
        }
        if(c!=null)content.addView(c,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void shareThrowLog() {
        Intent send=new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT,"DiscFlight measured throws");
        send.putExtra(Intent.EXTRA_TEXT,"DISCFLIGHT_THROWS_V1\n"+throwLog().toString());
        try { startActivity(Intent.createChooser(send,"Share throw log")); }
        catch(android.content.ActivityNotFoundException e) { toast("No app is available to share the log."); }
    }

    private void addCalibrationCard() {
        LinearLayout c=card();
        c.addView(cardLabel("CALIBRATE MY FLIGHTS"));
        ArrayList<Double> ratios=throwRatios();
        double ratio=ThrowMeasure.typicalRatio(ratios);
        if(ratios.size()<ThrowMeasure.MIN_THROWS_TO_CALIBRATE) {
            c.addView(smallText("Measure at least "+ThrowMeasure.MIN_THROWS_TO_CALIBRATE+" good distance-driver throws (speed 9 or more, 100 ft or longer, GPS error under "+Math.round(ThrowMeasure.MAX_USABLE_ERROR_FT)+" ft) before your estimates can be adjusted. You have "+ratios.size()+"."));
        } else {
            TextView t=smallText("Across "+ratios.size()+" driver throws, you throw about "+Math.round(ratio*100)+"% of the estimate.");
            t.setTextColor(INK);t.setTextSize(15);c.addView(t);
            if(Math.abs(ratio-1)<.04)c.addView(smallText("Your profile already matches your measured throws."));
            else {
                c.addView(smallText("Calibrating updates your average driver distance (and your best, if you threw farther), which recalculates your arm speed and every chart. You can undo it."));
                Button apply=primaryButton("Update my profile from these throws");
                apply.setOnClickListener(v->applyThrowCalibration(ratio));
                c.addView(apply,matchWrap(dp(48)));
            }
        }
        if(prefs.contains("calib_prev_avg")) {
            Button undo=secondaryButton("Undo last calibration");
            undo.setOnClickListener(v->{
                prefs.edit().putFloat("player_average_feet",prefs.getFloat("calib_prev_avg",0))
                    .putFloat("player_best_feet",prefs.getFloat("calib_prev_best",0))
                    .remove("calib_prev_avg").remove("calib_prev_best").apply();
                updateArmSpeedsFromDistances();
                toast("Profile restored");showThrows();
            });
            c.addView(undo,matchWrap(dp(44)));
        }
        c.addView(smallText("GPS measures release-to-landing distance only, not the flight path. Wind, release angle and the disc rolling after it lands all affect the number."));
        content.addView(c,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void applyThrowCalibration(final double ratio) {
        double oldAvg=prefs.getFloat("player_average_feet",0),oldBest=prefs.getFloat("player_best_feet",0);
        final double newAvg=Math.round(estimateFeet(referenceDriver(),prefs.getInt("player_arm_speed_mph",55))*ratio);
        double longest=0;
        org.json.JSONArray log=throwLog();
        for(int i=0;i<log.length();i++) {
            JSONObject o=log.optJSONObject(i);
            if(o!=null&&ThrowMeasure.usableForCalibration(o.optDouble("sp"),o.optDouble("ft"),o.optDouble("err")))longest=Math.max(longest,o.optDouble("ft"));
        }
        final double newBest=Math.max(oldBest,longest);
        new AlertDialog.Builder(this).setTitle("Update profile?")
            .setMessage("Average distance: "+formatWeight(oldAvg)+" → "+formatWeight(newAvg)+" ft\nPersonal best: "+formatWeight(oldBest)+" → "+formatWeight(newBest)+" ft")
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Update",(dialog,which)->{
                prefs.edit().putFloat("calib_prev_avg",(float)oldAvg).putFloat("calib_prev_best",(float)oldBest)
                    .putFloat("player_average_feet",(float)newAvg).putFloat("player_best_feet",(float)newBest).apply();
                updateArmSpeedsFromDistances();
                showThrows();
            }).show();
    }

    private void addThrowHistoryCard() {
        LinearLayout c=card();
        c.addView(cardLabel("SAVED THROWS"));
        final org.json.JSONArray log=throwLog();
        if(log.length()==0)c.addView(smallText("No measured throws yet."));
        java.text.DateFormat df=java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT);
        for(int i=log.length()-1;i>=0;i--) {
            final int index=i;
            JSONObject o=log.optJSONObject(i);
            if(o==null)continue;
            int pred=FlightModel.releaseFeet(throwSpec(o),activeMph(),(float)o.optDouble("hyz",0),airDensityFactor());
            String err=o.optBoolean("manual")?"entered by hand":"±"+o.optInt("err")+" ft GPS";
            TextView row=smallText(o.optString("name")+"  ·  "+o.optInt("ft")+" ft  ("+err+")\n"+FLIGHT_OPTIONS[0][Math.max(0,Math.min(6,o.optInt("rel")))]+(o.optInt("fin")>0?"  ·  "+FLIGHT_OPTIONS[6][o.optInt("fin")]:"")+"\nEstimate now "+pred+" ft  ·  "+df.format(new java.util.Date(o.optLong("t")))+"  ·  tap to delete");
            row.setPadding(0,dp(6),0,dp(6));
            row.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Delete this throw?")
                .setNegativeButton("Cancel",null)
                .setPositiveButton("Delete",(dialog,which)->{
                    org.json.JSONArray kept=new org.json.JSONArray();
                    for(int k=0;k<log.length();k++)if(k!=index)kept.put(log.opt(k));
                    prefs.edit().putString("throw_log",kept.toString()).apply();
                    showThrows();
                }).show());
            c.addView(row);
        }
        if(log.length()>0) {
            Button shareLog=secondaryButton("Share throw log (for sim testing)");
            shareLog.setOnClickListener(v->shareThrowLog());
            c.addView(shareLog,matchWrap(dp(44)));
            Button clear=secondaryButton("Delete all saved throws");
            clear.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Delete all saved throws?")
                .setMessage("Your profile stays as it is.")
                .setNegativeButton("Cancel",null)
                .setPositiveButton("Delete all",(dialog,which)->{prefs.edit().remove("throw_log").apply();showThrows();}).show());
            c.addView(clear,matchWrap(dp(44)));
        }
        content.addView(c,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void beginMark(boolean isStart,TextView status) {
        pendingMarkIsStart=isStart;
        if(checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)!=android.content.pm.PackageManager.PERMISSION_GRANTED) {
            new AlertDialog.Builder(this).setTitle("Precise location")
                .setMessage("DiscFlight needs your precise location for the moment you mark each end of a throw, to measure the distance. It is only read while this screen is open, it stays on this phone, and only the distance is saved.")
                .setNegativeButton("Not now",null)
                .setPositiveButton("Continue",(d,w)->requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION},LOCATION_REQUEST)).show();
            return;
        }
        collectMark(isStart,status);
    }

    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(code,permissions,results);
        if(code!=LOCATION_REQUEST)return;
        if(results.length>0&&results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)toast("Location allowed. Tap the mark button again.");
        else toast("Precise location is needed to measure a throw. You can still enter a distance by hand.");
    }

    private void collectMark(final boolean isStart,final TextView status) {
        stopGps();
        final android.location.LocationManager lm=(android.location.LocationManager)getSystemService(Context.LOCATION_SERVICE);
        if(lm==null||!lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)) {
            toast("Turn on location (GPS) in your phone settings.");
            return;
        }
        final ArrayList<ThrowMeasure.Fix> fixes=new ArrayList<>();
        final int[] good={0};
        final Runnable finish=()->{
            stopGps();
            ThrowMeasure.Mark m=ThrowMeasure.markFromFixes(fixes);
            if(m==null){toast("No GPS signal. Move to a clearer spot and try again.");if(page.equals("throws"))showThrows();return;}
            if(isStart)throwStart=m;else throwLand=m;
            if(m.accuracyM>ThrowMeasure.GOOD_ACCURACY_M*1.5)toast("GPS accuracy is weak here (±"+Math.round(m.accuracyM*ThrowMeasure.METERS_TO_FEET)+" ft).");
            if(page.equals("throws"))showThrows();
        };
        gpsListener=new android.location.LocationListener() {
            public void onLocationChanged(android.location.Location loc) {
                if(!loc.hasAccuracy())return;
                fixes.add(new ThrowMeasure.Fix(loc.getLatitude(),loc.getLongitude(),loc.getAccuracy()));
                if(loc.getAccuracy()<=ThrowMeasure.GOOD_ACCURACY_M)good[0]++;
                status.setText("Reading GPS… "+fixes.size()+" readings  ·  now ±"+Math.round(loc.getAccuracy()*ThrowMeasure.METERS_TO_FEET)+" ft. Stand still.");
                if(good[0]>=6)finish.run();
            }
            public void onStatusChanged(String provider,int st,Bundle extras) {}
            public void onProviderEnabled(String provider) {}
            public void onProviderDisabled(String provider) {}
        };
        try {
            lm.requestLocationUpdates(android.location.LocationManager.GPS_PROVIDER,1000,0,gpsListener);
        } catch(SecurityException e) { toast("Location permission was denied.");stopGps();return; }
        status.setText("Reading GPS… stand still for a few seconds.");
        gpsTimeout=finish;
        gpsHandler.postDelayed(finish,25000);
    }

    private void stopGps() {
        if(gpsTimeout!=null){gpsHandler.removeCallbacks(gpsTimeout);gpsTimeout=null;}
        if(gpsListener!=null) {
            android.location.LocationManager lm=(android.location.LocationManager)getSystemService(Context.LOCATION_SERVICE);
            if(lm!=null)lm.removeUpdates(gpsListener);
            gpsListener=null;
        }
    }

    @Override protected void onPause() {
        stopGps();
        super.onPause();
    }


    private void showTraining() {
        content.removeAllViews();
        addTitle("Training","A goal counts when you hit at least 75% of the attempts in a row. Passing unlocks the next goal.");
        TextView scaleNote=smallText("Distance goals scale to you: reach "+playerReach()+" ft, based on your average distance or arm speed in Profile. Accuracy counts as much as distance.");
        scaleNote.setPadding(dp(4),0,dp(4),dp(12));
        content.addView(scaleNote);
        addStatsCard();
        String lastCategory="";
        for(final Drill d:drills()) {
            if(!d.category.equals(lastCategory)) {
                lastCategory=d.category;
                TextView heading=new TextView(this);
                heading.setText(d.category);
                heading.setTextColor(primaryText);heading.setTextSize(17);heading.setTypeface(null,1);
                heading.setPadding(dp(4),dp(8),0,dp(8));
                content.addView(heading);
            }
            LinearLayout c=card();
            c.addView(cardLabel(d.name.toUpperCase()));
            c.addView(smallText(d.description));
            if(!d.tips.isEmpty()) {
                TextView tipText=smallText(d.tips);
                tipText.setPadding(0,dp(8),0,0);
                tipText.setTextColor(primaryText);
                c.addView(tipText);
            }
            int done=drillsCompleted(d);
            for(int i=0;i<d.levels.length;i++) {
                final int level=i;
                DrillLevel l=d.levels[i];
                TextView row=new TextView(this);
                row.setTextColor(INK);row.setTextSize(15);
                row.setPadding(0,dp(12),0,dp(2));
                int[] range=drillRange(d,l);
                String where=d.noDistance?"slow and clean":(d.newDistanceEachAttempt?"random ":"")+range[0]+"–"+range[1]+" ft";
                row.setText("Goal "+(i+1)+": "+l.attempts+" "+d.noun+", "+where+"\nNeed "+l.needed()+" in a row"
                    +(i<done?"   ✓ Completed":i==done?"":"   🔒 Locked"));
                c.addView(row);
                if(i==done) {
                    Button start=primaryButton(done>0||prefs.getInt("train_"+d.id+"_tries",0)>0?"Try goal "+(i+1):"Start goal "+(i+1));
                    start.setOnClickListener(v->startDrillRound(d,level));
                    c.addView(start,matchWrap(dp(46)));
                } else if(i<done) {
                    TextView again=linkButton("Practice again");
                    again.setOnClickListener(v->startDrillRound(d,level));
                    c.addView(again);
                }
            }
            content.addView(c,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    private void startDrillRound(Drill d,int level) {
        DrillLevel l=d.levels[level];
        DrillRound r=new DrillRound();
        r.drill=d;r.level=level;r.distances=new int[l.attempts];r.made=new boolean[l.attempts];
        r.lies=new String[l.attempts];
        java.util.Random random=new java.util.Random();
        int[] range=drillRange(d,l);
        int shared=range[0]+random.nextInt(range[1]-range[0]+1);
        for(int i=0;i<l.attempts;i++) {
            r.distances[i]=d.newDistanceEachAttempt?range[0]+random.nextInt(range[1]-range[0]+1):shared;
            if(d.reachFactor>0)r.distances[i]=roundTo5(r.distances[i]);
            if(d.lies!=null)r.lies[i]=d.noDistance?d.lies[i%d.lies.length]:d.lies[random.nextInt(d.lies.length)];
        }
        trackEvent("training_round");
        showDrillRound(r);
    }

    private void showDrillRound(final DrillRound r) {
        content.removeAllViews();
        final DrillLevel l=r.drill.levels[r.level];
        final int needed=l.needed();
        addTitle(r.drill.name,"Goal "+(r.level+1)+": "+needed+" in a row out of "+l.attempts+" "+r.drill.noun+".");
        boolean passed=r.bestRun()>=needed;
        int remaining=l.attempts-r.taken;
        boolean failed=!passed&&(remaining<=0||(r.currentRun()+remaining<needed&&remaining<needed));
        LinearLayout c=card();
        c.addView(cardLabel("ATTEMPT "+Math.min(r.taken+1,l.attempts)+" OF "+l.attempts));
        if(!passed&&!failed) {
            if(!r.drill.noDistance) {
                TextView dist=new TextView(this);
                dist.setText(r.distances[r.taken]+" ft");
                dist.setTextColor(INK);dist.setTextSize(44);dist.setTypeface(null,1);
                c.addView(dist);
                if(r.drill.reachFactor>0)
                    c.addView(smallText("Land within "+Math.max(10,roundTo5(r.distances[r.taken]*.08))+" ft of the target distance, inside the fairway."));
            }
            if(r.lies[r.taken]!=null) {
                TextView lie=new TextView(this);
                lie.setText(r.drill.liesLabel+r.lies[r.taken]);
                lie.setTextColor(primaryText);lie.setTextSize(17);lie.setPadding(0,0,0,dp(6));
                c.addView(lie);
            }
            c.addView(smallText("Current streak: "+r.currentRun()+"   •   Best streak: "+r.bestRun()+" / "+needed));
            Button made=primaryButton(r.drill.hit);
            made.setOnClickListener(v->{recordAttempt(r.drill,r.distances[r.taken],true);r.made[r.taken]=true;r.taken++;showDrillRound(r);});
            LinearLayout.LayoutParams mp=matchWrap(dp(56));mp.topMargin=dp(14);
            c.addView(made,mp);
            Button missed=secondaryButton(r.drill.miss);
            missed.setOnClickListener(v->{recordAttempt(r.drill,r.distances[r.taken],false);r.made[r.taken]=false;r.taken++;showDrillRound(r);});
            LinearLayout.LayoutParams xp=matchWrap(dp(52));xp.topMargin=dp(8);
            c.addView(missed,xp);
        } else {
            int makes=0;
            for(int i=0;i<r.taken;i++)if(r.made[i])makes++;
            TextView result=new TextView(this);
            result.setTextColor(INK);result.setTextSize(20);result.setTypeface(null,1);
            String roundsKey="train_"+r.drill.id+"_L"+r.level+"_rounds";
            if(prefs.getInt(roundsKey,0)==0&&passed)bump("train_"+r.drill.id+"_first");
            bump(roundsKey);bump("train_"+r.drill.id+"_rounds");
            if(passed) {
                result.setText("Goal complete!");
                if(r.level>=drillsCompleted(r.drill))
                    prefs.edit().putInt("train_"+r.drill.id+"_done",r.level+1).apply();
                trackEvent("training_goal_passed");
            } else {
                result.setText("Not this time");
                prefs.edit().putInt("train_"+r.drill.id+"_tries",prefs.getInt("train_"+r.drill.id+"_tries",0)+1).apply();
            }
            c.addView(result);
            c.addView(smallText("Longest streak "+r.bestRun()+" (needed "+needed+"). "+makes+" of "+r.taken+" "+r.drill.noun+" hit."));
            final boolean hasNext=passed&&r.level+1<r.drill.levels.length;
            if(passed&&!hasNext)c.addView(smallText("That was the last goal in this drill. Nice work!"));
            Button again=primaryButton(hasNext?"Start next goal  ›":passed?"Repeat this goal":"Try this goal again");
            again.setOnClickListener(v->startDrillRound(r.drill,hasNext?r.level+1:r.level));
            LinearLayout.LayoutParams ap=matchWrap(dp(56));ap.topMargin=dp(14);
            c.addView(again,ap);
        }
        content.addView(c,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));
        if(!r.drill.tips.isEmpty()) {
            TextView tipText=smallText(r.drill.tips);
            tipText.setTextColor(primaryText);
            tipText.setPadding(dp(4),0,dp(4),dp(10));
            content.addView(tipText);
        }
        Button exit=secondaryButton(passed||failed?"Back to training":"Quit round");
        exit.setOnClickListener(v->showPage("training"));
        content.addView(exit,matchWrap(dp(46)));
    }

    private void showFlight() {
        content.removeAllViews();
        addTitle("Flight path","See an illustrative path at different arm speeds.");
        if (discs.isEmpty()) {
            addCardHeader("Start your collection");
            addBody("Add a disc to see its flight path, flight numbers, and estimated carry.");
            Button add=primaryButton("Add your first disc");
            add.setOnClickListener(v->showAddDiscDialog());
            content.addView(add,matchWrap(dp(52)));
            return;
        }

        final ArrayList<Disc> choices=discsInCurrentBag();
        Disc focusDisc=null;
        if (focusDiscKey!=null) {
            for(Disc candidate:discs)if(candidate.key().equals(focusDiscKey))focusDisc=candidate;
            if(focusDisc!=null&&!choices.contains(focusDisc))choices.add(focusDisc);
            comparisonKeys.clear();compareAll=false;
        }
        if (choices.isEmpty()) {
            addCardHeader("Your "+currentBag+" bag is empty");
            addBody("Add discs to this bag or switch to My discs to explore your collection.");
            Button add=primaryButton("Add discs to this bag");
            add.setOnClickListener(v->showPage("bags"));
            content.addView(add,matchWrap(dp(52)));
            TextView all=linkButton("View all discs");
            all.setOnClickListener(v->showPage("collection"));
            content.addView(all,matchWrap(dp(46)));
            return;
        }

        final LinearLayout selectorCard=card();
        selectorCard.addView(cardLabel("ACTIVE BAG"));
        Spinner bagSpinner=new Spinner(this);
        ArrayAdapter<String> bagAdapter=new ArrayAdapter<>(this,
            android.R.layout.simple_spinner_item,bagNames());
        bagAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        bagSpinner.setAdapter(bagAdapter);
        int activeIndex=bagNames().indexOf(currentBag);
        bagSpinner.setSelection(Math.max(0,activeIndex));
        selectorCard.addView(bagSpinner,matchWrap(dp(46)));
        selectorCard.addView(cardLabel("DISC"));
        final Spinner discSpinner=new Spinner(this);
        ArrayAdapter<Disc> discAdapter=new ArrayAdapter<Disc>(this,
            android.R.layout.simple_spinner_item,choices) {
            @Override public View getView(int position,View convertView,ViewGroup parent) {
                Disc d=getItem(position);
                return discRow(d.brand,d.name,d.plastic,d.flightNumbers()+" "+d.stabilityShort(),d.color);
            }
            @Override public View getDropDownView(int position,View convertView,ViewGroup parent) {
                Disc d=getItem(position);
                return discRow(d.brand,d.name,d.plastic,d.flightNumbers()+" "+d.stabilityShort(),d.color);
            }
        };
        discAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        discSpinner.setAdapter(discAdapter);
        if (focusDisc!=null) discSpinner.setSelection(choices.indexOf(focusDisc));
        else if (selectedDiscKey!=null) {
            for(int i=0;i<choices.size();i++)if(choices.get(i).key().equals(selectedDiscKey))discSpinner.setSelection(i);
        }
        focusDiscKey=null;
        selectorCard.addView(discSpinner,matchWrap(dp(46)));
        selectorCard.addView(cardLabel("THROWING HAND"));
        final Spinner handSpinner=new Spinner(this);
        ArrayAdapter<String> handAdapter=new ArrayAdapter<>(this,
            android.R.layout.simple_spinner_item,
            new String[]{"Right-hand backhand","Left-hand backhand"});
        handAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        handSpinner.setAdapter(handAdapter);
        handSpinner.setSelection(leftHanded?1:0);
        selectorCard.addView(handSpinner,matchWrap(dp(46)));
        content.addView(selectorCard,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));

        final FlightView graph=new FlightView(this);
        graph.setBackground(round(SURFACE,dp(24)));
        LinearLayout.LayoutParams graphParams=matchWrap(dp(440));
        graphParams.topMargin=dp(14);
        content.addView(graph,graphParams);
        final LinearLayout releaseCard=card();
        releaseCard.setPadding(dp(10),dp(10),dp(10),dp(8));
        final TextView releaseLabel=new TextView(this);
        releaseLabel.setTextColor(INK);releaseLabel.setTextSize(15);releaseLabel.setTypeface(null,1);
        releaseCard.addView(releaseLabel);
        final ReleaseSlider releaseSlider=new ReleaseSlider(this);
        releaseCard.addView(releaseSlider,matchWrap(dp(62)));
        LinearLayout.LayoutParams releaseParams=matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT);
        releaseParams.topMargin=dp(3);
        content.addView(releaseCard,releaseParams);
        final TextView graphKey=smallText("Red = release and straight • orange = turn • yellow = fade (disc slowing down)");
        graphKey.setPadding(dp(6),dp(4),dp(6),dp(6));
        content.addView(graphKey);
        final TextView assumptions=smallText("Estimate only: calm air, flat ground, a controlled flat release, typical spin, new plastic, and elevation "+formatWeight(prefs.getFloat("player_elevation_ft",DEFAULT_ELEVATION_FT))+" ft. Wind, release angle, spin and disc wear will change real flights.");
        assumptions.setTextSize(12);
        assumptions.setPadding(dp(6),0,dp(6),dp(6));
        content.addView(assumptions);
        final TextView comparisonLegend=smallText("");
        comparisonLegend.setVisibility(View.GONE);
        comparisonLegend.setPadding(dp(6),dp(2),dp(6),dp(8));
        content.addView(comparisonLegend);

        Button compare=secondaryButton("Compare flights");
        compare.setOnClickListener(v->{trackEvent("compare_open");showCompareDialog();});
        LinearLayout.LayoutParams compareParams=matchWrap(dp(48));
        compareParams.bottomMargin=dp(12);
        if(featureOn("compare"))content.addView(compare,compareParams);

        final LinearLayout speedCard=card();
        speedCard.addView(cardLabel("THROW POWER"));
        final TextView speedLabel=new TextView(this);
        speedLabel.setTextColor(INK);
        speedLabel.setTextSize(18);
        speedLabel.setTypeface(null,1);
        speedLabel.setText(activeMph()+" mph");
        speedCard.addView(speedLabel);
        final boolean haveBest=prefs.getInt("player_max_arm_speed_mph",0)>0;
        if(haveBest) {
            LinearLayout powerRow=new LinearLayout(this);
            Button typical=prefs.getBoolean("use_best_throw",false)?secondaryButton("Average throw"):primaryButton("Average throw");
            Button bestThrow=prefs.getBoolean("use_best_throw",false)?primaryButton("Best throw"):secondaryButton("Best throw");
            typical.setOnClickListener(v->{prefs.edit().putBoolean("use_best_throw",false).apply();showFlight();});
            bestThrow.setOnClickListener(v->{prefs.edit().putBoolean("use_best_throw",true).apply();showFlight();});
            LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,dp(46),1);left.rightMargin=dp(6);
            LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,dp(46),1);left.leftMargin=dp(0);
            powerRow.addView(typical,left);powerRow.addView(bestThrow,right);
            LinearLayout.LayoutParams rowParams=matchWrap(dp(46));rowParams.topMargin=dp(8);
            speedCard.addView(powerRow,rowParams);
        }
        TextView speedHelp=smallText("Calculated from your average"+(haveBest?" and best":"")+" distance driver throws in Profile. Distance is a rough guide to speed, so treat it as a range: about "+speedRangeText(activeMph())+".");
        speedCard.addView(speedHelp);
        TextView editSpeed=linkButton("Edit my distances");
        editSpeed.setOnClickListener(v->showPage("profile"));
        speedCard.addView(editSpeed,matchWrap(dp(38)));
        content.addView(speedCard,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout numbers=card();
        TextView numbersHead=cardLabel("FLIGHT NUMBERS");
        numbers.addView(numbersHead);
        TextView numbersValue=new TextView(this);
        numbersValue.setTextColor(INK);
        numbersValue.setTextSize(20);
        numbersValue.setTypeface(null,1);
        numbers.addView(numbersValue);
        TextView estimate=new TextView(this);
        estimate.setTextColor(MUTED);
        estimate.setTextSize(14);
        estimate.setPadding(0,dp(7),0,0);
        numbers.addView(estimate);
        TextView plasticNote=smallText("");
        plasticNote.setPadding(0,dp(8),0,0);
        numbers.addView(plasticNote);
        Button editDisc=secondaryButton("Edit disc info");
        LinearLayout.LayoutParams editParams=matchWrap(dp(46));
        editParams.topMargin=dp(10);
        editDisc.setOnClickListener(v->{
            if(choices.isEmpty())return;
            showEditDiscDialog(choices.get(Math.max(0,Math.min(discSpinner.getSelectedItemPosition(),choices.size()-1))));
        });
        numbers.addView(editDisc,editParams);
        content.addView(numbers,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));

        final LinearLayout guideCard=card();
        guideCard.addView(cardLabel("HOW IT FLIES & RELEASE TIPS"));
        final TextView guideText=new TextView(this);
        guideText.setTextColor(INK);guideText.setTextSize(14);guideText.setLineSpacing(dp(2),1f);
        guideCard.addView(guideText);
        content.addView(guideCard,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));

        final Runnable update=new Runnable() {
            public void run() {
                if (choices.isEmpty()) return;
                Disc d=choices.get(Math.max(0,Math.min(discSpinner.getSelectedItemPosition(),choices.size()-1)));
                selectedDiscKey=d.key();
                int mph=activeMph();
                plasticNote.setText(plasticCharacteristics(d.brand,d.plastic));
                ArrayList<Disc> flightDiscs=comparisonDiscs();
                if(flightDiscs.isEmpty())flightDiscs.add(d);
                float hyzer=leftHanded?releaseSlide:-releaseSlide;
                graph.setRelease(hyzer);
                graph.setDiscs(flightDiscs,mph,leftHanded);
                releaseSlider.setDiscColor(colorFromName(d.color));
                releaseSlider.setup(releaseSlide,leftHanded,()->{releaseSlide=releaseSlider.position();run();});
                int tilt=Math.round(Math.abs(releaseSlide)*35);
                releaseLabel.setText(hyzer==0f?"Flat release":(hyzer>0?"Hyzer  ":"Anhyzer  ")+tilt+"°");
                graphKey.setText("Red = release and straight • orange = turn • yellow = fade (disc slowing down)"
                    +(hyzer==0f?"":"\nDotted grey line = the same disc thrown flat"));
                speedLabel.setText(mph+" mph");
                boolean comparing=compareAll||!comparisonKeys.isEmpty();
                guideCard.setVisibility(comparing?View.GONE:View.VISIBLE);
                if(!comparing)guideText.setText(releaseGuide(d,mph));
                if(comparing) {
                    numbersHead.setText("COMPARISON");
                    StringBuilder lines=new StringBuilder();
                    SpannableStringBuilder legend=new SpannableStringBuilder();
                    for(int i=0;i<flightDiscs.size();i++) {
                        Disc item=flightDiscs.get(i);
                        if(lines.length()>0)lines.append("\n");
                        lines.append(item.name).append("  ·  ")
                            .append(item.flightNumbers()).append("  ·  ")
                            .append(releaseFeet(item,mph,hyzer)).append(" ft");
                        if(legend.length()>0)legend.append("\n");
                        int start=legend.length();
                        legend.append("● ");
                        legend.setSpan(new ForegroundColorSpan(comparisonColor(i)),
                            start,legend.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        legend.append(item.name).append("  ·  T ").append(formatFlightValue(item.turn))
                            .append(" / F ").append(formatFlightValue(item.fade)).append("  ·  ")
                            .append(Integer.toString(releaseFeet(item,mph,hyzer))).append(" ft");
                    }
                    numbersValue.setText(lines.toString());
                    estimate.setText("Estimated carry at "+mph+" mph");
                    comparisonLegend.setText(legend);
                    comparisonLegend.setVisibility(View.VISIBLE);
                    compare.setText(compareAll?"Mapping all discs":"Comparing "+flightDiscs.size()+" discs");
                } else {
                    numbersHead.setText("FLIGHT NUMBERS");
                    numbersValue.setText(d.flightNumbers()+"   "+d.stabilityShort()+" ("+d.stabilityLabel()+")");
                    estimate.setText("Illustrative carry  •  "+releaseFeet(d,mph,hyzer)+" ft  ·  "+
                        (hyzer==0f?estimatedFinish(d,mph,leftHanded):(hyzer>0?"thrown on hyzer":"thrown on anhyzer")));
                    comparisonLegend.setVisibility(View.GONE);
                    compare.setText("Compare flights");
                }
            }
        };
        discSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p,View v,int pos,long id) { update.run(); }
            public void onNothingSelected(AdapterView<?> p) {}
        });
        handSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p,View v,int pos,long id) {
                boolean selectedLeft=pos==1;
                if(selectedLeft!=leftHanded) {
                    leftHanded=selectedLeft;
                    prefs.edit().putBoolean("leftHanded",leftHanded).apply();
                    update.run();
                }
            }
            public void onNothingSelected(AdapterView<?> p) {}
        });
        bagSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p,View v,int pos,long id) {
                String chosen=(String)p.getItemAtPosition(pos);
                if (!chosen.equals(currentBag)) {
                    trackEvent("bag_switch");
                    currentBag=chosen; saveData(); showFlight();
                }
            }
            public void onNothingSelected(AdapterView<?> p) {}
        });
        update.run();
        TextView note=smallText("Illustrative top-down "+(leftHanded?"LHBH":"RHBH")+" path. Turn and fade are shown as estimated lateral feet, not measured flight data. Real flights vary with wind, release angle, spin, and disc condition.");
        note.setPadding(dp(4),dp(12),dp(4),dp(8));
        content.addView(note);
    }

    private String releaseGuide(Disc d,int mph) {
        double power=armSpeedRatio(d,mph);
        double t=d.effectiveTurn()*Math.pow(power,1.2);
        double f=d.effectiveFade()*fadeFactor(power);
        String turnDir=leftHanded?"left":"right",fadeDir=leftHanded?"right":"left";
        int recommended=(int)Math.round(d.speed*3+27);
        double average=prefs.getFloat("player_average_feet",0);
        int estimate=estimateFeet(d,mph);
        StringBuilder g=new StringBuilder();
        String kind=d.speed>=10?"Distance driver":d.speed>=7?"Fairway driver":d.speed>=4?"Midrange":"Putter";
        double idx=f+t;
        String profile=idx>=2.5?"overstable":idx<=0?"understable":idx<=1.2?"stable to slightly understable":"stable to slightly overstable";
        g.append(kind).append(", ").append(profile).append(" at your arm speed");
        if(d.stability!=0)g.append(" (marked ").append(d.stabilityLabel().toLowerCase(java.util.Locale.ROOT)).append(" in this plastic)");
        g.append(".\n");
        g.append("Built to fly as rated at about ").append(recommended).append(" mph; your saved arm speed is ")
            .append(mph).append(" mph (").append(Math.round(power*100)).append("%). ");
        if(power<.8) g.append("That's below what this disc wants, so expect it to fade early and carry short. A slower disc will give you a cleaner flight.\n");
        else if(power>1.15) g.append("You have more power than this disc needs, so it will turn more than its numbers suggest, especially flat or on anhyzer.\n");
        else g.append("That's a good match, so the numbers should hold.\n");
        if(average>0&&d.speed>=9&&estimate>average*1.1)
            g.append("Your logged average is ").append((int)average).append(" ft, below this disc's ").append(estimate)
                .append(" ft estimate. Expect it to land nearer your average until your speed improves.\n");
        if(d.ratingAdjusted())
            g.append("Rated ").append(formatFlightValue(d.turn)).append(" turn, but real flights rarely turn that much. Most throws fly closer to ")
                .append(formatFlightValue(Math.round(d.fieldTurn()*2)/2.0)).append(" turn with about ")
                .append(formatFlightValue(Math.round(d.fieldFade()*2)/2.0)).append(" fade, and plastic stability can move it either way. Use the stability setting if yours flies differently.\n");
        if(d.stability>0&&d.fieldTurn()<=-1)
            g.append("Marked overstable: it keeps its turn, but pulls out of the turn sooner and starts a stronger fade ").append(fadeDir).append(" earlier.\n");
        else if(d.stability>0)
            g.append("Marked overstable: no extra turn, just a stronger fade ").append(fadeDir).append(".\n");
        g.append("\nFLAT RELEASE\n");
        if(d.speed<=3) {
            g.append("Flies straight and floats with very little turn or fade. It is dependable for touch shots, and a hard throw will still fade ").append(fadeDir).append(" at the end.\n");
        } else if(t<=-2.5) {
            g.append("Turns ").append(turnDir).append(" early and keeps drifting ").append(turnDir).append(" for most of the flight, often finishing well ").append(turnDir).append(" of center. Fade ").append(fadeDir).append(" is small or late.\n");
        } else if(t<=-1.2) {
            g.append("Flies straight at first, turns gently ").append(turnDir).append(", then fades back ").append(fadeDir).append(f>=2?" at the end":" slightly").append(" in an S-shape.\n");
        } else if(t<=-.4) {
            g.append("Turns a little ").append(turnDir).append(" and then holds that line with ").append(f>=2?"a soft fade back ":"almost no fade back ").append("to the ").append(fadeDir).append(".\n");
        } else if(f>=3) {
            g.append("Flies straight for a good while, then fades hard ").append(fadeDir).append(" at the end of the flight.\n");
        } else if(f>=2) {
            g.append("Flies straight for most of the flight before a moderate fade ").append(fadeDir).append(".\n");
        } else {
            g.append("Flies pretty straight for a long way before a soft fade ").append(fadeDir).append(" at the end.\n");
        }
        if(t<=-3.2) g.append("At your arm speed a flat release can keep turning over and land on its edge, becoming a roller.\n");
        g.append("\nHYZER RELEASE (slight tilt)\n");
        if(t<=-2.5) g.append("Flips up toward flat, holds a straight line, then fades ").append(fadeDir).append(". It is the best way to get a straight flight from this disc.\n");
        else if(t<=-1.2) g.append("Holds a straighter line than flat with less ").append(turnDir).append(" turn, and the fade ").append(fadeDir).append(" comes in earlier.\n");
        else g.append("Fades ").append(fadeDir).append(" sooner and finishes ").append(fadeDir).append(" of where a flat throw lands, with a bit less distance. Add more tilt for more ").append(fadeDir).append(" finish.\n");
        g.append("\nANHYZER RELEASE (slight tilt)\n");
        if(t<=-2.5) g.append("Turns hard ").append(turnDir).append(" and holds that angle for most of the flight, with little or no fade back.\n");
        else if(t<=-1.2) g.append("Turns ").append(turnDir).append(" and holds that angle. Because it is understable, it will most often reach the ground before the fade ever starts; with extra speed it may flex out and fade ").append(fadeDir).append(" very late.\n");
        else if(f>=3) g.append("Starts ").append(turnDir).append(" and flies straight to a gentle ").append(turnDir).append(" line, then fades back ").append(fadeDir).append(" late. It is a good shape for a controlled S-curve.\n");
        else g.append("Drifts ").append(turnDir).append(" and holds it longer, then fades back ").append(fadeDir).append(" late and softly.\n");
        if(t<=-2.5) {
            g.append("\nROLLER THROW\n");
            g.append("Throw it with a lot of anhyzer and a low release. The disc turns ").append(turnDir)
                .append(" until it nose-dives, lands on its edge and rolls for much of the distance. Rollers are strategic for low ceilings, tunnels, long gaps and getting past obstacles. Disc golfers often reach for very understable molds like the Rollo and Founder for this. Expect it to roll ")
                .append(turnDir).append(" and then fade ").append(fadeDir).append(" as it loses speed. Throw it on a hyzer instead if you want it to flip up and fly straight.\n");
        }
        g.append("\nThese tips come from the disc's flight numbers, plastic stability, and your arm speed. They are guidance, not measured flight data, and wind, release angle and disc wear change real flights.");
        return g.toString();
    }

    private ArrayList<Disc> comparisonDiscs() {
        ArrayList<Disc> result=new ArrayList<>();
        if(compareAll) result.addAll(discs);
        else if(!comparisonKeys.isEmpty())
            for(Disc d:discs)if(comparisonKeys.contains(d.key()))result.add(d);
        return result;
    }

    private int comparisonColor(int index) {
        int[] palette={Color.rgb(103,80,164),Color.rgb(0,121,107),Color.rgb(198,74,85),
            Color.rgb(38,113,176),Color.rgb(213,126,37),Color.rgb(120,126,49)};
        return palette[index%palette.length];
    }

    private boolean compareByFlight=false;

    private void showCompareDialog() {
        final HashSet<String> selected=new HashSet<>(comparisonKeys);
        if(compareAll)for(Disc d:discs)selected.add(d.key());
        if(selectedDiscKey!=null)selected.add(selectedDiscKey);
        showCompareDialog(selected);
    }

    private void showCompareDialog(final HashSet<String> selected) {
        final ArrayList<Disc> sorted=new ArrayList<>(discs);
        java.util.Collections.sort(sorted,(x,y)->{
            if(compareByFlight) {
                int c=Double.compare(x.speed,y.speed);
                if(c==0)c=Double.compare(y.glide,x.glide);
                if(c==0)c=Double.compare(x.turn,y.turn);
                if(c==0)c=Double.compare(x.fade,y.fade);
                if(c!=0)return c;
            }
            int c=naturalCompare(x.name,y.name);
            return c!=0?c:naturalCompare(x.brand,y.brand);
        });
        final String[] names=new String[sorted.size()];
        final boolean[] checked=new boolean[sorted.size()];
        for(int i=0;i<sorted.size();i++) {
            Disc d=sorted.get(i);
            names[i]=d.brand+" "+d.name+"  ("+d.flightNumbers()+")";
            checked[i]=selected.contains(d.key());
        }
        final AlertDialog[] holder=new AlertDialog[1];
        LinearLayout header=new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(20),dp(16),dp(20),dp(8));
        TextView headerTitle=new TextView(this);
        headerTitle.setText("Compare disc flights");
        headerTitle.setTextColor(INK);headerTitle.setTextSize(20);headerTitle.setTypeface(null,1);
        header.addView(headerTitle);
        Button mapAll=primaryButton("Map All Discs");
        mapAll.setOnClickListener(v->{
            comparisonKeys.clear();compareAll=true;
            holder[0].dismiss();showFlight();
        });
        LinearLayout.LayoutParams mapParams=matchWrap(dp(50));
        mapParams.topMargin=dp(10);
        header.addView(mapAll,mapParams);
        Button sort=secondaryButton(compareByFlight?"Sorted by flight numbers (tap for A–Z)":"Sorted A–Z (tap for flight numbers)");
        sort.setOnClickListener(v->{
            HashSet<String> keep=new HashSet<>();
            for(int i=0;i<sorted.size();i++)if(checked[i])keep.add(sorted.get(i).key());
            compareByFlight=!compareByFlight;
            holder[0].dismiss();
            showCompareDialog(keep);
        });
        LinearLayout.LayoutParams sortParams=matchWrap(dp(46));
        sortParams.topMargin=dp(6);
        header.addView(sort,sortParams);
        if(compareByFlight)header.addView(smallText("Lowest speed first; same speed: higher glide first, then more understable."));
        AlertDialog dialog=new AlertDialog.Builder(this)
            .setCustomTitle(header)
            .setMultiChoiceItems(names,checked,(d,which,isChecked)->checked[which]=isChecked)
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Compare selected",(d,w)->{
                comparisonKeys.clear();
                for(int i=0;i<sorted.size();i++)if(checked[i])comparisonKeys.add(sorted.get(i).key());
                compareAll=false;
                showFlight();
            })
            .create();
        holder[0]=dialog;
        dialog.show();
    }


    private int estimateFeet(Disc d,int mph) {
        return FlightModel.estimateFeet(d.spec(),mph,airDensityFactor());
    }

    // Typical arm speed from the average driver distance, and a full-power speed from the best throw.
    private void updateArmSpeedsFromDistances() {
        double avg=prefs.getFloat("player_average_feet",0),best=prefs.getFloat("player_best_feet",0);
        SharedPreferences.Editor e=prefs.edit();
        if(avg>=100)e.putInt("player_arm_speed_mph",armSpeedForDriverFeet(avg));
        if(best>=100)e.putInt("player_max_arm_speed_mph",armSpeedForDriverFeet(best));
        else e.remove("player_max_arm_speed_mph");
        e.apply();
    }

    // The arm speed the flight charts use: typical, or full power when the player picks their best throw.
    private int activeMph() {
        int max=prefs.getInt("player_max_arm_speed_mph",0);
        if(prefs.getBoolean("use_best_throw",false)&&max>0)return max;
        return prefs.getInt("player_arm_speed_mph",55);
    }

    // Distance only roughly pins down speed (form, spin and release angle also matter), so show about +/-10%.
    private String speedRangeText(int mph) {
        int low=Math.max(20,(int)Math.round(mph*.9)),high=(int)Math.round(mph*1.1);
        return low+"–"+high+" mph";
    }

    private Disc referenceDriver() { return new Disc("","Driver","","",175,12,5,-1,3); }

    private int armSpeedForDriverFeet(double feet) {
        return FlightModel.armSpeedForDriverFeet(feet,airDensityFactor());
    }

    private int estimateLateralFeet(Disc d,int mph) { return FlightModel.estimateLateralFeet(d.spec(),mph); }

    private double fadeFactor(double power) { return FlightModel.fadeFactor(power); }

    private double armSpeedRatio(Disc disc,int mph) { return FlightModel.armSpeedRatio(disc.spec(),mph); }

    private String estimatedFinish(Disc d,int mph,boolean leftHandedThrow) {
        int offset=estimateLateralFeet(d,mph)*(leftHandedThrow?-1:1);
        if(offset==0)return "finishes near center";
        return "finishes "+Math.abs(offset)+" ft "+(offset>0?"right":"left");
    }

    private ArrayList<CatalogDisc> catalog() {
        ArrayList<CatalogDisc> c=new ArrayList<>();
        addCatalog(c,"Prodigy","400,500,500 Spectrum,750,400 Spectrum,400 Glimmer,400G,300,350G,Air Spectrum,Flight Foam",
            "A1|Green|4|2|0|5",
            "A2|Green|4|2|0|4",
            "A3|Green|4|3|0|3",
            "A4|Green|4|3|-1|3",
            "A5|Green|4|3|0|2",
            "Archive|Green|5|5|0|2",
            "D Model OS|Orange|13|5|0|4",
            "D Model S|Orange|13|6|0|2",
            "D Model US|Orange|13|6|-3|1",
            "D1|Orange|12|5|0|4",
            "D1 Max|Orange|13|5|-1|3",
            "D2|Orange|12|5|0|3",
            "D2 Max|Orange|13|5|-1|2",
            "D2 Pro|Orange|13|5|-1|3",
            "D2 Signature (Falcor)|Orange|13|6|-1|2.5",
            "D3|Orange|12|5|-1|3",
            "D3 Max|Orange|13|5|-2|2",
            "D4|Orange|12|5|-2|2",
            "D4 Max|Orange|13|5|-3|2",
            "D6|Orange|12|6|-3|2",
            "Distortion|Green|4|3|0|3",
            "F Model OS|Blue|10|5|2|4",
            "F Model S|Blue|10|5|1|3",
            "F Model US|Blue|10|5|-2|1",
            "F1|Blue|8|4|-1|3",
            "F2|Blue|8|4|-1|2",
            "F3|Blue|8|5|-2|2",
            "F5|Blue|8|6|-2|1",
            "F7|Blue|8|6|-3|1",
            "F9|Blue|8|6|-4|0.5",
            "FX-2|Blue|9|4|0|3",
            "FX-3|Blue|9|5|-1|2",
            "FX-4|Blue|9|5|-2|2",
            "Feedback|Blue|9|5|-1|3",
            "H1|Blue|10|4|0|3",
            "H2|Blue|10|4|-1|3",
            "H3|Blue|10|5|-1|1",
            "H4|Blue|10|5|-2|1",
            "H5|Blue|10|5|-3|1",
            "H7|Blue|10|5|-4|1",
            "M Model S|Green|6|4|0|3",
            "M Model US|Green|4|5|-1|1",
            "M1|Green|5|4|0|3",
            "M2|Green|5|4|0|2",
            "M3|Green|5|4|0|1",
            "M4|Green|5|5|-1|1",
            "M5|Green|5|5|-3|1",
            "MX-1|Green|5|3|0|4",
            "MX-2|Green|5|4|0|3",
            "MX-3|Green|5|4|0|1",
            "NERF Driver|Blue|9|4|-2|2",
            "NERF Midrange|Green|4|5|-2|1",
            "NERF Putter|White|2|2|0|1",
            "NERF Ultimate|White|1|2|-3|0.5",
            "P Model OS|White|3|4|0|3",
            "P Model S|White|3|5|0|2",
            "P Model US|White|3|5|-1|1",
            "PA1|White|3|3|0|2.5",
            "PA2|White|3|3|0|2",
            "PA3|White|3|3|0|1",
            "PA4|White|3|3|-1|1",
            "PA5|White|3|4|-2|0.5",
            "PX-3|White|3|3|0|2",
            "Pivot|White|3|4|0|0.5",
            "Reverb|Orange|13|5|0|3.5",
            "Rook|White|3|5|-1|1",
            "Shadowfax|Blue|9|5|-1|2.5",
            "Stryder|Green|6|4|0|3",
            "Waco|Green|5|5|0|1",
            "X2|Orange|12|5|0|2",
            "X3|Orange|12|6|-1|2",
            "X4|Orange|12|6|-2|2",
            "X5|Orange|12|6|-3|2",
            "h6|Orange|11|5|-3|1");
        addCatalog(c,"Lone Star Disc","Alpha,Bravo,Charlie,Victor,Delta,Glow",
            "Armadillo|White|1|2|0|1",
            "Artemis|Green|4|4|0|3",
            "BB6|Green|4|5|-2|1",
            "Bash|White|2|3|0|2",
            "Bayonet|Orange|13|5|-2|2",
            "Bearkat|Green|5|5|-2|1",
            "Benny|White|3|4|0|2",
            "Bluebonnet|White|2|3|0|1",
            "Bowie|Orange|13|5|-1|3",
            "Brazos|Blue|7|5|0|3",
            "Bull Snake|White|3|2|0|4",
            "Cactus|Blue|10|5|-2|2",
            "Chuck|Green|5|5|-2|1",
            "Chupacabra|Blue|9|3|0|4",
            "Copperhead|White|3|4|0|2",
            "Crockett|Orange|13|5|-1|3",
            "Curl|Orange|11|5|-1|2",
            "Desperado|Blue|9|5|-2|1",
            "Dos X|Blue|8|4|-1|2",
            "Frio|Blue|7|5|-1|1",
            "Growler|Orange|12|6|-3|2",
            "Guadalupe|Blue|7|6|-2|2",
            "Harpoon|Green|4|3|0|2",
            "Harrier|Orange|12|6|-3|2",
            "Horny Toad|Green|4|3|0|3",
            "Houston|Green|5|5|0|2",
            "Jack Rabbit|White|3|3|0|3",
            "Lariat|Blue|9|5|-1|1",
            "Lone Wolf|Green|5|5|-3|1",
            "Mad Cat|Blue|9|5|0|2",
            "Middy|Green|5|5|0|3",
            "Mockingbird|Blue|7|5|-2|1",
            "Nimitz|Orange|11|5|-1|3",
            "Penny Putter (Premium)|White|3|4|0|2",
            "Penny Putter (Victor)|White|3|5|-1|1",
            "Prickly Pear|White|3|3|-1|1",
            "Rig|Green|6|6|-2|2",
            "Rio Grande|Blue|7|5|-2|1",
            "Seguin|Orange|13|5|0|3",
            "Spur|Blue|9|4|0|3",
            "Tex|Green|6|5|-3|1",
            "Texas Ranger|Green|5|5|-1|1",
            "The Dome|Blue|8|6|-3|1",
            "Tombstone|Orange|13|4|0|4",
            "Trinity|Blue|7|5|0|2",
            "Tumbleweed|Blue|10|6|-4|1",
            "Walker|Green|5|3|0|4",
            "Warbird|Orange|12|6|-1|3",
            "Wrangler|Blue|9|5|-1|2",
            "Yellow Rose|White|2|4|0|1");
        addCatalog(c,"Hooligan","Primo,Primo Glow,Vision,Flux,Hard,Medium,Soft",
            "Yeet|Orange|12|5|-1|3",
            "Vibe|Orange|11|5|-2|2",
            "Thread|Blue|9|5|-1|1",
            "Flip|Green|5|6|-4|1",
            "Rope|Green|5|5|0|1",
            "Cash|White|3|3|0|2",
            "Dime|White|2|4|0|1");
        c.add(new CatalogDisc("Innova","Destroyer","Star,Champion,GStar","Orange",12,5,-1,3));
        c.add(new CatalogDisc("Innova","Leopard","DX,Champion,Star","Blue",6,5,-2,1));
        c.add(new CatalogDisc("Innova","Roadrunner","DX,Champion,Star","Yellow",9,5,-4,1));
        c.add(new CatalogDisc("Innova","Teebird","DX,Champion,Star,GStar","Yellow",7,5,0,2));
        c.add(new CatalogDisc("Innova","Firebird","DX,Champion,Star","Red",9,3,0,4));
        c.add(new CatalogDisc("Innova","Roc","DX,Champion,Star","Green",4,4,0,3));
        c.add(new CatalogDisc("Innova","Mako3","DX,Champion,Star","Blue",5,5,0,0));
        c.add(new CatalogDisc("Innova","Aviar","DX,Champion,Star","Yellow",2,3,0,1));
        c.add(new CatalogDisc("Innova","Shryke","Star,Champion,GStar","Blue",13,6,-2,2));
        c.add(new CatalogDisc("Innova","Lynx","Proto Glow DX,Glow Champion","Green",7,6,-2,1));
        c.add(new CatalogDisc("Innova","Rollo","Star,Champion,DX","Pink",5,6,-4,1));
        c.add(new CatalogDisc("Innova","Jay","Star,Champion,DX","Blue",5,5,0,1));
        c.add(new CatalogDisc("Innova","Gorgon","Star,Champion,GStar,Pro","Purple",10,6,-2,1));
        c.add(new CatalogDisc("Innova","Racer","Star,GStar","Blue",12,5,-1,3));
        c.add(new CatalogDisc("Innova","Charger","Star,GStar,Proto Glow Champion","Orange",13,5,-1,2));
        c.add(new CatalogDisc("Innova","Hawkeye","Star,Champion,GStar","Green",7,5,-1,1));
        c.add(new CatalogDisc("Discraft","Zone","Z,ESP,Titanium","Blue",4,3,0,3));
        c.add(new CatalogDisc("Discraft","Buzzz","Z,ESP,Titanium,Buzzz SS","Green",5,4,-1,1));
        c.add(new CatalogDisc("Discraft","Buzzz SS","Z,ESP","Yellow",5,4,-2,1));
        c.add(new CatalogDisc("Discraft","Comet","Z,ESP","Green",4,5,-2,1));
        c.add(new CatalogDisc("Discraft","Nuke","Z,ESP,Titanium","Orange",13,5,-1,3));
        c.add(new CatalogDisc("Discraft","Crank","Z,ESP","Red",13,5,-2,2));
        c.add(new CatalogDisc("Discraft","Force","Z,ESP","Red",12,5,0,3));
        c.add(new CatalogDisc("Discraft","Meteor","Z,ESP","Blue",5,5,-3,1));
        c.add(new CatalogDisc("Discraft","Wasp","Z,ESP","Yellow",5,3,0,2));
        c.add(new CatalogDisc("Discmania","PD","C-Line,Neo,Evolution","Orange",10,4,0,3));
        c.add(new CatalogDisc("Discmania","PD2","C-Line,Neo,Evolution","Red",12,4,0,4));
        c.add(new CatalogDisc("Discmania","MD3","C-Line,Neo,Evolution","Green",5,5,0,1));
        c.add(new CatalogDisc("Discmania","FD","C-Line,Neo,Evolution","Blue",7,6,0,1));
        c.add(new CatalogDisc("Discmania","P2","C-Line,Neo,Exo","White",2,3,0,1));
        c.add(new CatalogDisc("Dynamic Discs","Truth","Lucid,Prime,Classic","Blue",5,5,-1,1));
        c.add(new CatalogDisc("Dynamic Discs","Escape","Lucid,Gold","Green",9,5,-1,2));
        c.add(new CatalogDisc("Dynamic Discs","Deputy","Lucid,Prime","Red",4,3,0,2));
        c.add(new CatalogDisc("Dynamic Discs","Trespass","Lucid,Gold","Red",12,5,-1,3));
        c.add(new CatalogDisc("Dynamic Discs","EMac Truth","Moonshine,Lucid","Purple",5,5,0,2));
        c.add(new CatalogDisc("Dynamic Discs","Judge","Prime,Classic","White",2,4,0,1));
        c.add(new CatalogDisc("Latitude 64","River","Gold,Opto,Retro","Blue",7,7,-1,1));
        c.add(new CatalogDisc("Latitude 64","Saint","Gold,Opto,Retro","Green",7,5,-1,1));
        c.add(new CatalogDisc("Latitude 64","Ballista","Gold,Opto","Red",14,4,0,3));
        c.add(new CatalogDisc("Latitude 64","Glory","Gold,Opto","Purple",13,6,-1,2));
        c.add(new CatalogDisc("Latitude 64","Pure","Zero Soft,Zero Medium,Zero Hard,Zero SuperSoft,ChainGrip","White",3,3,-1,1));
        c.add(new CatalogDisc("MVP","Inertia","Neutron,Fission,Plasma","Blue",9,5,-2,2));
        c.add(new CatalogDisc("MVP","Tesla","Neutron,Fission,Plasma","Red",9,5,-1,2));
        c.add(new CatalogDisc("MVP","Wave","Neutron,Fission,Plasma","Blue",11,5,-2,2));
        c.add(new CatalogDisc("MVP","Deflector","Neutron,Fission","Purple",5,3,-1,3));
        c.add(new CatalogDisc("Axiom","Virus","Neutron,Proton,Fission","Green",9,5,-3,1));
        c.add(new CatalogDisc("Axiom","Hex","Neutron,Proton,Fission","Purple",5,5,-1,1));
        c.add(new CatalogDisc("Axiom","Envy","Neutron,Proton,Eclipse","Purple",3,3,0,2));
        c.add(new CatalogDisc("Prodigy","H3 V2","300,400,500,750","Orange",10,5,-1,2));
        c.add(new CatalogDisc("Prodigy","PA3","300,400,500,750","Blue",3,4,0,1));
        c.add(new CatalogDisc("Prodigy","F7","300,400,500,750","Red",7,5,-1,2));
        c.add(new CatalogDisc("Thought Space","Athletics","Aura,Ethos,Synapse","Blue",9,5,-1,2));
        c.add(new CatalogDisc("Thought Space","Mana","Aura,Ethos","Purple",4,3,0,3));
        c.add(new CatalogDisc("Kastaplast","K1 Berg","K1,K3","Green",1,1,0,2));
        c.add(new CatalogDisc("Kastaplast","K1 Reko","K1,K3","Blue",3,3,0,1));
        c.add(new CatalogDisc("Kastaplast","K1 Grym","K1,K3","Purple",13,5,-2,2));
        c.add(new CatalogDisc("Westside","Warship","VIP,Gold,Elasto","Green",7,6,0,1));
        c.add(new CatalogDisc("Westside","Swords","VIP,Gold","Yellow",9,5,-1,2));
        c.add(new CatalogDisc("Westside","Boat","BT Medium,BT Hard","Red",13,5,-1,3));
        c.add(new CatalogDisc("Gateway","Wizard","SS,Diamond,Honey","Blue",2,2,0,2));
        c.add(new CatalogDisc("Clash","Steady","Steady,Wild,Popcorn","Orange",4,4,0,2));
        c.add(new CatalogDisc("Lone Star","Texas","Bravo,Glow","Red",13,5,-2,2));
        addCatalog(c,"Discmania","S-Line,C-Line,Neo,Exo,Flex 1,Flex 2",
            "Cloud Breaker|Orange|13|5|-1|3",
            "DD3|Blue|12|5|-1|3",
            "DD1|Purple|11|5|-1|2",
            "Paradigm|Red|12|6|-1|2",
            "Enigma|Green|12|5|-1|2",
            "Mentor|Blue|11|5|-2|2",
            "Astronaut|Yellow|12|6|-4|1",
            "Majesty|Orange|13|5|-2|2",
            "Vanguard|Purple|9|5|0|2",
            "CD1|Blue|9|5|-1|2",
            "CD2|Red|9|5|-1|2",
            "TD|Green|10|5|-2|1",
            "FD1|Yellow|7|4|0|2",
            "FD2|Orange|7|4|0|3",
            "FD3|Red|9|4|0|3",
            "FD4|Purple|9|4|0|3",
            "DD4|Orange|13|5|-1|3",
            "Essence|Purple|8|6|-2|1",
            "Instinct|Blue|7|5|0|2",
            "Function|Pink|8|6|-4|1",
            "Maestro|Yellow|4|3|0|2",
            "Origin|Blue|5|5|-1|1",
            "MD1|White|5|6|0|0",
            "MD2|Green|4|5|0|2",
            "MD4|Red|5|4|0|3",
            "Method|Purple|5|5|0|3",
            "Tactic|Blue|4|2|0|3",
            "Mutant|Orange|5|3|0|4",
            "Drop|Blue|4|3|0|4",
            "Spore|Pink|1|7|0|0",
            "Logic|Pink|3|3|0|1",
            "Link|Blue|2|3|0|1",
            "P1|White|2|3|0|0",
            "P3|Red|3|2|0|1",
            "Rainmaker|Purple|2|3|0|1");
        addCatalog(c,"Innova","Star,Champion,DX,GStar,Pro",
            "Wraith|Red|11|5|-1|3","Valkyrie|Blue|9|4|-2|2",
            "Sidewinder|Orange|9|5|-3|1","Eagle|Green|7|4|-1|3",
            "Gorgon|Purple|10|6|-2|1","Racer|Blue|12|5|0|3",
            "Jungle|Yellow|7|5|-1|2","Thunderbird|Blue|9|5|0|2",
            "Colossus|Purple|14|5|-1|3","Tern|Orange|12|6|-3|2",
            "Mamba|Pink|11|6|-5|1","Katana|Red|13|5|-3|3",
            "Leopard3|Green|7|5|-2|1","TL3|Blue|8|4|0|1",
            "Aviar3|White|3|2|0|2","Pig|Pink|3|1|0|3",
            "Roc3|Orange|5|4|0|3","Gator|Green|5|2|0|4",
            "Manta|Blue|5|5|-2|1","Wolf|Yellow|4|3|-3|1",
            "Dart|White|3|4|0|0","Nova|White|2|3|0|0");
        addCatalog(c,"Discraft","Z,ESP,Big Z,Jawbreaker",
            "Undertaker|Blue|9|5|-1|2","Anax|Purple|10|6|0|3",
            "Heat|Yellow|9|6|-3|1","Hades|Blue|12|6|-3|2",
            "Zeus|Orange|12|5|-1|3","Luna|White|3|3|0|3",
            "Roach|Pink|2|4|0|1","Challenger|Red|2|3|0|2",
            "Raptor|Green|9|4|0|3","Passion|Yellow|8|5|-1|1",
            "Sting|Orange|7|5|-2|1","Scorch|Red|11|6|-2|2",
            "Venom|Purple|12|5|0|3","Heatwave|Blue|8|6|-3|1",
            "Leprechaun|Green|5|4|-1|1","Sol|Pink|4|5|-3|0",
            "Kratos|White|3|3|0|3");
        addCatalog(c,"Dynamic Discs","Lucid,Prime,Classic,Emac",
            "Felon|Red|9|3|0|4","Maverick|Blue|7|4|-1|2",
            "Getaway|Orange|9|5|-0.5|3","Justice|Purple|5|1|0|4",
            "Fugitive|Green|5|5|-1|1","Warden|White|2|4|0|0",
            "Vandal|Yellow|9|5|-1|2","Sheriff|Red|13|5|-1|2",
            "Raider|Blue|13|5|-0.5|3","Captain|Purple|13|5|-2|2",
            "Verdict|Orange|5|4|0|3");
        addCatalog(c,"Latitude 64","Opto,Gold,Zero,Retro",
            "Diamond|Pink|8|6|-3|1","Maul|Blue|7|7|-2|1",
            "Explorer|Yellow|7|5|0|2","Honor|Purple|9|5|0|2",
            "Grace|Red|11|6|-1|2","Rive|Orange|13|5|0|3",
            "Fury|Green|9|6|-2|2","Jade|Pink|9|6|-2|1",
            "Fuse|Blue|5|6|-1|0","Claymore|Orange|5|5|-1|1",
            "Anchor|Red|5|4|0|3","Sapphire|Blue|10|6|-2|2");
        c.add(new CatalogDisc("Latitude 64","Peak","ChainGrip,Zero SuperSoft","Green",3,3,0,1));
        c.add(new CatalogDisc("Latitude 64","Sinus","Zero Medium Moonshine,Zero SuperSoft","White",2,2,0,2));
        addCatalog(c,"Westside","VIP,VIP-X,Origio,BT",
            "Underworld|Pink|7|6|-3|1","Hatchet|Orange|9|6|-2|1",
            "Stag|Green|8|6|-1|2","Bear|Brown|8|6|0|3",
            "Pine|Green|5|5|0|2","Warrior|Blue|5|5|0|2",
            "Harp|Red|4|3|0|3","Tursas|Yellow|5|5|-2|1",
            "King|Purple|14|5|-1|4","Queen|Pink|14|5|-2|2");
        addCatalog(c,"MVP","Neutron,Proton,Electron,Fission,Plasma",
            "Inspire|Blue|6|5|-3|1","Relay|Green|6|5|-2|1",
            "Crave|Purple|6|5|-1|1","Volt|Red|8|5|-0.5|2",
            "Photon|Orange|11|5|-1|2","Octane|Blue|13|5|-1.5|2",
            "Wave|Purple|11|5|-2|2","Trail|Green|10|5|-1|1",
            "Detour|Blue|5|5|-2|1","Uplink|Yellow|5|5|-3|1",
            "Nomad|White|2|4|0|1","Atom|Blue|3|3|-1|0",
            "Impulse|Orange|9|5|-3|1");
        c.add(new CatalogDisc("MVP","Dimension","Neutron,Plasma,Fission","Purple",14.5,5,0,3));
        c.add(new CatalogDisc("MVP","Control","Neutron,Eclipse","Blue",10,5,-0.5,2));
        c.add(new CatalogDisc("MVP","Beam","Fission","Green",10,6,-0.5,1));
        c.add(new CatalogDisc("MVP","Mass","Neutron","Red",4,2,0,3));
        c.add(new CatalogDisc("MVP","Stasis","Neutron","Blue",2,1,0,2.5));
        c.add(new CatalogDisc("MVP","Servo","Neutron,Proton,Plasma,Eclipse,Fission","Yellow",6.5,5,-1,2));
        c.add(new CatalogDisc("MVP","Resistor","Neutron,Proton,Eclipse","Red",6.5,4,0,3.5));
        addCatalog(c,"Axiom","Neutron,Proton,Electron,Fission,Plasma",
            "Insanity|Orange|9|5|-2|1.5","Fireball|Red|9|3.5|0|3.5",
            "Rhythm|Blue|7|5|-2|1","Proxy|Green|3|3|-1|0.5",
            "Paradox|Purple|5|4|-4|0","Pitch|Pink|1|7|-1|0",
            "Tempo|White|4|4|0|2.5","Balance|Blue|5|5|0|2",
            "Bokeh|Orange|7|6|0|1","Aspect|Purple|9|5|0|2",
            "Pixel|Pink|2|4|0|0.5","Time-Lapse|Blue|12|5|-1|2",
            "Mayhem|Red|13|5|-1.5|2");
        c.add(new CatalogDisc("Axiom","Hex","Neutron,Proton,Plasma,Eclipse,Fission","Purple",5,5,-1,1));
        c.add(new CatalogDisc("Axiom","Pyro","Neutron,Proton,Prism,Fission","Orange",5,4,0,2.5));
        addCatalog(c,"Streamline","Neutron,Proton,Electron,Plasma,Eclipse,Cosmic Neutron",
            "Lift|Blue|9|5|-2|1","Trace|Purple|11|5|-1|2",
            "Jet|Orange|11|5|-3|2","Drift|Green|7|5|-2|1",
            "Flare|Red|9|4|0|3","Pilot|White|2|5|0|1",
            "Stadium|Blue|3|3|0|1","Runway|Yellow|5|4|0|3.5",
            "Engine|Red|13|5|-0.5|2","Boost|Blue|9.5|4|0|2.5",
            "Shift|Green|9|5|-3|1","Turbulence|Purple|7|2|0|3.5",
            "Ascend|Orange|6|5|-3|0.5","Echo|Yellow|5|5|-1.5|1",
            "Stabilizer|White|3|3.5|0|3","Autopilot|Blue|2|3|0|1.5",
            "Range|Gray|2|1|-0.5|0.5","Parachute|Pink|1|7|0|0.5");
        addCatalog(c,"Prodigy","300,400,500,750,400G",
            "D2|Red|12|6|-1|3","D3|Blue|12|5|-2|2",
            "D4|Orange|12|6|-3|2","D1|Purple|13|5|0|4",
            "F5|Green|7|5|-2|1","F3|Blue|8|5|-1|2",
            "F2|Red|7|4|0|3","M4|Yellow|5|5|-1|1",
            "M2|Orange|5|4|0|2","A2|Red|4|2|0|3",
            "A3|Blue|3|4|0|2","PA1|White|3|3|0|2",
            "PA2|Green|3|3|0|1","X3|Purple|12|5|-1|2");
        addCatalog(c,"Kastaplast","K1,K1 Soft,K1 Hard,K3",
            "Lots|Blue|9|5|-1|2","Falk|Green|9|6|-2|1",
            "Svea|Yellow|5|6|-1|0","Göte|White|4|5|0|1",
            "Stig|Orange|6|5|-2|1","Järn|Red|4|3|0|3",
            "Kaxe|Purple|6|4|0|3","Kaxe Z|Blue|6|5|0|2");
        addCatalog(c,"Infinite Discs","S-Blend,C-Blend,Metal Flake,Proto Glow",
            "Sphinx|Blue|9|6|-3|1","Aztec|Red|10|5|-1|2",
            "Dynasty|Orange|9|5|-1|2","Pharaoh|Purple|13|6|-1|2",
            "Anubis|Green|5|5|0|0","Chariot|Blue|5|5|-1|1",
            "Centurion|Yellow|7|5|-1|1","Tomb|Red|3|4|0|1",
            "Alpaca|White|2|3|0|1","Myth|Pink|2|3|0|1");
        addCatalog(c,"RPM Discs","Atomic,Cosmic,Strata,Strata Glow",
            "Pekapeka|Blue|8|6|-2|1","Tāne|Green|10|5|-2|1",
            "Kahu|Orange|13|5|-2|2","Kotuku|White|4|4|0|2",
            "Piwakawaka|Yellow|5|6|-2|1","Ruru|Purple|2|3|0|1");
        addCatalog(c,"DGA","ProLine,SP,Platinum,Stone",
            "Pipeline|Blue|8|5|-1|2","Rift|Green|5|5|-1|1",
            "Quake|Red|5|3|0|3","Tempest|Orange|13|5|-2|2",
            "Sail|Yellow|11|5|-3|1","Banzai|Purple|8|4|0|3",
            "Breaker|Blue|3|3|0|3","Steady|White|2|3|0|2");
        addCatalog(c,"Viking Discs","Storm,Armor,Rune,Warrior",
            "Cosmos|Blue|11|5|-2|2","Valhalla|Purple|12|5|-1|2",
            "Ragnarok|Red|11|4|-1|3","Fenrir|Green|9|4|0|3",
            "Berserker|Orange|10|5|-2|2","Loki|Yellow|9|3|0|4",
            "Knife|White|4|1|0|3","Odin|Blue|13|5|-1|3");
        addCatalog(c,"Yikun","Tiger,Dragon,Kyoto,Glaze",
            "Hu|Blue|9|5|-2|1","Kui|Green|4|4|-1|1",
            "Jin|Red|7|5|-2|1","Yao|Yellow|5|5|0|2",
            "Jun|Purple|3|3|0|1","Gou|Orange|13|5|-1|3");
        addCatalog(c,"Mint Discs","Apex,Nocturnal,Alpha,eternal",
            "Jackalope|Blue|8|5|-2|1","Freetail|Green|10|5|-3|1",
            "Sublime|Purple|11|5|-1|2","Longhorn|Red|10|4|0|3",
            "Mustang|Yellow|5|5|0|2","Bobcat|Orange|5|4|0|2",
            "Bullet|White|2|3|0|1");
        addCatalog(c,"Clash Discs","Steady,Hardy,Sunny,Glow",
            "Fudge|Brown|3|3|0|1","Pepper|Red|9|3|0|3",
            "Vanilla|White|8|6|-2|1","Berry|Blue|5|5|-1|1",
            "Guava|Green|7|6|-2|1","Cookie|Orange|7|5|0|2",
            "Wild Honey|Yellow|12|5|-2|2","Ginger|Purple|9|5|-1|2");
        addCatalog(c,"Lone Star Disc","Alpha,Bravo,Charlie,Victor",
            "Lariat|Blue|9|5|-1|2","Mad Cat|Red|9|4|0|3",
            "Mockingbird|Green|7|5|-2|1","Harrier|Orange|11|5|-3|1",
            "Tumbleweed|Yellow|12|6|-3|2","Dillo|Brown|1|2|0|1",
            "Armadrillo|Orange|1|1|0|3");
        addCatalog(c,"Thought Space Athletics","Ethos,Ethos Soft,Aura,Glow",
            "Mantra|Pink|9|6|-2|1","Votum|Blue|8|5|0|2",
            "Construct|Green|10|6|-1|2","Coalesce|Purple|11|5|-1|3",
            "Omen|Red|9|4|0|4","Temple|White|4|4|0|2",
            "Muse|Yellow|2|3|-1|1","Alter|Pink|3|3|0|1");
        addCatalog(c,"Elevation Disc Golf","EcoFlex,Regular",
            "Binx|Blue|7|6|-3|1","Interceptor|Orange|3|2|0|2",
            "Koi|Green|2|4|0|0","Arowana|Red|4|3|0|2");
        addCatalog(c,"Prodiscus","Premium,Basic,Ultrium",
            "Legit|Blue|8|5|-1|2","Respecti|Red|10|5|0|2",
            "Laseri|Orange|12|5|-1|3","Jokeri|White|4|3|0|2",
            "Troija|Purple|5|2|0|4","Hukka|Green|7|5|-2|1");
        addCatalog(c,"Daredevil Discs","Premium,Flex Performance,Bigfoot",
            "Kauw|Blue|9|5|-1|2","Swift Fox|Green|7|5|-2|1",
            "Caribou|Purple|12|5|-1|3","Moose|Red|13|5|0|3",
            "Polar Bear|White|2|3|0|1","Walrus|Yellow|5|4|0|2");
        addCatalog(c,"Finish Line Discs","Composite,Forged,Metal",
            "Era|Blue|10|6|-1|2","Covenant|Purple|12|5|-1|3",
            "Idle|White|2|3|0|1","Model US|Red|5|5|-2|1");
        addCatalog(c,"Doomsday Discs","Cataclysm,Isolation,Survival",
            "Blackout|Black|9|5|-2|1","Depth Charge|Blue|5|4|0|2",
            "Famine|Orange|13|5|-2|2","Scavenger|Green|7|5|-1|2");
        addCatalog(c,"Above Ground Level","Baobab,Acacia,Locust",
            "Sycamore|Green|7|5|-1|2","Magnolia|Pink|3|3|0|1",
            "Manzanita|Blue|9|5|-2|1","Ponderosa|Brown|5|4|0|2");

        loadAssetCatalog(c);
        ArrayList<CatalogDisc> unique=new ArrayList<>();
        HashSet<String> seen=new HashSet<>();
        for(CatalogDisc disc:c) {
            String key=catalogKey(disc.brand,disc.name);
            if(seen.add(key)) {
                disc.plastics=catalogPlastics(disc.brand,disc.name,disc.plastics);
                unique.add(disc);
            }
        }
        java.util.Collections.sort(unique,(a,b)->{
            int byBrand=a.brand.compareToIgnoreCase(b.brand);
            return byBrand!=0?byBrand:naturalCompare(a.name,b.name);
        });
        return unique;
    }

    private String catalogKey(String brand,String name) {
        String b=brand.toLowerCase(java.util.Locale.ROOT).replaceAll("disc golf|discs|disc|athletics|[^a-z0-9]","");
        return b+"|"+name.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]","");
    }

    // Broad offline library of discs from every listed brand, past and present. Curated entries above take priority.
    private void loadAssetCatalog(ArrayList<CatalogDisc> catalog) {
        try(java.io.BufferedReader reader=new java.io.BufferedReader(
            new java.io.InputStreamReader(getAssets().open("discs.txt"),"UTF-8"))) {
            String line;
            while((line=reader.readLine())!=null) {
                String[] p=line.split("\\|");
                if(p.length!=7)continue;
                try {
                    catalog.add(new CatalogDisc(p[0],p[1],"",p[6],Double.parseDouble(p[2]),
                        Double.parseDouble(p[3]),Double.parseDouble(p[4]),Double.parseDouble(p[5])));
                } catch(NumberFormatException ignored) {}
            }
        } catch(java.io.IOException ignored) {}
    }

    // Alphabetical, with digits compared as numbers so MD3 comes before MD10.
    private int naturalCompare(String a,String b) {
        int i=0,j=0;
        while(i<a.length()&&j<b.length()) {
            char x=a.charAt(i),y=b.charAt(j);
            if(Character.isDigit(x)&&Character.isDigit(y)) {
                int si=i,sj=j;
                while(i<a.length()&&Character.isDigit(a.charAt(i)))i++;
                while(j<b.length()&&Character.isDigit(b.charAt(j)))j++;
                int cmp=new java.math.BigInteger(a.substring(si,i)).compareTo(new java.math.BigInteger(b.substring(sj,j)));
                if(cmp!=0)return cmp;
            } else {
                int cmp=Character.compare(Character.toLowerCase(x),Character.toLowerCase(y));
                if(cmp!=0)return cmp;
                i++;j++;
            }
        }
        return (a.length()-i)-(b.length()-j);
    }

    private void addCatalog(ArrayList<CatalogDisc> catalog,String brand,String plastics,String... entries) {
        for(String entry:entries) {
            String[] parts=entry.split("\\|");
            if(parts.length!=6)continue;
            try {
                catalog.add(new CatalogDisc(brand,parts[0],plastics,parts[1],
                    Double.parseDouble(parts[2]),Double.parseDouble(parts[3]),
                    Double.parseDouble(parts[4]),Double.parseDouble(parts[5])));
            } catch(NumberFormatException ignored) {}
        }
    }

    private boolean allDiscsOpen=false;

    private void showCollection() {
        content.removeAllViews();
        addTitle("Bag & discs",bags.size()+" bag"+(bags.size()==1?"":"s")+" • "+discs.size()+" disc"+(discs.size()==1?"":"s"));
        addSectionHeading("My bags");
        addBagsSection();
        Button toggleAll=secondaryButton("All discs ("+discs.size()+")  "+(allDiscsOpen?"▴":"▾"));
        toggleAll.setOnClickListener(v->{allDiscsOpen=!allDiscsOpen;showCollection();});
        LinearLayout.LayoutParams allParams=matchWrap(dp(52));
        allParams.topMargin=dp(14);
        content.addView(toggleAll,allParams);
        if(!allDiscsOpen)return;
        if (discs.isEmpty()) {
            addEmptyCard("No discs yet","Add your first disc to record its brand, plastic, color, weight, and flight numbers.");
            return;
        }
        for (final Disc d:discs)
            content.addView(discDetailCard(d,null),matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView hint=smallText("Tap a disc to see its flight and release tips. Long-press to remove it.");
        hint.setPadding(dp(4),dp(10),dp(4),0);
        content.addView(hint);
    }

    private void addSectionHeading(String text) {
        TextView heading=new TextView(this);
        heading.setText(text);
        heading.setTextColor(primaryText);heading.setTextSize(18);heading.setTypeface(null,1);
        heading.setPadding(dp(4),dp(14),0,dp(8));
        content.addView(heading);
    }

    private void showBags() { showCollection(); }

    private void addBagsSection() {
        Button create=primaryButton("+  Create a bag");
        create.setOnClickListener(v->showAddBagDialog());
        Button addDisc=primaryButton("+  Add a disc");
        addDisc.setOnClickListener(v->showAddDiscDialog());
        LinearLayout topButtons=new LinearLayout(this);
        topButtons.addView(create,new LinearLayout.LayoutParams(0,dp(52),1));
        LinearLayout.LayoutParams addParams=new LinearLayout.LayoutParams(0,dp(52),1);
        addParams.leftMargin=dp(8);
        topButtons.addView(addDisc,addParams);
        content.addView(topButtons,matchWrap(dp(52)));
        if (bags.isEmpty()) {
            addEmptyCard("No bags yet","Create a bag, then choose which of your discs belong in it.");
            return;
        }
        for (final Bag bag:bags) {
            LinearLayout item=card();
            TextView name=new TextView(this);
            name.setText(bag.name);
            name.setTextColor(INK);
            name.setTextSize(18);
            name.setTypeface(null,1);
            item.addView(name);
            TextView count=smallText(bag.discKeys.size()+" discs");
            count.setPadding(0,dp(4),0,dp(10));
            item.addView(count);
            for(Disc inBag:discsInBag(bag)) {
                View detailCard=discDetailCard(inBag,bag);
                ((LinearLayout.LayoutParams)detailCard.getLayoutParams()).bottomMargin=dp(8);
                detailCard.setBackground(round(SOFT,dp(18)));
                item.addView(detailCard);
            }
            LinearLayout actions=new LinearLayout(this);
            Button manage=secondaryButton("In the Bag");
            manage.setOnClickListener(v->showBagContents(bag));
            actions.addView(manage,new LinearLayout.LayoutParams(0,dp(46),1));
            Button suggest=secondaryButton("Suggestions");
            suggest.setOnClickListener(v->showSuggestions(bag));
            LinearLayout.LayoutParams suggestParams=new LinearLayout.LayoutParams(0,dp(46),1);
            suggestParams.leftMargin=dp(8);
            actions.addView(suggest,suggestParams);
            item.addView(actions);
            content.addView(item,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    private String discId(String brand,String name) {
        return (brand+"|"+name).toLowerCase(java.util.Locale.ROOT);
    }

    private Set<String> prefSet(String key) { return new HashSet<>(prefs.getStringSet(key,new HashSet<String>())); }

    private void togglePrefSet(String key,String value,boolean on) {
        Set<String> set=prefSet(key);
        if(on)set.add(value);else set.remove(value);
        prefs.edit().putStringSet(key,set).apply();
    }

    // Prefers a plastic the player liked, then one they already own from this brand, then the first listed.
    private String suggestedPlastic(CatalogDisc c) {
        String[] listed=c.plastics.isEmpty()?new String[0]:c.plastics.split(",");
        Set<String> likedPlastics=prefSet("rec_liked_plastics");
        for(String plastic:listed)
            if(likedPlastics.contains(discId(c.brand,plastic.trim())))return plastic.trim();
        for(Disc owned:discs)
            if(owned.brand.equalsIgnoreCase(c.brand))
                for(String plastic:listed)
                    if(plastic.trim().equalsIgnoreCase(owned.plastic))return plastic.trim();
        return listed.length>0?listed[0].trim():"Unspecified";
    }

    private void showSuggestions(final Bag bag) {
        content.removeAllViews();
        addTitle("Suggestions for "+bag.name,"Discs that would fill gaps in this bag at your throw speed.");
        TextView back=linkButton("‹  All bags");
        back.setOnClickListener(v->showBags());
        content.addView(back,matchWrap(dp(44)));
        int mph=activeMph();
        ArrayList<Recommender.Item> bagItems=new ArrayList<>();
        for(Disc d:discsInBag(bag))
            bagItems.add(new Recommender.Item(discId(d.brand,d.name),d.brand+" "+d.name,d.spec()));
        HashSet<String> owned=new HashSet<>();
        for(Disc d:discs)owned.add(discId(d.brand,d.name));
        final ArrayList<CatalogDisc> catalog=catalog();
        final HashMap<String,CatalogDisc> byId=new HashMap<>();
        ArrayList<Recommender.Item> items=new ArrayList<>();
        for(CatalogDisc c:catalog) {
            String id=discId(c.brand,c.name);
            if(byId.containsKey(id))continue;
            byId.put(id,c);
            items.add(new Recommender.Item(id,c.brand+" "+c.name,
                new FlightModel.Spec(175,c.speed,c.glide,c.turn,c.fade,0)));
        }
        List<Recommender.Suggestion> picks=Recommender.recommend(items,bagItems,owned,
            prefSet("rec_liked"),prefSet("rec_hidden"),mph,airDensityFactor(),8);
        TextView basis=smallText("Based on "+mph+" mph"+(bagItems.isEmpty()?"":" and the "+bagItems.size()+" discs in this bag")+". Distances are estimates for a 175 g disc.");
        basis.setPadding(dp(4),0,dp(4),dp(8));
        content.addView(basis);
        if(picks.isEmpty())addEmptyCard("No suggestions","You've rated or own everything that fits. Clear ratings to see more.");
        for(final Recommender.Suggestion pick:picks) {
            final CatalogDisc c=byId.get(pick.item.id);
            LinearLayout row=card();
            TextView name=new TextView(this);
            name.setText(c.brand+" "+c.name+"   "+formatFlightValue(c.speed)+" / "+formatFlightValue(c.glide)+" / "+formatFlightValue(c.turn)+" / "+formatFlightValue(c.fade));
            name.setTextColor(INK);name.setTextSize(16);name.setTypeface(null,1);
            row.addView(name);
            int side=pick.finishFeet*(leftHanded?-1:1);
            String finish=Math.abs(side)<2?"finishes straight":"finishes "+Math.abs(side)+" ft "+(side>0?"right":"left");
            row.addView(smallText("About "+pick.carryFeet+" ft, "+finish+"  ·  "+suggestedPlastic(c)));
            row.addView(smallText(pick.reason));
            LinearLayout buttons=new LinearLayout(this);
            Button add=primaryButton("Add");
            add.setOnClickListener(v->{
                Disc d=new Disc(c.brand,c.name,suggestedPlastic(c),nonempty(c.color,"Unknown"),175,c.speed,c.glide,c.turn,c.fade);
                discs.add(d);
                bag.discKeys.add(d.key());
                trackEvent("suggestion_add");
                saveData();
                toast(c.name+" added to "+bag.name+".");
                showSuggestions(bag);
            });
            Button like=secondaryButton(prefSet("rec_liked").contains(pick.item.id)?"Liked ✓":"Like");
            like.setOnClickListener(v->{
                boolean on=!prefSet("rec_liked").contains(pick.item.id);
                togglePrefSet("rec_liked",pick.item.id,on);
                togglePrefSet("rec_liked_plastics",discId(c.brand,suggestedPlastic(c)),on);
                showSuggestions(bag);
            });
            Button hide=secondaryButton("Not for me");
            hide.setOnClickListener(v->{
                togglePrefSet("rec_hidden",pick.item.id,true);
                showSuggestions(bag);
            });
            buttons.addView(add,new LinearLayout.LayoutParams(0,dp(44),1));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(44),1);lp.leftMargin=dp(6);
            buttons.addView(like,lp);
            LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(0,dp(44),1.3f);hp.leftMargin=dp(6);
            buttons.addView(hide,hp);
            LinearLayout.LayoutParams bp=matchWrap(dp(44));bp.topMargin=dp(8);
            row.addView(buttons,bp);
            LinearLayout.LayoutParams rp=matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT);rp.bottomMargin=dp(8);
            content.addView(row,rp);
        }
        if(!prefSet("rec_hidden").isEmpty()) {
            TextView reset=linkButton("Show discs I marked 'Not for me' again");
            reset.setOnClickListener(v->{prefs.edit().remove("rec_hidden").apply();showSuggestions(bag);});
            content.addView(reset,matchWrap(dp(44)));
        }
    }

    private void showBagContents(final Bag bag) {
        content.removeAllViews();
        addTitle(bag.name,"Select the discs to include in this bag.");
        TextView back=linkButton("‹  All bags");
        back.setOnClickListener(v->showBags());
        content.addView(back,matchWrap(dp(44)));
        if (discs.isEmpty()) {
            addEmptyCard("No discs to add","Add discs to your collection first.");
            Button add=primaryButton("+  Add a disc");
            add.setOnClickListener(v->showAddDiscDialog());
            content.addView(add,matchWrap(dp(52)));
            return;
        }
        for (final Disc d:discs) {
            LinearLayout row=new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(15),dp(8),dp(12),dp(8));
            row.setBackground(round(SURFACE,dp(20)));
            LinearLayout words=new LinearLayout(this);
            words.setOrientation(LinearLayout.VERTICAL);
            TextView name=new TextView(this);
            name.setText(d.brand+" "+d.name);
            name.setTextColor(INK);
            name.setTextSize(15);
            name.setTypeface(null,1);
            words.addView(name);
            TextView type=smallText(d.plastic+" • "+formatWeight(d.weight)+" g");
            words.addView(type);
            row.addView(words,new LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1));
            boolean included=bag.discKeys.contains(d.key());
            Button toggle=secondaryButton(included?"Added ✓":"Add");
            toggle.setOnClickListener(v->{
                if (bag.discKeys.contains(d.key())) bag.discKeys.remove(d.key());
                else bag.discKeys.add(d.key());
                trackEvent("bag_disc_toggle");
                saveData();showBagContents(bag);
            });
            row.addView(toggle);
            LinearLayout.LayoutParams p=matchWrap(dp(72));
            p.bottomMargin=dp(8);
            content.addView(row,p);
        }
    }

    private void showAddDiscDialog() {
        final EditText brand=field("Brand or maker");
        final EditText name=field("Disc name");
        final EditText plastic=field("Plastic (custom)");
        final EditText color=field("Color");
        final EditText weight=field("Weight in grams");
        weight.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        final EditText speed=decimalNumberField("Speed (1–14.5)");
        final EditText glide=numberField("Glide (1–7)");
        final EditText turn=decimalNumberField("Turn (0 to -5)");
        final EditText fade=decimalNumberField("Fade (0–5)");
        final ArrayAdapter<String> plasticOptions=new ArrayAdapter<>(this,
            android.R.layout.simple_spinner_item);
        plasticOptions.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        final Spinner plasticSpinner=new Spinner(this);
        plasticSpinner.setAdapter(plasticOptions);
        plasticSpinner.setVisibility(View.GONE);
        final Button customPlasticButton=secondaryButton("Enter a custom plastic");
        customPlasticButton.setVisibility(View.GONE);
        final Button listedPlasticButton=secondaryButton("Choose a listed plastic");
        listedPlasticButton.setVisibility(View.GONE);
        final boolean[] loadingCatalog={false};

        final SearchView catalogSearch=new SearchView(this);
        catalogSearch.setQueryHint("Search disc name or brand");
        catalogSearch.setIconifiedByDefault(false);
        catalogSearch.setBackground(round(SOFT,dp(18)));
        final ListView catalogList=new ListView(this);
        catalogList.setBackgroundColor(SURFACE);
        LinearLayout.LayoutParams listParams=matchWrap(dp(230));
        catalogList.setLayoutParams(listParams);
        catalogList.setOnTouchListener((view,event)->{
            ViewParent parent=view.getParent();
            if(parent!=null) {
                if(event.getAction()==MotionEvent.ACTION_DOWN||event.getAction()==MotionEvent.ACTION_MOVE)
                    parent.requestDisallowInterceptTouchEvent(true);
                else if(event.getAction()==MotionEvent.ACTION_UP||event.getAction()==MotionEvent.ACTION_CANCEL)
                    parent.requestDisallowInterceptTouchEvent(false);
            }
            return false;
        });
        final ArrayList<CatalogDisc> catalog=catalog();
        final ArrayList<Object> rows=new ArrayList<>();
        final HashSet<String> expandedBrands=new HashSet<>();
        final String[] currentQuery={""};
        final BaseAdapter catalogAdapter=new BaseAdapter() {
            public int getCount(){return rows.size();}
            public Object getItem(int position){return rows.get(position);}
            public long getItemId(int position){return position;}
            @Override public int getViewTypeCount(){return 2;}
            @Override public int getItemViewType(int position){return rows.get(position) instanceof CatalogDisc?0:1;}
            public View getView(int position,View convertView,ViewGroup parent) {
                Object row=getItem(position);
                if(row instanceof CatalogDisc) {
                    CatalogDisc d=(CatalogDisc)row;
                    return discRow(d.brand,d.name,d.plastics,
                        formatFlightValue(d.speed)+" / "+formatFlightValue(d.glide)+" / "+
                        formatFlightValue(d.turn)+" / "+formatFlightValue(d.fade),d.color);
                }
                TextView header=convertView instanceof TextView?(TextView)convertView:new TextView(MainActivity.this);
                header.setTextColor(INK);header.setTextSize(17);header.setTypeface(null,1);
                header.setPadding(dp(14),dp(14),dp(14),dp(14));
                header.setBackgroundColor(SOFT);
                String[] parts=((String)row).split("\\|",2);
                boolean open=expandedBrands.contains(parts[0]);
                header.setText((open?"▾  ":"▸  ")+parts[0]+"   ("+parts[1]+")");
                return header;
            }
        };
        catalogList.setAdapter(catalogAdapter);
        final Runnable rebuildRows=()->{
            rows.clear();
            String q=currentQuery[0].trim().toLowerCase(java.util.Locale.ROOT);
            LinkedHashMap<String,ArrayList<CatalogDisc>> byBrand=new LinkedHashMap<>();
            int shown=0;
            for(CatalogDisc c:catalog){
                if(!q.isEmpty()) {
                    String terms=(c.name+" "+c.brand+" "+c.plastics).toLowerCase(java.util.Locale.ROOT);
                    if("Axiom".equals(c.brand)&&("Bokeh".equals(c.name)||
                        "Time-Lapse".equals(c.name)||"Balance".equals(c.name)||
                        "Pixel".equals(c.name)))terms+=" simon line";
                    if(!terms.contains(q))continue;
                    if(++shown>150)break;
                }
                ArrayList<CatalogDisc> list=byBrand.get(c.brand);
                if(list==null){list=new ArrayList<>();byBrand.put(c.brand,list);}
                list.add(c);
            }
            for(java.util.Map.Entry<String,ArrayList<CatalogDisc>> entry:byBrand.entrySet()) {
                rows.add(entry.getKey()+"|"+entry.getValue().size()+(q.isEmpty()?" discs":" matches"));
                if(!q.isEmpty()||expandedBrands.contains(entry.getKey()))rows.addAll(entry.getValue());
            }
            catalogAdapter.notifyDataSetChanged();
        };
        rebuildRows.run();
        catalogSearch.setOnQueryTextListener(new SearchView.OnQueryTextListener(){
            public boolean onQueryTextSubmit(String query){return true;}
            public boolean onQueryTextChange(String query){
                catalogList.setVisibility(View.VISIBLE);
                currentQuery[0]=query;
                rebuildRows.run();
                return true;
            }
        });
        final TextView plasticNote=smallText("");
        plasticNote.setPadding(0,0,0,dp(8));
        plastic.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) {
                plasticNote.setText(plasticCharacteristics(brand.getText().toString(),s.toString()));
            }
            public void afterTextChanged(android.text.Editable s) {}
        });
        TextWatcher manualDiscChange=new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) {
                if(loadingCatalog[0]||plasticSpinner.getVisibility()!=View.VISIBLE)return;
                plasticSpinner.setVisibility(View.GONE);
                customPlasticButton.setVisibility(View.GONE);
                listedPlasticButton.setVisibility(View.GONE);
                plastic.setVisibility(View.VISIBLE);
                plastic.setText("");
                plasticNote.setText(plasticCharacteristics(brand.getText().toString(),
                    plastic.getText().toString()));
            }
            public void afterTextChanged(android.text.Editable s) {}
        };
        brand.addTextChangedListener(manualDiscChange);
        name.addTextChangedListener(manualDiscChange);
        plasticSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> parent,View view,int position,long id) {
                Object selected=parent.getItemAtPosition(position);
                if(selected!=null)plastic.setText(selected.toString());
            }
            public void onNothingSelected(AdapterView<?> parent) {}
        });
        customPlasticButton.setOnClickListener(v->{
            plasticSpinner.setVisibility(View.GONE);
            customPlasticButton.setVisibility(View.GONE);
            plastic.setVisibility(View.VISIBLE);
            listedPlasticButton.setVisibility(View.VISIBLE);
            plastic.setText("");
            plastic.requestFocus();
        });
        listedPlasticButton.setOnClickListener(v->{
            plastic.setVisibility(View.GONE);
            listedPlasticButton.setVisibility(View.GONE);
            plasticSpinner.setVisibility(View.VISIBLE);
            customPlasticButton.setVisibility(View.VISIBLE);
            if(plasticSpinner.getSelectedItem()!=null)
                plastic.setText(plasticSpinner.getSelectedItem().toString());
        });
        final java.util.function.Consumer<Boolean> setLibraryOpen=open->{
            catalogList.setVisibility(open?View.VISIBLE:View.GONE);
        };
        catalogSearch.setOnQueryTextFocusChangeListener((v,hasFocus)->{
            if(hasFocus)setLibraryOpen.accept(true);
        });
        name.setOnTouchListener((v,e)->{
            if(e.getAction()==MotionEvent.ACTION_DOWN&&catalogList.getVisibility()!=View.VISIBLE)
                setLibraryOpen.accept(true);
            return false;
        });
        name.setOnClickListener(v->{
            if(catalogList.getVisibility()!=View.VISIBLE) {
                setLibraryOpen.accept(true);
            }
        });
        catalogList.setOnItemClickListener((parent,view,pos,id)->{
            Object picked=rows.get(pos);
            if(!(picked instanceof CatalogDisc)) {
                String brandName=((String)picked).split("\\|",2)[0];
                if(!expandedBrands.remove(brandName))expandedBrands.add(brandName);
                rebuildRows.run();
                return;
            }
            CatalogDisc match=(CatalogDisc)picked;
            loadingCatalog[0]=true;
            brand.setText(match.brand);
            name.setText(match.name);
            String[] options=catalogPlastics(match.brand,match.name,match.plastics).split(",");
            plasticOptions.clear();
            for(String option:options) {
                String value=option.trim();
                if(!value.isEmpty())plasticOptions.add(value);
            }
            plasticOptions.notifyDataSetChanged();
            if(plasticOptions.getCount()>0) {
                plasticSpinner.setVisibility(View.VISIBLE);
                plastic.setVisibility(View.GONE);
                customPlasticButton.setVisibility(View.VISIBLE);
                listedPlasticButton.setVisibility(View.GONE);
            } else {
                plasticSpinner.setVisibility(View.GONE);
                plastic.setVisibility(View.VISIBLE);
                customPlasticButton.setVisibility(View.GONE);
            }
            color.setText(match.color);
            weight.setText("175");
            speed.setText(formatFlightValue(match.speed));
            glide.setText(formatFlightValue(match.glide));
            turn.setText(formatFlightValue(match.turn));
            fade.setText(formatFlightValue(match.fade));
            plasticSpinner.setSelection(0);
            if(options.length>0&&plasticOptions.getCount()>0)
                plastic.setText(plasticOptions.getItem(0));
            loadingCatalog[0]=false;
            catalogSearch.setQuery("",false);
            setLibraryOpen.accept(false);
            toast(match.brand+" "+match.name+" loaded.");
        });

        LinearLayout form=new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20),dp(4),dp(20),dp(8));
        TextView libraryLabel=cardLabel("DISC LIBRARY");
        form.addView(libraryLabel);
        TextView catalogNote=smallText("Choose a mold to see its listed plastic options. Special runs and stock change; use the custom field for a plastic not listed.");
        catalogNote.setPadding(0,0,0,dp(8));
        form.addView(catalogNote);
        form.addView(catalogSearch);
        form.addView(catalogList);
        TextView weightLabel=cardLabel("WEIGHT OPTIONS");
        form.addView(weightLabel);
        Spinner weightOptions=new Spinner(this);
        ArrayAdapter<String> weights=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item);
        weights.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        for(int w=140;w<=180;w++)weights.add(w+" g");
        weightOptions.setAdapter(weights);
        weightOptions.setSelection(35);
        weightOptions.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> p,View v,int pos,long id){
                weight.setText(((String)p.getItemAtPosition(pos)).replace(" g",""));
            }
            public void onNothingSelected(AdapterView<?> p){}
        });
        form.addView(weightOptions);
        form.addView(cardLabel("STABILITY IN THIS PLASTIC"));
        final Spinner stabilitySpinner=new Spinner(this);
        stabilitySpinner.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,
            new String[]{"Neutral (as rated)","Understable","Overstable"}));
        form.addView(stabilitySpinner,matchWrap(dp(46)));
        form.addView(smallText("Same mold, different plastic can fly differently. Pick how this one actually flies; the chart adjusts turn and fade."));
        TextView plasticLabel=cardLabel("PLASTIC OPTIONS");
        form.addView(plasticLabel);
        form.addView(plasticSpinner);
        form.addView(customPlasticButton,matchWrap(dp(42)));
        form.addView(listedPlasticButton,matchWrap(dp(42)));
        form.addView(plasticNote);
        for (EditText f:new EditText[]{brand,name,color,weight,speed,glide,turn,fade}) form.addView(f==color?colorPicker(color):f);
        form.addView(plastic);
        ScrollView scroller=new ScrollView(this);
        scroller.addView(form);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Add a disc")
            .setView(scroller).setNegativeButton("Cancel",null)
            .setPositiveButton("Add disc",null).create();
        dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button->{
            String b=brand.getText().toString().trim(), n=name.getText().toString().trim();
            if (b.isEmpty()||n.isEmpty()) {
                toast("Enter a brand and disc name.");return;
            }
            double sp=parseRequiredDecimal(speed.getText().toString(),1,14.5,"Speed",speed);
            if (Double.isNaN(sp))return;
            double gl=parseRequiredDecimal(glide.getText().toString(),1,7,"Glide",glide);
            if (Double.isNaN(gl))return;
            double tr=parseRequiredDecimal(turn.getText().toString(),-5,0,"Turn",turn);
            if (Double.isNaN(tr))return;
            double fa=parseRequiredDecimal(fade.getText().toString(),0,5,"Fade",fade);
            if (Double.isNaN(fa))return;
            double wt=175;
            String w=weight.getText().toString().trim();
            if (!w.isEmpty()) {
                try { wt=Double.parseDouble(w); }
                catch(NumberFormatException e){toast("Enter a valid weight.");return;}
                if (wt<80||wt>250){toast("Weight must be between 80 and 250 grams.");return;}
            }
            Disc d=new Disc(b,n,nonempty(plastic.getText().toString(),"Unspecified"),
                nonempty(color.getText().toString(),"Unknown"),wt,sp,gl,tr,fa);
            int stabilityChoice=stabilitySpinner.getSelectedItemPosition();
            d.stability=stabilityChoice==1?-1:stabilityChoice==2?1:0;
            discs.add(d);
            trackEvent("disc_add");
            Bag active=getBag(currentBag);
            if (active!=null) active.discKeys.add(d.key());
            saveData();dialog.dismiss();
            if ("flight".equals(page)) showFlight(); else if ("bags".equals(page)) showBags(); else showCollection();
            toast("Disc added to "+(active==null?"your collection":active.name)+".");
        }));
        dialog.show();
    }

    private void showEditDiscDialog(final Disc d) {
        final EditText brand=field("Brand or maker");brand.setText(d.brand);
        final EditText name=field("Disc name");name.setText(d.name);
        final EditText plastic=field("Plastic");plastic.setText(d.plastic);
        final EditText color=field("Color");color.setText(d.color);
        final EditText weight=decimalNumberField("Weight in grams");weight.setText(formatWeight(d.weight));
        final EditText speed=decimalNumberField("Speed (1–14.5)");speed.setText(formatFlightValue(d.speed));
        final EditText glide=decimalNumberField("Glide (1–7)");glide.setText(formatFlightValue(d.glide));
        final EditText turn=decimalNumberField("Turn (0 to -5)");turn.setText(formatFlightValue(d.turn));
        final EditText fade=decimalNumberField("Fade (0–5)");fade.setText(formatFlightValue(d.fade));
        final Spinner stability=new Spinner(this);
        stability.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,
            new String[]{"Neutral (as rated)","Understable","Overstable"}));
        stability.setSelection(d.stability<0?1:d.stability>0?2:0);
        LinearLayout form=new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20),dp(4),dp(20),dp(8));
        for(EditText f:new EditText[]{brand,name,plastic,color,weight,speed,glide,turn,fade})form.addView(f==color?colorPicker(color):f);
        form.addView(smallText("Listed plastics: "+catalogPlastics(d.brand,d.name,brandPlastics(d.brand))));
        form.addView(cardLabel("STABILITY IN THIS PLASTIC"));
        form.addView(stability,matchWrap(dp(46)));
        ScrollView scroller=new ScrollView(this);
        scroller.addView(form);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Edit disc")
            .setView(scroller).setNegativeButton("Cancel",null)
            .setPositiveButton("Save",null).create();
        dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button->{
            String b=brand.getText().toString().trim(),n=name.getText().toString().trim();
            if(b.isEmpty()||n.isEmpty()){toast("Enter a brand and disc name.");return;}
            double sp=parseRequiredDecimal(speed.getText().toString(),1,14.5,"Speed",speed);
            if(Double.isNaN(sp))return;
            double gl=parseRequiredDecimal(glide.getText().toString(),1,7,"Glide",glide);
            if(Double.isNaN(gl))return;
            double tr=parseRequiredDecimal(turn.getText().toString(),-5,0,"Turn",turn);
            if(Double.isNaN(tr))return;
            double fa=parseRequiredDecimal(fade.getText().toString(),0,5,"Fade",fade);
            if(Double.isNaN(fa))return;
            double wt=parseRequiredDecimal(weight.getText().toString(),80,250,"Weight",weight);
            if(Double.isNaN(wt))return;
            String oldKey=d.key();
            d.brand=b;d.name=n;d.plastic=nonempty(plastic.getText().toString().trim(),"Unspecified");
            d.color=nonempty(color.getText().toString().trim(),"Unknown");
            d.weight=wt;d.speed=sp;d.glide=gl;d.turn=tr;d.fade=fa;
            int choice=stability.getSelectedItemPosition();
            d.stability=choice==1?-1:choice==2?1:0;
            String newKey=d.key();
            for(Bag bag:bags) {
                int i=bag.discKeys.indexOf(oldKey);
                if(i>=0) {
                    bag.discKeys.remove(i);
                    if(!bag.discKeys.contains(newKey))bag.discKeys.add(i,newKey);
                }
            }
            trackEvent("disc_edit");
            saveData();dialog.dismiss();
            focusDiscKey=newKey;
            showFlight();
            toast("Disc updated.");
        }));
        dialog.show();
    }

    private void showAddBagDialog() {
        final EditText name=field("Bag name");
        LinearLayout form=new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20),dp(4),dp(20),dp(8));
        form.addView(name);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Create a bag")
            .setView(form).setNegativeButton("Cancel",null)
            .setPositiveButton("Create",null).create();
        dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button->{
            String n=name.getText().toString().trim();
            if (n.isEmpty()){toast("Enter a name for this bag.");return;}
            for(Bag b:bags) if(b.name.equalsIgnoreCase(n)){toast("A bag with that name already exists.");return;}
            Bag bag=new Bag(n);bags.add(bag);currentBag=n;saveData();dialog.dismiss();showBags();
            trackEvent("bag_create");
            toast("Bag created. Choose discs to add it.");
        }));
        dialog.show();
    }

    private void confirmDeleteDisc(final Disc disc) {
        new AlertDialog.Builder(this).setTitle("Remove "+disc.name+"?")
            .setMessage("This also removes it from any bags.")
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Remove",(d,w)->{
                trackEvent("disc_remove");
                discs.remove(disc);
                for(Bag b:bags)b.discKeys.remove(disc.key());
                saveData();showCollection();toast("Disc removed.");
            }).show();
    }

    private ArrayList<Disc> discsInCurrentBag() {
        ArrayList<Disc> out=new ArrayList<>();
        Bag active=getBag(currentBag);
        if(active!=null) for(Disc d:discs)if(active.discKeys.contains(d.key()))out.add(d);
        return out;
    }

    private Bag getBag(String name) {
        for(Bag b:bags)if(b.name.equals(name))return b;
        return bags.isEmpty()?null:bags.get(0);
    }

    private ArrayList<String> bagNames() {
        ArrayList<String> names=new ArrayList<>();
        for(Bag b:bags)names.add(b.name);
        return names;
    }

    private void saveData() {
        try {
            JSONArray ds=new JSONArray();
            for(Disc d:discs) {
                JSONObject o=new JSONObject();
                o.put("brand",d.brand);o.put("name",d.name);o.put("plastic",d.plastic);
                o.put("color",d.color);o.put("weight",d.weight);o.put("speed",d.speed);
                o.put("glide",d.glide);o.put("turn",d.turn);o.put("fade",d.fade);o.put("stability",d.stability);ds.put(o);
            }
            JSONArray bs=new JSONArray();
            for(Bag b:bags) {
                JSONObject o=new JSONObject();o.put("name",b.name);
                JSONArray keys=new JSONArray();for(String key:b.discKeys)keys.put(key);
                o.put("keys",keys);bs.put(o);
            }
            prefs.edit().putString("discs",ds.toString()).putString("bags",bs.toString())
                .putString("current",currentBag).apply();
        } catch(Exception e) { toast("Couldn't save changes on this device."); }
    }

    private void loadData() {
        try {
            JSONArray ds=new JSONArray(prefs.getString("discs","[]"));
            for(int i=0;i<ds.length();i++) {
                JSONObject o=ds.getJSONObject(i);
                Disc loaded=new Disc(o.getString("brand"),o.getString("name"),o.optString("plastic","Unspecified"),
                    o.optString("color","Unknown"),o.optDouble("weight",175),o.optDouble("speed",7),
                    o.optDouble("glide",5),o.optDouble("turn",0),o.optDouble("fade",1));
                loaded.stability=o.optInt("stability",0);
                discs.add(loaded);
            }
            JSONArray bs=new JSONArray(prefs.getString("bags","[]"));
            for(int i=0;i<bs.length();i++) {
                JSONObject o=bs.getJSONObject(i);Bag b=new Bag(o.getString("name"));
                JSONArray keys=o.optJSONArray("keys");
                if(keys!=null)for(int j=0;j<keys.length();j++)b.discKeys.add(keys.getString(j));
                bags.add(b);
            }
            currentBag=prefs.getString("current","Main Bag");
            JSONArray profiles=new JSONArray(prefs.getString("friend_profiles","[]"));
            for(int i=0;i<profiles.length();i++) {
                JSONObject profile=profiles.getJSONObject(i);
                ArrayList<String> sharedBags=new ArrayList<>();
                JSONArray shared=profile.optJSONArray("bags");
                if(shared!=null)for(int j=0;j<shared.length();j++)
                    sharedBags.add(shared.getString(j));
                String friendName=profile.optString("name","Friend");
                String friendUsername=profile.optString("username","");
                if(!validUsername(friendUsername))friendUsername=fallbackUsername(friendName);
                FriendProfile loaded=new FriendProfile(friendUsername,friendName,
                    profile.optDouble("averageFeet",0),profile.optDouble("bestFeet",0),
                    profile.optInt("armSpeedMph",55),sharedBags);
                loaded.updatedAt=profile.optLong("updatedAt",0);
                JSONArray bagData=profile.optJSONArray("bagData");
                if(bagData!=null)for(int j=0;j<bagData.length();j++) {
                    JSONObject item=bagData.getJSONObject(j);
                    FriendBag fb=new FriendBag(item.optString("name","Bag"));
                    JSONArray list=item.optJSONArray("discData");
                    if(list!=null)for(int k=0;k<list.length();k++) {
                        Disc parsed=discFromJson(list.optJSONObject(k));
                        if(parsed!=null)fb.discs.add(parsed);
                    }
                    loaded.bagData.add(fb);
                }
                friends.add(loaded);
            }
        } catch(Exception e) {
            toast("Some saved data couldn't be loaded.");
        }
    }

    private void addTitle(String title,String subtitle) {
        TextView h=new TextView(this);
        h.setText(title);h.setTextColor(INK);h.setTextSize(24);h.setTypeface(null,1);
        content.addView(h);
        TextView sub=smallText(subtitle);
        sub.setPadding(0,dp(3),0,dp(15));
        content.addView(sub);
    }

    private void addEmptyCard(String title,String description) {
        LinearLayout c=card();
        c.addView(cardLabel(title.toUpperCase()));
        TextView body=new TextView(this);body.setText(description);body.setTextColor(MUTED);
        body.setTextSize(15);body.setLineSpacing(dp(2),1f);c.addView(body);
        content.addView(c,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void addCardHeader(String text) {
        LinearLayout c=card();c.addView(cardLabel(text.toUpperCase()));
        content.addView(c,matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void addBody(String text) {
        TextView t=new TextView(this);t.setText(text);t.setTextColor(MUTED);t.setTextSize(15);
        t.setPadding(dp(4),dp(10),dp(4),dp(18));content.addView(t);
    }

    private LinearLayout card() {
        LinearLayout c=new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(17),dp(15),dp(17),dp(15));
        c.setBackground(round(SURFACE,dp(24)));
        c.setElevation(dp(1));
        LinearLayout.LayoutParams p=matchWrap(ViewGroup.LayoutParams.WRAP_CONTENT);
        p.bottomMargin=dp(12);c.setLayoutParams(p);
        return c;
    }

    private TextView cardLabel(String text) {
        TextView t=new TextView(this);t.setText(text);t.setTextColor(MUTED);
        t.setTextSize(11);t.setTypeface(null,1);t.setLetterSpacing(.08f);
        t.setPadding(0,0,0,dp(7));return t;
    }

    private TextView smallText(String text) {
        TextView t=new TextView(this);t.setText(text);t.setTextColor(MUTED);t.setTextSize(13);return t;
    }

    private Button primaryButton(String text) {
        Button b=new Button(this);b.setText(text);b.setTextColor(Color.WHITE);
        b.setTextSize(15);b.setAllCaps(false);b.setBackground(round(primary,dp(28)));b.setElevation(dp(2));
        return b;
    }

    private Button secondaryButton(String text) {
        Button b=new Button(this);b.setText(text);b.setTextColor(primaryText);
        b.setTextSize(13);b.setAllCaps(false);b.setBackground(round(SOFT,dp(24)));
        return b;
    }

    private TextView linkButton(String text) {
        TextView t=new TextView(this);t.setText(text);t.setTextColor(primaryText);
        t.setTextSize(15);t.setGravity(Gravity.CENTER_VERTICAL);return t;
    }

    private EditText field(String hint) {
        EditText e=new EditText(this);e.setHint(hint);e.setSingleLine(true);e.setTextSize(15);
        e.setPadding(dp(12),dp(8),dp(12),dp(8));
        LinearLayout.LayoutParams p=matchWrap(dp(54));p.bottomMargin=dp(6);e.setLayoutParams(p);return e;
    }

    private EditText numberField(String hint) {
        EditText e=field(hint);
        e.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_SIGNED);
        return e;
    }

    private class ColorWheel extends View {
        private final Paint wp=new Paint(Paint.ANTI_ALIAS_FLAG);
        float hue=0,sat=0,val=1;
        boolean chosen=false;
        Runnable onPick;
        ColorWheel(Context c) { super(c); }
        int color() { return Color.HSVToColor(new float[]{hue,sat,val}); }
        void setColor(int c) {
            float[] hsv=new float[3];Color.colorToHSV(c,hsv);
            hue=hsv[0];sat=hsv[1];val=hsv[2];chosen=true;invalidate();
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            int a=e.getActionMasked();
            if(a==MotionEvent.ACTION_DOWN&&getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);
            if(a==MotionEvent.ACTION_DOWN||a==MotionEvent.ACTION_MOVE||a==MotionEvent.ACTION_UP) {
                float cx=getWidth()/2f,cy=getHeight()/2f,r=Math.min(cx,cy)-dp(6);
                float dx=e.getX()-cx,dy=e.getY()-cy;
                hue=(float)((Math.toDegrees(Math.atan2(dy,dx))+360)%360);
                sat=Math.min(1f,(float)Math.hypot(dx,dy)/r);
                chosen=true;invalidate();
                if(onPick!=null)onPick.run();
                return true;
            }
            return super.onTouchEvent(e);
        }
        @Override protected void onDraw(Canvas c) {
            float cx=getWidth()/2f,cy=getHeight()/2f,r=Math.min(cx,cy)-dp(6);
            int[] hues=new int[7];
            for(int i=0;i<7;i++)hues[i]=Color.HSVToColor(new float[]{i*60f,1f,1f});
            wp.setStyle(Paint.Style.FILL);wp.setColor(0xFFFFFFFF);
            wp.setShader(new android.graphics.SweepGradient(cx,cy,hues,null));
            c.drawCircle(cx,cy,r,wp);
            wp.setShader(new android.graphics.RadialGradient(cx,cy,r,0xFFFFFFFF,0x00FFFFFF,android.graphics.Shader.TileMode.CLAMP));
            c.drawCircle(cx,cy,r,wp);
            wp.setShader(null);
            wp.setColor(Color.argb((int)((1-val)*255),0,0,0));
            c.drawCircle(cx,cy,r,wp);
            if(chosen) {
                float mx=cx+(float)Math.cos(Math.toRadians(hue))*sat*r,my=cy+(float)Math.sin(Math.toRadians(hue))*sat*r;
                wp.setStyle(Paint.Style.FILL);wp.setColor(color());c.drawCircle(mx,my,dp(11),wp);
                wp.setStyle(Paint.Style.STROKE);wp.setStrokeWidth(dp(3));wp.setColor(Color.WHITE);c.drawCircle(mx,my,dp(11),wp);
                wp.setStrokeWidth(dp(1));wp.setColor(0x88000000);c.drawCircle(mx,my,dp(13),wp);
            }
        }
    }

    // Replaces a color text field with a wheel and brightness bar; the hidden field still holds the value.
    private View colorPicker(final EditText color) {
        color.setVisibility(View.GONE);
        final LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0,dp(6),0,dp(6));
        final TextView label=smallText("Disc color: tap the wheel to match your disc");
        box.addView(label);
        final ColorWheel wheel=new ColorWheel(this);
        box.addView(wheel,matchWrap(dp(190)));
        final SeekBar bright=new SeekBar(this);
        bright.setMax(100);bright.setProgress(100);
        TextView darker=smallText("Brightness");
        box.addView(darker);
        box.addView(bright,matchWrap(dp(36)));
        final boolean[] busy={false};
        final Runnable fromText=()->{
            String t=color.getText().toString().trim();
            if(t.isEmpty()||t.equalsIgnoreCase("Unknown")){wheel.chosen=false;wheel.invalidate();label.setText("Disc color: not chosen");return;}
            int c=colorFromName(t);
            wheel.setColor(c);
            bright.setProgress(Math.round(wheel.val*100));
            label.setText("Disc color: "+t);
        };
        wheel.onPick=()->{
            busy[0]=true;
            color.setText(String.format("#%06X",wheel.color()&0xFFFFFF));
            busy[0]=false;
            label.setText("Disc color: "+color.getText());
        };
        bright.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b,int v,boolean user) {
                if(!user)return;
                wheel.val=Math.max(.05f,v/100f);
                if(!wheel.chosen){wheel.sat=0;wheel.chosen=true;}
                wheel.invalidate();wheel.onPick.run();
            }
            public void onStartTrackingTouch(SeekBar b) {}
            public void onStopTrackingTouch(SeekBar b) {}
        });
        color.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int a,int b,int c) {}
            public void onTextChanged(CharSequence s,int a,int b,int c) {}
            public void afterTextChanged(android.text.Editable e) { if(!busy[0])fromText.run(); }
        });
        fromText.run();
        return box;
    }

    private EditText decimalNumberField(String hint) {
        EditText e=field(hint);
        e.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_SIGNED|
            InputType.TYPE_NUMBER_FLAG_DECIMAL);
        return e;
    }

    private String nonempty(String s,String fallback) {
        String v=s.trim();return v.isEmpty()?fallback:v;
    }

    private String formatWeight(double w) {
        return w==(long)w?Long.toString((long)w):Double.toString(w);
    }

    private int colorFromName(String value) {
        try {
            String v=value.trim();
            if(v.matches("#[0-9a-fA-F]{6,8}"))return Color.parseColor(v);
            if("red".equalsIgnoreCase(v))return Color.rgb(211,82,82);
            if("blue".equalsIgnoreCase(v))return Color.rgb(69,121,199);
            if("green".equalsIgnoreCase(v))return Color.rgb(47,145,104);
            if("yellow".equalsIgnoreCase(v))return Color.rgb(235,185,67);
            if("orange".equalsIgnoreCase(v))return Color.rgb(224,128,60);
            if("purple".equalsIgnoreCase(v))return Color.rgb(142,94,177);
            if("pink".equalsIgnoreCase(v))return Color.rgb(219,119,164);
            if("white".equalsIgnoreCase(v))return Color.rgb(245,245,245);
            if("black".equalsIgnoreCase(v))return Color.rgb(30,30,30);
            if("gray".equalsIgnoreCase(v)||"grey".equalsIgnoreCase(v))return Color.rgb(140,140,140);
        } catch(Exception ignored) {}
        return primary;
    }

    private GradientDrawable round(int color,int radius) {
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(radius);return d;
    }

    private LinearLayout.LayoutParams matchWrap(int height) {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,height);
    }

    private int dp(int px) { return (int)(px*getResources().getDisplayMetrics().density+.5f); }
    private void toast(String message) { Toast.makeText(this,message,Toast.LENGTH_SHORT).show(); }

    private class DiscThumbnail extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String name;
        private final int discColor;

        DiscThumbnail(Context context,String name,String color) {
            super(context);
            this.name=name;
            discColor=colorFromName(color);
            setContentDescription(name+" disc illustration");
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx=getWidth()/2f,cy=getHeight()/2f;
            float rx=getWidth()*.46f,ry=getHeight()*.42f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(discColor);
            canvas.drawOval(cx-rx,cy-ry,cx+rx,cy+ry,paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            paint.setColor(Color.argb(220,255,255,255));
            canvas.drawOval(cx-rx*.82f,cy-ry*.72f,cx+rx*.82f,cy+ry*.72f,paint);
            canvas.drawOval(cx-rx*.58f,cy-ry*.48f,cx+rx*.58f,cy+ry*.48f,paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(dp(9));
            paint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            paint.setColor(Color.WHITE);
            String[] words=name.split("[^A-Za-z0-9]+");
            String stamp=words.length>1
                ?(words[0].substring(0,1)+words[1].substring(0,1))
                :name.substring(0,Math.min(2,name.length()));
            canvas.drawText(stamp.toUpperCase(java.util.Locale.ROOT),cx,cy+dp(3),paint);
        }
    }

    private float understableness(Disc d) { return FlightModel.understableness(d.spec()); }

    private int releaseFeet(Disc disc,int mph,float hyzer) {
        return FlightModel.releaseFeet(disc.spec(),mph,hyzer,airDensityFactor());
    }

    private Path flightPath(Disc disc,int mph,float startX,float startY,float top,
                            float feetScale,boolean leftHanded) {
        return flightPath(disc,mph,startX,startY,top,feetScale,leftHanded,0f);
    }

    private Path flightPath(Disc disc,int mph,float startX,float startY,float top,
                            float feetScale,boolean leftHanded,float hyzer) {
        float[][] points=FlightModel.flightPoints(disc.spec(),mph,leftHanded,hyzer,airDensityFactor(),
            feetScale,startY-top);
        Path path=new Path();
        path.moveTo(startX,startY);
        for(int i=1;i<points.length;i++)path.lineTo(startX+points[i][0],startY-points[i][1]);
        return path;
    }

    private class ReleaseSlider extends View {
        private final Paint sp=new Paint(Paint.ANTI_ALIAS_FLAG);
        private float pos=0f;
        private boolean leftThrower=false;
        private Runnable onChange;
        private int discColor=0;
        void setDiscColor(int color) { discColor=color;invalidate(); }
        ReleaseSlider(Context context) { super(context); }
        void setup(float position,boolean left,Runnable change) {pos=position;leftThrower=left;onChange=change;invalidate();}
        float position() { return pos; }
        private float trackLeft() { return dp(40); }
        private float trackRight() { return getWidth()-dp(40); }
        @Override public boolean onTouchEvent(MotionEvent e) {
            int a=e.getActionMasked();
            if(a==MotionEvent.ACTION_DOWN&&getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);
            if(a==MotionEvent.ACTION_DOWN||a==MotionEvent.ACTION_MOVE||a==MotionEvent.ACTION_UP) {
                float v=(e.getX()-trackLeft())/(trackRight()-trackLeft())*2f-1f;
                v=Math.max(-1f,Math.min(1f,v));
                if(Math.abs(v)<.06f)v=0f;
                pos=v;
                invalidate();
                if(onChange!=null)onChange.run();
                return true;
            }
            return super.onTouchEvent(e);
        }
        @Override protected void onDraw(Canvas c) {
            int w=getWidth(),h=getHeight();
            float l=trackLeft(),r=trackRight(),cy=h*.5f;
            sp.setStyle(Paint.Style.STROKE);sp.setStrokeCap(Paint.Cap.ROUND);
            sp.setStrokeWidth(dp(4));sp.setColor(GRID);
            c.drawLine(l,cy,r,cy,sp);
            sp.setStrokeWidth(dp(2));sp.setColor(MINOR_LINE);
            for(int i=-2;i<=2;i++){float x=(l+r)/2+i*(r-l)/4;c.drawLine(x,cy-dp(10),x,cy+dp(10),sp);}
            float x=l+(pos+1f)/2f*(r-l);
            sp.setStyle(Paint.Style.FILL);sp.setTextSize(dp(12));sp.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            sp.setColor(MUTED);
            sp.setTextAlign(Paint.Align.LEFT);c.drawText(leftThrower?"Anhyzer":"Hyzer",dp(4),h-dp(4),sp);
            sp.setTextAlign(Paint.Align.RIGHT);c.drawText(leftThrower?"Hyzer":"Anhyzer",w-dp(4),h-dp(4),sp);
            sp.setTextAlign(Paint.Align.CENTER);c.drawText("Flat",(l+r)/2,h-dp(4),sp);
            // the thumb is a disc seen from behind, tilted by the release angle
            c.save();c.translate(x,cy-dp(6));c.rotate(pos*35f);
            float rx=dp(26),ry=dp(9);
            sp.setColor(0x33000000);c.drawOval(new android.graphics.RectF(-rx,-ry+dp(3),rx,ry+dp(3)),sp);
            int base=discColor!=0?discColor:primary;
            sp.setColor(base);c.drawOval(new android.graphics.RectF(-rx,-ry,rx,ry),sp);
            sp.setColor(0x66FFFFFF);c.drawOval(new android.graphics.RectF(-rx*.7f,-ry*.65f,rx*.7f,ry*.65f),sp);
            sp.setColor(base);c.drawOval(new android.graphics.RectF(-rx*.45f,-ry*.4f,rx*.45f,ry*.4f),sp);
            c.restore();
        }
    }

    private class FlightThumbnail extends View {
        private final Disc disc;
        private final Paint tp=new Paint(Paint.ANTI_ALIAS_FLAG);
        FlightThumbnail(Context context,Disc disc) { super(context);this.disc=disc; }
        @Override protected void onDraw(Canvas canvas) {
            int w=getWidth(),h=getHeight();
            tp.setStyle(Paint.Style.FILL);tp.setColor(SOFT);
            canvas.drawRoundRect(0,0,w,h,dp(12),dp(12),tp);
            float top=dp(8),bottom=h-dp(8),cx=w/2f;
            float feetScale=(bottom-top)/450f;
            tp.setStyle(Paint.Style.STROKE);tp.setStrokeWidth(dp(1));tp.setColor(GRID);
            canvas.drawLine(cx,top,cx,bottom,tp);
            int mph=activeMph();
            Path path=flightPath(disc,mph,cx,bottom,top,feetScale,leftHanded);
            PathMeasure measure=new PathMeasure(path,false);
            float length=measure.getLength();
            float[] phaseStarts={0f,.15f,.5f,1f};
            int[] colors={0xFFE53935,0xFFFB8C00,0xFFFDD835};
            tp.setStrokeWidth(dp(3));tp.setStrokeCap(Paint.Cap.ROUND);
            for(int i=0;i<3;i++) {
                Path segment=new Path();
                measure.getSegment(length*phaseStarts[i],length*phaseStarts[i+1],segment,true);
                tp.setColor(colors[i]);
                canvas.drawPath(segment,tp);
            }
        }
    }

    private View discDetailCard(final Disc d,final Bag fromBag) { return discDetailCard(d,fromBag,null); }

    private View discDetailCard(final Disc d,final Bag fromBag,final Runnable onTap) {
        LinearLayout row=card();
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout info=new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top=new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        View swatch=new View(this);
        swatch.setBackground(round(colorFromName(d.color),dp(50)));
        top.addView(swatch,new LinearLayout.LayoutParams(dp(18),dp(18)));
        TextView name=new TextView(this);
        name.setText("  "+d.name);name.setTextColor(INK);name.setTextSize(18);name.setTypeface(null,1);
        top.addView(name,new LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1));
        info.addView(top);
        TextView brand=smallText(d.brand);
        brand.setPadding(0,dp(4),0,0);
        info.addView(brand);
        TextView detail=smallText(d.plastic+"  •  "+d.color+"  •  "+formatWeight(d.weight)+" g");
        detail.setPadding(0,dp(4),0,dp(2));
        info.addView(detail);
        TextView stabilityText=smallText(d.stabilityShort()+" = "+d.stabilityLabel()+" in this plastic");
        stabilityText.setPadding(0,0,0,dp(5));
        info.addView(stabilityText);
        TextView nums=new TextView(this);
        nums.setText(d.flightNumbers()+"   "+d.stabilityShort());nums.setTextColor(primaryText);nums.setTextSize(16);nums.setTypeface(null,1);
        info.addView(nums);
        row.addView(info,new LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1));
        FlightThumbnail thumbnail=new FlightThumbnail(this,d);
        LinearLayout.LayoutParams tl=new LinearLayout.LayoutParams(dp(74),dp(100));
        tl.leftMargin=dp(10);
        row.addView(thumbnail,tl);
        if(onTap!=null) {
            row.setOnClickListener(v->onTap.run());
            return row;
        }
        row.setOnClickListener(v->{
            if(fromBag!=null)currentBag=fromBag.name;
            focusDiscKey=d.key();
            saveData();
            showPage("flight");
        });
        row.setOnLongClickListener(v->{confirmDeleteDisc(d);return true;});
        return row;
    }

    private class FlightView extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private ArrayList<Disc> flightDiscs=new ArrayList<>();
        private int mph=70;
        private boolean leftHandedThrow=false;
        private float release=0f;
        private long animationStart;
        private String flightSignature="";
        FlightView(Context context) { super(context);setLayerType(View.LAYER_TYPE_SOFTWARE,null); }
        void setRelease(float hyzer){release=hyzer;}
        void setDiscs(ArrayList<Disc> discs,int speed,boolean leftHanded) {
            StringBuilder signature=new StringBuilder().append(speed).append('|').append(leftHanded);
            for(Disc disc:discs)signature.append('|').append(disc.key());
            String nextSignature=signature.toString();
            if(!nextSignature.equals(flightSignature)) {
                flightSignature=nextSignature;
                animationStart=SystemClock.uptimeMillis();
            }
            flightDiscs=new ArrayList<>(discs);
            mph=speed;
            leftHandedThrow=leftHanded;
            invalidate();
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            animationStart=SystemClock.uptimeMillis();
            postInvalidateOnAnimation();
        }

        @Override protected void onDetachedFromWindow() {
            animationStart=0;
            super.onDetachedFromWindow();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w=getWidth(),h=getHeight();
            p.setStyle(Paint.Style.FILL);p.setColor(SURFACE);
            canvas.drawRoundRect(0,0,w,h,dp(24),dp(24),p);
            float left=dp(58),right=w-dp(14),top=dp(56),bottom=h-dp(22);
            float center=(left+right)*.5f;
            float feetScale=(bottom-top)/450f;
            Path fairway=new Path();
            fairway.moveTo(center-feetScale*90,bottom);
            fairway.lineTo(center-feetScale*120,top);
            fairway.lineTo(center+feetScale*120,top);
            fairway.lineTo(center+feetScale*90,bottom);
            fairway.close();
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.argb(24,primary>>16&255,primary>>8&255,primary&255));
            canvas.drawPath(fairway,p);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));
            for(int feet=0;feet<=450;feet+=25) {
                float y=bottom-(bottom-top)*(feet/450f);
                boolean hundred=feet%100==0,fifty=feet%50==0;
                p.setStrokeWidth(hundred?dp(1):dp(1)*.5f);
                p.setColor(hundred?GRID:MINOR_LINE);
                canvas.drawLine(left,y,right,y,p);
                if(!fifty)continue;
                p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.RIGHT);
                p.setTextSize(hundred?dp(13):dp(10));p.setColor(MUTED);
                if(feet<=400||!hundred)canvas.drawText(feet+(hundred?" ft":""),left-dp(7),y+dp(4),p);
                p.setStyle(Paint.Style.STROKE);
            }
            p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(dp(12));p.setColor(MUTED);
            for(int lateralFeet=-300;lateralFeet<=300;lateralFeet+=10) {
                float x=center+lateralFeet*feetScale;
                if(x<left||x>right)continue;
                boolean major=lateralFeet%50==0;
                p.setColor(lateralFeet==0?CENTER_LINE:major?MINOR_LINE:GRID);
                p.setStrokeWidth(lateralFeet==0?dp(2):major?dp(1):dp(1)*.5f);
                p.setStyle(Paint.Style.STROKE);
                canvas.drawLine(x,top,x,bottom,p);
                if(!major)continue;
                p.setStyle(Paint.Style.FILL);p.setColor(MUTED);
                String label=lateralFeet>0?"+"+lateralFeet:Integer.toString(lateralFeet);
                canvas.drawText(label,x,top-dp(7),p);
            }
            p.setTextAlign(Paint.Align.LEFT);p.setTextSize(dp(11));
            canvas.drawText("DISTANCE ↑ • SIDEWAYS (ft) • "+(leftHandedThrow?"LHBH":"RHBH"),left,dp(24),p);
            if(flightDiscs.isEmpty())return;

            float startX=center,startY=bottom;
            long elapsed=Math.max(0,SystemClock.uptimeMillis()-animationStart);
            long cycle=elapsed%6000L;
            float progress=Math.min(1f,cycle/5000f);
            for(int i=0;i<flightDiscs.size();i++) {
                Disc disc=flightDiscs.get(i);
                int color=flightDiscs.size()>1?comparisonColor(i):colorFromName(disc.color);
                if(Math.abs(release)>.01f) {
                    Path flat=flightPath(disc,mph,startX,startY,top,feetScale,leftHandedThrow,0f);
                    p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2));p.setStrokeCap(Paint.Cap.BUTT);
                    p.setPathEffect(new android.graphics.DashPathEffect(new float[]{dp(3),dp(6)},0));
                    p.setColor(Color.argb(170,Color.red(MUTED),Color.green(MUTED),Color.blue(MUTED)));
                    canvas.drawPath(flat,p);
                    p.setPathEffect(null);
                }
                Path path=flightPath(disc,mph,startX,startY,top,feetScale,leftHandedThrow,release);
                PathMeasure measure=new PathMeasure(path,false);
                float length=measure.getLength();
                float[] position=new float[2],tangent=new float[2];
                measure.getPosTan(length*progress,position,tangent);
                boolean single=flightDiscs.size()==1;
                int[] phaseColors=single?new int[]{0xFFE53935,0xFFFB8C00,0xFFFDD835}
                    :new int[]{color,color,color};
                float[] phaseStarts={0f,.15f,.5f,1f};
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeJoin(Paint.Join.ROUND);
                for(int phase=0;phase<3;phase++) {
                    float from=length*phaseStarts[phase],to=length*phaseStarts[phase+1];
                    int c=phaseColors[phase];
                    Path segment=new Path();
                    measure.getSegment(from,to,segment,true);
                    p.setStrokeWidth(dp(2));
                    p.setColor(Color.argb(55,Color.red(c),Color.green(c),Color.blue(c)));
                    canvas.drawPath(segment,p);
                    float shown=Math.min(to,length*progress);
                    if(shown>from) {
                        Path trail=new Path();
                        measure.getSegment(from,shown,trail,true);
                        p.setStrokeWidth(dp(single?4:3));
                        p.setColor(c);
                        canvas.drawPath(trail,p);
                    }
                }
                float[] endPos=new float[2];
                measure.getPosTan(length,endPos,null);
                String distance=releaseFeet(disc,mph,release)+" ft";
                p.setStyle(Paint.Style.FILL);p.setTextSize(dp(12));p.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                float labelW=p.measureText(distance)+dp(12);
                float labelX=Math.max(left+labelW/2,Math.min(right-labelW/2,endPos[0]));
                float labelY=Math.max(top+dp(20),endPos[1]-dp(12)-i*dp(2));
                p.setColor(SURFACE);
                canvas.drawRoundRect(labelX-labelW/2,labelY-dp(14),labelX+labelW/2,labelY+dp(4),dp(8),dp(8),p);
                p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));p.setColor(color);
                canvas.drawRoundRect(labelX-labelW/2,labelY-dp(14),labelX+labelW/2,labelY+dp(4),dp(8),dp(8),p);
                p.setStyle(Paint.Style.FILL);p.setColor(INK);p.setTextAlign(Paint.Align.CENTER);
                canvas.drawText(distance,labelX,labelY,p);
                p.setTypeface(null);
                int markerColor=single?(progress<.15f?phaseColors[0]:progress<.5f?phaseColors[1]:phaseColors[2]):color;
                p.setStyle(Paint.Style.FILL);
                p.setColor(markerColor);
                canvas.save();
                canvas.rotate((float)Math.toDegrees(Math.atan2(tangent[1],tangent[0])),
                    position[0],position[1]);
                p.setColor(markerColor);
                canvas.drawOval(position[0]-dp(9),position[1]-dp(5),
                    position[0]+dp(9),position[1]+dp(5),p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dp(2));
                p.setColor(SURFACE);
                canvas.drawOval(position[0]-dp(6),position[1]-dp(3),
                    position[0]+dp(6),position[1]+dp(3),p);
                canvas.restore();
            }
            p.setStyle(Paint.Style.FILL);
            p.setColor(INK);
            canvas.drawCircle(startX,startY,dp(4),p);
            p.setTextAlign(Paint.Align.RIGHT);
            p.setTextSize(dp(10));
            p.setColor(primary);
            canvas.drawText(flightDiscs.size()==1?"RELEASE · TURN · FADE":"LIVE FLIGHT",right,dp(24),p);
            if(isAttachedToWindow())postInvalidateOnAnimation();
        }

    }
}
