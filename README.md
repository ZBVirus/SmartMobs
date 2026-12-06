# Smart Mobs

Smart Mobs is a Fabric mod for Minecraft 26.3 dedicated servers that changes how
mobs behave. It has no client code, blocks or items. This repository is the
project skeleton: it builds, runs unit tests and starts a real server with the mod
loaded, but it does not change any mob yet. The planned mechanics are described in
[`docs/MECHANICS.md`](docs/MECHANICS.md).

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

## Project layout

```
build.gradle                     Gradle build: dependencies, source sets, tasks
gradle.properties                Pinned versions and Gradle memory settings
settings.gradle                  Project name and plugin repositories
gradlew, gradlew.bat, gradle/    Gradle wrapper, pinned to one Gradle version
src/main/java/io/github/zbvirus/smartmobs/
    SmartMobs.java               Mod id, logger and version helper
    VersionInfo.java             Parses the mod version
    Startup.java                 Server entrypoint; logs "Smart Mobs <version> loaded"
src/main/resources/fabric.mod.json
src/test/java/                   Unit tests (JUnit 5, no server needed)
src/gametest/                    Game tests and their own fabric.mod.json
docs/                            Design notes for the planned mechanics
```

### Adding a mechanic

1. Put the mechanic's code in its own package, for example
   `src/main/java/io/github/zbvirus/smartmobs/<mechanic>/`.
2. If it needs to run when the server starts, give it a class that implements
   `DedicatedServerModInitializer` and add the class to the `server` list under
   `entrypoints` in `src/main/resources/fabric.mod.json`. The list can hold any
   number of entrypoints.
3. If it uses a Fabric API module, add the module as a dependency in
   `build.gradle` and list its id under `depends` in `fabric.mod.json`. Only list
   modules the mod actually uses.
4. Add unit tests for logic that needs no server in `src/test/java`, and game
   tests for behaviour that needs running mobs in `src/gametest`.

Unit tests that touch Minecraft classes work without extra setup because they run
under Fabric Loader (`fabric-loader-junit`).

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
