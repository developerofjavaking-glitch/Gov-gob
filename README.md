# Velocity Simulator (Android 3D)

- **Package Name:** `com.velocity.simu.bdcreator`
- **Engine:** Native Kotlin + Jetpack Compose (Material 3) + OpenGL ES 3.0 PBR Engine
- **World Map:** `app/src/main/assets/big_city_unity_map.glb` (320×320m city)

## Graphics & World Features
- **Cook-Torrance PBR Pipeline:** GGX specular, Smith geometry, Schlick Fresnel, plus procedural world-space normal bump, roughness, and ambient occlusion detail combined with all embedded GLB albedo textures.
- **Shadow Mapping:** Offscreen directional sun depth map with 3×3 PCF soft shadow filtering centered around the player.
- **Planar Reflections & SSR:** Offscreen vertically mirrored river/fountain planar reflection pass with wave distortion, plus screen-space reflection (SSR) sampling on glossy glass towers and vehicle clearcoat.
- **Sunset Volumetric Lighting & Emissives:** Dramatic sunset mode with warm diagonal volumetric sun shafts, glowing streetlamp light cones, skyscraper neons, beacons, and vehicle headlight/taillight bloom halos.
- **Hardware Instancing & Boids:** GPU-instanced flocking birds soaring above the city with animated wing beats and separation/alignment/cohesion steering, plus instanced roadside bollards & street props.
- **Particle System:** Real-time fountain water mist, sunset embers/dust motes, vehicle exhaust puffs, sprint/landing footstep dust, and orb pickup bursts.
- **Detailed 3D Vehicles, Autos & Characters:** Multi-part sculpted sports cars (hood, splitter, rear wing, side mirrors, racing stripe, alloy wheels, LED bars), iconic 3-wheel auto-rickshaws ("Auto") with curved canopy & open cab, articulated walking NPCs on sidewalks, and a toggleable **1P / 3P camera** showcasing the articulated player character.

## Build
- **GitHub Actions (Direct APK):** Push to `main` or run **Build Velocity Simulator APK** in the **Actions** tab. Download `VelocitySimulator.apk` from **Artifacts → Velocity-Simulator-APK**. No secrets required.
- **Local:** Open in Android Studio or run `./gradlew :app:assembleDebug`.
