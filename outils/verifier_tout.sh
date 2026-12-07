#!/bin/zsh
# Vérification complète dans l'émulateur PICO : ouvre les 24 molécules et la réaction, guette plantages et blocages.
# Chaque molécule est ouverte sur une étagère neuve (l'appli est relancée), puis on attend sa ligne « built » dans le journal :
# avec beaucoup de fenêtres ouvertes, la liste des boutons revient tronquée et un clic peut se perdre.
export ANDROID_HOME="$HOME/Library/Android/sdk" PICO_CLI_NO_TELEMETRY=1 PATH="$HOME/Library/Android/sdk/platform-tools:$PATH"
PKG=com.matterx.moleculebench
APK=${1:-$HOME/pico-molecules/MoleculeBench/app/build/outputs/apk/debug/app-debug.apk}
adb shell am force-stop $PKG; pico-cli app install "$APK" >/dev/null 2>&1 || { echo "installation ratée"; exit 1; }
echo "installed $(basename $APK)"
adb logcat -G 16M >/dev/null 2>&1; adb logcat -c
noms=(Water "Carbon dioxide" Ozone Ethanol Urea Caffeine Aspirin Paracetamol Ibuprofen Vanillin Menthol Capsaicin Limonene Glucose Sucrose "Citric acid" "Vitamin C" Dopamine Adrenaline Serotonin Melatonin Nicotine Cholesterol "Penicillin G")
ok=0; plantages=0
UI=$(mktemp)
# « Water » et « Aspirin » apparaissent aussi dans le bouton de la réaction : on clique par nœud exact.
noeud() { python3 -I -c "
import json,sys
d=json.load(open(sys.argv[1]))
def w(o):
  if isinstance(o,dict):
    if o.get('name')==sys.argv[2] and o.get('node'): print(o['node']); sys.exit()
    for v in o.values(): w(v)
  elif isinstance(o,list):
    for v in o: w(v)
w(d)" "$UI" "$1"; }
etagere() {  # relance l'appli et attend que le bouton $1 soit dans la liste (30 s au plus)
  adb shell am force-stop $PKG; pico-cli app launch $PKG >/dev/null 2>&1
  local t0=$SECONDS
  until pico-cli interact query --package $PKG --format json > "$UI" 2>/dev/null && grep -qF "\"$1\"" "$UI"; do
    [ $((SECONDS-t0)) -gt 30 ] && return 1
  done
}
for n in "${noms[@]}"; do
  etagere "$n" || { echo "$n : étagère absente"; continue; }
  adb logcat -c
  pico-cli interact perform --package $PKG --node "$(noeud "$n")" --action-id 16 --format json >/dev/null 2>&1
  t0=$SECONDS; ligne=""
  until [ -n "$ligne" ] || [ $((SECONDS-t0)) -gt 20 ]; do ligne=$(adb logcat -d | grep -o 'built [a-z_]*: .* in [0-9]* ms' | head -1); done
  if adb logcat -d | grep -qE "FATAL EXCEPTION|ANR in $PKG"; then echo "$n : PLANTÉ"; plantages=$((plantages+1))
  elif [ -n "$ligne" ]; then echo "  $ligne"; ok=$((ok+1))
  else echo "$n : pas construite en 20 s"; fi
done
etagere "Live reaction: aspirin + water (computed path, see bonds break and form)"
adb logcat -c
pico-cli interact act --package $PKG --text "Live reaction: aspirin + water (computed path, see bonds break and form)" --action click --format json >/dev/null 2>&1; sleep 6
pico-cli interact act --package $PKG --text "Play" --action click --format json >/dev/null 2>&1; sleep 10
echo "molecules built: $ok / ${#noms[@]}"
echo "reaction + Play: $(adb shell pidof $PKG >/dev/null && echo 'process alive' || echo 'PROCESS GONE')"
echo "crashes / ANR: $(( plantages + $(adb logcat -d | grep -cE "FATAL EXCEPTION|ANR in $PKG") ))"
