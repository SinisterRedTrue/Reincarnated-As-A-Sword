# Veil 4.5.2 — verified API notes

Everything here was read from the Veil 4.5.2 sources jar (`veil-neoforge-1.21.1-4.5.2-sources.jar` and `veil-common-1.21.1-4.5.2-sources.jar`), not guessed. If you upgrade Veil, re-check these.

## Resource layout (`assets/<ns>/pinwheel/…`)
| Folder | Contents | Id derived as |
|--------|----------|---------------|
| `shaders/program/<path>.json` | `{"vertex": "<ns>:<path>", "fragment": "<ns>:<path>"}` | `<ns>:<path>` |
| `shaders/program/<path>.vsh/.fsh` | GLSL, **no `#version` line** (Veil prepends it). `#include veil:<name>` pulls from `pinwheel/shaders/include/` | |
| `post/<path>.json` | Post pipeline (see below) | `<ns>:<path>` |
| `framebuffers/<path>.json` | Framebuffer definition | `<ns>:<path>` |
| `rendertypes/<path>.json` | JSON render types (not used yet) | |

## Post pipelines
- Manager: `VeilRenderSystem.renderer().getPostProcessingManager()`; `add(id)`, `add(priority, id)`, `remove(id)`, `isActive(id)`, `getPipeline(id)`.
- JSON (`CompositePostPipeline` codec): `stages` (list), optional `textures` (map name → source), `framebuffers` (pipeline-local FBOs), `renderStage` (when to run; omit to run with the default end-of-level pass), `dynamicBuffers`, `priority` (default 1000).
- Stage `veil:blit`: `shader`, `in` (framebuffer bound as `DiffuseSampler0..7` + `DiffuseDepthSampler`), optional `out`, `clear`. With no `out`, the result goes to Veil's post buffer and is resolved back to `minecraft:main`.
- Texture source `{"type": "framebuffer", "name": "<fbo id>", "sampler": 0}` binds another framebuffer's colour attachment under the given uniform name.
- Built-in vertex shader `veil:blit_screen` provides `in vec2 texCoord`.
- Uniforms from Java: `pipeline.getUniformSafe("Name").setFloat(v)` / `setVector(...)` / `setInt(...)` (`ShaderUniformAccess`). On a composite pipeline this forwards to every stage.

## Framebuffers
- Short form JSON: `{"depth": false, "autoClear": true, "format": "RGBA8"}`; optional `width`/`height` are Molang (`q.screen_width / 2.0`). Default size = screen.
- Lookup: `VeilRenderSystem.renderer().getFramebufferManager().getFramebuffer(id)` → `AdvancedFbo` (nullable until loaded).
- Built-ins in `VeilFramebuffers`: `minecraft:main`, `veil:post`, `veil:bloom`, `veil:light`, `veil:first_person`, plus vanilla transparency targets.

## Rendering into a custom framebuffer (impact-frame mask)
- `VeilRenderBridge.outputState(ResourceLocation fbo)` → a `RenderStateShard.OutputStateShard` that binds the Veil FBO. `VeilRenderBridge.shaderState(ResourceLocation program)` → shader shard for a Veil program.
- Combine in a vanilla `RenderType.create(...)` (public in 1.21.1). See `client/render/IERenderTypes.SILHOUETTE_MASK`.
- Vertex attribute locations follow the vertex format element order. `NEW_ENTITY`: Position 0, Color 1, UV0 2, UV1 3, UV2 4, Normal 5. `ModelViewMat` / `ProjMat` uniforms are supplied.
- Technique used in P0: render the target entity through a `MultiBufferSource` that redirects every `NEW_ENTITY` render type to the silhouette type (other formats dropped), then `endBatch` and rebind the main target.

