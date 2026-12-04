#!/bin/zsh
# Vérification complète dans l'émulateur PICO : ouvre les 24 molécules et la réaction, guette plantages et blocages.
export ANDROID_HOME="$HOME/Library/Android/sdk" PICO_CLI_NO_TELEMETRY=1 PATH="$HOME/Library/Android/sdk/platform-tools:$PATH"
PKG=com.matterx.moleculebench
APK=${1:-$HOME/pico-molecules/MoleculeBench/app/build/outputs/apk/debug/app-debug.apk}
adb shell am force-stop $PKG; pico-cli app install "$APK" >/dev/null 2>&1 || { echo "installation ratée"; exit 1; }
adb logcat -G 16M >/dev/null 2>&1; adb logcat -c; pico-cli app launch $PKG >/dev/null 2>&1; sleep 12
noms=(Water "Carbon dioxide" Ozone Ethanol Urea Caffeine Aspirin Paracetamol Ibuprofen Vanillin Menthol Capsaicin Limonene Glucose Sucrose "Citric acid" "Vitamin C" Dopamine Adrenaline Serotonin Melatonin Nicotine Cholesterol "Penicillin G")
ok=0
for n in "${noms[@]}"; do
  pico-cli interact act --package $PKG --text "$n" --action click --format json >/dev/null 2>&1
  sleep 4
  if adb shell pidof $PKG >/dev/null; then ok=$((ok+1)); else echo "PLANTÉ après $n"; break; fi
done
pico-cli interact act --package $PKG --text "Live reaction: aspirin + water (computed path, see bonds break and form)" --action click --format json >/dev/null 2>&1; sleep 6
pico-cli interact act --package $PKG --text "Play" --action click --format json >/dev/null 2>&1; sleep 10
echo "molécules ouvertes sans plantage : $ok / ${#noms[@]}"
echo "construites (journal) : $(adb logcat -d | grep -c 'MoleculeBench: built')"
echo "processus vivant : $(adb shell pidof $PKG || echo NON)"
echo "plantages / blocages :"; adb logcat -d | grep -E "FATAL EXCEPTION|ANR in $PKG|Process: $PKG" | head -5
echo "temps de construction (ms) :"; adb logcat -d | grep -o 'built [a-z_]*: .* in [0-9]* ms' | sed -E "s/built ([a-z_]+): .* in ([0-9]+) ms/\2 \1/" | sort -n | tail -3
