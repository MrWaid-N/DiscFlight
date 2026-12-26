# DiscFlight

**DiscFlight is a disc golf toolkit for Android.** Keep your discs and bags in one place, see how each disc is expected to fly for *your* arm, and practice with training drills. It runs fully offline: no account, no ads, no internet permission and **no Google Play Services**.

<p align="center">
  <img src="docs/flight-chart.png" alt="DiscFlight flight chart showing a Discmania PD flight path with turn and fade and a 208 ft distance label" width="320">
</p>

## Features

### Flight chart
- Animated top-down flight path for any disc in your bag: **red** is release and straight, **orange** is turn, **yellow** is fade.
- Distance labelled up the side, gridlines every 25 ft and a distance tag where the disc lands.
- Sideways scale in feet, so a -2 turn visibly turns more than a -1.
- Right- or left-hand backhand throwers (negative turn goes to the correct side).
- **Release-angle slider** under the chart: Hyzer on one end, Anhyzer on the other, Flat in the middle. The thumb is a disc, in your disc's colour, that tilts with the angle. The chart redraws the flight and shows the flat flight as a dotted line for comparison, with the landing distance updated.
- **Compare flights**: overlay a few discs, or your whole bag, on one chart. Your selected disc is already ticked.
- Overstable, neutral and understable labels, with a plain-English note on how the disc flies and release tips.

### Your arm and conditions
- Enter your average and best **distance-driver** throws once; the app estimates your arm speed (shown as a range) and every chart uses it. Switch between average and best throw on the flight page, or set the speed yourself with the slider.
- The speed model is built from published release-speed and distance data and is still being calibrated with real throws.
- **Elevation** setting: thinner air at altitude adds a little carry.
- Distances are estimates for planning and fun, not measured flight data.

### Disc library and bags
- Built-in library of **1,200+ discs** from many manufacturers (Discmania, Innova, Discraft, Dynamic Discs, Latitude 64, MVP, Axiom, Prodigy, Kastaplast and more), grouped by brand in drop-downs, with search by disc name.
- Pick a disc and its flight numbers, plastics and typical weights fill in. Choose weight and plastic, then pick the exact colour with a **colour wheel**.
- Create any number of **bags** for different courses or brands.
- Edit a disc's info any time, including overstable or understable tendency.

### Measured throws
- The **Throws** tab measures a throw with GPS (plain Android location, foreground only, no Play Services): mark the start and the landing, and only the distance is saved.
- Optionally note how it flew: release angle, shot, power, early flight, turn, fade, where it finished, landing and wind.
- After 3 good driver throws it can update your average and best distance (with undo), and suggest a stability change for a disc that keeps finishing differently from its chart.

### Training
- Drills for putting (C1 and C2 ladders), approaches, scramble saves, distance control with midranges, fairway drivers and distance drivers, tee-shot fairway tests, hyzer flip-ups and anhyzer flex shots.
- Targets scale to your average distance and arm speed. Results are tracked over time.

### Players and friends
- Player profile with average distance (distance drivers), best throw (distance driver), arm speed and elevation.
- Share your profile and bags with friends and view theirs. Compare their discs against yours at your arm speed.

### Look and feel
- Material You-inspired interface with Light, Dark and AMOLED black themes.
- Animated first-person splash: fly a disc into the basket.
- Turn off features you don't use (Training tab, Compare button, Feedback tab).

## Privacy
Everything is stored on your phone. DiscFlight has no internet permission, no tracking or analytics sent anywhere and no Google Play Services dependency.

## Help calibrate
Try the **Throws** tab on a few real throws, then use **Share throw log** and send it to the developer (or open an issue and paste it). Throw logs hold distances and flight notes only, never locations.

## Install
Download the latest APK from the [Releases page](https://github.com/MrWaid-N/DiscFlight/releases/latest/download/app.apk) and open it on your Android phone (Android 8.0 or newer). You may need to allow installs from your browser or file manager.

## Build
Plain Java with no AndroidX, Gradle or Play Services. The sources are in `java/`, resources in `res/` and the disc library in `assets/discs.txt` (`brand|name|speed|glide|turn|fade|colour`). Contributions to the library are welcome.

## Disclaimer
Flight paths and distances are illustrative estimates based on flight numbers, arm speed, weight and elevation. Real flights vary with wind, release, spin and plastic wear.

## Suggestions
Each bag has a Suggestions page that recommends discs filling distance and stability gaps at your throw speed, with a reason, a suggested plastic, and Like / Not for me feedback. Everything runs on the device.

## Development
The flight physics lives in `FlightModel.java` and the recommender in `Recommender.java`, both plain Java. Run `test/run.sh` to check them on any JVM.
