# Changelog

All notable changes to Smart Mobs are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Releases are versioned as described in [CONTRIBUTING.md](CONTRIBUTING.md#version-numbering).

## [Unreleased]

### Added

- Fabric mod skeleton for Minecraft 26.3: the mod id, a logger, a version helper and a server entrypoint that logs "Smart Mobs <version> loaded" when the server starts. No mechanic is implemented yet.
- Unit tests and headless game tests, both run by `./gradlew build` and by GitHub Actions on every push and pull request.
- Design documents: the mechanics with their grades, the top 10, the backlog, and the design principles a mechanic must follow.
- A contribution guide with the branch model, a changelog, a pull request template and a rewritten README.
- Repository rules on `main` enforced by a ruleset, squash merges only, and a manual trigger for the build workflow.
