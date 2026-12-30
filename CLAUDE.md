# TVA Tech: notes for Claude

Minecraft mod based on the *Loki* series. Source is public here; players download it from
[CurseForge](https://www.curseforge.com/minecraft/mc-mods/tva-tech-from-loki).

This file was rebuilt from an old chat and the code. Points marked **(from chat)** can't be checked from this repo.

## Ground rules

- **Ask before publishing.** Get a clear yes before uploading to CurseForge or changing its page.
  Also ask before pushing, unless the current request already says to push.
- This repo is **public**. Never commit tokens, emails, chat logs, personal paths or finished jars.
- Keep replies short, simple and friendly. Jokes welcome.
- Say plainly which versions were run in the game and which were only built.

## Phone and laptop

- The owner works from a phone (cloud chat) and a laptop. `main` is where they meet.
- The laptop's `update-tva.bat` (kept outside this repo) pulls `main`, builds 1.21.1 NeoForge and installs the jar in
  the owner's modpack. So whatever reaches `main` ends up in their game: ask first, and never push a broken build.
- It uses `git pull --ff-only`, so laptop commits must be pushed (ask first) or the next update can fail.

## Active versions

All five share one `mod_version` and are released together.

| Minecraft | Loader | Source | JDK | Release jar |
|---|---|---|---|---|
| 26.3 | Forge (main) | `src` | 25 | `TVA_tech_26.3_<v>.jar` |
| 26.3 | Fabric | `ports/26.3-fabric` | 25 | `TVA_tech_26.3_fabric-<v>.jar` |
| 1.21.1 | NeoForge | `ports/1.21.1-neoforge` | 25 | `TVA_tech_1.21.1_neoforge-<v>.jar` |
| 1.21.1 | Fabric | `ports/1.21.1-fabric` | 21 | `TVA_tech_1.21.1_fabric-<v>.jar` |
| 1.21 | Fabric | `ports/1.21-fabric` | 21 | `TVA_tech_1.21_fabric-<v>.jar` |
| 1.21.1 | Forge | `ports/1.21.1-forge` | 21 | `TVA_tech_1.21.1_forge-<v>.jar` |
| 1.20.1 | Forge | `ports/1.20.1-forge` | 21 + a Java 17 | `TVA_tech_1.20.1_forge-<v>.jar` |

`ports/1.20.1-fabric` is a frozen private port: leave it alone. The 1.21 Forge folder has no code.

A change normally goes into all seven. `Tools/sync-ports.ps1` copies 26.3 Forge to 26.3 Fabric and
1.21.1 Fabric to 1.21 Fabric (try `-DryRun` first). It lists loader-specific files that need a manual merge.
1.21.1 NeoForge is always ported by hand.

## Release checklist

1. **Code:** make the change in all five versions.
2. **Version:** set the same `mod_version` in the root `gradle.properties` and the four active port ones.
   Fix = patch, new feature = minor, huge update = major.
3. **Changelog:** add the version at the top of `CHANGELOG.txt`. Copy it to the five `build/libs` version folders too **(from chat)**.
4. **Build** on Windows, in a path with only plain English letters, with `JAVA_HOME` set to the JDK above:
   - 26.3 Forge, from the root: `powershell -ExecutionPolicy Bypass -File build.ps1 build`
   - Fabric, from its port folder: `.\gradlew.bat remapJar`
   - NeoForge, from its port folder: `.\gradlew.bat build -x test`
5. **Test:** launch with `-Dtva.selftest=true` and look for PASS/FAIL lines in the log (4.1.1 had 88 checks).
   Use a clean world, since leftovers cause false failures. Run at least 1.21.1 NeoForge, 1.21.1 Fabric and 26.3 Forge,
   and look at real gameplay, not only previews.
6. **Collect jars** in `build/libs/<version> <loader>/`. Keep the old ones. Check each jar opens and has the right version inside.
7. **Show the user** what changed, what was tested and the release notes. Ask to publish.
8. **Upload** the five jars to CurseForge after a yes (below).
9. **Commit** the source, then push if approved.

**Never run `build.ps1 clean`** where finished jars are kept: it deletes the whole `build` folder.

### Release notes

The same text goes on every file. Cover everything since the last *uploaded* version. Leave out bugs players never had.

```
4.1.1
[added] ...
[changed] ...
[fixed] ...
```

If the network protocol changed, add: `[changed] Servers and players both need <version>.`

### CurseForge upload by API (works from the cloud, used for 5.2.0)

- `POST https://minecraft.curseforge.com/api/projects/1752169/upload-file`, multipart: `metadata` (JSON) and `file` (the jar).
- The token is a network secret on the owner's cloud environment (header `X-Api-Token`), added by the proxy. Never ask for it in chat.
- Metadata: `changelog`, `changelogType` "html" with `<br>` between lines, `displayName` = the jar name, `releaseType` "release",
  `gameVersions` = [Minecraft, loader, 9638 Client, 9639 Server].
- Ids: 26.3 = 17045, 1.21.1 = 11779, 1.21 = 11457, 1.20.1 = 9990. Forge 7498, Fabric 7499, NeoForge 10150. Look up new ones at `/api/game/versions`.
- The 26.3 Forge build makes `tvatech-<v>.jar`: rename it to the release name first.
- The API cannot read comments, edit the page or show files back. Upload one by one and stop on any error, so nothing goes up twice.

### CurseForge upload by browser (from chat)

- Needs a browser where the user has signed in. Never ask for or type the password.
- The older site (`legacy.curseforge.com`) has the upload form that worked.
- For each file: type **Release**, environment **Client and Server**, the one matching loader, the one matching Minecraft version, then the notes.
- The file field disappears once the jar is attached. Check the attached name and wait for the upload to finish before submitting.
- New files can take a moment to appear in the list. Check before resubmitting, to avoid duplicates.
- Afterwards, check that the notes saved on all five. Files go public by themselves after review.
- To pull a file back, archive it.
- Project page: one photo upload per minute. Deleting photos is permanent, so ask first. **No photos of the TVA building.**

## Things that already went wrong

- **Sickness and slips are different chances** (`system/TimeGlitch.java`). Getting time-sick is *rare*: 5-9% per trip
  (`sicknessChance`). Once sick, random slips are *common*: 41-70% every 2-6 minutes (`chance`). Don't swap them.
- Three water bottles cure sickness, not one.
- "You don't feel right..." shows only to the player, when they *become* sick, not when they slip.
- Portals once teleported themselves away. Test with a real door as well as `/tva portal preview`.
- Pruned players must return to their respawn point.
- Miss Minutes must reply *after* the player's message (`system/ReplyQueue.java`).
- Her AI is optional: download only after the player agrees, and it must stay usable on weak PCs.
- She once answered "how do i craft a netherite sword" with a fixed note about ancient debris. Crafting questions now go to the real recipes
  (`MinutesRecipes`, with `RecipeLook` per Minecraft version) before the notes in `MinutesPersona`.

## Known gaps

- 26.3 Fabric cannot use `runClient` (mapping mismatch), but the packaged jar runs in a real Fabric 26.3 game. It needs `-XX:StackShadowPages=32`, or the game can crash without a word.
- Not tested: a real multiplayer server, shaders, big modpacks.
- Doors are instant: only `/tva hop` and other jumps without a door play the `TemporalTravelFX` animation.
- Doors move people with `TimeTravel.hopTo`, never `hop`: `hop` reads the item in hand.
- `onGround` turns true one tick before the fall damage. Check `fallDistance` too before ending fall protection.
- Test multiplayer with two real clients. Doors, collars, cells and Miss Minutes all had bugs a single player never sees.
- A cloud session can build all seven (`./gradlew`, JDK 21 or 25 as in the table, plus a 17 for 1.20.1 Forge) and run the self-tests with
  `runServer`. Two NeoForge clients under `xvfb-run` work too. Pass `-Dtva.selftest=true` through `JAVA_TOOL_OPTIONS`; 26.3 Forge sets it itself.
- On a 1.21.1 Forge dedicated server, two self-tests about the TemPad recipe fail: the item name reads "Tempad" there.

## Status

6.0.4 is the last version uploaded to CurseForge (2026-12-30, all seven files). Of 6.0.3 only 26.3 Forge was uploaded.
7.0.0 (the big update) is written and built but not uploaded to CurseForge yet.
- `system/LoomRoom`: the TVA's own Loom and O.B.'s workshop, an annex added next to the standing building (no new `EDITION`). Its state is one block walled in under the Loom (`MARK`: gold = fine, crying obsidian = broken, emerald = tree). Worlds from before 4.3.0 have solid rock there: never turn it into drops.
- `NexusEvents.HEIST` is the chase after the Loom. `system/GodLoki` is the finale and its powers, `system/Council` the Kangs and the desk at the Citadel, `system/Workshop` O.B.'s upgrades (saved on the player as `tva_up_*`), `system/Guide` the step list (Miss Minutes, or `/tvacase guide`).
- `LoomEntity` load: 1000 and up is the giant Loom, 2000 and up the tree. Both are drawn in `LoomGeometry`.
Servers (6.0.4): `Timeline.rewinds` decides whether a trip changes the world. On a dedicated server, or with two or more players, it only moves the clock unless `multiplayerRewind` is on; the user decided this on 2026-12-30.
Timeline (6.0.3): `system/Timeline` copies the chunks around players and compares them every two seconds, so no loader events are needed. Records are filed under `Timeline.hour` (the hour the world shows), never under the clock. Move the clock only through `WorldTime`, which rebuilds the world; a clock that goes back any other way shifts the records instead. Chunks that were not loaded during a jump are `stale` until they load. Call `Timeline.arriveAt` before looking for a landing spot. Random clock nudges must stay forward only.
`BranchGeometry` (6.0.2) is identical in all seven versions and is drawn twice: the glow without depth, then the strands with depth. Both halves of a strip must be wound the same way round, because 26.3 shades the back of a face darker.

### 6.0.0

- `system/NexusEvents` runs a branch, the arrest and the trial from numbers saved on the player (`tva_nexus*`). `note` is called for every time jump; the branch itself (`BranchEntity`) is a prop, never saved.
- `system/Career` is the badge: missions (per real day), partner, office. `TvaOffices` builds offices in the void north of the TVA and never touches them again; old worlds have rock there, so an office is carved out first.
- `system/Citadel` is the offer and the fight, `CitadelLand` the castle (middle of the Void dimension, Y 140). One ending per player (`tva_ending`). Nobody dies in that fight: every hit goes through `Citadel.hit`.
- All of these screens are pages of `CaseFileScreen` (0 desk, 1 court, 2 own trial, 3 badge, 4 the offer) and their buttons are `/tvacase` commands.
