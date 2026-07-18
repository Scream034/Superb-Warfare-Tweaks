# SBW Tweaks

A performance-optimized, client-side Forge 1.20.1 add-on for the **Superb Warfare** mod that introduces lightweight dynamic lighting and a configurable data-driven artillery strike system.

## Features

### 1. Dynamic Lighting Engine Injection
Injects optimized real-time block lighting using a custom light position registry and Mixins, avoiding heavy third-party lighting library dependencies:
* **Muzzle Flashes:** Spawn directional light flashes along weapon barrels, dynamically scaling based on weapon stats (damage, RPM, bolt action) and attachments (suppressors, flash hiders).
* **Projectile Trails:** Bullets, mortar shells, and rocket trails emit real-time moving light sources.
* **Explosion Flashes:** Spherical light sources that decay quadratically from the epicenter, featuring distance-based culling to safeguard game performance.

### 2. Configurable Artillery Strike System
A highly customizable server-side mortar strike handler integrated with the `Clock` item:
* **Inputs:** Right-click to cycle presets, Shift + Right-click to call down a strike on the target block.
* **Presets:** Includes hardcoded defaults (Precise, Rapid, Sector, Ring Barrage, Carpet Bombing, Chaos) which are fully customizable via JSON files located in `data/sbw_tweaks/strike_presets/`.
* **Patterns:** Configurable spread patterns (Gaussian, Random, Chessboard, Sector, Ring).