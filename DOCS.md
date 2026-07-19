# SBW Tweaks — Documentation

## Table of Contents

1. [Strike Designator Item](#strike-designator-item)
2. [NBT Configuration](#nbt-configuration)
3. [Commands](#commands)
4. [Gamerules](#gamerules)
5. [Datapack Integration](#datapack-integration)
6. [Dynamic Lighting](#dynamic-lighting)

---

## Strike Designator Item

**Registry name:** `sbw_tweaks:strike_designator`

A non-stackable hold-to-activate artillery controller. All behavior is
configured through the `SbwStrike` NBT compound on the item.

### Usage Flow

1. **Select** the item in hotbar — tooltip shows full configuration and status
2. **Hold RMB** — charge animation begins, action bar shows progress
3. **Release RMB** early — charge cancelled
4. After charge completes — **strike fires** at the aimed block
5. While barrage is active, **hold RMB** again — starts cancel charge
6. After cancel charge completes — **barrage aborted**, remaining shells removed

### Movement Restriction

If `allow_movement: 0`, the player must stand still during charge.
Moving more than ~0.5 blocks cancels the charge automatically.

### Uses System

If `max_uses` is set (> 0), each successful fire consumes one use.
When exhausted, the item stays in inventory but cannot fire.
Uses are shown via durability bar and tooltip.

Refill via command:
```
/sbwtweaks strike reload <player> [amount]
```

---

## NBT Configuration

All parameters live inside the `SbwStrike` compound tag on the item.

### Full Example

```
{SbwStrike:{
  shells:60,
  spread:100.0d,
  interval:80,
  cooldown:0,
  lock_mode:"BARRAGE",
  charge_ticks:120,
  cancel_ticks:60,
  cancel_after_percent:10,
  allow_movement:0,
  max_uses:3,
  pattern:"GAUSSIAN",
  spawn_height_min:60.0d,
  spawn_height_max:85.0d,
  damage_min:55.0f,
  damage_max:75.0f,
  explosion_damage_min:80.0f,
  explosion_damage_max:100.0f,
  radius_min:6.0f,
  radius_max:7.0f
}}
```

### Parameter Reference

| Key | Type | Default | Range | Description |
|-----|------|---------|-------|-------------|
| `shells` | int | 12 | 1–200 | Number of mortar shells per barrage |
| `spread` | double | 20.0 | 0.5–200.0 | Radius in blocks around target |
| `interval` | int | 40 | 1–1200 | Ticks between consecutive shells |
| `cooldown` | int | 2400 | 0–72000 | Item cooldown in ticks after firing |
| `lock_mode` | string | "BARRAGE" | BARRAGE/COOLDOWN/BOTH | When to block re-activation |
| `charge_ticks` | int | 120 | 0–600 | Ticks to hold RMB before firing (0 = instant) |
| `cancel_ticks` | int | 60 | 0–600 | Ticks to hold RMB to cancel barrage (0 = disable) |
| `cancel_after_percent` | int | 0 | 0–100 | Min barrage progress % before cancel allowed |
| `allow_movement` | int | 0 | 0/1 | Whether player can move during charge |
| `max_uses` | int | 0 | 0–9999 | Max uses (0 = unlimited) |
| `pattern` | string | "GAUSSIAN" | See below | Shell distribution pattern |
| `spawn_height_min` | double | 55.0 | any | Min spawn height above target |
| `spawn_height_max` | double | 80.0 | any | Max spawn height above target |
| `damage_min` | float | 60 | any | Min shell damage |
| `damage_max` | float | 80 | any | Max shell damage |
| `explosion_damage_min` | float | 80 | any | Min explosion damage |
| `explosion_damage_max` | float | 100 | any | Max explosion damage |
| `radius_min` | float | 5.5 | any | Min explosion radius |
| `radius_max` | float | 7.0 | any | Max explosion radius |

### Lock Modes

| Mode | Behavior |
|------|----------|
| `BARRAGE` | Blocked while shells are still falling (default) |
| `COOLDOWN` | Blocked only during item cooldown timer |
| `BOTH` | Blocked by either condition |

### Spread Patterns

| Pattern | Description |
|---------|-------------|
| `GAUSSIAN` | Dense center, sparse edges (realistic) |
| `RANDOM` | Uniform random within radius |
| `CHESS` | Grid-like chessboard with staggered rows |
| `SECTOR` | Narrow corridor along one axis |
| `RING` | Shells land in a ring at the edge |

### Auto-Generated Fields

| Key | Description |
|-----|-------------|
| `SbwStrikeUUID` | Unique item identifier, auto-assigned on inventory entry |
| `uses_left` | Current remaining uses, auto-initialized from `max_uses` |

---

## Commands

All commands require operator permission level 2.

### `/sbwtweaks strike raw <x> <y> <z> <shells> <spread> <interval> [pattern]`

Fires a barrage at explicit coordinates. No item required.
Designed for datapack scripting and command blocks.

```mcfunction
# Shore bombardment — 40 shells, 80 block spread, every 3 seconds
sbwtweaks strike raw -200 64 300 40 80 60 GAUSSIAN
```

### `/sbwtweaks strike cancel all`

Cancels all active barrages on the server.

### `/sbwtweaks strike cancel <uuid>`

Cancels a specific barrage by its UUID (shown in debug info).

### `/sbwtweaks strike reload <player> [amount] [uuid_prefix]`

Refills strike designator uses in the target player's inventory.

```mcfunction
# Give everyone on red team +1 use
execute as @a[team=red,tag=fl_navigator] run sbwtweaks strike reload @s 1

# Refill a specific designator (first 8 chars of UUID)
sbwtweaks strike reload PlayerName 2 a1b2c3d4
```

### `/sbwtweaks strike status`

Shows active barrages count vs. gamerule limit.

### `/sbwtweaks strike debug fire`

Force-fires the held designator at aim target, bypassing charge, cooldown, and uses.

### `/sbwtweaks strike debug cancel`

Force-cancels the held designator's active barrage.

### `/sbwtweaks strike debug finish`

Instantly completes the barrage (removes pending shells, frees slot).

### `/sbwtweaks strike debug refill`

Restores the held designator's uses to max.

### `/sbwtweaks strike debug info`

Dumps full item state to chat: all NBT parameters, barrage status,
cooldown status, uses, server state.

---

## Gamerules

### `sbwMaxConcurrentStrikes`

**Type:** Integer  
**Default:** 3  
**Description:** Maximum number of simultaneously active artillery barrages.
Set to 0 to disable all strikes (both item-triggered and command-triggered).

```
/gamerule sbwMaxConcurrentStrikes 3
/gamerule sbwMaxConcurrentStrikes 0
```

---

## Datapack Integration

### Giving Configured Items

```mcfunction
give @p sbw_tweaks:strike_designator{SbwStrike:{
  shells:60,
  spread:100.0d,
  interval:80,
  max_uses:3,
  charge_ticks:120,
  cancel_ticks:60,
  cancel_after_percent:10,
  allow_movement:0,
  pattern:"GAUSSIAN",
  spawn_height_min:60.0d,
  spawn_height_max:85.0d,
  damage_min:55.0f,
  damage_max:75.0f,
  explosion_damage_min:80.0f,
  explosion_damage_max:100.0f,
  radius_min:6.0f,
  radius_max:7.0f
},display:{Name:'{"translate":"item.sbw_tweaks.strike_designator","color":"dark_red","bold":true,"italic":false}'}} 1
```

### Scripted Events

```mcfunction
# Shore bombardment if A1 not taken after 10 minutes
execute if score #a1_stall fl_math matches 12000.. \
  run sbwtweaks strike raw -200 64 300 40 80 60 GAUSSIAN

# Refill on zone capture
execute as @a[team=red,tag=fl_navigator] \
  run sbwtweaks strike reload @s 1
```

### Unloaded Chunks

If shells target an unloaded chunk, they are silently skipped.
Barrage progress still advances — the lock state never gets stuck.
No explosion occurs for skipped shells.

---

## Dynamic Lighting

Client-side only. No configuration needed — works automatically with
Super Bandwidth Warfare weapons.

### Features

- **Muzzle flash** — directional light along barrel, scaled by weapon damage/RPM
- **Projectile trails** — rockets, cannon shells, mortar shells, bullets
- **Explosion flash** — spherical light burst with quadratic falloff
- **Attachment support** — suppressors reduce flash, flash hiders dim it
- **Performance** — distance culling at 64 blocks (trails) and 96 blocks (explosions)

### How It Works

Light sources are injected into the vanilla `BlockLightEngine` via mixin.
Each source has a quadratic decay curve over its lifetime, creating a
natural bright-then-fade effect. A flicker variance adds realism.

Maximum active light sources: 1024 (hardcoded safety limit).