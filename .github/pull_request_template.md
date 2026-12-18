## What this change is and why

What does it do, and what problem does it solve? If the reason is not visible in the diff, explain it here.

## Related mechanic or doc section

Name the mechanic or the section of `docs/BEHAVIOUR.md`, `docs/ARCHITECTURE.md` or `docs/DESIGN-PRINCIPLES.md` that this change belongs to.

## How it was tested

Tick what applies. Leave the rest unticked and say why in a line, for example "documentation only".

- [ ] Unit tests in `src/test/java`
- [ ] Game tests in `src/gametest`
- [ ] Manual check on a development server (`./gradlew runServer`)

## Checklist

- [ ] Docs updated: `docs/BEHAVIOUR.md` for behaviour, `docs/CONFIG.md` for options, `docs/ARCHITECTURE.md` for code/structure and `docs/HANDOFF.md` for status/open items, as applicable.
- [ ] Config option documented with its default, if the change adds a mechanic or a number it depends on.
- [ ] Changes behaviour only: no mob stat or attribute is modified and no new ability is added (the documented leader and breaching exceptions are the only exceptions).
- [ ] Changelog entry added under `Unreleased` in `CHANGELOG.md`.
- [ ] `./gradlew build` passes locally.

## Reminder

Harder behaviour must sit in harder places and in older worlds, and it must make sense for the place and the time. The surface at the start of a world stays close to vanilla. State the pressure levels at which each step of the mechanic runs, and its in-world reason.