## Dynamic lights
- `VeilRenderSystem.renderer().getLightRenderer().addLight(new PointLightData().setPosition(..).setColor(..).setRadius(..).setBrightness(..))` → `LightRenderHandle<PointLightData>`.
- Handle: `getLightData()`, `markDirty()` (after mutating data), `isValid()`, `free()` (remove).
- Lighting auto-enables Veil's ALBEDO + NORMAL dynamic buffers the first frame a light is visible.

## Shader programs and samplers (verified in P7)
- `#include <ns>:<name>` resolves to `assets/<ns>/pinwheel/shaders/include/<name>.glsl`, so includes work in our own namespace (`#include intelligent_evolution:vfx_common`).
- Attribute types matter: `NEW_ENTITY`'s UV1/UV2 are shorts → declare them `in ivec2` with explicit `layout(location = N)`.
- Lookup: `VeilRenderSystem.renderer().getShaderManager().getShader(id)` → `ShaderProgram` (nullable until compiled).
- Extra textures by name: `program.setTexture("Name", GL11.GL_TEXTURE_2D, textureId)` (`TextureUniformAccess`). The program keeps the binding and rebinds it every time it is applied (`bindSamplers`), so set it once per frame. **Do not use `RenderSystem.setShaderTexture(N)` for extra textures**: vanilla render-state shards (lightmap off/on, texture states) overwrite numbered slots between our set and the draw.
- `framebuffers/*.json` accepts `"format": "RGBA16F"` (signed float offsets survive); `"autoClear": true` clears colour to 0 each frame.
- `PostProcessingManager.add(id)` / `remove(id)` per frame is cheap; we add the distortion pipeline only on frames that drew distortion.

## Vanilla gotcha: `RenderStateShard.NO_DEPTH_TEST` does not disable depth testing
`DepthTestStateShard` does nothing at all for GL_ALWAYS (it only enables the test for other functions). Whatever the previous render type left enabled stays enabled, so "no depth test" render types are still hidden by water/glass drawn earlier. VFX materials add a `LayeringStateShard` that calls `RenderSystem.disableDepthTest()` / `enableDepthTest()` (see `VfxMaterial.States`).

## Other systems worth using later
- **Quasar** (`foundry.veil.api.quasar`): data-driven particle emitters with modules and trails. Not used in P7: our effects need code-driven anchors (blade samples, moving ends), hit-stop-frozen clocks and a shared depth copy, which were simpler in our own emitters.
- **Screenshake** (`foundry.veil.api.screenshake`): evaluate against our own spring-based camera in P8.
- **Necromancer** (`foundry.veil.api.client.necromancer`): Veil's skeletal animation; not needed (GeckoLib covers it).

## When post pipelines run (verified in P8)
- `PipelineGameRendererMixin` runs `VeilRenderSystem.renderPost(null)` right after `LevelRenderer.doEntityOutline()` in `GameRenderer.render`: after the world (and first-person hand), **before the GUI**. Pipelines without `renderStage` therefore never touch the HUD (confirmed in the P8 capture screenshots).
- A `veil:blit` stage with `"in": "minecraft:main"` gets the main depth as `DiffuseDepthSampler` (used by the impact frame for depth ink and to detect the sky at depth 1.0).
- Uniforms: `getPipeline(id)` after `add(id)`, then `getUniformSafe(name).setFloat/setVector(x, y)` every frame before the post pass (we set them at `AFTER_ENTITIES`).

## NeoForge camera hooks (verified in P8)
- `ViewportEvent.ComputeCameraAngles`: `getYaw/setYaw`, `getPitch/setPitch`, `getRoll/setRoll`; fires once per rendered frame, after the camera is set up. Changing it turns the view only, not the player's aim.
- `ViewportEvent.ComputeFov`: `getFOV/setFOV` (double); may fire more than once per frame (level and hand), so do not advance state in it.
- `Camera.getLeftVector()` is the true left (`LEFT = (-1,0,0)` rotated by `rotationYXZ(π - yaw, -pitch, -roll)`).

## Open questions
- Iris/Oculus: Veil ships Iris hooks, but our post effects are untested with shaderpacks.
