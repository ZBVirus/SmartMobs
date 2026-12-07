# Design principles

These are the rules every mechanic in Smart Mobs must follow. They stand between the owner's intent, which is a vanilla-friendly mod that changes mob behaviour in smart, straightforward and reasonable ways without making the game too easy or too hard, and the mechanics graded in [MECHANICS.md](MECHANICS.md). A mechanic that breaks a rule is not ready to merge, whatever its score.

This file states rules. It does not change any grade, score or rank in MECHANICS.md. The grades there do not yet measure how difficulty depends on the environment, so the ranking may need a re-check against these principles later.

## 1. Vanilla-friendly and readable

- A player can see what the mob did and why. The cause is in sight, or the mob makes a vanilla sound that explains it. If the player cannot tell what caused a behaviour, the behaviour is not added.
- No clairvoyance. A mob acts on what it can see now or has seen: a hit it took, a sound, the last place it saw its target. It does not track a target through walls. A re-target check uses line of sight, not distance alone.
- Vanilla mobs, sounds and animations only. No new blocks, items, mobs or dimensions.
- Realism is not the goal on its own. Behaviour must read as sensible and still leave the player something to do.

## 2. Sensible, not punishing

- The player keeps a way to win: hiding, running, retreating or preparing. A mechanic that closes all of them is wrong, even if it is realistic.
- Every memory expires and every chase ends. Nothing follows a player across the world.
- A behaviour that helps a mob has a counter the player can learn and see.
- Terrain and builds are treated as vanilla treats them. A mechanic does not remove blocks, change loot or change experience drops.

## 3. A toggle and a sane default

- Every mechanic has an on/off option, named `<name>Enabled`. Every number it depends on, such as a radius, a chance or a cap, is an option with a default.
- With default settings, the game plays close to vanilla difficulty overall. The surface in the first days of a new world should feel like vanilla. Turning everything on may be harder than vanilla, and that is the server owner's choice.
- A mechanic that could be unfair in an obvious way starts switched off.
- The option's name, meaning, range and default are documented in the mechanic's section of MECHANICS.md, in the same change that adds the mechanic.

## 4. Difficulty follows the place and the world's progress

Harder behaviour belongs only in harder places and at harder times: the Nether, caves, the night, late in a world's life. Gentler behaviour belongs on the surface and at the start of a world. A mechanic is assigned to a tier, and it does nothing below that tier.

### Tiers

| Tier | Name | Where the mob is |
|---|---|---|
| 1 | Daylight surface | The Overworld, in daylight, where sky light reaches the mob. Fields, forests and villages. |
| 2 | Caves and night | The Overworld at night, or anywhere sky light does not reach the mob: caves, ravines and anything under a roof. |
| 3 | The Nether | The Nether, at any height. |
| 4 | The End and late game | The End, and the places a player enters only with prepared gear: bastion remnants, ancient cities, trial chambers, woodland mansions, ocean monuments and end cities. |

A place in a higher tier always counts as that tier. A bastion is tier 4 even though it is in the Nether.

### What a mechanic must specify

- Its starting tier: the lowest tier in which it runs with default settings. Below that tier it does nothing.
- The option that controls this. The starting tier is the default of an option named `<name>MinimumTier`, with values 1 to 4, so a server owner can move the mechanic up or down.
- What changes in the higher tiers. A higher tier may only raise numbers the mechanic already has as options, such as its radius, chance or cap. A new kind of behaviour never appears in a higher tier without being listed and given its own option.
- An optional world-age gate: the game day from which the mechanic runs in its starting tier. The default is day 1, which means no gate.
- How it decides the tier at run time. The tier comes from where the mob is, not from where the player is or how strong the player is. It is decided from cheap facts only: the dimension, the time of day, the sky light at the mob's block, and for tier 4 the structure the mob is in. The result is stored in the mob's memory record and refreshed on an interval, not every tick.

### A first assignment to review

MECHANICS.md does not state tiers yet. This is a starting point for the four core mechanics, and the owner should confirm or change it.

| Mechanic | Starting tier | Reason |
|---|---|---|
| Flee | 1 | Animals running from a threat they can see is close to vanilla panic. It does not make fights harder. |
| Reinforcements | 2 | A fight that grows belongs in caves and at night. On the daylight surface it would mostly pull animals in pens. |
| Revenge | 2 | A mob that keeps coming after it loses sight of you makes chases longer. That belongs below ground and after dark. |
| Retreat | 3 | Wounded mobs that run make fights drag, which is hardest to accept where a player goes to fight on purpose. |

## 5. Bounded cost

- No per-tick scans of loaded entities. Work happens on an event, such as damage or a target change, or on an interval of several ticks.
- Every entity query has a radius and a cap on the number of mobs it can affect, and both are options.
- Results are kept in the mob's memory record and reused until they expire. The same fact is not queried again every tick.
- The cost grows with what happens in the world, not with how many mobs are loaded. A pull request states the worst case for a new mechanic: its largest query, how often it runs and what caps it.

## 6. Server-side only

- The mod runs on a dedicated server. Players join with an unmodified client.
- Nothing is registered that the client would need: no blocks, items, entity types, sounds or screen handling.
- Feedback uses what the vanilla client already shows and plays.

## 7. Compatible with other mods

- No mixins unless there is no other way. Events, custom goals and the Fabric API come first. A pull request that adds a mixin explains why nothing else works.
- Vanilla goals are added to or wrapped, not replaced. Another mod's goal on the same mob keeps working.
- A rule that applies to a class of mobs, such as all monsters, applies to mobs from other mods in that class as well. A mechanic that should not do so has an option listing the mob types it skips.
- Bosses and mobs with their own brain-based behaviour, such as the Warden, are left alone unless a mechanic says otherwise.
