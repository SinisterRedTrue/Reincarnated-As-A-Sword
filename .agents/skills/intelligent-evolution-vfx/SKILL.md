---
name: intelligent-evolution-vfx
description: Plan, implement, or review sword combat effects, particles, shaders, and animation timing for Intelligent Evolution on NeoForge and Veil.
---

# Intelligent Evolution VFX

- Read the relevant sections of `docs/VEIL_NOTES.md` and inspect the existing client renderer, VFX event handlers, and assets before choosing an implementation. Treat examples for other loaders, Minecraft versions, or engines as design references and check API compatibility against the pinned dependencies.
- For an attack effect, identify the windup, active hit window, impact confirmation, and recovery from the existing combat code. Align the animation and trail with these phases. Keep input feedback responsive and reserve confirmed-hit accents for the server event.
- Design effects in layers. Establish the silhouette and timing with a simple trail or particle pass, then add glow, lighting, or a post effect where each pass improves readability. Check the effect at normal gameplay distance and against both bright and dark backgrounds.
- Before adding a shader pass, document its input textures, render stage, blend and depth behavior, resource lifetime, and expected overdraw. Keep cosmetic simulation on the client and reuse existing synchronization and cancellation paths.
- Verify first- and third-person views and, when available, a second client observing the effect. Check rapid repetition, overlapping effects, cancellation, and cleanup. Record which checks were performed in game and which were only inspected.

## Design references

- [Roxio-sketch Minecraft Agent Skills](https://github.com/Roxio-sketch/minecraft-agent-skills) for Minecraft shader workbench and rendering validation ideas.
- [TheAstrayDev rig-motion-skill](https://github.com/TheAstrayDev/rig-motion-skill) for rigging workflow, animation timing, and coordinated effect cues.
