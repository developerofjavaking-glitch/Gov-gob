# City Open World (Mobile FPS) — Quick Design Brief

- **Genre**: First-Person Open World Exploration & Landmark Collection
- **Platform**: Android / iOS (with Editor WASD + Right-Mouse testing)
- **World Map**: `Assets/Models/big_city_unity_map.glb` (320×320m, Y-up, 1m scale)
- **Core Loop**: Explore five distinct city districts (Downtown, Central Park, Grand River Bridge, Civic Hall Plaza, Harbor Warehouse), avoid moving AI traffic, toggle Day/Sunset/Night atmosphere, and collect glowing City Orbs.
- **Mobile Controls**:
  - Left thumb: Dynamic Virtual Joystick (move)
  - Right thumb drag: Touch Look Pad (camera yaw/pitch)
  - Buttons: `JUMP`, `RUN` (hold sprint, uses stamina), `LOW` (crouch toggle), `☀/☾` (atmosphere cycle), `II` (pause / respawn / sensitivity)
- **Architecture**: Modular C# namespaces (`Player`, `UI`, `World`, `Core`, `EditorTools`), zero paid/external asset dependencies, procedural audio synthesis.
