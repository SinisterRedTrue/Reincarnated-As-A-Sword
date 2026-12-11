# Dependencies

Verified 2026-12-10 against the live Maven repositories. All are required on **both** client and server.

| Library | Mod id | Coordinates | Version | Repository | Licence |
|---------|--------|-------------|---------|------------|---------|
| NeoForge | `neoforge` | `net.neoforged:neoforge` | 21.1.268 | https://maven.neoforged.net/releases/ | LGPL-2.1 |
| GeckoLib | `geckolib` | `software.bernie.geckolib:geckolib-neoforge-1.21.1` | 4.9.6 (needs NeoForge ≥ 21.1.150) | https://dl.cloudsmith.io/public/geckolib3/geckolib/maven/ | MIT |
| Veil | `veil` | `foundry.veil:veil-neoforge-1.21.1` | 4.5.2 (needs NeoForge ≥ 21.1.1, MC 1.21.1–1.21.3) | https://maven.blamejared.com/ | LGPL-3.0 (see `LICENSE_Veil` in the jar) |
| Player Animation Library | `player_animation_library` | `com.zigythebird.playeranim:PlayerAnimationLibNeo` | 1.1.6+mc.1.21.1 | https://repo.redlance.org/public | MIT |

Transitive (pulled automatically): `gg.moonflower:molang-compiler:3.1.1.19`, `io.github.ocelot:glsl-processor:0.2.3` (Veil); `com.zigythebird:mochafloats:4.1.0`, `PlayerAnimationLibCore` (PAL).

## Build notes
- **PAL exclusions:** PAL's core declares newer gson / slf4j / fastutil / netty than Minecraft's strictly pinned versions, which fails runtime classpath resolution. `build.gradle` excludes those groups from PAL; Minecraft supplies them.
- **Configuration cache is off** (`gradle.properties`): ModDevGradle 2.0.150 run tasks can't be serialised into Gradle 9's configuration cache.
- **JDK:** Temurin 21.0.13 installed portably at `%USERPROFILE%\.jdks\jdk-21.0.13.1+2`; user `JAVA_HOME` points there. Open a new terminal after install so `JAVA_HOME` is picked up.

## Veil compatibility caveats
Veil declares optional integration with Sodium/Embeddium/Rubidium/Celeritas and has Iris hooks. Shaderpacks (Iris/Oculus) are **unsupported** in the prototype; see `docs/VEIL_NOTES.md`.
