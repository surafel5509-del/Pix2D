# Pix2D — 2D Game Engine & Maker for Android

**Pix2D** is a complete, professional 2D game engine **and** an in-engine Maker (editor), built from scratch
for Android in **Kotlin + OpenGL ES 3.0**. There is no web wrapper, no Unity import, no sample UI — it is a
self-contained authoring tool and runtime that runs entirely on a phone or tablet.

Open the app, create a project from a template (or from nothing), build a scene with the hierarchy and
inspector, paint tilemaps, drop in sprites, save prefabs, add animation clips, press **▶ Play**, and export a
shippable game package — all on device.

> **Just want the app?** Every push builds a downloadable APK on GitHub Actions:
> **Actions → Build APK → latest green run → Artifacts → `Pix2D-debug-apk`**.
> No Android SDK needed locally — see [§9](#9-ci-prebuilt-apk).

```
Pix2D/
├── engine/    :engine  — the runtime: GLES 3.0 renderer, ECS, physics, audio, input, scripting, scenes
├── editor/    :editor  — the Maker: scene view, gizmos, hierarchy, inspector, assets, undo/redo, play-in-editor
└── app/       :app     — the shell: project dashboard, Maker launcher, fullscreen player
```

| | |
|---|---|
| Language | Kotlin 1.9.22 |
| Graphics | OpenGL ES 3.0 (`0x00030000`) |
| Modules | `:engine` (library) · `:editor` (library) · `:app` (application) |
| SDK | compileSdk/targetSdk 34 · minSdk 26 · Java 17 |
| Build | Gradle 8.2 + AGP 8.2.2 (wrapper included) |
| CI | GitHub Actions — verifies, builds and publishes the APK (`Pix2D-debug-apk`) |

---

## 1. Build & run

```bash
git clone <this repo> Pix2D && cd Pix2D
./gradlew :app:assembleDebug          # APK → app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug                # install on a connected device
```

Requirements: Android SDK 34, JDK 17, a device/emulator with **OpenGL ES 3.0** (any phone from ~2016 on).

`gradlew` is committed, so no local Gradle install is required — only the Android SDK (`ANDROID_HOME` or
`local.properties` with `sdk.dir=…`).

No Android SDK locally? Every push is built on GitHub Actions and the APK is downloadable
from there — see [§9 CI: prebuilt APK](#9-ci-prebuilt-apk).

---

## 2. Using the Maker

| Step | Where |
|---|---|
| Create / open a project | Dashboard → **New Project** (Empty 2D, Platformer, Top Down) |
| Add objects | Hierarchy `+` menu, or tap empty space and use the toolbar |
| Select / move / rotate / scale | Tap in the scene view, then drag the gizmo handles |
| Pan & zoom | One-finger drag with the pan tool, pinch, or the `+ / − / ⤢` buttons |
| Edit properties | **Inspector** tab — every component, every field, live |
| Import art / sound | **Project** tab → `＋` → Import Sprite (PNG) / Import Audio (WAV) |
| Tile painting | Toolbar `▦` → pick brush → drag on the scene view |
| Prefabs | Select an object → menu → **Save as Prefab**; drag it back from the Project tab |
| Animation | Project tab → `＋` → **New Animation Clip** (sheet, columns/rows, fps) → assign to a selection |
| Play | Toolbar **▶** (pause/stop beside it); the scene is snapshotted, so stopping restores it |
| Undo / redo | Toolbar `↶ ↷` (drag gestures are merged into one step) |
| Save | Toolbar save, or menu → Save Scene |
| Build / export | Toolbar menu → **Build & Run** → export folder or `.pix2d.zip` game package |

Layout is adaptive: tablets get the scene view and a docked side panel; phones get the scene view plus a
tabbed panel (Hierarchy / Project / Inspector / Console) and a status bar with live counters.

---

## 3. Engine capabilities

### Rendering (OpenGL ES 3.0)
- Batched sprite renderer with a single dynamic VBO, index buffer and atlas-friendly UV rects.
- `SpriteRenderer` (tiled, flip, pivot, colour tint, sorting layer/order), `ShapeRenderer`
  (rect, circle, capsule, polygon, outlined), `Tilemap`, `WorldText`.
- Orthographic `Camera` with follow, lerp, bounds clamping, zoom and screen↔world transforms.
- **2D lighting**: `Light2D` (point, spot, directional, ambient) with additive layered falloff discs and an
  ambient multiply pass — no offscreen framebuffers needed.
- Line renderer used by the editor for gizmos, grid, collider debug and marquee selection.
- Grid, collider visualisation, FPS overlay, `RENDERMODE_WHEN_DIRTY` in the editor for battery life.

### ECS & scenes
- `Entity` with parent/child hierarchy, tags, layers, active state, component dictionary.
- Components: `Transform`, `SpriteRenderer`, `ShapeRenderer`, `CameraComponent`, `RigidBody2D`,
  `BoxCollider2D`, `CircleCollider2D`, `PolygonCollider2D`, `Animator`, `AudioSource`, `ParticleSystem`,
  `Tilemap`, `Light2D`, `Canvas`, `RectTransform`, `ScriptHolder`, `ScriptComponent`, `PrefabInstance`,
  `TriggerArea`, `DamageSource`, `WorldText`, `SpriteEffects`.
- Scenes are human-readable JSON (`format 2`), diffable, and round-trip every component.
- `World` owns systems, gravity, deferred destruction and `instantiate` for prefab cloning.

### Physics
- Semi-implicit Euler integration with gravity scale, drag, mass, bounciness and friction.
- Box, circle and polygon colliders; layer filtering, triggers, contact callbacks, raycasts and overlaps.
- Fixed timestep accumulator (default 60 Hz) decoupled from rendering.

### Audio
- `SoundPool` SFX pool + `MediaPlayer` music stream, master/music/sfx volume, player lifecycle
  (`MusicPlayer` / `SfxPlayer`), procedural tone and noise generators for prototyping.
- Audio clips load from project WAV files (temp-file backed, so SoundPool can stream them).

### Input
- Touch: taps, drags, multi-touch, pinch; virtual gamepad with analog stick, D-pad and buttons for the player.
- Keyboard/gamepad mapping surface for devices with controllers.

### Scripting
- `GameScript` lifecycle (`onStart`, `onUpdate`, `onFixedUpdate`, `onDestroy`, collisions, triggers).
- `ScriptRegistry` of built-in behaviours (player controller, platformer motor, health, enemy AI, pickups,
  camera follow, rotator, shooter, spawner, UI binder…), each editable from the inspector.
- `ScriptComponent` for named binding + exposed variables persisted in the scene file.
- Timers, tweens, coroutines-style waits, and per-entity component queries.

### Animation
- `AnimationClip` from sprite-sheet grids or texture lists, per-frame duration, looping, framerate.
- `Animator` component with speed, loop, update mode, parameters and finished callbacks.
- `Tween` engine with 20+ easing curves (`MathUtils` easing), plus `TweenSequence`.
- Clips are saved as `.anim` assets in the project and can be assigned from the Project tab.

---

## 4. Project format on disk

```
<ExternalFilesDir>/Projects/<ProjectName>/
├── ProjectSettings.json     name, package id, start scene, resolution, physics, controls
├── Scenes/<name>.scene      JSON scene graph (entities, components, tags, layers)
├── Sprites/<name>.png       imported art
├── Audio/<name>.wav         imported sound
├── Prefabs/<name>.prefab    entity subtree, instantiable from the Project tab
├── Animations/<name>.anim   sprite-sheet clip description
└── Tilemaps/<name>.tilemap  tile data
```

Exports land in `Exports/`: a full project copy, or `<name>-<timestamp>.pix2d.zip` containing a
`manifest.json` (engine version, package id, start scene, asset inventory) plus every project file.

---

## 5. Architecture notes

- **`Engine`** is the single runtime singleton: `Engine.get(context)` → `Pix2DView.attachTo(engine)`.
  It owns the renderer, camera, physics, audio, input, assets and script host, and exposes
  `play()/pause()/stop()` with JSON scene snapshots so play mode never destroys the authored scene.
- **Editor overlay bridge**: `engine.overlayDraw = { lines, camera -> … }` lets the Maker draw gizmos, grid
  guides and selection outlines inside the same GL pass; `engine.selectedEntityId` drives the outline.
- **`Time`** centralises delta/unscaled delta/time scale and `settle()` (which prevents the huge first delta
  after an idle surface wakes up — critical for `RENDERMODE_WHEN_DIRTY`).
- **No cross-module leaks**: `:editor` never depends on `:app`; the player is launched through
  `RuntimeContract` (`component name + extras`), so engine/editor stay reusable libraries.
- **Undo** is command-based (`CreateEntityCommand`, `DeleteEntityCommand`, `RenameEntityCommand`,
  `TransformCommand`, `DragTransformCommand` with drag merging) and bounded to 100 entries.

---

## 6. Verification

Engine logic is covered by a **headless test bench** that runs on a plain JVM — no device, no emulator:

```bash
KOTLIN_LIBS=/path/to/kotlin/lib JAVA=java ./tools/headless/run.sh
```

It compiles the device-independent engine layers (`math`, `ecs`, `physics`, `scene`,
`animation`, `scripting`, plus the project store that "New Project" uses) against small JVM stubs and runs **248 behaviour checks**:
vector/rect math, easing curves and RNG ranges, component lifecycle and hierarchy,
gravity + resting contacts + triggers + raycasts + overlap queries, full scene JSON round
trips (including a double round trip for stability), prefab subtree serialization and
instantiation, clip sampling and tween completion, health/damage/invulnerability,
script holders and timers, and mid-frame spawn/destroy safety.

A second gate checks the Android build configuration that the headless compile cannot see:

```bash
python3 tools/check_build_config.py
```

It verifies that every file referenced by the build scripts exists (proguard rules,
manifests, wrapper), that all resource references resolve across modules, that every
activity/service named in the manifest has a Kotlin source, that module dependencies point
at real Gradle modules, and that sources sit in the right source set with matching
packages. Verified to fail on deliberately broken input.

The harness found and fixed three real defects: entities could reach `update` without a
`Transform`, `Scene.fromJson` added a duplicate Transform and populated ids past its own
early-`continue`, and several engine loops iterated live entity lists that components were
allowed to mutate (now snapshotted, with new regression tests).

### Failures never kill the app

A game engine runs user-authored content — scripts, scenes, imported art — so a single bad
frame must not be able to end the process and lose the open scene. This is enforced in three
layers, all covered by the bench:

| Layer | Where | Behaviour |
|---|---|---|
| Frame boundary | `engine/utils/FrameBoundary.kt` | A throwing script or component abandons the frame, is counted, and the next frame runs normally. The first 3 failures keep full stack traces, then logging backs off; after 30 consecutive failures the loop is flagged `isBroken` |
| Screen guard | `editor/core/CrashGuard.kt` | Installed from `Pix2DApp`; writes `files/logs/pix2d.log`, shows the error, and returns to the dashboard instead of exiting. Gives up only on 6 failures in a minute |
| Project safety | `engine/project/ProjectStore.kt` | Template creation is best-effort: a missing asset or failing template falls back to a minimal scene, records `lastError`, and never leaves a project without a scene. What is written is then read back and validated, and half-written project folders are cleaned up on launch |

The project store is deliberately free of Android APIs, so the bench creates real
projects in a temp directory and asserts the round trip: settings parse, the start scene
loads with a camera and a player, a missing or corrupt scene is reported instead of opening
blank, creation with every starter asset missing still yields an openable project, junk
folders are removed, duplication copies content, and an unwritable target fails cleanly.

The dashboard shows a tappable "recovered from an error" banner (and an **Error log** entry in
the feature sheet) so a failure is visible instead of silent.

Two further authoring bugs found while hardening this were also fixed: project assets were
preloaded on the main thread (textures are GL objects and must be created after the surface
exists — now queued on the render thread in both the Maker and the player), and *Add → Sprite*
created an object with no sprite at all, so it drew nothing until art was assigned. New
sprites now carry the engine's built-in placeholder sprite, which also survives save/load.

## 7. Starter content

Pix2D ships with a small, coherent pixel-art set so a new project is never blank. The art
and audio are generated by `tools/assets/generate_assets.py` (committed, re-runnable, no
third-party dependencies) and live in `engine/src/main/assets/library`:

| Sprites | Audio |
|---|---|
| `hero` 4-frame walk sheet, `slime` 2-frame squish, `coin` 4-frame spin | `jump`, `coin`, `hit`, `land`, `laser`, `explosion`, `powerup` |
| `tileset` 16-tile terrain sheet (grass, dirt, stone, brick, wood, water, sand, ladder, spikes, crate, bridge, ice, cloud, lava) | `music_loop` — a 16-bar chiptune loop |
| `bullet`, `spark`, `heart`, `background`, `white` | |

Templates use them directly: **Platformer** builds a real side-scrolling level (tilemap
terrain, moving platforms, coins, patrolling and chasing slimes, spike hazard, goal emitter,
HUD text, camera follow, music) and **Top Down** builds a lit arena with a torch-carrying
player and chasing enemies. In the Maker, *Project → ＋ → Browse Starter Library* imports any
of these into the open project.

## 8. What is included

- Complete engine runtime (~7 k lines of Kotlin across 15 engine source files).
- Complete Maker UI built without XML layouts: theme, toolbar, scene viewport, hierarchy, inspector
  (all 20+ components), project browser, console, status bar, gizmos, undo.
- Dashboard with project list, creation templates, engine feature sheet and player launcher.
- Two templates that generate real, playable scenes (Platformer, Top Down).
- Gradle wrapper, gitignore, a GitHub Actions pipeline that produces a downloadable APK, and
  this documentation.

### Roadmap hooks already in place
- `Light2D.castsShadows`, `Canvas` render/scale modes and `RectTransform` anchors for UI.
- `SpriteEffects` material hooks for custom shaders.
- `ScriptRegistry` for user script classes; `PrefabInstance` for nested prefab tracking.

## 9. CI: prebuilt APK

`.github/workflows/build-apk.yml` builds the app on GitHub's runners, so no local Android
SDK is needed to get a working APK.

| Step | Where |
|---|---|
| Pick a run | **Actions → Build APK → latest green run** |
| Download the APK | **Artifacts → `Pix2D-debug-apk`** (a `.zip` containing `Pix2D-<version>-debug.apk`) |
| Install | Enable *install unknown apps* for your file manager/browser, open the APK |

The debug APK is signed with the standard Android debug keystore, so it installs on any
device (minSdk 26, OpenGL ES 3.0) — no Gradle, JDK or SDK on your side. Each run also
writes the file name, size and SHA-256 to its job summary.

Pipeline (three jobs, all on current action versions — `setup-android@v4` installs
`platforms;android-34` and `build-tools;34.0.0` directly):

| Job | Runs on | What it does |
|---|---|---|
| **Verify engine** | every push, PR, manual run | Installs the pinned Kotlin compiler (matching the version AGP builds with, asserted), runs the 248-check headless bench, then `tools/check_build_config.py` |
| **Assemble debug APK** | after *Verify* | JDK 17 + Android SDK 34, `./gradlew :app:assembleDebug`, validates the APK with `aapt2` (package id, launcher activity), uploads `Pix2D-debug-apk` |
| **Assemble release APK** | pushes of `v*` tags only | `:app:assembleRelease` → `Pix2D-release-apk` |

Pushing a tag (`git tag v1.0.0 && git push origin v1.0.0`) additionally creates a GitHub
Release with the debug APK attached. Any run can be started by hand with
**Run workflow** (`workflow_dispatch`), and re-running a build needs no repository changes.

The fast `Verify engine` job exists so a broken engine fails in ~2 minutes instead of after a
multi-minute Gradle build, and the Kotlin-version assertion means CI can never green-light a
bench that was compiled for a different language level than the app.

---
