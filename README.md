# Smart Mobs

Server-side Fabric mod for Minecraft 26.3 that makes vanilla mob behaviour more deliberate: mobs remember who hurt them, call for help, break off when badly hurt, gather before attacking, and coordinate around leaders. The target is vanilla plus: behaviour a player can read and predict.

## What it is and is not

It is:

- a server-side mod for dedicated servers and single-player/LAN worlds; players joining a modded dedicated server need no client mod.
- small changes to how vanilla mobs choose targets, move and react, configured per mechanic.
- behaviour only, with two documented exceptions: the game's own leader zombie is made more often in older worlds (rule 1), and the creeper breaching mechanic destroys blocks.

It is not:

- a combat overhaul, client mod or content mod. It does not change mob stats or grant new abilities, and adds no blocks, items, mobs or dimensions.

## Balance intent

Difficulty combines the place a mob is in (daylight surface, caves and night, the Nether, the End and late game) with the age of the world in game days, plus an age step after stage 4, into one pressure level from 1 to 4. A new world on the daylight surface is level 1 and close to vanilla; harder places and older worlds unlock stronger steps and numbers. The rules every mechanic follows are in [`docs/DESIGN-PRINCIPLES.md`](docs/DESIGN-PRINCIPLES.md).

## Current state

Pre-release version 0.0.1; no git tag, release or Modrinth project yet. All 25 graded mechanics are implemented except **Parents defend young**, which is not planned; leaders, alarm sounds and leader commands are additional features. Threat assessment, keeping distance, advancing under cover, hide and ambush and dodging projectiles are off by default; mobbing: breaching obstacles is on by default (owner's request; destroys blocks and respects `mobGriefing`); every other feature is on by default. Decision chances roll once per start opportunity and retry after `general.decisionRetryTicks` (60). Nothing has been playtested by a human: validation is about 1320 unit tests, 131 headless-server game tests and GitHub CI. See [`docs/BEHAVIOUR.md`](docs/BEHAVIOUR.md) for what each mob does.

## Requirements

- Java 25 (Temurin 25 was used; any JDK 25 should work).
- No Gradle installation: the Gradle wrapper downloads the pinned version.
- Network access to `maven.fabricmc.net` and `repo1.maven.org` for the first build.
- In this workspace, run `source .tools/env.sh` once per shell on Linux to use the bundled JDK and Gradle home.

## Installing

- **Dedicated server:** put the jar in the server's `mods` folder. Players' clients need nothing; the behaviour runs on the server.
- **Single-player or LAN world:** put the jar in your client's `mods` folder. The integrated server runs the mod for that world. Installing it on a client that joins a server without the mod does nothing.

`config/smartmobs.json` lives in the server directory on a dedicated server and in the world's save folder in single-player.

## Building and testing

Linux and macOS:

```sh
source .tools/env.sh
./gradlew build      # compile, unit tests, headless game tests, build/libs/smartmobs-<version>.jar
./gradlew test       # unit tests only
./gradlew gameTest   # game tests only: headless dedicated server with the mod
```

Windows:

```bat
gradlew.bat build
gradlew.bat test
gradlew.bat gameTest
```

`gameTest` writes a per-test report to `build/reports/gametest.xml`; CI uploads the built jar on success as artifact `smartmobs-jar` (sources jar excluded, kept 14 days) and reports on failure. `./gradlew runServer` starts a normal development server in `run/` (needs `run/eula.txt` with `eula=true`). Full workflow, logs and reports are in [`CONTRIBUTING.md`](CONTRIBUTING.md).

## Project layout

```
.github/                      workflows/build.yml (CI: ./gradlew build) and pull_request_template.md
build.gradle, gradle.properties, settings.gradle, gradlew*  Build, pinned versions, wrapper
src/main/java/io/github/zbvirus/smartmobs/  Mod code; package map in docs/ARCHITECTURE.md
src/main/resources/           fabric.mod.json and access widener (ambient sound only)
src/test/java/                JUnit 5 unit tests (no server)
src/gametest/                 Fabric game tests, test environments and test mod metadata
docs/                         BEHAVIOUR, CONFIG, ARCHITECTURE, HANDOFF, DESIGN-PRINCIPLES, MECHANICS, TOP-10, BACKLOG
CONTRIBUTING.md, CHANGELOG.md, LICENSE  Workflow, release notes, licence
```

## Configuration

`config/smartmobs.json` in the server directory is created with defaults on first start. Every mechanic has its own group with `enabled` and every number it depends on as an option; the file is never rewritten when valid. Edit it and run `smartmobs reload` in the server console or chat (single-player host, or permission level 2+) to apply changes without a restart. Invalid values log a warning and fall back to safe values; the server never refuses to start. The full option reference is [`docs/CONFIG.md`](docs/CONFIG.md), and [`docs/BEHAVIOUR.md`](docs/BEHAVIOUR.md) explains the decision chance and retry rule.

## Contributing

Work happens on short-lived branches cut from `main` (`feature/<mechanic>`, `fix/<topic>`, `docs/<topic>`, `chore/<topic>`). Pull requests are squash merged after the check "Build, unit tests and game tests" passes; `main` is never pushed to directly. See [`CONTRIBUTING.md`](CONTRIBUTING.md) for the branch model, commit style, push command and releases.

## Versions

| Component | Version |
| --- | --- |
| Minecraft | 26.3 |
| Fabric Loader | 0.20.1 |
| Fabric API | 0.169.0+26.3 |
| Fabric Loom | 1.19.7 |
| Gradle | 9.8.0 |
| Java | 25 |
| JUnit | 5.14.2 |

Pinned in `gradle.properties` and `gradle/wrapper/gradle-wrapper.properties`. The mod version is set in `src/main/resources/fabric.mod.json`; the jar is named after it.

## Licence

MIT. See [LICENSE](LICENSE).
