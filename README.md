# Smart Mobs

Smart Mobs is a server-side Fabric mod for Minecraft 26.3 that makes mob behaviour more deliberate. Mobs remember who hurt them, call for help, break off when badly hurt, and animals avoid danger. The target is vanilla plus: behaviour a player can read and predict.

## What it is, and what it is not

It is:

- a mod for dedicated servers. Players join with an unmodified client.
- a set of small changes to how vanilla mobs choose a target, move and react.
- configured per mechanic in `config/smartmobs.json`. Every mechanic can be switched off, and every number it depends on can be changed.

It is not:

- a combat overhaul. Damage, armour, weapons and mob stats stay as they are in vanilla.
- a client mod. There is nothing to install on the player's side.
- a content mod. It adds no blocks, items, mobs or dimensions.
- a stat or ability change. It does not change mob stats or grant new abilities.

## Balance intent

The mod should not make the game too easy or too hard. Difficulty has two axes that combine into one pressure level from 1 to 4: the place where the mob is (daylight surface, caves and night, the Nether, the End and late game) and the age of the world in game days, which raises the level everywhere. A new world on the daylight surface is level 1 and feels like vanilla, and every mechanic states what it does at each level and why it makes sense there and then. The rules a mechanic must follow, including the difficulty model, are in [`docs/DESIGN-PRINCIPLES.md`](docs/DESIGN-PRINCIPLES.md).

## Current state

This repository is a skeleton with its configuration in place. It builds, runs unit tests and starts a real server with the mod loaded, and it creates `config/smartmobs.json` with the mod's options, but it does not change any mob yet. No mechanic is implemented, so the options switch nothing yet, and nothing has been playtested. The planned mechanics are graded in [`docs/MECHANICS.md`](docs/MECHANICS.md), and [`docs/TOP-10.md`](docs/TOP-10.md) gives the suggested order of work.

## Configuration

The mod is configured in `config/smartmobs.json` in the server directory. The file is created with the default values the first time the server starts, a value that is not valid never stops the server, and `smartmobs reload` in the server console reads it again. Every option is described in [`docs/CONFIG.md`](docs/CONFIG.md).

## Requirements

- Java 25 (Temurin 25 was used; any JDK 25 should work).
- No Gradle installation: the Gradle wrapper in this repository downloads the
  pinned Gradle version.
- Internet access to `maven.fabricmc.net` and `repo1.maven.org` on the first build.

In the development workspace for this repository the JDK lives outside Git under
`.tools/`. On Linux, run `source .tools/env.sh` before the first Gradle command.

## Building and testing

### Linux and macOS

```sh
./gradlew build      # compile, unit tests, game tests, and build/libs/smartmobs-<version>.jar
./gradlew test       # unit tests only
./gradlew gameTest   # game tests only: starts a headless dedicated server with the mod
```

### Windows

```bat
gradlew.bat build
gradlew.bat test
gradlew.bat gameTest
```

### What the game test does

`gameTest` starts a real Minecraft 26.3 dedicated server without a window, loads
the mod together with a small test mod from `src/gametest`, runs the game tests
there and stops. The build fails if the mod does not load or a test fails. The
server's log goes to the console, and a per-test report is written to
`build/reports/gametest.xml`.

