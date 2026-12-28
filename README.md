# TVA Tech from Loki

Steal the TVA's gadgets, open glowing doors through time, and boss around a cartoon clock.
TVA Tech is a Minecraft mod that brings the technology of Marvel's *Loki* series into survival.

**Download:** [CurseForge](https://www.curseforge.com/minecraft/mc-mods/tva-tech-from-loki)

## What's in it

- **TemPad:** save places as marks and open a door to any of them, at the day and hour you choose.
- **Portals:** animated doors with your own color, animation and speed.
- **Miss Minutes:** start a chat message with `mm` to talk to her. She knows every crafting recipe in your game. `mm brain` adds an optional AI that runs on your own PC (a smart one or a small one for weak PCs).
- **The TVA and variant hunts:** a whole building with people in it. Take a case from Mobius, catch the variant, bring it to court and give the verdict.
- **TVA career:** a badge with daily missions, a hired partner on hunts, and an office of your own.
- **Nexus events:** jump around time too much and a red branch grows. Mend it, or the Minutemen come for you.
- **The Citadel at the End of Time:** charm Alioth, meet He Who Remains, and choose between two endings.
- **Time sickness:** too many trips can make you slip through time, or turn you into noodles. Three water bottles cure it.
- **More gadgets:** Mobius Mobile, Time Stick, Time Collar, Reset Charge, Variant Scanner, Arc Reactor.

## Versions

| Minecraft | Loader | Source | JDK to build |
|---|---|---|---|
| 26.3 | Forge | `src` | 25 |
| 26.3 | Fabric | `ports/26.3-fabric` | 25 |
| 1.21.1 | NeoForge | `ports/1.21.1-neoforge` | 25 |
| 1.21.1 | Fabric | `ports/1.21.1-fabric` | 21 |
| 1.21 | Fabric | `ports/1.21-fabric` | 21 |
| 1.21.1 | Forge | `ports/1.21.1-forge` | 21 |
| 1.20.1 | Forge | `ports/1.20.1-forge` | 21, plus a Java 17 (see below) |

The other folders in `ports` are old or unfinished and are not released.
The Fabric versions need Fabric API. The server and every player need the same version of the mod.

## Building

Use Windows, a folder path with only plain English letters, and set `JAVA_HOME` to the JDK in the table.

- 1.20.1 and 1.21.1 Forge, from their folders: `gradlew build -x test`. 1.20.1 also needs a Java 17 that Gradle can find: add `-Porg.gradle.java.installations.paths=<path to Java 17>`.
- 26.3 Forge, from the main folder: `powershell -ExecutionPolicy Bypass -File build.ps1 build`
- Fabric, from its port folder: `.\gradlew.bat remapJar`
- NeoForge, from its port folder: `.\gradlew.bat build -x test`

Do not run `build.ps1 clean` if you keep finished jars in `build`: it deletes that whole folder.

## More

- [Changelog](CHANGELOG.txt)
- [The old 2.1.0 readme](docs/readme-2.1.0.md), with more detail but partly out of date

This mod was made fully by AI. It is an unofficial fan project, not affiliated with Marvel or Disney.
