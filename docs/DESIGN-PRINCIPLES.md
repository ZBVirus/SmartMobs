# Design principles

These are the rules every mechanic in Smart Mobs must follow. They stand between the owner's intent, which is a vanilla-friendly mod that changes mob behaviour in smart, straightforward and reasonable ways without making the game too easy or too hard, and the mechanics graded in [MECHANICS.md](MECHANICS.md). A mechanic that breaks a rule is not ready to merge, whatever its score.

This file states rules. It does not change any grade, score or rank in MECHANICS.md. The grades there do not yet measure how difficulty depends on the environment, so the ranking may need a re-check against these principles later.

## 1. Behaviour only

The mod is about behaviour, and every other rule depends on this one.

- It never changes a mob's stats. Health, damage, armour, movement speed attribute, follow range, knock back resistance and every other attribute stay at their vanilla value, permanently or temporarily. There is one explicit exception: the mod may make a freshly spawned zombie (including a husk, drowned or zombie villager) a leader more often in older worlds. It applies the same two permanent attribute modifiers with the id `minecraft:leader_zombie_bonus` that the game itself applies to a leader zombie (the reinforcement chance and max health modifiers, with the same random ranges), sets it to break doors and sets its health to its new maximum. No other stat is altered, and no other mob is given a stat change. This creates a vanilla variant more often; it does not invent a stronger zombie.
- It never gives a mob a new ability. There is no use of tools or items, no breaking or placing of blocks beyond what the mob does in vanilla, no new attack or projectile, no potion effect, no immunity, and no new drop or experience.
- A goal may still ask a mob to walk or run to a place at a speed multiplier, which is how vanilla goals such as panic and avoid move a mob. That is a movement choice and not a change to an attribute: the mob's speed attribute is left as it is.

Two deliberate exceptions exist, both narrow. The first is the leader zombie roll above. The second is mobbing: breaching obstacles, which lets a creeper in a group destroy blocks: it runs only with a living leader zombie and a group of at least 3 monsters, only against a block on the line to the player or last-seen position with blast resistance up to `breachMaxBlastResistance` (3.0, or 6.0 at the stronger step), respects the `mobGriefing` game rule (off when false), and uses the creeper's own vanilla fuse and explosion without changing fuse time or power. The mod does not place or break blocks in any other mechanic. Breaching is on by default and can be switched off.

## 2. Vanilla-friendly and readable

- A player can see what the mob did and why. The cause is in sight, or the mob makes a vanilla sound that explains it. If the player cannot tell what caused a behaviour, the behaviour is not added.
- No clairvoyance. A mob acts on what it can see now or has seen: a hit it took, a sound, the last place it saw its target. It does not track a target through walls. A re-target check uses line of sight, not distance alone.
- Vanilla mobs, sounds and animations only. No new blocks, items, mobs or dimensions.
- Realism is not the goal on its own. Behaviour must read as sensible and still leave the player something to do.

## 3. Sensible, not punishing

- The player keeps a way to win: hiding, running, retreating or preparing. A mechanic that closes all of them is wrong, even if it is realistic.
- Every memory expires and every chase ends. Nothing follows a player across the world.
- A behaviour that helps a mob has a counter the player can learn and see.
- Terrain and builds are treated as vanilla treats them, with the one breaching exception in rule 1. A mechanic otherwise does not remove blocks, change loot or change experience drops.

## 4. A toggle and a sane default

- Every mechanic has an on/off option, named `<group>.enabled`: the key `enabled` in the mechanic's own group of the config file, such as `revenge.enabled`. Every number it depends on, such as a radius, a chance or a cap, is an option with a default.
- With default settings, the game plays close to vanilla difficulty overall. At level 1 only behaviour close to vanilla runs, with flee as the example. Turning everything on may be harder than vanilla, and that is the server owner's choice.
- A mechanic that could be unfair in an obvious way starts switched off.
- The option's name, meaning, range and default are documented in [CONFIG.md](CONFIG.md), the reference every option is added to, in the same change that adds the mechanic. The mechanic's section of MECHANICS.md keeps its suggested config line.

## 5. Difficulty follows the place and the world's progress

Difficulty grows along two axes that combine into one pressure level from 1 to 4. One is the place: caves and night are harder than the daylight surface, and the Nether and the End are harder still. The other is time: the older the world, the higher the level, wherever the player is.