The server run directory is `build/run/gameTest`. Running the game tests accepts
the Minecraft EULA (https://aka.ms/MinecraftEULA) by writing `eula=true` to
`build/run/gameTest/eula.txt`.

To try the mod on a normal development server, run `./gradlew runServer`. It
starts a server in `run/` and waits for commands on the console; type `stop` to
shut it down. That directory needs its own `run/eula.txt` containing `eula=true`.
The mod's config file is `run/config/smartmobs.json` there.

## Project layout

```
.github/
    pull_request_template.md      What a pull request description must cover
    workflows/build.yml           CI: ./gradlew build on every push and pull request
build.gradle                     Gradle build: dependencies, source sets, tasks
gradle.properties                Pinned versions and Gradle memory settings
settings.gradle                  Project name and plugin repositories
gradlew, gradlew.bat, gradle/    Gradle wrapper, pinned to one Gradle version
src/main/java/io/github/zbvirus/smartmobs/
    SmartMobs.java               Mod id, logger and version helper
    VersionInfo.java             Parses the mod version
    Startup.java                 Server entrypoint; logs "Smart Mobs <version> loaded" and
                                 registers the config
    config/
        ConfigOptions.java       Every option and the schema of the config file
        ConfigOption.java        One option: group, key, type, default and range
        ConfigSchema.java        The groups of the file and their order
        SmartMobsConfig.java     The validated values, read through typed getters
        ConfigLoader.java        Reads, validates and writes smartmobs.json
        ConfigManager.java       Loads the file at server start, holds the values, reloads
        ReloadCommand.java       The "smartmobs reload" console command
        Correction.java          One value the file got wrong and what is used instead
src/main/resources/fabric.mod.json
src/test/java/                   Unit tests (JUnit 5, no server needed)
src/gametest/                    Game tests and their own fabric.mod.json
docs/                            Design documents and the config reference, listed under Design documents
CONTRIBUTING.md                  Branch model, what a change must include, releases
CHANGELOG.md                     What each release contains
```

### Adding a mechanic

Read [`docs/DESIGN-PRINCIPLES.md`](docs/DESIGN-PRINCIPLES.md) first. It states the
rules every mechanic must follow, including the pressure levels its steps run at.

1. Put the mechanic's code in its own package, for example
   `src/main/java/io/github/zbvirus/smartmobs/<mechanic>/`.
2. If it needs to run when the server starts, give it a class that implements
   `DedicatedServerModInitializer` and add the class to the `server` list under
   `entrypoints` in `src/main/resources/fabric.mod.json`. The list can hold any
   number of entrypoints.
3. If it uses a Fabric API module, add the module as a dependency in
   `build.gradle` and list its id under `depends` in `fabric.mod.json`. Only list
   modules the mod actually uses.
4. Add its options to `ConfigOptions` in the `config` package, in a group named
   after the mechanic, and document them in [`docs/CONFIG.md`](docs/CONFIG.md).
   Read them in the mechanic through `ConfigManager.config()`.
5. Add unit tests for logic that needs no server in `src/test/java`, and game
   tests for behaviour that needs running mobs in `src/gametest`.

Unit tests that touch Minecraft classes work without extra setup because they run
under Fabric Loader (`fabric-loader-junit`).

## Contributing

Work happens on short-lived branches and arrives on `main` through pull requests
that are squash merged after the build check passes. See
[CONTRIBUTING.md](CONTRIBUTING.md) for the branch model, a worked example, commit
message style and how releases are made.

## Design documents

- [`docs/CONFIG.md`](docs/CONFIG.md): the reference for every config option, the validation rules of the config file and the reload command.
- [`docs/MECHANICS.md`](docs/MECHANICS.md): the mechanics with their grades,
  scores and risks, the recommendations and the open questions.
- [`docs/DESIGN-PRINCIPLES.md`](docs/DESIGN-PRINCIPLES.md): the rules every
  mechanic must follow, and the difficulty model.
- [`docs/TOP-10.md`](docs/TOP-10.md): the ten highest-scoring mechanics and the
  suggested order of work.
- [`docs/BACKLOG.md`](docs/BACKLOG.md): the remaining mechanics, by score.

## Versions

| Component | Version |
| --- | --- |
| Minecraft | 26.3 |
| Fabric Loader | 0.20.1 |
| Fabric API | 0.169.0+26.3 |
| Fabric Loom | 1.19.7 |
| Gradle | 9.8.0 |
| JUnit | 5.14.2 |

The versions are pinned in `gradle.properties` and `gradle/wrapper/gradle-wrapper.properties`.
The mod version is set in `src/main/resources/fabric.mod.json`; the built jar is
named after it.

## Licence

MIT. See [LICENSE](LICENSE).
