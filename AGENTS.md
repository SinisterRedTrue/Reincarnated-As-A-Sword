# Intelligent Evolution development

## Runtime architecture

- Keep Minecraft 1.21.1 on NeoForge and retain the compatible Veil, GeckoLib, and Player Animation Library versions in `gradle.properties`. Change a dependency only with a documented compatibility check, a Gradle build, and the relevant runtime test.
- Use Veil for shaders, framebuffers, dynamic lighting, distortion, and post-processing. Route major confirmed hits, perfect parries, clashes, crystal fractures, and Resonance events through the shared Impact Frame Library and its accessibility settings.
- Use GeckoLib for animated Sword evolution models, magical objects, equipment, and model-space attachment points. Use Player Animation Library for full-body Wielder clips and their transitions.
- Compose effects in the existing Intelligent Evolution VFX engine. Reuse its timelines, procedural meshes, ribbons, emitters, particles, and synchronized events. Keep visual code on the client and validate combat, resources, progression, and confirmed hit events on the server.

## VFX and combat workflow

- Read the relevant Advanced VFX Development, Intelligent Evolution VFX, RNG-VFX, Effekseer VFX, VFX Review, procedural asset, and rig motion skill instructions when available. Skills are development references. The runtime dependencies are declared in Gradle and the mod metadata.
- Verify API examples against the pinned source artifacts and local integrations. Start from the contacts, motion paths, effect timing, and silhouettes. Review the final composition at normal speed and in slow motion.
- Maintain one model-space blade convention across hit volumes, rendering, ribbons, and stage models. Exercise independent and held attacks, including another client's view when applicable.
- In the checked-in Sword models, local −Z points from the guard to the tip, ±Y are the face normals, and ±X reach the edges. Read the stage-specific `fx_edge_mid_l`, `fx_edge_mid_r`, `fx_tip`, and `fx_core` markers when changing a mesh or animation. Use the same contact tangent in geometry, rendering, and the debug view.
- Add impact profiles to the synced `impact_frame` datapack registry and use the shared Veil compositor. Confirm gameplay cues on the server. Keep shader uniforms, profile bounds, reduced flashing, and reduced camera motion working together.
- Keep debug actions permission-gated. Test progression and combat under their normal survival constraints as well as in development.
- Build, run the relevant GameTests, and inspect actual Minecraft captures before declaring a rendering or animation change complete. Record the setup, results, and remaining gaps in `DEVELOPMENT_PROGRESS.md`.
- Use `runCombatLabCapture` to capture a separate test world, including the 1/10/25/50 crystal benchmark at both quality levels. Use the loopback Wielder/Sword capture for gameplay and rendering changes that cross a client connection.
