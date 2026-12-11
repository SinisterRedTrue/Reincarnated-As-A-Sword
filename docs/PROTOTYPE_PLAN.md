# Intelligent Evolution — Prototype Development Plan

> Mod ID `intelligent_evolution` · Minecraft 1.21.1 · NeoForge · Java 21
> Written 2026-12-10. This plan covers the **prototype scope only**. The master specification is the long-term vision; anything outside the prototype brief is listed in §12 and deliberately left alone.
> Any AI assistant or developer continuing this work should read this file first, then `DEVELOPMENT_PROGRESS.md`.

---

## 0. One-paragraph summary

Build a playable proof of concept in which a player **reincarnates as a floating, intelligent sword**. The sword flies with momentum and banking, fights on its own with a 3-hit combo and a lunge, and uses three signature abilities (**Air Slash, Flame Blade, Thunder Acceleration**). Defeated monsters drop **magic crystals** that the sword absorbs to gain skills. Confirmed powerful hits get a **shader-based monochrome impact frame**, **camera impulse** and **client-side hit-stop**. Everything persists across sessions, works on a dedicated server with several players, and can be tested through `/ie` developer commands. Art, animation and VFX use real custom geometry, animation files and GLSL, not vanilla particles and arm swings. The code is laid out so the full master spec can be built on top of it without a rewrite.

---

## 1. Scope

### In the prototype
| # | Feature | Phase |
|---|---------|-------|
| 1 | Dev environment with GeckoLib, Veil, Player Animation Library; compiles, runs client + dedicated server | P0 |
| 2 | Reincarnate as a floating sword (and revert) | P2 |
| 3 | Custom 3D sword model (original design, broadly inspired by the reference: longsword, gold winged guard, blue core gem) | P3 |
| 4 | Hover, movement, rotation, banking, telekinetic flight with momentum | P3–P4 |
| 5 | Basic integrity (health) + mana + telekinetic energy | P5 |
| 6 | Independent sword combat (combo, lunge, swept hit detection) | P6 |
| 7 | Abilities: Air Slash, Flame Blade, Thunder Acceleration | P9 |
| 8 | Custom mesh VFX, ribbon trails, shader materials | P7 |
| 9 | Shader-based monochrome impact frame | P8 |
| 10 | Camera impulses + visual hit-stop on confirmed powerful hits | P8 |
| 11 | Crystal drops, absorption, skill acquisition | P10 |
| 12 | Minimal HUD: resources + cooldowns | P5 |
| 13 | Persistent progression data | P1 |
| 14 | Multiplayer sync + dedicated server compatibility | every phase, hardened in P11 |
| 15 | Developer commands for abilities, animations, VFX | P1 onward, completed P11 |
| 16 | `DEVELOPMENT_PROGRESS.md` kept current | every phase |

### Explicitly not in the prototype
Opening cinematic · cooperative sword-wielder (Mode C) · wielder mode (Mode B) beyond a stub · skill trees · evolution branches/stages II–VII · bosses · worldgen · guild · quests · Black Cat path · appraisal UI (a debug readout only) · radial wheel (fixed 3 ability keys instead) · other loaders.

### IP and originality rules (apply to every asset)
- All models, textures, animations, sounds and names are original. No assets extracted from the anime, light novel or any game.
- No in-game character is named after, or is a look-alike of, a character from the series. The sword is an original design; any future wielder model is an original character with customization.
- The shipped mod name stays **Intelligent Evolution** (not the series title) to avoid trademark trouble if it is ever published.

---

## 2. Verified technical stack

Checked against the live Maven repositories on 2026-12-10.

