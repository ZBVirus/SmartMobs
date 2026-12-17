# Contributing

This document describes how work is done in the Smart Mobs repository: the branch model, what a change must contain, how to build and test locally, how releases are made and where design decisions are recorded.

## Branch model

- `main` is always releasable. Nothing is committed to it directly. It only receives squash merges of pull requests, and every push to it must pass the check "Build, unit tests and game tests" in GitHub Actions. Releases are git tags named `vX.Y.Z` on `main`.
- Work happens on short-lived branches cut from `main`. The name starts with the kind of work:
  - `feature/<mechanic>` for one mechanic or one piece of shared infrastructure, for example `feature/memory`. A mechanic built in several steps may use `feature/<mechanic>/<step>`.
  - `fix/<topic>` for a fix.
  - `docs/<topic>` for documentation only.
  - `chore/<topic>` for build, tooling and repository work.
- A branch is deleted after its pull request is merged. GitHub removes the remote branch, but the local branch stays and has to be deleted by hand after switching back to `main` (for example `git branch -d <branch>`). The pull request command in the example below only removes the branch on GitHub.
- There is no `develop` branch. The project is small, and releases are cut from `main`.
- A hotfix is a `fix/` branch. Cut it from the latest release tag when the fix has to ship before the next feature release. Otherwise cut it from `main`.

GitHub enforces the rules on `main` with a repository ruleset. Direct pushes, force pushes and deletion of the branch are blocked. A pull request cannot be merged until the build check has passed. Nobody is on the bypass list, so the rules apply to the repository owner as well. No approvals are required. The repository accepts squash merges only.

### Worked example

This example adds a mechanic called "giving up".

1. Cut a branch from an up-to-date `main`:

   ```sh
   git switch main
   git pull
   git switch -c feature/giving-up
   ```

2. Make the change and commit it. The commit message follows the style in the next section:

   ```sh
   git add src docs CHANGELOG.md
   git commit
   ```