### The two axes

**Place tier (1 to 4): where the mob is.**

| Tier | Name | Where the mob is |
|---|---|---|
| 1 | Daylight surface | The Overworld, in daylight, where sky light reaches the mob. Fields, forests and villages. |
| 2 | Caves and night | The Overworld at night, or anywhere sky light does not reach the mob: caves, ravines and anything under a roof. |
| 3 | The Nether | The Nether, at any height. |
| 4 | The End and late game | The End, and the places a player enters only with prepared gear: bastion remnants, ancient cities, trial chambers, woodland mansions, ocean monuments and end cities. |

A place in a higher tier always counts as that tier. A bastion is tier 4 even though it is in the Nether.

**World stage (1 to 4): how old the world is, in game days.** The stage belongs to the whole world and rises whatever the place. One shared option, `worldStageDays`, holds the first game day of stages 2, 3 and 4. Its default is 8, 24 and 48. These days are starting points, not playtested values.

### Pressure level

Pressure level = world stage + (place tier - 1), capped at 4.

| World stage | Tier 1 | Tier 2 | Tier 3 | Tier 4 |
|---|---|---|---|---|
| 1 | 1 | 2 | 3 | 4 |
| 2 | 2 | 3 | 4 | 4 |
| 3 | 3 | 4 | 4 | 4 |
| 4 | 4 | 4 | 4 | 4 |

A new world on the daylight surface is level 1 and feels like vanilla. The same surface is at a higher level in an older world. The Nether is high from the start, and the End is at level 4 from the first day.

### The age step

The pressure level stops at 4, but the world's age does not. A second number, the age step, keeps rising without an upper limit:

`ageStep = max(0, worldStage - 1) + floor(max(0, gameDay - lastStageDay) / worldAgeStepDays)`

`lastStageDay` is the last entry of `worldStageDays`, and `worldAgeStepDays` is an option in the `general` group (default 24, range 1 to 1000). With the default stage days 8, 24 and 48, stage 2 has age step 1, stage 3 has age step 2, stage 4 has age step 3, and every further 24 days past day 48 adds one. A negative day is age step 0.

The age step raises only numbers that are already options, up to a maximum, and only behaviour (rule 1). The pressure level stays from 1 to 4.

- The extra chance for the mod to make a fresh zombie spawn a leader is `min(leaderChanceMax, leaderChance * ageStep)`.
- Between the high value and a new maximum, with `g = min(1, max(0, ageStep - 3) / 8)`, a value is `high + (max - high) * g`. This applies to `grudgeMemorySeconds` (maximum `grudgeMemorySecondsMax`, 180), `revengeRadius` (maximum `revengeRadiusMax`, 64), `reinforcementChance` (maximum `reinforcementChanceMax`, 1.0) and `maxReinforcements` (maximum `maxReinforcementsMax`, 12). At age step 3, the start of stage 4 with the defaults, nothing has grown yet; the maxima are reached at age step 11, day 240 with the defaults, and after that the world stops getting harder through numbers.

The level and the age step of a hit are taken at the same moment and decide the behaviour of that hit, as the pressure level does.

### Leaders

A leader is the game's own leader zombie: a `Zombie` that is not a `ZombifiedPiglin` and whose `SPAWN_REINFORCEMENTS_CHANCE` attribute has the `minecraft:leader_zombie_bonus` modifier. The game adds that modifier, with a max health modifier of the same id, when its own roll makes a leader; the modifier is saved with the mob. The mod recognises a leader only by that modifier. It never names a mob, and a custom name, such as a player naming a zombie "Zombie", never makes a leader. A mob named by an earlier build is an ordinary named mob. A leader keeps its distance and commands instead of fighting: it never takes or keeps a player target, never attacks, and keeps a 10 to 14 block band from the nearest visible player (`leader` group: `leaderKeepDistance` 10, `leaderFollowBand` 4, `leaderSpeed` 1.0).

