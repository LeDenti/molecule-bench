# Molecule Bench

**Hold everyday molecules in your hands, and ask Claude to light up the part that matters.**

Molecule Bench is a spatial app for the PICO Platform (PICO OS 6), built with the PICO Spatial SDK in Kotlin.
A flat shelf lists 24 molecules from everyday life: water, caffeine, aspirin, vanillin, capsaicin, glucose, cholesterol, penicillin G and more.
Each one opens in its own 3D volumetric window: the first to the right of the shelf, each next one to the right of the last, so several sit side by side in your room and you can compare them.

## What you can do

- **Open several molecules at once.** Each one gets its own volumetric window, and tapping the same name again brings its window back.
- **Turn a molecule.** Drag it with a hand, the eye-hand gesture or a controller.
- **Tap an atom.** The atom glows, and the panel tells you its element and how many bonds it has.
- **Light up a functional group.** Each molecule has buttons for the groups found in its structure: hydroxyl, carboxylic acid, ester, amide, amine, aromatic ring, strained four-membered ring and so on. Tapping one lights its atoms in bright pink, a colour no element uses.
- **Ask Claude.** The answer is two sentences, and **the atoms Claude talks about light up in 3D**. The model drives the scene: it returns atom indices, and the relay checks each one before the app lights it.
- **Watch a reaction happen.** Aspirin + water → salicylic acid + acetic acid, on a reaction path computed with GFN2-xTB (implicit water) and a climbing-image nudged elastic band (`outils/reaction_aspirine.py`). Atoms move between the computed images, bonds break and form where the calculation puts them, and an energy curve follows (38.6 kcal/mol barrier, +1.9 kcal/mol net). With one water molecule and no catalyst, that barrier is well above lab measurements near neutral pH (about 16 kcal/mol), where aspirin's own carboxylate and extra water molecules help move the proton; the app says so on screen. Press Play, jump to the top of the hill, or drag along the curve.
- **Hear it.** A soft pop on taps and a chime when Claude's answer arrives, both synthesised from scratch (`outils/sons.py`).
- **Use it offline.** Every molecule ships with a short, hand-checked explanation and its detected groups, so the app works without a network.

The app teaches chemistry only. It gives no doses, no medical advice and no drug interactions. Claude is told to send such questions to a pharmacist or a doctor.

## How it is built

| Part | Where | What it does |
|---|---|---|
| Data | `outils/pubchem_vers_json.py`, `outils/groupes.py` | Downloads the PubChem 3D conformers of the 24 molecules (public domain) and detects functional groups with simple, readable rules |
| App | `MoleculeBench/` | A planar `WindowContainer` for the shelf and a volumetric `WindowContainer` per molecule. Atoms and bonds are built in code: shared unit `MeshResource` spheres and cylinders, scaled per atom, each atom with an `InteractableComponent` and a `CollisionComponent`. The view uses `SpatialView` with `detectSpatialTapGesture` and `detectSpatialDragGesture` |
| Relay | `relay/` | A small Node service in front of the Claude API (`claude-opus-5-5`, structured JSON output, low effort). It keeps its own copy of the molecules and rate-limits requests. **The API key lives only on the relay host.** |

Performance: meshes, materials and hit shapes are created once and shared by every molecule. On the emulator, a window then opens in about 0.2 s; it took 2.6 s before this sharing.

## Install the contest build

The APK is attached to the GitHub release **v1.0.2** (`molecule-bench-1.0.2.apk`, signed with the standard Android debug key).

```bash
pico-cli emulator start
pico-cli app install molecule-bench-1.0.2.apk
pico-cli app launch com.matterx.moleculebench
```

Try this:
1. On the shelf, pick **Aspirin**.
2. Drag the molecule to turn it, and tap an atom.
3. Tap **Carboxylic acid**, then **Ask: Which part does the main job?**
4. Back on the shelf, open **Live reaction** and press **Play**.

The first Claude answer can take up to 50 s while the free relay wakes up.

Checked on PICO Emulator 6.2.1: all 24 molecules and the live reaction open with no crash (`outils/verifier_tout.sh`).

## Build and run

You need the PICO CLI (`npm install -g @picoxr/pico-cli`), the Android SDK 35 and the PICO Emulator 6.2.

```bash
cd MoleculeBench
./gradlew assembleDebug                                    # offline build
./gradlew assembleDebug -PrelayUrl=https://<your-relay>    # build with "Ask Claude"
pico-cli emulator start
pico-cli app install app/build/outputs/apk/debug/app-debug.apk
pico-cli app launch com.matterx.moleculebench
```

To run the relay:

```bash
cd relay
npm install
ANTHROPIC_API_KEY=... node server.mjs
npm test
```

`npm test` runs offline and calls no API. `render.yaml` (at the repository root) deploys the relay on Render.

## AI tools used

- **Claude Code** (Claude Opus 5.5), with the PICO CLI plugin, wrote and debugged the app, the data scripts, the reaction calculation and the relay. It built, installed and checked each version on the PICO Emulator by itself, using spatial screenshots and logcat. A second Claude Code session tested the gestures with the mouse and found two real bugs: hit shapes that ignored scale, and a released shared material.
- **Claude Opus 5.5** answers the learners' questions inside the app, through the relay.

## Credits

The 3D structures come from PubChem (NCBI/NLM) and are in the public domain. The code is under the MIT License.
