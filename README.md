# Explorer — Open World 3D City FPS (Android)

Native Android rewrite of **Explorer**, built with **Kotlin**, **Jetpack Compose (Material 3)**, and a lightweight **OpenGL ES** real-time 3D renderer bundling the original `big_city_unity_map.glb` (320×320m city world with embedded textures and materials).

## Features
- **3D City World (`big_city_unity_map.glb`)**: Renders all 10 city mesh groups and 10 embedded PNG textures directly from app assets with hemisphere ambient lighting, directional sun specular reflections, distance fog, animated water ripples, and glowing emissive streetlights/beacons/neon.
- **5 City Districts**: Downtown District, Central Park, Grand River Bridge, Civic Hall Plaza, and Harbor Warehouse with animated arrival banners.
- **Mobile FPS Controls**: Multi-touch virtual joystick (left), touch look pad (right), Jump, Hold-to-Sprint (`RUN` with stamina bar), Crouch toggle (`LOW`/`UP`), coyote time, head bob, and smooth wall/floor collision built from the city mesh geometry. Hardware keyboard (`WASD`, `Space`, `Shift`, `C`, `T`) is also supported.
- **Live AI Traffic**: 18 moving cars across all road axes and river bridges with headlights, taillights, and player bump collision.
- **Day / Sunset / Night Cycle**: One-tap atmosphere cycling with dynamic sky dome gradient, glowing sun/moon disc, night starfield, and optional auto-cycle toggle.
- **City Orb Collection**: 6 glowing rotating orbs with compass halos, nearest-orb distance readout, victory celebration, and reset option.
- **Live Rotating Minimap**: Top-down city map generated from the real building footprints, roads, park, fountain, river, moving cars, and remaining orbs.
- **Procedural Audio**: Real-time synthesized footsteps, jumps, orb pickups, and completion fanfare via `AudioTrack` (toggleable in Pause Menu).
- **Pause & Settings Menu**: Resume, respawn at Central Park, reset orbs, atmosphere selector, look sensitivity slider, auto day/night toggle, and audio toggle.

## Build
- Kotlin + Jetpack Compose + Material 3 + OpenGL ES
- **GitHub Actions (Direct APK)**: Push to `main` (or trigger **Build Explorer Android APK** manually in the **Actions** tab). No secrets are required — download `Explorer.apk` directly from **Artifacts → Explorer-Android-APK**.
- **Local**: Open in Android Studio or build with `./gradlew :app:assembleDebug`
