# WristTheremin

**Play music by moving your arm.** WristTheremin turns a Wear OS watch into a theremin: raise your hand for a higher note, turn your wrist to play louder, and the crown picks a scale so every movement stays in tune. Sound comes out of the watch speaker.

[**⬇ Download APK**](https://github.com/iachimciucprojects-netizen/WristTheremin/releases/latest/download/WristTheremin-0.1.0.apk) · [**Install**](#install) · [**Report an issue**](https://github.com/iachimciucprojects-netizen/WristTheremin/issues/new)

<p align="center">
  <img src="assets/screens.png" width="900" alt="Silent with the hint, a low E4 with the hand down, a high A5 with the hand up, on a TicWatch Pro 5">
</p>

From the same family as [WristEyes](https://github.com/iachimciucprojects-netizen/WristEyes), [Air Move](https://github.com/iachimciucprojects-netizen/AirMove), [DropBuddy](https://github.com/iachimciucprojects-netizen/DropBuddy), [FocusBuddy](https://github.com/iachimciucprojects-netizen/FocusBuddy), [AgentBuddy](https://github.com/iachimciucprojects-netizen/AgentBuddy) and [WristDoom](https://github.com/iachimciucprojects-netizen/WristDoom). Works fully offline, no account, no phone app. Plain Kotlin, no libraries, about 40 KB.

## How to play

| On the watch | What happens |
| --- | --- |
| Raise or lower your hand | Higher or lower note, two octaves from C4 to C6 |
| Turn your wrist away from flat | Louder and brighter; flat is silent |
| Turn the crown | Next scale: free, pentatonic, minor pentatonic, blues, major, minor |
| Tap the screen | Echo on or off |

- The amber dot on the arc shows where your hand is; the sage ticks are the notes of the scale.
- In a scale the note snaps to the nearest step, and the watch ticks softly on each new note. **Free** glides like a real theremin.
- The scale and the echo are remembered.
- Made for the watch on the left wrist with the crown towards the hand. On the right wrist up and down swap.

## How it works

- `Synth.kt` streams float PCM to an `AudioTrack` from its own thread: a sine with harmonics that fade in as you play louder, a gentle vibrato, glide between notes, an echo and a soft limiter for the small speaker.
- `MainActivity.kt` reads the gravity sensor. The forearm's elevation sets the pitch and the wrist's roll sets the volume.
- `Music.kt` holds the scales and snaps the pitch with a little hysteresis, so a trembling hand doesn't flutter between two notes.
- `ThereminView.kt` draws the round face.

## Install

**Easiest:** [download WristTheremin-0.1.0.apk](https://github.com/iachimciucprojects-netizen/WristTheremin/releases/latest/download/WristTheremin-0.1.0.apk), turn on Wi-Fi debugging on the watch (Settings → Developer options) and run:

```sh
adb install -r WristTheremin-0.1.0.apk
```

No computer? Install it from your phone with an app such as Wear Installer or Bugjaeger.

## Build

```bash
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

The release build is signed with the local debug key, like the other apps in the family.

## License

MIT, see [LICENSE](LICENSE).
