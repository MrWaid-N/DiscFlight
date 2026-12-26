#!/bin/bash
# Compile and run the flight model checks on a plain JVM.
set -e
cd "$(dirname "$0")/.."
OUT=$(mktemp -d)
javac -d "$OUT" java/com/buddyapps/discflight/FlightModel.java java/com/buddyapps/discflight/Recommender.java java/com/buddyapps/discflight/ThrowMeasure.java test/FlightModelTest.java
java -cp "$OUT" FlightModelTest
rm -rf "$OUT"
