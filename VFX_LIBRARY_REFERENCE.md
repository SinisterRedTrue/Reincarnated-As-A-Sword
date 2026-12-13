# VFX library reference

Research snapshot from 12 December 2026 for Intelligent Evolution on Minecraft **1.21.1**, Java **21**, and Mojang/Parchment mappings. The published sources and cached binaries below match the coordinates in [gradle.properties](gradle.properties) and [build.gradle](build.gradle). Use those artifacts to resolve differences in rolling upstream docs.

| Library | Exact NeoForge artifact | Source |
|---|---|---|
| Veil | `foundry.veil:veil-neoforge-1.21.1:4.5.2` | [Release](https://github.com/FoundryMC/Veil/releases/tag/mc1.21.1-4.5.2-neoforge) · [4.5.2 sources](https://maven.blamejared.com/foundry/veil/veil-neoforge-1.21.1/4.5.2/veil-neoforge-1.21.1-4.5.2-sources.jar) |
| GeckoLib | `software.bernie.geckolib:geckolib-neoforge-1.21.1:4.9.6` | [4.9.6 Git revision](https://github.com/bernie-g/geckolib/commit/cc08a276569a00597fecb8ed639874a5107aebd1) · [4.9.6 sources](https://dl.cloudsmith.io/public/geckolib3/geckolib/maven/software/bernie/geckolib/geckolib-neoforge-1.21.1/4.9.6/geckolib-neoforge-1.21.1-4.9.6-sources.jar) |
| Player Animation Library (PAL) | `com.zigythebird.playeranim:PlayerAnimationLibNeo:1.1.6+mc.1.21.1` | [1.21.1 Git source](https://github.com/PlayerAnimationLibrary/PlayerAnimationLibrary/tree/10e019f89fa25d0cd6f50fb8768586a969106911) · [NeoForge sources](https://repo.redlance.org/public/com/zigythebird/playeranim/PlayerAnimationLibNeo/1.1.6+mc.1.21.1/PlayerAnimationLibNeo-1.1.6+mc.1.21.1-sources.jar) · [Core sources](https://repo.redlance.org/public/com/zigythebird/playeranim/PlayerAnimationLibCore/1.1.6+mc.1.21.1/PlayerAnimationLibCore-1.1.6+mc.1.21.1-sources.jar) |
| NeoForge | `net.neoforged:neoforge:21.1.268` | [21.1.268 Git revision](https://github.com/neoforged/NeoForge/commit/2ffbdab6d4ef41bce895fbeb14cca0795af239f0) · [21.1.268 sources and userdev patches](https://maven.neoforged.net/releases/net/neoforged/neoforge/21.1.268/) |

Veil handles rendering and compositing. GeckoLib animates the custom Sword model, PAL poses the vanilla player rig, and NeoForge provides lifecycle events, render hooks and payloads.

## Veil 4.5.2

- **Shaders.** Graphics program descriptors and stages live under `assets/<namespace>/pinwheel/shaders/program/`. The project resolves `#include intelligent_evolution:vfx_common` from `shaders/include/vfx_common.glsl`. Use `VeilRenderBridge.shaderState(id)` in a `RenderType` or `renderer().getShaderManager().getShader(id)` for a nullable program lookup. Bind extra textures by name with `ShaderProgram.setTexture(name, GL11.GL_TEXTURE_2D, textureId)`. `NEW_ENTITY` puts integer UV1 and UV2 at locations 3 and 4, as declared in the existing vertex shader. Veil also defines geometry, tessellation and compute stages. Gate hardware-dependent paths with checks such as `VeilRenderSystem.computeSupported()` and `tessellationSupported()`. [Veil docs](https://foundrymc.github.io/Veil/) · [Project vertex shader](src/main/resources/assets/intelligent_evolution/pinwheel/shaders/program/vfx/vfx.vsh)
- **Framebuffers.** JSON in `pinwheel/framebuffers/` defines shared targets. The compact form supports `depth`, `format`, `autoClear` and MoLang dimensions. Use `FramebufferManager.getFramebuffer(id)` for nullable `AdvancedFbo` lookup or `VeilRenderBridge.outputState(id)` for a render-type output. Use texture attachments for sampling. Manager-owned targets are rebuilt on reload or resize as needed. [Framebuffer docs](https://github.com/FoundryMC/Veil/wiki/Framebuffer) · [Project mask render type](src/main/java/com/intelligentevolution/client/render/IERenderTypes.java)
- **Post-processing.** A `veil:blit` with `in: minecraft:main` provides `DiffuseSampler0` and `DiffuseDepthSampler`. The output defaults to `veil:post`, which the active pipeline manager resolves back to the main target. Use separate input and output buffers. Pipeline-local targets can be named and ping-ponged, as in Veil’s shipped bloom pipeline. `PostProcessingManager.add(id)` and `remove(id)` control activation. Resolve with `getPipeline(id)`, then set uniforms with `getUniformSafe(name).setFloat(value)` before the pass. Omitting `renderStage` uses Veil’s pass after the world and first-person hand and before the GUI. [Post-processing docs and fog example](https://github.com/FoundryMC/Veil/wiki/PostProcessing) · [4.5.2 bloom example](https://github.com/FoundryMC/Veil/blob/845d0961c23460dcfba9a2892e2e12cdc1f3ec68/common/src/main/resources/assets/veil/pinwheel/post/core/bloom.json)
- **Dynamic lighting.** `renderer().getLightRenderer().addLight(new PointLightData())` returns a `LightRenderHandle<PointLightData>`. Set position, color, radius and brightness on `getLightData()`, call `markDirty()` after edits, and `free()` a valid handle when the effect ends. Add lights on the render thread. Point, area, spot and directional types are registered. Veil can defer the first visible light draw while it enables ALBEDO and NORMAL buffers. These lights affect client shading. [Project light lifecycle](src/main/java/com/intelligentevolution/client/vfx/emitter/LightEmitter.java)
- **Quasar particles.** Emitters under `assets/<namespace>/quasar/emitters/` support codec-driven spawn shapes, forces, render modules and trails. `renderer().getParticleManager().createEmitter(id)` can return null. Configure a valid emitter with `setPosition` or `setAttachedEntity` before `addParticleSystem(emitter)`, which spawns immediately. The project already batches its own particles and ribbons for blade anchors, solid-depth sampling and hit-stop. Veil also ships a separate Necromancer skeleton renderer and a screenshake manager. [Quasar docs and emitter example](https://github.com/FoundryMC/Veil/wiki/Quasar) · [Project Veil notes](docs/VEIL_NOTES.md)

**Example — distortion.** The project draws signed screen-space UV offsets into a zero-cleared `RGBA16F` target. This pipeline binds that target as a named sampler. The fragment shader clamps the displaced scene UV, and the manager activates the pass when distortion was drawn.

```json
{
  "stages": [{
    "type": "veil:blit",
    "shader": "intelligent_evolution:vfx/distortion_apply",
    "in": "minecraft:main",
    "clear": false
  }],
  "textures": {
    "DistortionSampler": {
      "type": "framebuffer",
      "name": "intelligent_evolution:vfx_distortion"
    }
  }
}
```

[Pipeline asset](src/main/resources/assets/intelligent_evolution/pinwheel/post/vfx_distortion.json) · [Compositing shader](src/main/resources/assets/intelligent_evolution/pinwheel/shaders/program/vfx/distortion_apply.fsh) · [Render scheduling](src/main/java/com/intelligentevolution/client/vfx/VfxManager.java)

## GeckoLib 4.9.6

- **Skeleton and layers.** Use `software.bernie.geckolib` with `GeoModel`, `GeoBone`, and `GeoReplacedEntityRenderer`. Models live in `assets/<namespace>/geo/` and clips in `animations/`. `AutoGlowingGeoLayer` draws a full-bright pass from a matching-size `_glowmask.png`. Use a Veil light if the sword should illuminate nearby surfaces. Tracked bones expose matrices through `GeoBone.setTrackingMatrices(true)` and `getWorldSpaceMatrix()` after rendering. The Sword’s existing `BladeFrames` gives effects its rendered root transform and supplies a fallback when a sample is stale. [GeckoLib 4 render layers](https://github.com/bernie-g/geckolib/wiki/Render-Layers-%28Geckolib4%29) · [Sword renderer](src/main/java/com/intelligentevolution/client/render/SwordFormRenderer.java) · [BladeFrames](src/main/java/com/intelligentevolution/client/render/BladeFrames.java)
- **Transitions and cues.** Supply the transition length in ticks to `AnimationController`, or change it with `transitionLength(int)`. Use `RawAnimation.begin().thenLoop(name)` or `thenPlay(name)`. Controllers can run concurrently over separate bones. Overlapping controllers can overwrite the same transforms, so use defined bone ownership. `triggerableAnim(name, clip)` registers a trigger and `GeoReplacedEntity.triggerAnim(entity, controllerName, animName)` can send it to tracking clients when called server-side. Sound, particle and custom instruction handlers are available for cosmetic keyframes. [GeckoLib 4 controller guide](https://github.com/bernie-g/geckolib/wiki/The-Animation-Controller-%28Geckolib4%29) · [Server-triggered example](https://github.com/bernie-g/geckolib/wiki/Triggerable-Animations-%28Geckolib4%29)

**Example — Sword idle.** Keep the clip cached and register the controller once. The replacement renderer keys the shared animatable’s state by player entity ID. The project blends hover, flight and attack separately with quaternion slerp in `SwordFormRenderer`.

```java
// Inside SwordAnimatable.registerControllers, with IDLE defined once as a RawAnimation.
controllers.add(new AnimationController<>(this, "main", 4,
        state -> state.setAndContinue(IDLE)));
```

[Existing controller](src/main/java/com/intelligentevolution/client/render/SwordAnimatable.java) · [Sword model](src/main/resources/assets/intelligent_evolution/geo/entity/sword_stage1.geo.json) · [Idle clip](src/main/resources/assets/intelligent_evolution/animations/entity/sword_stage1.animation.json)

## Player Animation Library 1.1.6+mc.1.21.1

- **Player rig.** Register a per-player layer with `PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(id, priority, factory)` inside `FMLClientSetupEvent.enqueueWork`. Retrieve it with `PlayerAnimationAccess.getPlayerAnimationLayer(player, id)`. Higher-priority layers can override channels they animate. `PlayerAnimResources` loads clips under `assets/<namespace>/player_animations/`. The animation key inside the JSON determines the ID path. The current dev layer uses priority 1000 and the `dev_arm_raise` clip. [PAL play guide](https://docs.zigythebird.com/pal/gettingstarted/how_to_play_animations/) · [Project client setup](src/main/java/com/intelligentevolution/client/IEClient.java) · [Dev layer and trigger](src/main/java/com/intelligentevolution/client/dev/DevSmokeTests.java)
- **Blending and attachment.** `PlayerAnimationController.triggerAnimation(id)` and `replaceAnimationWithFade(fade, id)` return a success flag. The core provides easing, mirroring, speed modifiers and cosmetic keyframe handlers. The 1.1.6 source and shipped `custom_pivot_test.json` demonstrate extra pivots. For an active hand bone, `getBoneWorldPositionPoseStack("right_item", partialTick, cameraPos)` returns a nullable pose with camera-relative translation when the camera position is supplied. Sample the evaluated pose and use one coordinate space for both trail endpoints. [Shipped pivot example](https://github.com/PlayerAnimationLibrary/PlayerAnimationLibrary/blob/10e019f89fa25d0cd6f50fb8768586a969106911/minecraft/common/src/main/resources/assets/player_animation_library/player_animations/custom_pivot_test.json) · [Project PAL clip](src/main/resources/assets/intelligent_evolution/player_animations/dev_arm_raise.json)
- **Perspective and networking.** `setFirstPersonMode(FirstPersonMode.THIRD_PERSON_MODEL)` and `setFirstPersonConfiguration(...)` expose hand, item and armor visibility controls. Verify first-person, slim and standard skins, and both hands in game. PAL playback is local to the client that calls it. `DevAnimPlayPayload` demonstrates sending a visual cue to the other observing clients. [PAL first-person guide](https://docs.zigythebird.com/pal/features/first_person/) · [Project client payload handler](src/main/java/com/intelligentevolution/client/network/ClientPayloadHandler.java)

**Example — fade to the existing test clip.** Inside a client handler, with the player and registered layer ID available, use PAL core’s `AbstractFadeModifier` and `EasingType`.

```java
if (PlayerAnimationAccess.getPlayerAnimationLayer(player, layerId)
        instanceof PlayerAnimationController controller) {
    controller.replaceAnimationWithFade(
            AbstractFadeModifier.standardFadeIn(5, EasingType.EASE_IN_OUT_SINE),
            ResourceLocation.fromNamespaceAndPath("intelligent_evolution", "dev_arm_raise"));
}
```

## NeoForge 21.1.268 and existing effect patterns

| Task | Verified hook or project example |
|---|---|
| Stage a custom world draw | `RenderLevelStageEvent` on the game bus exposes camera, matrices, frustum and a `DeltaTracker` from `getPartialTick()`. `VfxManager` copies solid depth at `AFTER_BLOCK_ENTITIES` and flushes custom batches at `AFTER_PARTICLES`. This stage can target a separate buffer in Fabulous mode. [Render stage source](https://github.com/neoforged/NeoForge/blob/2ffbdab6d4ef41bce895fbeb14cca0795af239f0/src/main/java/net/neoforged/neoforge/client/event/RenderLevelStageEvent.java) · [Project draw loop](src/main/java/com/intelligentevolution/client/vfx/VfxManager.java) |
| Register a vanilla shader or particle | On the client mod bus, `RegisterShadersEvent.registerShader(instance, onLoaded)` registers a vanilla `ShaderInstance`. `RegisterParticleProvidersEvent.registerSpriteSet(type, provider)` pairs with `assets/<namespace>/particles/<id>.json` and the particle atlas. Use `registerSpecial` for providers that supply their own texture setup. [Pinned shader example](https://github.com/neoforged/NeoForge/blob/2ffbdab6d4ef41bce895fbeb14cca0795af239f0/tests/src/main/java/net/neoforged/neoforge/oldtest/client/rendering/ShaderResourcesTest.java) · [NeoForge particle example](https://docs.neoforged.net/docs/1.21.1/resources/client/particles/) |
| Draw a procedural slash or trail | `AbilityVfx` builds an Air Slash from `Meshes.crescent` and `MeshEmitter` layers for the body, core and optional distortion, then adds directional billboards. `SwordTrails` uses `RibbonEmitter` samples and tapered layers. Effects use local +Z forward. The Sword model points along local −Z. Convert endpoints at the attachment boundary. [AbilityVfx](src/main/java/com/intelligentevolution/client/vfx/AbilityVfx.java) · [SwordTrails](src/main/java/com/intelligentevolution/client/vfx/SwordTrails.java) |
| Draw a confirmed-hit frame | `HitConfirmedPayload` reaches `HitFeedback` and an arbiter selects an eligible impact. `ImpactFrame` rerenders the attacker and target at `AFTER_ENTITIES` into an `RGBA8` silhouette mask, flushes it, rebinds the main target, and composites the mask with scene depth via `impact_monochrome`. `HitStop` alters visual clocks only. [HitFeedback](src/main/java/com/intelligentevolution/client/fx/HitFeedback.java) · [ImpactFrame](src/main/java/com/intelligentevolution/client/fx/ImpactFrame.java) · [Shader](src/main/resources/assets/intelligent_evolution/pinwheel/shaders/program/impact/monochrome.fsh) |
| Adjust view and sync feedback | `ViewportEvent.ComputeCameraAngles` adjusts yaw, pitch and roll. `ComputeFov` can fire for both world and hand, so advance spring state outside that callback. Send visual cues through registered clientbound payloads. Treat animation keyframes as presentation cues and keep hit confirmation server-authoritative. [CameraEffects](src/main/java/com/intelligentevolution/client/fx/CameraEffects.java) · [NeoForge payload guide](https://docs.neoforged.net/docs/1.21.1/networking/payload/) |

### Constraints for future Resonance effects

- Use anticipation, blade motion, confirmed contact and recovery as separate cues. For an animated handoff, the PAL hand pose and the Sword’s `BladeFrames` can supply visual anchors for a ribbon. A pressure wave can reuse the existing ring mesh and a brief distortion pass. These are implementation patterns for the supplied concepts.
- Preserve `VfxQuality` limits and `IEClientConfig` controls for impact intensity, reduced flashing, shake, FOV and distortion. Keep the main silhouette readable with distortion and lights disabled. [Quality tiers](src/main/java/com/intelligentevolution/client/vfx/VfxQuality.java) · [Visual settings](src/main/java/com/intelligentevolution/config/IEClientConfig.java)
- Expect effects using the solid-depth copy to draw over glass and water without their tint. `NO_DEPTH_TEST` alone leaves existing GL depth-test state intact on this version. The project’s VFX material explicitly disables hardware depth testing before its shader samples `SolidDepth`. Shaderpack interoperability remains unverified. [Material state](src/main/java/com/intelligentevolution/client/vfx/VfxMaterial.java) · [Recorded rendering limitations](DEVELOPMENT_PROGRESS.md)

### Verification boundary

Both Java snippets compiled with Java 21 against the pinned binaries, alongside API checks for light handles, Quasar, PAL bone access and NeoForge render events. The JSON example matches the checked-in pipeline. Advanced VFX Development and the installed VFX skills informed the motion, layering and review guidance.

The project’s [development log](DEVELOPMENT_PROGRESS.md) records earlier client captures and GameTests. This pass used source inspection and isolated compilation. For an in-game visual pass, check pose and contact timing, first- and third-person views, observer playback, resource reload and resize, transparent surfaces, reduced-effects settings and overlapping effects.