The game never makes a leader on Easy, because its chance is 0 below effective difficulty 2. The mod keeps that rule: its extra leader chance runs only on Normal and Hard, at pressure level 2 or higher, on a fresh spawn and only when the game did not already make the mob a leader. A mob loaded from disk is never rolled again. The chance is `min(leaderChanceMax, leaderChance * ageStep)` with `leaderChance` 0.05 and `leaderChanceMax` 0.30, so a new world gets only the leaders the game makes. Only zombies can be leaders, so a zombie leader counts for any monster within the reinforcement radius.

Kinds of mechanic that need a leader (leader-only): coordinated group movement such as flanking and a front and a back line; pack hunting instead is gated by pack size, at least two same-type wild hunters, because its coordinators are predator animals that have no leaders and the pack itself is the coordinator. Kinds of mechanic that never need a leader: revenge, retreat, flee and the herd alarm. Same-type reinforcement alerts work without a leader, with weaker numbers; a leader strengthens them and, from the configured world stage, lets them reach every type as mixed groups.

### What a mechanic must specify

- Its steps: the base behaviour, a stronger set of numbers, or a part that switches on. The mechanic states what it does at each level and the lowest level of each step. Below its first step it does nothing.
- The option that controls this. `<name>Levels` lists the lowest level of each step, in the order of the description, so a server owner can move a step up or down.
- What a higher level may do. It may change only numbers the mechanic already has as options, such as a radius, a chance, a cap, a duration or a memory time, and only to make the behaviour harder. It may switch on a part listed in the mechanic's own description. It never changes a stat or adds an ability (rule 1).
- Its in-world reason, as described below.
- How it works out the level at run time. The tier comes from where the mob is, not from where the player is or how strong the player is. Tier and stage are decided from cheap facts only: the dimension, the time of day, the sky light at the mob's block, for tier 4 the structure the mob is in, and the world's game day. Both are stored in the mob's memory record and refreshed on an interval, not every tick. A behaviour keeps the level it started with until it ends.

### The in-world reason

Every mechanic must make sense for the place and the time, and its description must say what in the world lets the mob behave that way there and then. The level says how strong a behaviour is. It does not make a behaviour fit a place where its reason does not hold, such as a part that needs darkness in broad daylight: that part does not run there, whatever the level.

The kinds of reason a writer can choose from:

- **A leader.** The game's own leader zombie, recognised by its `leader_zombie_bonus` attribute modifier. The mod never names mobs. Leaders exist only where the game makes them, and in older worlds the mod makes them more often by the exception to rule 1. The player can see or hear the leader by vanilla signals (the leader's own ambient sound when it alerts its group), and killing it ends the group behaviour it enabled. See [Leaders](#leaders).
- **Experience.** A mob that has survived fights behaves differently from a fresh one. The state belongs to that mob and is earned in play.
- **The surroundings.** Darkness, the dimension, the terrain.
- **The world's age.** Something in the world itself has changed, and the description says what. For monsters there is a change vanilla makes: the longer a world has been played, the more monsters spawn with armour, weapons and enchantments.

A reason the player can see or influence is preferred to one they cannot. "Mobs got smarter because time passed" is not a reason on its own.

## 6. Bounded cost

- No per-tick scans of loaded entities. Work happens on an event, such as damage or a target change, or on an interval of several ticks.
- Every entity query has a radius and a cap on the number of mobs it can affect, and both are options.
- Results are kept in the mob's memory record and reused until they expire. The same fact is not queried again every tick.
- The cost grows with what happens in the world, not with how many mobs are loaded. A pull request states the worst case for a new mechanic: its largest query, how often it runs and what caps it.

## 7. Server-side only

- The behaviour logic runs on the logical server: a dedicated server or single-player's integrated server. Players joining a dedicated server with the mod need no client install; in single-player the mod is in the player's own `mods` folder.
- Nothing is registered that the client would need: no blocks, items, entity types, sounds or screen handling.
- Feedback uses what the vanilla client already shows and plays.

## 8. Compatible with other mods

- No mixins unless there is no other way. Events, custom goals and the Fabric API come first. A pull request that adds a mixin explains why nothing else works.
- Vanilla goals are added to or wrapped, not replaced. Another mod's goal on the same mob keeps working.
- A rule that applies to a class of mobs, such as all monsters, applies to mobs from other mods in that class as well. A mechanic that should not do so has an option listing the mob types it skips.
- Bosses and mobs with their own brain-based behaviour, such as the Warden, are left alone unless a mechanic says otherwise.
