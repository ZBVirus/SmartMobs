## What this change is and why

What does it do, and what problem does it solve? If the reason is not visible in the diff, explain it here.

## Related mechanic or doc section

Name the mechanic or the section of `docs/MECHANICS.md`, `docs/DESIGN-PRINCIPLES.md` or the README that this change belongs to.

## How it was tested

Tick what applies. Leave the rest unticked and say why in a line, for example "documentation only".

- [ ] Unit tests in `src/test/java`
- [ ] Game tests in `src/gametest`
- [ ] Manual check on a development server (`./gradlew runServer`)

## Checklist

- [ ] Docs updated: the mechanic's section, the README or the design principles.
- [ ] Config option documented with its default, if the change adds a mechanic or a number it depends on.
- [ ] Changelog entry added under `Unreleased` in `CHANGELOG.md`.
- [ ] `./gradlew build` passes locally.

## Reminder

Harder behaviour must sit in harder parts of the game: caves and night, the Nether, the End and late game. The surface at the start of a world stays close to vanilla. State the tier the mechanic starts in.
