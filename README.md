<div align="center">

<img src="docs/assets/hero-banner.svg" alt="Velocity Simulator Hero Banner" width="100%" />

<br />

<img src="docs/assets/logo.png" alt="Velocity Simulator Logo" width="104" />

# Velocity Simulator

**An expanded 3D open-world coastal island city simulator for Android — built natively with Kotlin, Jetpack Compose (Material 3), and a multi-pass OpenGL ES 3.0 PBR engine.**

[![Android API](https://img.shields.io/badge/Android-API%2024--36-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.x-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![OpenGL ES 3.0](https://img.shields.io/badge/OpenGL%20ES-3.0%20PBR-5586A4?style=for-the-badge&logo=opengl&logoColor=white)](https://www.khronos.org/opengles/)
[![Package](https://img.shields.io/badge/Package-com.velocity.simu.bdcreator-F97316?style=for-the-badge)](#-project-specs)
[![Build APK](https://img.shields.io/badge/GitHub%20Actions-Auto%20APK-2088FF?style=for-the-badge&logo=githubactions&logoColor=white)](.github/workflows/build-android.yml)

[Visual Showcase](#-visual-showcase) • [World Map](#-island-beaches--ocean-world) • [Graphics Engine](#-rendering-pipeline) • [Controls](#-controls--hud) • [Download & Build](#-build--download-apk)

</div>

<img src="docs/assets/section-divider.svg" alt="" width="100%" />

## ✨ Visual Showcase

> *Animated visual previews illustrating the sunset coastal skyline, atmosphere transitions, and expanded island radar layout.*

<div align="center">

### 🌅 Sunset Coastal City, Golden Beach & Surrounding Ocean
<img src="docs/assets/gameplay.gif" alt="Velocity Simulator Sunset Beach Gameplay Preview" width="88%" />

<br /><br />

<table>
  <tr>
    <td align="center" width="52%">
      <b>🌗 Live Atmosphere Cycle (Day → Sunset → Night)</b><br /><br />
      <img src="docs/assets/atmosphere-cycle.gif" alt="Day Sunset Night Cycle Animation" width="100%" />
    </td>
    <td align="center" width="48%">
      <b>🗺️ Animated Island Radar &amp; Ocean Surf</b><br /><br />
      <img src="docs/assets/island-ocean.gif" alt="Animated Island and Ocean Radar Map" width="100%" />
    </td>
  </tr>
</table>

</div>

<img src="docs/assets/section-divider.svg" alt="" width="100%" />

## 🏝️ Island, Beaches & Ocean World

Velocity Simulator expands the original `320×320m` city core into a lush, rounded-square **coastal island** surrounded on all four sides by **golden sloping beaches**, **wooden ocean piers**, and an **animated ocean stretching to ±1400m**.

<div align="center">
  <img src="docs/assets/island-map.svg" alt="Velocity Simulator World Map Diagram" width="100%" />
</div>

| Feature | Details |
| :--- | :--- |
| **Core City** | `±160m` loaded from `app/src/main/assets/big_city_unity_map.glb` (Downtown skyscrapers, Central Park & fountain, Civic Hall Plaza, Harbor Warehouse, River channel) |
| **Coastal Greenbelt** | Expanded rounded island out to `±232m` with coastal trees, broad-leaf canopies, and a `±205m` ring boulevard connected across **7 bridges** |
| **Golden Beaches (×4)** | Smooth sloping sand (`232m → 286m` waterline at `Y = -1.20m`) with glossy wet-sand shading, coconut palms, beach umbrellas, lifeguard watchtowers & corner boulders |
| **Surrounding Ocean** | Seamless animated ocean on all 4 sides (`±1400m`) with rolling waves, turquoise-to-sapphire depth gradient, white shoreline surf foam, and golden sunset sun-path shimmer |
| **Wooden Ocean Piers (×4)** | North, South, West & East piers extending out to `±310m` with pilings, safety side railings, strolling beach NPCs & scenic collectible orbs |
| **Collectible Orbs** | **10 glowing golden orbs** (6 city landmarks + 4 ocean pier tips) with burst particle FX and live radar tracking |

<img src="docs/assets/section-divider.svg" alt="" width="100%" />

## ⚡ Rendering Pipeline

<div align="center">
  <img src="docs/assets/render-pipeline.svg" alt="OpenGL ES 3.0 Multi-Pass PBR Pipeline" width="100%" />
</div>

### Key Graphics & Simulation Systems
- **Cook-Torrance PBR Shader (`GLSL 300 es`):** GGX specular microfacet distribution, Smith geometry masking, Schlick Fresnel, hemisphere IBL ambient, ground-contact AO, tangent-aligned procedural normal bumps & ACES-inspired filmic tone mapping.
- **3×3 PCF Shadow Mapping:** Dynamic `1024×1024` sun-aligned depth pass casting soft shadows from buildings, bridges, piers, trees, lifeguard towers, umbrellas, and the player character.
- **Planar Reflections & SSR:** Vertically mirrored `512×288` planar reflection FBO shared by the river, fountain, and surrounding ocean, paired with a live screen-space reflection (SSR) pre-pass for skyscraper glass and car clearcoat.
- **Sunset Volumetric Lighting & Emissives:** Low golden sunset sun with diagonal additive volumetric god-rays, glowing streetlamp cones, skyscraper emissive windows, rooftop beacons, and vehicle headlight/taillight halos.
- **Wet Sand & Swaying Foliage:** Dedicated sand-wetness shader near the waterline (`Y = -1.20m`) plus vertex-animated wind sway and warm backlit leaf translucency on all city trees, coastal trees, and beach palms.
- **GPU Instancing & Boids AI:** Hardware-instanced flocking birds (`48` soaring boids with vertex-shader wing flaps and separation/alignment/cohesion steering) plus instanced street bollards.
- **Particle System:** Real-time Central Park fountain spray, sunset embers / night fireflies, vehicle exhaust puffs, sprint/jump dust clouds, and golden orb bursts.
- **Sculpted Vehicles, Autos & Characters:** Multi-part **Sports Cars** (racing stripes, splitters, wings, spinning alloy wheels, LED lights), iconic 3-wheel **Auto-Rickshaws** (curved canopy & open cab), articulated **walking NPCs** across sidewalks/piers/beaches, and a toggleable **1P / 3P player camera**.
- **Spatial Collision & Smooth Physics:** Full spatial-grid floor/wall solver covering the GLB city, arched bridges, wooden piers, sloping beaches, rounded island surf clamp, river embankments, and cylindrical tree/palm/rock colliders.

<img src="docs/assets/section-divider.svg" alt="" width="100%" />

## 🎮 Controls & HUD

<div align="center">
  <img src="docs/assets/controls-hud.svg" alt="Touch Controls and HUD Diagram" width="100%" />
</div>

| Control | Action |
| :--- | :--- |
| **Left Virtual Joystick** | Smooth 360° walk / strafe (supports keyboard `WASD` too) |
| **Right Drag Area** | Touch-look camera orbit with adjustable sensitivity |
| **Jump / Sprint / Crouch** | Coyote-time jump, stamina-based sprint, smooth crouch toggle |
| **1P / 3P Button** | Switch between First-Person and Third-Person over-shoulder view |
| **Atmosphere Selector** | Instant switch between **DAY**, **SUNSET**, **NIGHT**, or **Auto Cycle** |
| **Rotating Radar Minimap** | Displays ocean, shallow surf, golden beaches, piers, roads, cars, autos & all **10 orbs** |

<img src="docs/assets/section-divider.svg" alt="" width="100%" />

## 🚀 Build & Download APK

### Option 1 — Direct APK via GitHub Actions *(Recommended, Zero Setup)*
1. Push to `main` / `master`, or push a version tag like `v1.0.0`, or open **Actions → Build Velocity Simulator APK → Run workflow**.
2. Choose your build variant (`debug`, `release`, or `both`) and optionally check **Create GitHub Release** to publish the APK directly under Releases.
3. Download the verified APK + SHA-256 checksum from **Artifacts → Velocity-Simulator-APK**.
4. Check the **Workflow Run Summary** for exact APK size, package name, version info, signature verification, and SHA-256 hash.

> **Consistent Signing:** The workflow automatically restores `debug.keystore` from `debug.keystore.base64` (falling back to `keytool` if absent), so every CI build installs cleanly as an update without needing to uninstall first.

### Option 2 — Build Locally
```bash
# Clone & build debug APK
git clone https://github.com/developerofjavaking-glitch/Gov-gob.git
cd Gov-gob
./gradlew :app:assembleDebug

# Output: app/build/outputs/apk/debug/app-debug.apk
```
Or open the project directly in **Android Studio** and press **Run**.

<img src="docs/assets/section-divider.svg" alt="" width="100%" />

## 📋 Project Specs

| Property | Value |
| :--- | :--- |
| **App Name** | `Velocity Simulator` |
| **Package / Application ID** | `com.velocity.simu.bdcreator` |
| **Min / Target / Compile SDK** | API `24` (Android 7.0) / API `36` / API `36` |
| **Language & UI** | Kotlin + Jetpack Compose (Material 3, Edge-to-Edge) |
| **Graphics API** | OpenGL ES 3.0 (`GLSL 300 es`) |
| **World Asset** | `app/src/main/assets/big_city_unity_map.glb` (uncompressed via `noCompress += "glb"`) |
| **Architecture** | MVVM + Custom GL Renderer + Spatial Collision Grid |

<details>
<summary><b>📂 Source Structure Overview</b></summary>

```text
app/src/main/java/com/example/
├── MainActivity.kt               # Edge-to-edge host & Compose entry
├── engine/
│   ├── CityGlRenderer.kt         # Multi-pass GLES 3.0 renderer & player physics
│   ├── CityGlSurfaceView.kt      # Touch look & GL lifecycle wrapper
│   ├── DetailedMeshes.kt         # Sculpted sports cars, autos, humans, boids & cones
│   ├── GlbLoader.kt              # GLB parser + tree road-blocker & normal fixes
│   ├── IslandBuilder.kt          # Greenbelt, beaches, ring road, 4 piers, palms & ocean
│   ├── ProceduralGeometry.kt     # Boxes, spheres, torus & sky dome generators
│   ├── ShaderLibrary.kt          # PBR, ocean SDF, sand wetness, sway, instancing & FX shaders
│   ├── SimpleAudioManager.kt     # Synthesized footsteps, jumps, pickups & victory audio
│   ├── WorldCollision.kt         # Spatial grid floor/wall/trunk solver & minimap data
│   ├── WorldData.kt              # Island SDF, districts, orbs, traffic & atmosphere presets
│   └── WorldSystems.kt           # Boids flocking AI, NPC pedestrians & particle system
├── ui/
│   ├── ExplorerScreen.kt         # Main game screen & HUD overlay composition
│   ├── components/               # Minimap, touch joystick, HUD badges & dialogs
│   └── theme/                    # Material 3 colors, typography & shapes
└── viewmodel/
    └── ExplorerViewModel.kt      # Reactive HUD state & audio/input coordination
```

</details>

<div align="center">
  <br />
  <sub>Built for Android • <b>Velocity Simulator</b> • <code>com.velocity.simu.bdcreator</code></sub>
</div>
