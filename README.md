# SBW Tweaks

A server-side addon mod for [Super Bandwidth Warfare](https://github.com/Mercurows/SuperbWarfare) (Minecraft Forge 1.20.1).

## Features

### Artillery Strike System
Configurable hold-to-activate artillery barrages with full datapack integration.

- **Custom item** (`sbw_tweaks:strike_designator`) — non-stackable, hold-to-charge controller
- **NBT-driven** — all parameters configured per-item, no hardcoded presets
- **5 spread patterns** — Gaussian, Random, Chessboard, Sector, Ring
- **Limited uses** with durability bar and server-refill command
- **Hold-to-cancel** active barrages with configurable minimum progress threshold
- **Global concurrency limit** via `sbwMaxConcurrentStrikes` gamerule
- **Full command suite** for admins and datapack scripting

### Dynamic Lighting (sbw contains by me)
Client-side muzzle flash and projectile trail lighting via light engine mixin.

- Directional muzzle flash scaled by weapon stats and attachments
- Projectile trail lights for rockets, shells, and bullets
- Spherical explosion flash with quadratic decay
- Suppressor and flash hider support
- Distance-based culling for performance

## Requirements

- Minecraft 1.20.1
- Forge 47+
- [Super Bandwidth Warfare](https://github.com/Mercurows/SuperbWarfare) 0.8.9+

## Installation

Drop the `.jar` into the `mods/` folder alongside Super Bandwidth Warfare.

## Quick Start

```mcfunction
# Give a strike designator with 3 uses
give @p sbw_tweaks:strike_designator{SbwStrike:{shells:20,spread:30.0d,interval:40,max_uses:3,charge_ticks:60,pattern:"GAUSSIAN"}} 1

# Fire a barrage from a datapack
sbwtweaks strike raw 100 64 -200 30 50 60 GAUSSIAN

# Refill a player's designator
sbwtweaks strike reload PlayerName 2

# Cancel all active barrages
sbwtweaks strike cancel all
```