| Component | Coordinates | Version to pin | Repository |
|-----------|-------------|----------------|------------|
| NeoForge | `net.neoforged:neoforge` | latest stable `21.1.x` (≈21.1.26x at time of writing; pick the newest that Veil's `mods.toml` accepts) | `https://maven.neoforged.net/releases/` |
| Build plugin | ModDevGradle (`net.neoforged.moddev`) | latest 2.x | Gradle plugin portal |
| GeckoLib | `software.bernie.geckolib:geckolib-neoforge-1.21.1` | **4.9.6** | `https://dl.cloudsmith.io/public/geckolib3/geckolib/maven/` |
| Veil | `foundry.veil:veil-neoforge-1.21.1` | **4.5.2** | `https://maven.blamejared.com/` |
| Player Animation Library (PAL) | `com.zigythebird.playeranim:PlayerAnimationLibNeo` | **1.1.6+mc.1.21.1** | `https://repo.redlance.org/public` (+ `mavenCentral()`) |
| Java | Temurin or Microsoft OpenJDK | **21** | — |
| Mappings | Official Mojang + Parchment (optional) | 1.21.1 | ModDevGradle default |

**Why NeoForge, not Fabric:** all three required libraries publish NeoForge 1.21.1 builds; NeoForge gives Data Attachments (persistent per-player data with copy-on-death), typed `StreamCodec` payloads, `ModConfigSpec`, GUI layer registration and a large event surface, all of which this mod needs. Fabric offers no rendering advantage for Veil here. One loader, fully done.

**Why PAL over KosmX PlayerAnimator:** PAL is actively maintained, supports 1.21.1 NeoForge, and loads GeckoLib/Bedrock-format animation JSON, so player animations and GeckoLib entity animations can be authored in the same Blockbench workflow. It has no GeckoLib dependency. In the prototype PAL is wired up and smoke-tested but only lightly used (the player *is* the sword); it becomes central when Mode B/C arrive.

### Still to verify in P0 (do not assume)
1. Veil 4.5.2's minimum NeoForge version and whether it needs any extra runtime deps (read its POM/`neoforge.mods.toml`).
2. Veil's resource layout (expected `assets/<ns>/pinwheel/{shaders/program, post, framebuffers}`), its post-pipeline JSON schema, how a post pipeline samples a **custom framebuffer** and **depth**, and the API for registering/enabling a pipeline at runtime and setting uniforms. Read the Veil wiki and the 4.5.2 sources; write the findings into `docs/VEIL_NOTES.md`.
3. Veil's dynamic light API (point lights) and Quasar particle/trail system: does it cover ribbon trails well enough to reuse, or do we write our own ribbon renderer?
4. GeckoLib 4.9.x: `GeoReplacedEntityRenderer` (render the player as a geo model) and `GeoObjectRenderer` APIs, and the animation-keyframe event hooks.
5. PAL's registration API for a client animation layer and how to trigger an animation from a network packet.
6. NeoForge 21.1 event names used below (`RenderPlayerEvent`, `RenderHandEvent`, `ViewportEvent.ComputeCameraAngles`, `ViewportEvent.ComputeFov`, `CalculateDetachedCameraDistanceEvent`, `EntityEvent.Size`, `RegisterGuiLayersEvent`, `RenderGuiLayerEvent`, `RegisterPayloadHandlersEvent`, `AddReloadListenerEvent`, `LivingDropsEvent`, `FinalizeSpawnEvent`). Any that don't exist get replaced with the real equivalent and noted.

Rule from the master spec, enforced throughout: **never invent library classes, methods, uniforms or Maven coordinates.** If something can't be confirmed from source or docs, stop and note it in `DEVELOPMENT_PROGRESS.md` under Known Issues.

### Machine prerequisites (found during planning)
- The `[ Mc Mods ]` folder is empty and **no JDK is installed** (`java` not on PATH, no `JAVA_HOME`). P0 starts by installing JDK 21.
- Git 2.56 is available; the project will be a git repo from the first commit.
- The parent path contains `[ ]` and spaces. Gradle generally copes; if any tool chokes, move the project to a plain path such as `C:\dev\intelligent-evolution` and note it.

---

## 3. Key architecture decisions

### 3.1 How the player becomes a sword — **keep the Player entity, change everything about it**
The player remains a normal `ServerPlayer`; a persistent **SwordForm** attachment marks them as reincarnated. While it is set:
- **Rendering:** the vanilla player model is cancelled (`RenderPlayerEvent.Pre`) and the sword geo model is drawn in its place (GeckoLib replaced-entity renderer, or a manual `GeoObjectRenderer` call if that fits better). Own first-person hand is hidden (`RenderHandEvent`).
- **Hitbox:** `EntityEvent.Size` shrinks dimensions to ~0.6 × 0.6 with eye height ~0.3, so the sword fits through 1-block gaps and takes hits where it is drawn.
- **Camera:** a chase camera by default (forced detached view with custom distance/offset and smoothing); first-person is optional and shows only the blade tip and HUD.
- **Interaction rules:** no block breaking/placing, no item use, hotbar hidden; doors/buttons/levers usable via "telekinetic touch"; inventory preserved but inaccessible in sword form (prevents dupes and keeps revert clean).
- **Death:** the sword "shatters" (VFX) and respawns still in sword form; progression is copied on death.

*Alternatives rejected:* a separate `SwordEntity` controlled by input packets while the player spectates (fully server-driven, but laggy without client prediction, breaks chat/inventory/death/other-mod assumptions, and risks softlocks); making the player invisible while holding a sword item (explicitly forbidden by the spec).

### 3.2 Authority model
- **Movement:** client-predicted, server-validated (this is how Minecraft movement works for every player). The server enforces a speed cap from the sword's stats, drains mana/TK energy from actual position deltas, and corrects violators. Sword form grants flight permission so vanilla's "flying is not enabled" kick never triggers.
- **Combat, abilities, damage, crystals, progression:** fully server-authoritative. The client sends *intent* (`UseAbility(id, aimVector)`), the server validates cost/cooldown/state, runs the logic, and broadcasts *events* (`AttackStarted`, `HitConfirmed`, `VfxEvent`). Impact frames and hit-stop fire only on `HitConfirmed`.
- **Cosmetics:** purely client-side, driven by those broadcast events plus local prediction for the acting player so it feels instant.

### 3.3 Data-driven where it pays off
- Crystal sources (which mob gives which crystal, rarity, skill chances) → datapack JSON, reloadable, open to other mods.
- Skill tuning numbers (cost, cooldown, damage, range, scaling) → datapack JSON; skill *behaviour* → Java classes in a custom registry.
- Attack timelines (phase lengths, hit windows, cancel windows) → JSON next to their animation files.
- VFX effect definitions → Java builders in the prototype (fast to iterate); JSON loading is a later step.

### 3.4 One VFX engine, not scattered rendering
All client visuals go through `client/vfx` (manager, instances, timelines, emitters, materials) and `client/fx` (camera, impact frames, hit-stop). Gameplay classes only ever emit an event id + parameters.

---

## 4. Project layout

```
intelligent-evolution/
├─ build.gradle, settings.gradle, gradle.properties, gradle/wrapper/…
├─ DEVELOPMENT_PROGRESS.md        ← living status file (see §10)
├─ docs/PROTOTYPE_PLAN.md          ← this file
├─ docs/VEIL_NOTES.md              ← verified Veil API findings (P0)
├─ tools/                          ← texture/mesh generator scripts (Python), not shipped
└─ src/main/
   ├─ java/com/intelligentevolution/       (group id is a placeholder — change before publishing)
   │  ├─ IntelligentEvolution.java          mod entrypoint
   │  ├─ config/        IEConfig (common/server), IEClientConfig (visual + accessibility)
   │  ├─ registry/      IEItems, IEEntities, IEAttachments, IESounds, IESkills (custom registry), IEDataComponents
   │  ├─ sword/         SwordFormData (attachment), SwordStats, SwordForm (enter/exit/death), SwordMovement (shared physics), MovementValidator (server)
   │  ├─ resource/      ManaPool, TelekinesisPool, Integrity rules
   │  ├─ combat/        AttackDefinition, AttackPhase, AttackController, SweptHitDetector (OBB sweep), HitResult, Poise, IEDamageTypes
   │  ├─ skill/         Skill (base), SkillContext, SkillInstance, SkillTuning (JSON), CooldownTracker, SkillManager
   │  │  └─ skills/     SwordComboSkill, TelekineticLungeSkill, AirSlashSkill, FlameBladeSkill, ThunderAccelerationSkill
   │  ├─ crystal/       MagicCrystalEntity, CrystalRarity, CrystalSourceLoader (reload listener), AbsorptionController, FarmGuard
   │  ├─ entity/        AirSlashProjectile, (later) more projectiles/constructs
   │  ├─ network/       IEPayloads + one record per payload
   │  ├─ command/       IECommands (/ie …)
   │  ├─ client/
   │  │  ├─ render/     SwordFormRenderer, SwordGeoModel, CrystalRenderer, AirSlashRenderer, IERenderTypes
   │  │  ├─ anim/       SwordAnimator (geo controllers + procedural layer), PalBridge
   │  │  ├─ camera/     SwordCamera (chase cam), CameraEffects (spring impulses, FOV, roll)
   │  │  ├─ fx/         ImpactFrameController, HitStopController, FxArbiter (priority + accessibility)
   │  │  ├─ vfx/        VfxManager, VfxInstance, Timeline, Curve, Easing, emitters/{Mesh,Ribbon,Billboard,Light}, materials/, effects/ (one class per named effect)
   │  │  ├─ hud/        SwordHudLayer, CooldownWidget, SystemNotifications
   │  │  └─ input/      IEKeyMappings, InputHandler
   │  └─ datagen/       lang, sounds, item models, damage types
   └─ resources/
      ├─ META-INF/neoforge.mods.toml
      ├─ assets/intelligent_evolution/
      │  ├─ geo/        sword_awakened.geo.json, magic_crystal.geo.json, air_slash.geo.json, rock/ice later
      │  ├─ animations/ sword_awakened.animation.json, magic_crystal.animation.json
      │  ├─ player_animations/   (PAL, smoke test only in prototype)
      │  ├─ textures/   entity/sword_awakened.png (+ _glowmask), entity/crystal_*.png, vfx/*.png (noise, flow, ramps)
      │  ├─ pinwheel/   shaders/program/*, post/*, framebuffers/*   (exact layout confirmed in P0)
      │  ├─ sounds/ + sounds.json
      │  └─ lang/en_us.json
      └─ data/intelligent_evolution/
         ├─ crystal_sources/*.json
         ├─ skill_tuning/*.json
         └─ damage_type/*.json
```

---

## 5. Phases

Each phase ends with: compile → `runClient` smoke test → `runServer` boot (from P1 on) → update `DEVELOPMENT_PROGRESS.md` → git commit. A phase is not "done" until its acceptance checks pass. Size: S ≈ a short session, M ≈ one full session, L ≈ two or more.

### P0 — Environment and library smoke tests (M)
1. Install JDK 21 (needs your OK: it is a download). Set `JAVA_HOME`.
2. Scaffold from the official NeoForge MDK (ModDevGradle) for 1.21.1; set mod id, name, group, Java 21 toolchain; `git init`.
3. Add the three repositories and pinned dependencies from §2; add `runs` for client, server, gameTestServer, data.
4. Resolve and record versions; build.
5. Smoke tests, each a throwaway class behind a dev flag:
   - **GeckoLib:** a test entity with a 3-bone cube model and an idle animation spawns and animates.
   - **Veil:** a trivial post pipeline (e.g. invert) toggled by a key; a custom framebuffer that receives one entity drawn flat-white and is shown in a debug overlay; one Veil point light.
   - **PAL:** a key plays a 1-second arm-raise animation on the local player, visible to a second client.
6. Launch dedicated server; confirm it starts with no client-class loading errors.
7. Write `docs/VEIL_NOTES.md` and `DEPENDENCIES.md` (versions, licences, repos).

**Done when:** `gradlew build`, `runClient`, `runServer` all succeed; the three smoke tests work; notes written. *Nothing else starts before this.*

### P1 — Core data, networking, config, commands (M)
- `SwordFormData` attachment (Codec-serialised, `copyOnDeath`): `isSword`, `stage`, `level`, `xp`, mana/TK current + max, stat block, `learnedSkills{id→level,xp}`, `equippedSkills[3]`, `cooldowns{id→gameTimeReady}`, `absorbedCounts{entityType→n}`, schema `version` for future migrations.
- Sync: full sync on login/respawn/dimension change; small delta payloads for mana/TK/cooldowns; only the owner gets private fields, others get `isSword` + cosmetic state.
- Payload set (all `StreamCodec` records): `SyncSwordData`, `SyncResources`, `UseAbility`, `AttackInput`, `AttackStarted`, `HitConfirmed`, `VfxEvent`, `CrystalAbsorbStart/End`, `SkillLearned`, `Notify`.
- `IEConfig` (server: costs multipliers, block-destruction off, farm guard values, flight speed cap) and `IEClientConfig` (impact frames on/off + intensity, reduced flashing **on by default**, shake/FOV/distortion scales, particle quality, photosensitivity warning shown once).
- `/ie` command tree skeleton (permission level 2), first commands: `reincarnate`, `revert`, `data dump`, `data reset`.

**Done when:** data survives relog, death and server restart; a second client sees the right public state; config files generate.

### P2 — Reincarnation and sword form (M)
- Enter: command or the **Soul Core** item (creative/dev for now). Plays a short (≈1.5 s) transform: player model dissolves into light, sword assembles — simple version, the full cinematic is out of scope.
- Exit: `/ie revert` (dev) — restores normal state, flight permission, dimensions.
- Implement §3.1: render swap, hitbox, chase camera, input gating, hotbar/hand hiding, death → shatter → respawn as sword.
- Placeholder model (a correctly sized box sword) so this phase doesn't wait on art.

**Done when:** a player can switch in and out repeatedly with no leftover state; other players see a sword, not a player; fits through 1-block gaps; dying and respawning keeps sword form; logging out mid-transform is safe.

### P3 — Sword model, texture and animation (L)
**Model** (`sword_awakened.geo.json`, Bedrock 1.12 geometry, hand-authored then refined in Blockbench if you have it). Original design: worn steel blade with a fuller channel, gold-trimmed winged crossguard with swept flares, inset blue core gem at the guard centre, wrapped dark grip, faceted pommel. Roughly 1.6 blocks long at 1× scale.
Bone hierarchy:
```
root
└─ hover            (procedural bob/tilt applied here)
   └─ sword
      ├─ blade      ├─ blade_edge_L / blade_edge_R / fuller_glow (emissive)
      ├─ guard      ├─ guard_wing_L / guard_wing_R / core_gem (emissive, pulses)
      ├─ grip
      ├─ pommel
      └─ fx_anchors: tip, core, edge_mid_L, edge_mid_R   (locators for VFX + hit sweep)
```
**Texture:** 64×64 or 128×128 albedo + `_glowmask` for emissive bits, produced by a reproducible Python script in `tools/` and hand-touched.
**Animations** (`sword_awakened.animation.json`): `idle_hover` (loop), `move_forward` (loop, pitched), `dash_windup`, `dash`, `slash_right`, `slash_left`, `slash_overhead`, `thrust`, `spin`, `charge` (loop), `hurt`, `shatter`, `transform_in`. Keyframe events mark `hit_start`/`hit_end` and `vfx:` cues.
**Procedural layer** on top of keyframes: velocity-based banking and pitch, critically damped rotation toward the movement/aim direction, idle bob (two sine waves at unrelated periods so it never looks looped), core gem pulse tied to mana.

**Done when:** in-game sword matches the design sheet from three angles, never looks static, transitions between idle/move/attack without snapping (blend times 3–6 ticks).

### P4 — Flight and movement (M)
`SwordMovement` runs identical maths on client and server:
- State: velocity vector; input → target velocity; acceleration and drag tuned per mode.
- Modes: **hover** (strong drag, gentle bob), **cruise** (default), **precision** (hold key: slow, no banking), **boost** (sprint key: high speed, TK drain), **dash** (double-tap or key: short burst with cooldown), **orbit** (when locked on: strafe input circles the target).
- Ascend/descend on jump/sneak. No gravity while TK energy > 0; when it hits 0 the sword sinks slowly (never free-falls to death).
- Costs: TK drain scales with speed²; mana untouched by plain flight.
- Server: `MovementValidator` caps speed per mode + latency margin, sums real displacement for drain, rubber-bands violators.
- Feedback: speed-based FOV (≤ +10°), wind loop with pitch tied to speed, subtle ribbon trail from `tip` anchor above cruise speed, pressure ring on boost start. Restrained, as the spec asks.

**Done when:** flying feels weighty (no instant stops), banks into turns, works identically on a dedicated server at 100 ms simulated latency with no kicks.

### P5 — Resources and HUD (S–M)
- Integrity = vanilla health (keeps compatibility with every damage source and mod); shown as a blade-shaped bar instead of hearts in sword form.
- Mana (abilities) and TK energy (flight, lunge) as separate pools with regen rules (TK regen fast when hovering, mana regen slow, pauses 2 s after casting).
- HUD layer (registered GUI layer, hides vanilla hearts/hunger/hotbar/XP while in sword form): three slim bars (integrity, mana, TK), stage/level label, three ability slots with radial cooldown sweep, mana-cost tint when unaffordable, low-mana pulse.
- `SystemNotifications`: top-right, fades in/out, queue with de-duplication; used for "Skill acquired", "Absorption complete", "Mana low". Never spams chat.

**Done when:** values match the server under load; HUD scales across GUI scales 1–4; hides cleanly when reverting.

### P6 — Combat core (L)
- **AttackDefinition** (JSON + Java): phases anticipation → windup → acceleration → active → impact → follow-through → recovery, in ticks; hit window; cancel windows (dodge/dash may cancel recovery after N ticks); damage, poise damage, knockback vector, hit-stop strength, impact-frame tier.
- **AttackController** (server): one active attack per sword; input buffer of 4 ticks; combo `slash_right → slash_left → slash_overhead`, heavy = `thrust` (hold), plus **Telekinetic Lunge** (dash attack, from the master spec's Telekinetic Assault, simplified).
- **SweptHitDetector:** every tick during the active window, take the blade's oriented bounding box at the previous and current pose (from the same curve the animation uses) and test all entities against the swept volume; each target hit once per swing. The visible arc and the hitbox come from the same data, so what you see is what hits.
- **Lock-on:** key toggles nearest target in view cone; camera keeps it framed softly; attacks auto-orient.
- **Poise/stagger (minimal):** mobs get a poise value; breaking it plays a stagger (knockback + brief AI pause).
- Damage uses custom damage types (`sword_slash`, `sword_magic`) for death messages and resistances.

**Done when:** combo chains with responsive buffering; damage lands on the visible contact frame, not at animation start; misses whiff cleanly; two players hitting the same mob both register correctly.

### P7 — VFX framework (L)
Core classes:
- `VfxManager` — owns live `VfxInstance`s, ticks and renders them in the right stage (opaque / translucent / after-particles), culls by distance and quality setting, caps concurrent instances.
- `Timeline` + `Curve<float|vec3|color>` + `Easing` (linear, quad/cubic/expo in-out, back, elastic, custom bezier). Tracks: position, rotation, scale, opacity, colour, emission, distortion, light intensity, emission rate, plus cue markers for sound and anim sync.
- Emitters: **MeshEmitter** (renders an OBJ-like/geo mesh with a material), **RibbonEmitter** (trail strip from an anchor's history, width/alpha over length, UV scroll), **BillboardEmitter** (sprite sheets, velocity-stretched sparks), **LightEmitter** (Veil point light with curves), **DecalEmitter** (ground ring/scorch quad aligned to surface normal).
- Materials (GLSL via Veil): `energy_core` (bright core + fresnel edge + flowing noise), `wind_body` (translucent, scrolled flow map, edge turbulence), `flame` (noise-eroded alpha, colour ramp, stretch along velocity), `lightning` (sharp core, soft glow falloff, flicker), `dissolve` (noise threshold with glowing edge), `distortion` (writes screen-space offset for the refraction pass).
- **Procedural geometry:** crescent slash mesh (parametric arc with thickness/taper), branching lightning (recursive midpoint displacement, re-seeded every 2–3 ticks), pressure ring (expanding torus strip).
- Quality settings (Low/Medium/High) control emitter counts, ribbon segment counts and whether distortion runs.

Test with `/ie vfx play <effect> [x y z]` and `/ie vfx list`.

**Done when:** each emitter type renders correctly in daylight, night and water, sorts properly with translucent blocks, and 30 simultaneous effects stay above 60 fps on the dev machine.

### P8 — Impact frames, camera, hit-stop (M–L)
**Impact frame (monochrome)** using Veil:
1. On `HitConfirmed` with tier ≥ Major and the local player involved or within 24 blocks with line of sight:
2. During that frame render the attacker and target into a **mask framebuffer** as flat white (custom solid render type).
3. Enable the `impact_monochrome` post pipeline, which reads scene colour, depth and the mask: desaturate + posterise the background toward dark, push masked silhouettes to near-white with a thin edge from a depth/mask Sobel pass, overlay directional speed lines aligned to the screen-space hit direction, keep the slash's emissive edge bright.
4. Hold for the configured time (default 2 frames ≈ 40 ms; reduced-flashing mode lowers contrast and swaps white for mid-grey), then ease back to normal over ~120 ms.
**FxArbiter:** only one impact frame at a time, minimum 400 ms between frames, tiers rank which event wins; respects all accessibility toggles.

**Camera effects** (`CameraEffects`): a damped spring on pitch/yaw/roll offsets and FOV. Impulses are directional (aligned with attack direction), with natural decay and slight counter-motion; strength per tier; global scale setting. No random shake noise during ordinary combat.

**Hit-stop** (client-only, never touches server ticks): on confirmed powerful hits the local attacker's and target's animation clocks and the involved VFX timelines pause for 2–6 frames depending on tier; the world and other players keep running.

**Done when:** impact frame appears only on confirmed hits (misses produce nothing), looks right with Sodium-free vanilla rendering, turns off cleanly in settings, and never stacks.

### P9 — Three signature abilities (L)
All three share the skill base: cost, cooldown, cast/recovery ticks, targeting, tuning JSON, server execution, broadcast VFX/sound events, scaling from sword stats and skill level (1–5 in the prototype).

**Air Slash** (Wind) — key 1
- Gameplay: sword performs a horizontal or diagonal slash (alternates); a crescent projectile travels 16 blocks at ~1.6 blocks/tick, pierces up to 3 targets, damage `6 + 1.5 × level × windAffinity`, 20 mana, 3 s cooldown. Level 3+: twin crossed slashes.
- Collision: the projectile is a curved shape approximated by 5 small boxes along its arc, so the hitbox matches the mesh.
- VFX layers: bright narrow core edge (`energy_core`), wider translucent body (`wind_body`), turbulent outer fringe, two wind ribbons following the curve, short distortion strip, launch puff, on-hit fragmenting into directional wisps + dust decal on terrain.
- Impact: Minor tier (small camera impulse, no impact frame) unless crit.

**Flame Blade** (Fire) — key 2
- Gameplay: 12 s buff, 35 mana, 25 s cooldown. Every strike adds `+3 + level` fire damage and sets targets burning 3 s; each swing leaves a 1-second burning trail (cosmetic + 1 dmg/0.5 s to mobs inside); heavy attacks release a short flame crescent (6 blocks).
- VFX: animated flame meshes hugging the blade's own geometry (follow the `blade` bone, not a texture over it), stretching backwards with velocity, sparks spawning from the `edge_mid` anchors, warm Veil point light on the sword, heat distortion behind the blade. Blade shape always stays readable.
- Impact: crits trigger the orange-and-black variant of the impact frame (same pipeline, colour-ramp parameter).

**Thunder Acceleration** (Lightning) — key 3
- Gameplay: 0.5 s charge (sword lowers, electricity gathers), then dashes up to 12 blocks along the aim in 4 ticks, damaging everything on the path (swept capsule), 40 mana, 8 s cooldown. 6 ticks later a delayed discharge runs back along the path for `4 + level` lightning damage. Destination validated server-side (no clipping into blocks, protected-area check, loaded chunks only).
- VFX: procedural branching arcs between 4–6 nodes around the blade during charge, 3–4 afterimages of the sword along the path (`dissolve` material), blue-white streak ribbon, pressure ring at departure, Veil light flash at arrival, surface sparks, the delayed discharge as a travelling lightning branch down the path. No vanilla lightning bolts.
- Impact: Major tier on first enemy hit (impact frame + strong directional impulse + 4-frame hit-stop).

**Done when:** each ability is learnable, usable from the HUD keys, syncs to a second client, costs and cooldowns enforced server-side, and every visual layer above is present (rough is fine, missing is not).

### P10 — Crystals and skill acquisition (M)
- **Drop:** on eligible mob death (killed by a sword-form player), a `MagicCrystalEntity` spawns at the body. Custom low-poly faceted geo model (3 shape variants by rarity), slow natural rotation, inner swirl via `energy_core` material, colour by affinity. Despawns after 60 s; only the killer can absorb for the first 10 s.
- **Absorption** (hold interact near it, 1.5 s): crystal lifts, energy strands connect it to the sword's `core` anchor, shell fragments split off (mesh fragments), essence ribbons converge into the core, core flashes, crystal collapses inward with the `dissolve` material. Interrupted if the sword moves away.
- **Rewards** from `data/intelligent_evolution/crystal_sources/*.json`:
```json
{
  "entity": "minecraft:blaze",
  "rarity": "uncommon",
  "affinity": "fire",
  "evolution_xp": 25,
  "rolls": [
    { "skill": "intelligent_evolution:flame_blade", "chance": 0.35, "skill_xp": 40 },
    { "stat": "magic_power", "amount": 0.5 }
  ]
}
```
  Entity tags are allowed (`"entity": "#minecraft:skeletons"`). Prototype mappings: Breeze → Air Slash, Blaze → Flame Blade, charged Creeper (and rare normal Creeper) → Thunder Acceleration, Spider → Poison Resistance (passive), Zombie/Skeleton → small stat/xp. Already-known skills grant skill XP instead.
- **Farm guard:** no crystals from spawner-spawned or bred mobs (tagged at `FinalizeSpawnEvent`), per-player diminishing returns per entity type over a rolling window (config), crystal entity has a UUID claim so it can't be absorbed twice or duplicated through chunk reloads.
- Notifications via `SystemNotifications`; learning a skill auto-equips it into the first free slot.

**Done when:** killing a Blaze in sword form can teach Flame Blade end-to-end on a dedicated server; spawner mobs give nothing; crystals can't be duped by relogging.

### P11 — Multiplayer hardening and dev tools (M)
- Two clients + dedicated server test pass (see §7).
- Full `/ie` command set (§6).
- Edge cases: disconnect mid-ability, dimension change mid-dash, death during absorption, `/ie revert` during an attack, server restart with sword players online, players outside render distance (no VFX events sent to them).
- Packet budget check: per-player outgoing bytes during a 10-player fight.

### P12 — Polish and handoff (S–M)
- Tune feel numbers with you in a play session.
- Photosensitivity notice on first launch; settings screen entries for every accessibility toggle.
- Final `DEVELOPMENT_PROGRESS.md`, known issues, next steps toward the master spec.

---

## 6. Developer commands (`/ie`, permission level 2)

| Command | Purpose |
|---------|---------|
| `/ie reincarnate [player]` / `/ie revert [player]` | Enter/leave sword form |
| `/ie skill grant <skill> [level]` / `revoke` / `list` | Manage skills |
| `/ie skill cast <skill>` | Cast ignoring cost/cooldown |
| `/ie resource set <mana\|tk\|integrity> <value>` / `infinite on\|off` | Resource testing |
| `/ie cooldown reset` | Clear cooldowns |
| `/ie anim play <animation> [loop]` | Play any sword animation |
| `/ie vfx play <effect> [pos]` / `list` / `clear` | Fire any registered VFX |
| `/ie impact <monochrome\|fire> [tier]` | Fire an impact frame locally |
| `/ie camera impulse <strength> [dir]` | Test camera spring |
| `/ie crystal spawn <entity> [rarity]` | Spawn a crystal as if that mob died |
| `/ie data dump\|reset [player]` | Inspect/reset progression |
| `/ie debug hitboxes on\|off` | Draw swept attack volumes and projectile boxes |
| `/ie debug dummy` | Spawn a stationary training dummy that shows damage numbers |

---

## 7. Testing strategy

- **Every phase:** `gradlew build` → `runClient` → `runServer`; nothing proceeds on a red build.
- **GameTests** (NeoForge GameTest, run headless with `runGameTestServer`): skill cost/cooldown enforcement, crystal reward rolls with a fixed seed, farm-guard rules, attachment serialise/deserialise round-trip, movement validator rejecting over-speed, swept hit detector against known geometry.
- **Two-client test:** two `runClient` instances with different dev usernames against the local dedicated server; checklist per phase in `DEVELOPMENT_PROGRESS.md`.
- **Latency test:** run with simulated latency (a local proxy or NeoForge's network debug options if available) at 100–150 ms.
- **Visual checks:** screenshot set per effect (day, night, underwater, against snow) saved under `docs/screens/` for regression comparison.
- **Performance:** F3 frame time with 30 concurrent effects and 10 sword players; record in progress file.

---

## 8. Risks and mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| Veil API differs from assumptions (post pipelines, custom framebuffers, masks) | Impact frame design changes | Spike it in P0; design P8 around what the spike proves; fallback = mask via stencil-less second entity pass into a plain `RenderTarget` |
| Veil conflicts with Iris/Oculus shaderpacks | Effects broken for shaderpack users | Prototype declares shaderpacks unsupported; detect Iris and auto-disable post effects with a notice; look at the iris-veil-compat project later |
| Replacing the player render breaks with other player-model mods | Visual glitches | Cancel cleanly at `RenderPlayerEvent.Pre`; test with no other mods first; document |
| Hand-authored 3D models look crude | Weak first impression | Keep geometry modular and named so an artist can rework in Blockbench without code changes; generator scripts for textures; prioritise silhouette and emissive detail |
| No audio pipeline / sound designer | Silent abilities | Synthesised placeholder sounds (layered noise + tones via a Python script), clearly marked; all sound events registered so swapping files is trivial |
| Client-predicted flight vs server validation fights at high latency | Rubber-banding | Generous tolerance window, correction smoothing, measure at 150 ms |
| Scope creep from the master spec | Prototype never finishes | §1 "not in prototype" list is binding; new ideas go to §12 backlog |
| Path with `[ ]` and spaces trips a tool | Build failures | Move project to a plain path if seen |

---

## 9. Asset pipeline (honest constraints)

- **Models:** written as GeckoLib `.geo.json` by hand/script with a clean bone hierarchy and locators. Openable and editable in Blockbench.
- **Textures:** generated by Python scripts in `tools/` (deterministic, re-runnable) and hand-adjusted; VFX textures (noise, flow maps, colour ramps, spark sheets) generated procedurally.
- **Animations:** authored as GeckoLib animation JSON with easing keyframes; attack timings mirror the `AttackDefinition` JSON so gameplay and visuals stay in sync.
- **Shaders:** GLSL written for Veil's pipeline; every uniform used is confirmed against Veil's docs/source.
- **Sounds:** synthesised placeholders; register every sound event the master spec will need so real audio drops in later.
- **Quality bar:** the reference image is the direction, not the bar for this prototype. The bar is: custom geometry, layered effects, no vanilla particles as the main visual, no vanilla arm swing as the main animation.

---

## 10. `DEVELOPMENT_PROGRESS.md` format

```
# Development Progress
_Last updated: YYYY-MM-DD by <who>_
## Current phase: Pn — <name> (status)
## Completed
- [Pn] feature — how to test it
## In progress
- task — where it stands, files involved
## Remaining (prototype)
- ordered list
## Known issues
- issue — repro — suspected cause
## Verified library facts
- link to docs/VEIL_NOTES.md, versions
## Next steps
- the exact next 1–3 tasks, so a fresh assistant can resume immediately
```
Updated at the end of every phase and before any session ends, so the project is always resumable.

---

## 11. Order of work and checkpoints

```
P0 env ──► P1 data/net ──► P2 sword form ──► P3 model/anim ──► P4 flight ──► P5 HUD
                                                                          │
                     P8 impact/camera ◄── P7 VFX framework ◄── P6 combat ◄┘
                            │
                            ▼
                     P9 abilities ──► P10 crystals ──► P11 MP hardening ──► P12 polish
```
Checkpoints where you play and give feedback before I continue:
- **After P4:** "Does being a sword feel right?" (model, hover, flight).
- **After P8:** "Do hits feel powerful?" (combat + impact frame + camera).
- **After P10:** full prototype loop.

---

## 12. Backlog after the prototype (from the master spec, not scheduled)

Evolution stages II–VII and branches · opening cinematic · Mode B wielder + companion AI · Mode C co-op bond with consent flow · remaining signature abilities (Telekinetic Assault full version, Earth Manipulation, Vacuum Severance, Frost Execution, Spatial Step, Dimensional Severance, Overdrive) · Divine Severance ultimate · skill combinations · radial wheel · skill tree · appraisal UI · additional impact frame variants (inverted, elemental, blackout) · custom monsters and bosses · original Black Cat–style wielder path · worldgen structures · guild and quests · full sound design (master spec §26 onward).

---

## 13. Open items

1. **Master spec is cut off** at §26 ("Sound De…", roughly 18 KB missing). Not needed for the prototype, but paste the rest when convenient so the backlog is complete.
2. **JDK 21 install** needs your OK (download).
3. **Package/group name:** `com.intelligentevolution` is a placeholder. Tell me if you want something else.
4. **Blockbench:** if you have it (or an artist), the model/animation phases can go faster and look better; the plan works without it.
