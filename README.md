# Astra Drift

**Outrun the dark. Gather the light.**

Astra Drift is a free, offline, three-lane 3D endless runner for Android. Sprint down a
neon driftway carved through a living nebula: leap burning gates, slide beneath violet
arches, weave between obsidian pylons and snatch golden shards out of the void.

- **Genre:** 3D endless runner (lane drift / jump / double-jump / slide)
- **Theme:** cosmic / celestial — deep indigo, nebula violet, stardust gold
- **Platform:** Android 8.0+ (minSdk 26), portrait
- **Rendering:** native OpenGL ES 2.0 — real 3D geometry, shaders, fog and glow
- **No permissions, no ads, no analytics, no network calls**

## Play

1. Grab the latest APK from [Releases](https://github.com/tanveer526/astra-drift/releases/latest).
2. Allow installs from your browser/file manager when Android asks.
3. Tap to launch. Then:
   - **tap** (or swipe up) to jump — tap again mid-air to double-jump
   - **swipe down** to slide under high arches
   - **swipe left / right** to drift between lanes
4. Collect shards (+25 each), clear pylons, gates and arches, beat your best.

The drift accelerates the longer you survive. One hit ends the run.

## Site

- Landing page: <https://tanveer526.github.io/astra-drift/>
- Privacy policy: <https://tanveer526.github.io/astra-drift/privacy/>
- Terms of use: <https://tanveer526.github.io/astra-drift/terms/>

The site lives in [`docs/`](docs) and is deployed to GitHub Pages by
[`.github/workflows/pages.yml`](.github/workflows/pages.yml).

## Build locally

Requirements: JDK 17+ and the Android SDK (platform 36 + build-tools).

```bash
git clone https://github.com/tanveer526/astra-drift.git
cd astra-drift
./gradlew :app:assembleDebug
# APK -> app/build/outputs/apk/debug/app-debug.apk
```

Release build (unsigned fallback for forks, or signed when `keystore.properties` exists):

```bash
cp keystore.properties.example keystore.properties   # then edit the values
./gradlew :app:assembleRelease
# APK -> app/build/outputs/apk/release/app-release.apk
```

### Release signing

`app/build.gradle.kts` reads `keystore.properties` from the repo root. In CI, the
[Android workflow](.github/workflows/android.yml) recreates the keystore from repository
secrets:

| Secret | Value |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | base64 of the `.jks` file |
| `ANDROID_KEYSTORE_PASSWORD` | keystore password |
| `ANDROID_KEY_ALIAS` | key alias |
| `ANDROID_KEY_PASSWORD` | key password |

Without those secrets the workflow still builds an installable APK signed with the debug key.

## Continuous delivery

- Every push / PR builds `assembleRelease` and uploads the APK as an artifact.
- Pushing a tag like `v1.1.0` publishes a GitHub Release with `astra-drift.apk` attached,
  which is the stable download link used by the site:

```
https://github.com/tanveer526/astra-drift/releases/latest/download/astra-drift.apk
```

## How it is built

| Layer | Tech |
| --- | --- |
| UI | Kotlin + Jetpack Compose (Material 3) overlays |
| Game loop | `GLSurfaceView` render loop → `RunnerEngine.tick(dt)` |
| Rendering | native OpenGL ES 2.0, procedural meshes + GLSL shaders |
| Sound | procedurally synthesised WAV effects via `SoundPool` |
| Persistence | `SharedPreferences` (best score, mute) |

```
app/src/main/java/com/tanveer/astradrift/
├── MainActivity.kt             # immersive edge-to-edge host
├── audio/SoundBank.kt          # tiny synthesized SFX
├── data/Prefs.kt               # best score + mute
├── runner/RunnerEngine.kt      # lanes, jump/slide, spawns, collisions, particles
├── runner/RunnerRenderer.kt    # GLES 3D scene: nebula sky, track, robot, obstacles
├── runner/RunnerView.kt        # GL surface + swipe/tap controls
└── ui/GameScreen.kt            # title / HUD / pause / game-over overlays
```

All artwork is generated at runtime — the sky is a fragment-shader nebula and every mesh
(track, runner, pylons, gates, shards) is built in code. There are no bitmap assets and
the game never touches the network.

## Licence

MIT — see [LICENSE](LICENSE).