3. Push the branch. The push command in this workspace is explained under [Running things locally](#running-things-locally):

   ```sh
   git -c credential.helper='!gh auth git-credential' push -u origin feature/giving-up
   ```

4. Open a pull request against `main`. The description follows the template in [`.github/pull_request_template.md`](.github/pull_request_template.md):

   ```sh
   gh pr create --fill
   ```

5. Wait for the "Build" workflow. It runs `./gradlew build`, which is the unit tests and the headless game tests:

   ```sh
   gh pr checks --watch
   ```

6. Read your own diff once more, then merge the pull request as one commit:

   ```sh
   gh pr merge --squash --delete-branch
   ```

7. Bring the local `main` up to date, then delete the merged local branch:

   ```sh
   git switch main
   git pull
   git branch -d feature/giving-up
   ```

If the build check fails, fix the cause in a new commit on the same branch and push again. The check runs again on its own.

## Commit messages

The subject is short, imperative and says what the commit does: `Add a giving-up timer to the chase`, not `Added giving up timer` and not `fixed stuff`. Keep it under about 50 characters where possible, and do not end it with a full stop.

Add a body when the reason is not obvious. The body says why the change was made and anything a reader would not get from the diff. Separate it from the subject with an empty line and wrap it at 72 characters. A small change with a clear subject needs no body.

Each commit should build and pass the tests. A pull request is squash merged, but the individual commits are still read during review.

## What every change must include

- **Unit tests** for pure logic: timers, thresholds, rules and anything that decides without a running server. They go in `src/test/java`.
- **Game tests** for behaviour that needs a running server with real mobs: goals, targeting and movement. They go in `src/gametest`.
- **Doc updates** in the same change. A new mechanic gets a section in [docs/MECHANICS.md](docs/MECHANICS.md). A new file goes into the project layout in the [README](README.md). A change to a rule updates [docs/DESIGN-PRINCIPLES.md](docs/DESIGN-PRINCIPLES.md). A change that adds or changes a mechanic updates [docs/BEHAVIOUR.md](docs/BEHAVIOUR.md).
- **A changelog entry** under `Unreleased` in [CHANGELOG.md](CHANGELOG.md).
- **A config option with a sane default** for every new mechanic, and for every number it depends on. The default is documented with the mechanic.
- **Difficulty steps and an in-world reason** for every new mechanic, as described in the design principles.

A documentation-only change has no tests to add. Say so in the pull request.

## Running things locally

### Build and test

The JDK and the Gradle home for this workspace are outside Git, under `.tools/`. Load them before the first Gradle command in a shell:

```sh
source .tools/env.sh
./gradlew build                  # compile, unit tests and game tests, about 1.5 minutes warm
./gradlew build -x runGameTest   # the quick variant without the game tests
./gradlew test                   # unit tests only
./gradlew gameTest               # game tests only
```

Run `./gradlew build` before opening a pull request. It is the same command CI runs.

### Logs and reports

Gradle writes its output to the console only. To keep a log, save it under `build/`, which Git ignores:

```sh
./gradlew build --console=plain 2>&1 | tee build/build.log
```

The reports are written under `build/` as well:

- `build/reports/tests/test/index.html`: the unit test report.
- `build/test-results/test/`: the unit test results as XML.
- `build/reports/gametest.xml`: the per-test report of the game tests.
- `build/run/gameTest/`: the server run directory and its log.
- `build/libs/smartmobs-<version>.jar`: the built mod.

When the CI job fails, it uploads its reports as an artifact named `reports` on the workflow run page.

### Pushing

The SSH key on this machine belongs to another repository, so pushes go over HTTPS with the GitHub CLI's login:

```sh
git -c credential.helper='!gh auth git-credential' push -u origin <branch>
```

### CI

[`.github/workflows/build.yml`](.github/workflows/build.yml) runs `./gradlew build` on every push and on every pull request. To run it again without a new commit:

```sh
gh workflow run build.yml --ref <branch>
```

## Releases

### Version numbering

Versions are `MAJOR.MINOR.PATCH` in [semantic versioning](https://semver.org/spec/v2.0.0.html) form, with one difference before the first stable release: every release below `1.0.0` is `0.x.y`. Minor versions (`0.2.0`, `0.3.0`) may add mechanics, and patch versions (`0.1.1`) only fix problems. From `1.0.0`, semantic versioning applies as written.

The mod version is set in one place, the `version` field in `src/main/resources/fabric.mod.json`. The built jar is named after it. The skeleton is `0.0.0`. The first published build is `0.1.0`.

### Steps for a release

1. Open a `chore/release-<version>` branch. Rename the `Unreleased` heading in [CHANGELOG.md](CHANGELOG.md) to the version and the release date, and add a new empty `Unreleased` heading above it.
2. Set the version in `src/main/resources/fabric.mod.json`.
3. Open a pull request, wait for the build check and squash merge it.
4. Tag the merge commit on `main` and push the tag:

   ```sh
   git switch main
   git pull
   git tag -a vX.Y.Z -m "Smart Mobs X.Y.Z"
   git -c credential.helper='!gh auth git-credential' push origin vX.Y.Z
   ```

5. Build the jar from the tag with `./gradlew build`. The result is `build/libs/smartmobs-X.Y.Z.jar`.
6. Upload the jar to Modrinth by hand, together with the changelog text for the version.

Publishing to Modrinth is not automated. The upload is authenticated with the `MODRINTH_TOKEN` environment variable. Set it in the shell that runs the upload, never write it into a file in the repository, and never print it.

## Where design decisions are recorded

- [docs/MECHANICS.md](docs/MECHANICS.md) holds the mechanics, their grades, scores and ranks, the recommendations and the open questions. A change to a grade or a score is made there, with the reason.
- [docs/DESIGN-PRINCIPLES.md](docs/DESIGN-PRINCIPLES.md) holds the rules a mechanic must follow, including the difficulty model. It states rules and does not change any score.
- [docs/TOP-10.md](docs/TOP-10.md) and [docs/BACKLOG.md](docs/BACKLOG.md) are derived from the scores in MECHANICS.md. Update them when a score changes.
- [CHANGELOG.md](CHANGELOG.md) records what each release contains.
