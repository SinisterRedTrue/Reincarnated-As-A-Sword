# Feel tuning sheet (P12)

Where each feel number lives, so a play session can turn "too floaty" or "hits feel weak" into a quick change.
Values are the prototype defaults as of 2026-12-11.

## Change in game (no restart)

| What | Where | Default |
|------|-------|---------|
| Cruise / boost flight speed (blocks per tick) | Mods > Intelligent Evolution > Config > Server: `flight.cruiseSpeed`, `flight.boostSpeed` | 0.6 / 1.4 |
| Ability mana cost and cooldown, all at once | Server: `abilities.manaCostMultiplier`, `abilities.cooldownMultiplier` | 1.0 / 1.0 |
| Impact frame on/off, strength | Client: `impactFrames.enabled`, `impactFrames.intensity` | on / 0.75 |
| Screen shake, FOV pulses, distortion | Client: `camera.screenShake`, `camera.fovEffects`, `camera.distortion` (0–2) | 1.0 each |
| Resources, cooldowns while testing | `/ie resource set mana 100`, `/ie resource infinite on`, `/ie cooldown reset` | |
| Preview any swing | `/ie anim play intelligent_evolution:slash_overhead loop` | |
| Evolution and skill tree while testing | `/ie evolution xp 100000` (levels to the stage cap, pays points), `/ie evolution evolve [force]`, `/ie evolution stage <1-3>`, `/ie evolution points <n>`, `/ie evolution unlock <node>` | `K` opens the sword screen |

## Data files (edit, then restart the world)

`src/main/resources/data/intelligent_evolution/intelligent_evolution/`

| What | File | Key numbers |
|------|------|-------------|
| Light combo swings | `attack/slash_right.json`, `slash_left.json`, `slash_overhead.json` | `phases` (ticks per phase: anticipation, windup, acceleration, active, impact, follow_through, recovery), `damage` 5, `poise_damage` 6, `knockback` 0.4, `combo_window` 8, `cancel_after` 12 |
| Heavy thrust (right click) | `attack/thrust.json` | same keys |
| Air Slash | `skill/air_slash.json` | `mana_cost` 20, `cooldown_ticks` 60, `params`: `damage_base` 6, `range` 16, `speed` 1.6, `pierce` 3 |
| Flame Blade | `skill/flame_blade.json` | `mana_cost` 35, `cooldown_ticks` 500, `duration` 240, `bonus_base` 3, `crescent_damage_base` 4, `crescent_speed` 1.2, `crescent_range` 6, `burn_seconds` 3 |
| Thunder Acceleration | `skill/thunder_acceleration.json` (+ the dash motion in `attack/thunder_acceleration.json`) | `mana_cost` 40, `cooldown_ticks` 160, `dash_damage_base` 6, `hit_radius` 1.2, `discharge_delay` 6, `discharge_base` 4, `discharge_radius` 1.5 |
| Crystal rewards per mob | `../crystal_sources/*.json` | `rarity`, `evolution_xp`, `rolls` (skill or stat, `chance`; blaze → Flame Blade 0.35) |
| Evolution stages | `evolution_stage/stage_1.json` … `stage_3.json` | `max_level` 10 / 20 / 30; `requires` to evolve into II: `level` 10, `distinct_absorbed` 3, `skills_known` 1; into III: 20, 5, 2; `stat_bonus` (II: attack +1.5, mana +50, …; III: attack +2, mana +75, all affinities +0.1, …); `points` 2 per evolution |
| Skill tree | `skill_tree/*.json` (28 nodes) | passives: `cost` 1 (stage I), 2 (II), 3 (III); `stats` per node (e.g. `keen_steel` attack +0.5, `mana_well` mana +20, attunements affinity +0.1 / +0.15 / +0.25); `required_stage`; `parents` (element branches hang off their crystal-learned skill); `x`/`y` canvas position |

Growth points: one per sword level (`SwordData.gainEvolutionXp`), plus each stage's `points`. The XP curve is `100 × level` (`SwordData.xpToNextLevel`).

## Code constants (rebuild)

| What | Where | Default |
|------|-------|---------|
| Hit-stop frames per tier (none, light, heavy, major) | `client/fx/HitStop.java` `FRAMES` | 0, 2, 4, 6 |
| Camera kick per tier (degrees) | `client/fx/HitFeedback.java` `CAMERA` | 0, 0.6, 1.3, 2.6 |
| FOV punch per tier | `client/fx/HitFeedback.java` `FOV` | 0, 0, −0.015, −0.035 |
| Camera spring stiffness / damping | `client/fx/CameraEffects.java` `YAW`, `PITCH`, `ROLL`, `FOV` | 4.5/0.45, 4.5/0.45, 3.5/0.45, 3.0/0.6 |
| Movement while attacking | `client/flight/FlightController.java` `ATTACK_MOVE_SCALE` | 0.35 |
- [Evolution] Stage models are generated: `python tools/gen_sword_stage1.py` / `gen_sword_stage2.py` / `gen_sword_stage3.py` (shared helpers in `tools/swordgen.py`) write the geo, animation, texture and glowmask. Edit the blade/guard dimensions and palettes there, never the JSON by hand.
- [Evolution] `IEEvolution.MAX_STAGE` (3); stage colours for the evolution burst in `EvolutionService.STAGE_COLOR`; the skill tree screen's zoom range (0.5–2.2) and node size in `SwordScreen`.
