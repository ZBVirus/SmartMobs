# Smart Mobs: Mechanics and Design Notes

**Status.** This is the original design and grading record, kept for reference; what is built is described concisely in [BEHAVIOUR.md](BEHAVIOUR.md) and [ARCHITECTURE.md](ARCHITECTURE.md). All mechanics with grade records are implemented except Parents defend young; breaching is implemented and on by default. Grades were judgements before building and have not been re-scored.

This is the design and grading record written before the mod was built, kept for reference. The target is Minecraft 26.3, Java 25 and Fabric API 0.169.0+26.3. Nothing in this document is based on playtesting.

## Contents

- [1. Purpose and scope](#1-purpose-and-scope)
- [2. Grading criteria](#2-grading-criteria)
  - [The adjustment column](#the-adjustment-column)
- [3. Core mechanics](#3-core-mechanics)
  - [3.1 Revenge](#31-revenge)
  - [3.2 Reinforcements](#32-reinforcements)
  - [3.3 Retreat](#33-retreat)
  - [3.4 Flee](#34-flee)
  - [3.5 Summary](#35-summary)
- [4. New mechanic ideas](#4-new-mechanic-ideas)
  - [4.1 Flanking and encircling](#41-flanking-and-encircling)
  - [4.2 Front and back line](#42-front-and-back-line)
  - [4.3 Searching the last-seen position](#43-searching-the-last-seen-position)
  - [4.4 Threat assessment](#44-threat-assessment)
  - [4.5 Retreating to recover](#45-retreating-to-recover)
  - [4.6 Strength in numbers](#46-strength-in-numbers)
  - [4.7 Villagers run to the nearest iron golem](#47-villagers-run-to-the-nearest-iron-golem)
  - [4.8 Animals spread the alarm](#48-animals-spread-the-alarm)
  - [4.9 Parents defend young](#49-parents-defend-young)
  - [4.10 Shelter from sunlight](#410-shelter-from-sunlight)
  - [4.11 Keeping distance](#411-keeping-distance)
  - [4.12 Dodging projectiles](#412-dodging-projectiles)
  - [4.13 Hide and ambush](#413-hide-and-ambush)
  - [4.14 Place memory](#414-place-memory)
  - [4.15 Giving up](#415-giving-up)
  - [4.16 Danger-aware pathing](#416-danger-aware-pathing)
  - [4.17 Pack hunting](#417-pack-hunting)
  - [4.18 Alarm calls you can hear](#418-alarm-calls-you-can-hear)
  - [4.19 Mobbing: breaching obstacles](#419-mobbing-breaching-obstacles)
  - [4.20 Advancing under cover](#420-advancing-under-cover)
  - [4.21 Patrolling the last-seen area](#421-patrolling-the-last-seen-area)
- [5. Comparison table](#5-comparison-table)
- [6. Recommendations](#6-recommendations)
- [7. Open questions](#7-open-questions)

Derived lists: [The 10 best mechanics](TOP-10.md) and [Backlog: possible future updates](BACKLOG.md). Both use the final scores from this document.

## 1. Purpose and scope

Smart Mobs is a server-side Fabric mod that makes mob behaviour a little more deliberate: mobs remember who hurt them, call for help, break off when badly hurt, and animals avoid danger. The target is vanilla plus: behaviour a player can read and predict, not a combat overhaul. There are no client changes, no new blocks and no new items. The rules a mechanic must follow are in [DESIGN-PRINCIPLES.md](DESIGN-PRINCIPLES.md). The grades in this document are judgements about the design, not measurements or playtest results, and section 2 explains how to read them.

## 2. Grading criteria

Seven criteria are used. Every grade is from 1 to 5. A 5 is always the better score. For ease of implementation, a 5 means easy, not hard: a 1 means the hardest to build. Weighted score is:

```
score = (impact*20 + cool*20 + balance*20 + ease*15 + perf*10 + believability*10 + compat*5) / 100
```

The result is out of 5. A mechanic graded 3 on every criterion scores exactly 3.00.

| Criterion (weight) | What it measures | 1 | 3 | 5 |
|---|---|---|---|---|
| Player-visible impact (20) | Does a normal player notice the behaviour and understand why the mob did it? | Invisible, or indistinguishable from vanilla. | Noticeable in some fights, easy to miss. | Obvious in normal play, and the player can tell why the mob did it. |
| Cool factor (20) | Is it memorable? Would someone tell a friend about it? | Forgettable, or looks like a bug. | A nice detail, not a story. | A moment players retell after the session. |
| Balance safety (20) | Can it make the game unfair, trivial or unfun in an obvious way? | Very likely to break difficulty or frustrate players. | Manageable with one or two config values. | Cannot make the game unfair, trivial or unfun in an obvious way. |
| Ease of implementation (15) | How hard is it to build with standard Fabric and Minecraft server APIs? | Needs mixins, persistent world data or fragile hooks. | A custom goal plus some new state. | Straightforward with standard APIs and unit-testable rules. |
| Performance cost (10) | What does it cost per tick with many mobs? | Heavy per-tick scanning. | Bounded queries on events or intervals. | Negligible per tick, even with many mobs. |
| Believability (10) | Does it feel like a creature acting sensibly? | Arbitrary or gamey. | Plausible if you do not look closely. | Reads like real animal or mob behaviour. |
| Vanilla and mod compatibility (5) | Does it fit vanilla, need no client install, and avoid clashes? | Fights vanilla design or other mods. | Changes a core rule, but is toggleable. | Fits vanilla feel, needs no client install, unlikely to clash. |

Believability needs a caveat. Realism is not automatically good. A perfectly realistic behaviour, such as animals that never let a player get near, can make the game worse. This criterion rewards behaviour that reads as sensible while still leaving the player something to do.

| Score | Tier | Meaning |
|---|---|---|
| 4.00 and above | Strong fit | Do next. |
| 3.00 to 3.99 | Good fit | Worth doing, behind the strong fits. |
| 2.00 to 2.99 | Weak fit | Keep as optional, or revisit later. |
| Below 2.00 | Poor fit | Avoid. |

The grades are judgement calls meant to support a discussion, not measurements. The weights can be changed. The raw grades are kept in every table so a reader can reweight them.

### The adjustment column

The seven criteria cannot capture everything. The adjustment is a manual correction added when the weighted score is clearly too high or too low for a reason the criteria do not express. It is not a second opinion on the seven grades.

Range: -1.00 to +1.00, in steps of 0.05. Final score = weighted score + adjustment, capped to the range 0 to 5. The tier uses the final score: 4.00 and above strong fit, 3.00 to 3.99 good fit, 2.00 to 2.99 weak fit, below 2.00 poor fit.

Use it only for a reason that none of the seven grades already reflects. If a weakness is already in a criterion grade, do not deduct for it again. The same applies to bonuses. Zero is the normal case. Most mechanics have no adjustment, and a zero needs no explanation.

Every non-zero adjustment needs one or two sentences that state (a) what the criteria missed, (b) why it adds or deducts, and (c) why it is that size and not larger. Adjustments are the most subjective part of this document. They are listed separately so a reader can ignore them and use only the weighted scores.

| Mechanic | Adjustment | Explanation |
|---|---|---|
| Retreating to recover | -0.10 | It builds on retreat, which has a balance grade of 2 and has to share its target with revenge, so its score assumes a base that needs careful decisions before it works well. The deduction reflects that dependency; it is not larger because the idea itself is sound once the base is solid. |
| Giving up | +0.10 | The grades treat this as one quiet rule, but it also stops revenge, search and retreat from turning every chase into an endless one. The bonus is small because the rule itself is simple and easy to toggle. |
| Pack hunting | -0.10 | Once flanking exists, this is a narrower version of the same idea with a different cast, so it adds less distinct behaviour than its own grades suggest. The deduction is small because pack hunting is cheaper and more believable than full flanking. |
| Alarm calls you can hear | -0.10 | The cool grade notes that it supports a moment rather than creating one, but the criteria do not capture that its value disappears entirely when reinforcements or flee are off or never trigger. The deduction is small because the feature is cheap and still improves readability when those behaviours do run. |

## 3. Core mechanics

The mod has four core mechanics: revenge, reinforcements, retreat and flee. Each one follows the same pattern as the ideas in section 4, with one addition: a description, a difficulty paragraph, how the player notices it, an implementation sketch at the design level, the main risks, suggested config and grades. The difficulty paragraphs use the pressure levels and kinds of reason from [DESIGN-PRINCIPLES.md](DESIGN-PRINCIPLES.md). The sketches assume three shared parts. Every mob the mod touches has one memory record, which holds the last attacker and a few timers. A server-side event on damage starts revenge and reinforcements and opens the hurt window for retreat. Retreat and flee are custom goals that are added to a mob when it loads. No mixins are assumed. The grades use the criteria and weights from section 2.

### 3.1 Revenge

**Description.** When a hostile mob takes damage from a living attacker, it remembers that attacker for 45 seconds (`grudgeMemorySeconds`) and will re-target them within 32 blocks (`revengeRadius`). It also re-acquires the attacker every 10 ticks (`tickIntervalTicks`) if it has no target. Only monsters use this. The flag is `revengeEnabled`, default `true`.

**Difficulty.** At pressure level 1 revenge does nothing, so a new world on the daylight surface keeps vanilla's reaction to being hurt. Level 2 and up is the base behaviour: 45 seconds of memory and a re-target within 32 blocks. Level 3 and up uses the longer `grudgeMemorySecondsHigh` (90) and the wider `revengeRadiusHigh` (48) instead. `revengeLevels` ([2, 3]) holds the lowest level of each step. Its reason is the surroundings and the world's age. Darkness is cover: a mob that can wait out of sight keeps coming back to where it lost its attacker, which is why revenge runs in caves and at night. From world stage 2 the daylight surface is level 2 as well. The reason there is the world's age: an older world has more hardened monsters, the ones vanilla gives armour and weapons, and they hold a grudge in the open too. Past stage 4 the pressure level stays 4, but the age step of rule 5 keeps rising and raises the high memory time and radius from their high values toward `grudgeMemorySecondsMax` (180) and `revengeRadiusMax` (64) between age steps 3 and 11, with nothing grown at age step 3 and the maxima reached at age step 11 (day 240 with the defaults).

**How the player notices it.** Hit a zombie and run behind a wall or around a corner. It keeps coming for up to 45 seconds and re-targets you after losing sight, as long as you stay within 32 blocks. In a group, this blends with reinforcements.

**Implementation sketch.** On the damage event, store the attacker and the current time in the victim's memory record. If the victim is a monster, has no target and the attacker is in range, set the target at once. A periodic pass repeats the check every `tickIntervalTicks` ticks while the memory is valid and the mob has no target. Expired memory records are removed every 1200 ticks. No mixins are needed.

**Main risks.**
- Vanilla already re-targets on damage for many mobs through `HurtByTargetGoal`, so players may not be able to tell this mod is doing anything. The longer memory and the re-acquire after losing sight are what revenge adds, and that role needs to be clear.
- Memory holds one attacker. A second attacker replaces the first.
- The re-target check uses distance only, so a mob can target a player it cannot see. This is the clairvoyance that 4.3 is meant to remove; decide whether revenge checks line of sight before it re-targets, and build the check in from the start if it should.
- Creative players should not be targeted. Whether the standard vanilla check for "this mob can attack that target" rejects them has to be confirmed against the current API, not assumed.
- A periodic pass over every loaded mob is a full-level scan, not a radius query. It is cheap per mob, but the cost grows with the number of loaded mobs.
- A retreating mob must not be re-targeted by this pass while it is retreating. See 3.3.

**Suggested config.** `revenge.enabled` (true), `grudgeMemorySeconds` (45), `revengeRadius` (32), `tickIntervalTicks` (10), `revengeLevels` ([2, 3]), `grudgeMemorySecondsHigh` (90), `revengeRadiusHigh` (48), `grudgeMemorySecondsMax` (180), `revengeRadiusMax` (64).

**Grades.**

| Criterion | Grade | Why |
|---|---|---|
| Player-visible impact | 3 | Re-targeting is visible, but vanilla does much of it, so the mod's contribution is hard to see. |
| Cool factor | 3 | "It remembers" is a good idea, but the moment is quiet. |
| Balance safety | 4 | Close to vanilla aggression. The 45 second memory and 32 block re-acquire make it slightly more persistent. It is not a 5 because it can extend chases in a way players may not expect. |
| Ease of implementation | 5 | This is a 5 because it needs one damage event, one small memory record per mob and a simple rule, with no mixins or client work. |
| Performance cost | 3 | Cheap per mob, but the periodic pass touches every loaded mob every 10 ticks. |
| Believability | 4 | A mob remembering who hurt it is easy to believe. The 45 second timer is longer than most animals would care, but it is not absurd. |
| Vanilla and mod compatibility | 4 | No client install and no new content. It may overlap with other AI or targeting mods, and it duplicates a vanilla goal. |

**Weighted score: 3.65. Adjustment: 0.00. Final score: 3.65. Tier: good fit.**

### 3.2 Reinforcements

**Description.** When a mob is damaged, nearby mobs within 16 blocks (`reinforcementRadius`) may be alerted. The mob that was hit takes the pressure level at the hit; the age step is taken at the same moment. Monsters of the same type are alerted even without a leader, with a 50% chance (`reinforcementChanceNoLeader`) up to 2 responders (`maxReinforcementsNoLeader`). A living zombie leader within the radius strengthens the alert: the chance becomes 75% (`reinforcementChance`) up to 6 responders (`maxReinforcements`), and at the higher step 90% (`reinforcementChanceHigh`) up to 8 (`maxReinforcementsHigh`), growing with the world's age step up to `reinforcementChanceMax` (1.0) and `maxReinforcementsMax` (12). From world stage `mixedGroupsFromStage` (3 by default), a leader within the radius lets the alert reach monsters of every type within the radius, not only the same type; types in `revenge.skippedTypes` are never alerted. Monsters with no target set the attacker as their target when they can see it. Animals only record the attacker in memory, which matters when flee is on; their alert stays same-type and needs no leader. Each living leader can issue a reinforcement alert at most once per `leaderAlertCooldownTicks` (100 by default, 1 to 1200); while its cooldown is running, a hit near it raises no alert at all and plays no sound, separate from the shared alarm sound cooldown. The flag is `reinforcementsEnabled`, default `true`.

**Difficulty.** At pressure level 1 reinforcements do nothing, so surface mobs in a new world do not coordinate. Level 2 and up is the base behaviour. Its reason is the group and its leader: same-type mobs can call on each other without a leader, but a leader strengthens the call, and only a leader can make different kinds work together from stage 3, because a leader gives the group something to follow. Level 3 and up uses the higher `reinforcementChanceHigh` (0.9) and `maxReinforcementsHigh` (8) instead, and the world's age step raises those high values toward `reinforcementChanceMax` (1.0) and `maxReinforcementsMax` (12) between age steps 3 and 11. `reinforcementsLevels` ([2, 3]) holds the lowest level of each step. A type in `revenge.skippedTypes` is never alerted and never alerts others; the default adds `minecraft:zombified_piglin`, because it is neutral and its anger works differently.

A leader is the game's own leader zombie: a zombie that is not a zombified piglin and whose `SPAWN_REINFORCEMENTS_CHANCE` attribute has the `minecraft:leader_zombie_bonus` modifier. It is not named by the mod; the game applies the modifier when its own roll makes a leader, and the mod recognises it by that modifier alone. A leader is stronger in vanilla ways only: the modifier gives it the vanilla reinforcement chance and health bonus, and the mod never adds another stat change. The mod's exception in rule 1 makes fresh zombie spawns (zombie, husk, drowned, zombie villager) leaders more often in older worlds: at pressure level 2 or higher, on Normal or Hard difficulty (never on Easy), when the game did not already make it a leader, with chance `leaderChance` (0.05) times the age step, capped at `leaderChanceMax` (0.30). The mod applies the same two modifiers with the same id and random ranges, door breaking, and health set to the maximum. A new world gets only the leaders the game makes; a mob loaded from disk is never rolled again. The player recognises a leader by its own vanilla ambient sound when its group is alerted (with `alarmSounds.enabled` on, when the shared `alarmSounds.alarmSoundCooldownTicks` allows it, and at `alarmSounds.alarmSoundVolume`) and by the group behaving with the stronger numbers. Killing the leader ends the alerts it enabled; mobs it has already alerted keep their target, as vanilla gives it. Only zombies can be leaders, so a zombie leader strengthens any monster group within the radius. Animals have no leader. A herd takes its alarm from the animal that was hit, so their part of the alert needs no leader and runs at the level at which flee starts, for the reasons given under flee in 3.4. A leader zombie never fights like an ordinary zombie: it never takes or keeps a player target, keeps a distance band of `leaderKeepDistance` to `leaderKeepDistance + leaderFollowBand` (10 to 14 blocks by default) from the nearest visible player, and commands from there, because a leader's value is command, not brawling.

**How the player notices it.** Hit one zombie in a group and nearby same-type mobs turn toward you; with a zombie leader nearby more of them respond from farther stages, and in a mixed group of zombies and skeletons all of them can turn at once from stage 3. Hit a cow and the herd may scatter, because the animals remember you and the flee behaviour reacts. The effect is strongest in tight groups such as zombie hordes, pillager patrols or animal pens.

**Implementation sketch.** The same damage event as revenge starts the alert. It takes the victim's pressure level and the world's age step and stage at that moment, then finds mobs in a box of the reinforcement radius around the victim, not only of the same type, so a leader zombie of any type is found and mixed groups can be considered. It shuffles the eligible mobs and rolls the chance for each one until the cap is reached: the no-leader chance and cap for a monster without a leader nearby, the leader chance and cap with a leader, and every non-skipped type when mixed groups are on at the world stage. Monsters with no target set the attacker as their target when they can see it. Animals only record the attacker in their memory record. There is no chain reaction: alerted mobs do not alert others. No mixins are needed.

**Main risks.**
- A single hit can pull up to the cap. Combined with revenge, a small mistake can snowball into a large fight. The cap and the separate no-leader cap help.
- Animals get memory but no immediate reaction unless flee is on. The visible "alarm" for animals is really the flee behaviour.
- Mixed groups are limited to a leader and a world stage. Before stage 3 a zombie does not call a skeleton or a husk without a leader's authority, which is predictable but means mixed groups do not coordinate early.
- The query runs on every damaging hit. In a mob farm or a dense raid this can be a lot of box queries.
- The radius is measured from the victim's bounding box, so the effective reach is slightly larger than 16 blocks for wide mobs.
- The attacker can be another mob. A wolf attacking a sheep will alarm the flock and make the sheep remember the wolf. That is plausible, but it can also make predator mods behave oddly.
- Alerted monsters target the attacker even through walls, because the alert does not check whether they can see it. Decide whether the alert needs a line-of-sight check. The last-seen search in 4.3 does not fix this on its own.

**Suggested config.** `reinforcements.enabled` (true), `reinforcementRadius` (16), `reinforcementChance` (0.75), `maxReinforcements` (6), `reinforcementsLevels` ([2, 3]), `reinforcementChanceHigh` (0.9), `maxReinforcementsHigh` (8), `reinforcementChanceMax` (1.0), `maxReinforcementsMax` (12), `reinforcementChanceNoLeader` (0.5), `maxReinforcementsNoLeader` (2), `leaderChance` (0.05), `leaderChanceMax` (0.30), `mixedGroupsFromStage` (3), `leaderAlertCooldownTicks` (100); leader commands use `leader.enabled` (true), `leaderKeepDistance` (10), `leaderFollowBand` (4), `leaderSpeed` (1.0), `leaderCheckTicks` (20), `leaderQueryRadius` (32), `maxAffectedLeaders` (8).

**Grades.**

| Criterion | Grade | Why |
|---|---|---|
| Player-visible impact | 4 | A group turning on you is easy to see. |
| Cool factor | 4 | "They call for help" is a moment players retell. |
| Balance safety | 3 | Capped and chance-based, but six extra attackers can turn a fair fight into a death sentence, especially in caves. |
| Ease of implementation | 4 | One event, a bounded entity query and a simple rule. No mixins. |
| Performance cost | 4 | The query is bounded by a 16 block box and only runs on damage. Dense farms are the exception. |
| Believability | 4 | Social animals and organised monsters calling for help is believable. Same-type-only is a simplification. |
| Vanilla and mod compatibility | 4 | Server-side and toggleable. It can stack with other AI mods and make raids harder. |

**Weighted score: 3.80. Adjustment: 0.00. Final score: 3.80. Tier: good fit.**

### 3.3 Retreat

**Description.** A hostile mob below 35% health (`retreatHealthFraction`) that was hurt in the last 120 ticks (6 seconds) and has a threat runs away from that threat for 50 ticks (2.5 seconds, `retreatDurationTicks`). It then waits 220 ticks (11 seconds, `retreatCooldownTicks`) before it can retreat again. During the retreat it clears its target and moves 14 blocks away at speed 1.3. It gives up the retreat if the threat is more than 28 blocks away. With `tryToHide` on (the default), it tries to run to a point the threat cannot see, checking the straight-away point first and then 30, 60 and 90 degrees to either side at the same distance. The flag is `retreatEnabled`, default `true`.

**Difficulty.** At pressure levels 1 and 2 retreat does nothing. Level 3 and up is the base behaviour, which covers the Nether and the End from the first day, caves and night from world stage 2, and the daylight surface from stage 4. Level 4 and up uses the shorter `retreatCooldownTicksHigh` (140) instead of 220. `retreatLevels` ([3, 4]) holds the lowest level of each step. Its reason is the surroundings and the world's age. The Nether, the End and caves are home ground with walls, drops and lava close by, so a wounded mob there has somewhere to go and a way back. A fresh monster in the open has neither and fights to the end, as in vanilla. On the daylight surface the reason is the world's age: by stage 4 hardened monsters are common, and they break off as their kind does underground.

**How the player notices it.** A zombie or skeleton at low health turns and runs for a couple of seconds, then comes back. In a long fight it repeats roughly every 13.5 seconds. It looks like the mob is trying to survive. At pressure level 4 a retreat that lasts its full duration while the monster is still below 60% health can continue into recovery (section 4.5): it hides out of sight for a while before returning.

**Implementation sketch.** The custom retreat goal is added to every monster when it loads, at a priority that lets it take over from the normal attack goals. The memory record holds the time of the last hurt, the end time of the current retreat and the earliest time of the next retreat. Every 10 ticks the goal works out the threat (the current target or the remembered attacker), clears the target, picks a point 14 blocks away from the threat and moves to it; at the start it chooses among straight away and 30, 60 and 90 degrees to either side, keeping the first of the seven points the threat cannot see when `tryToHide` is on and the straight-away point otherwise. No mixins are needed.

**Main risks.**
- It applies to every monster, including bosses such as the Wither, unless a boss filter is built in. Brain-based mobs such as the Warden may ignore goal-based behaviour, which needs checking. A boss fleeing at 35% health is a large, probably unwanted change, so the filter is a build-time decision.
- It fights with revenge. Revenge re-targets the attacker on its next pass while the retreat goal clears the target every 10 ticks. Without a rule for which one wins, the target can flicker and the mob may re-engage sooner than intended. The simplest rule is that revenge does not run while a retreat is in progress.
- Decide which threat the mob retreats from: the attacker that just hurt it, or its current target. Retreating from the current target can look wrong when a third party lands the hit, for example a zombie that was attacking a villager and is then hit by a player.
- The flee point is a straight line. Danger-aware pathing (4.16) skips destinations at lava, fire, cactus, sweet berry bush, powder snow or a drop deeper than `safePathMaxDrop`, but the path to the point can still cross a hazard.
- 50 ticks is short. In practice the mob may barely leave melee range before it returns.
- The hurt window is 120 ticks. A mob that drops to 35% from a single big hit and then waits will not retreat later, because the hurt is stale.

**Suggested config.** `retreat.enabled` (true), `retreat.tryToHide` (true), `retreatHealthFraction` (0.35), `retreatDurationTicks` (50), `retreatCooldownTicks` (220), `retreatLevels` ([3, 4]), `retreatCooldownTicksHigh` (140). The hurt window (120 ticks) and the give-up distance (28 blocks) have no option names yet.

**Grades.**

| Criterion | Grade | Why |
|---|---|---|
| Player-visible impact | 4 | A mob running away is obvious. |
| Cool factor | 3 | It is a nice moment, but it can also look like pathfinding failure. |
| Balance safety | 2 | Kiting, longer fights and bosses retreating are real risks. Players who rely on finishing a kill may find it tedious. |
| Ease of implementation | 3 | A custom goal, a threat rule and extra memory fields. It is more involved than a single event. |
| Performance cost | 4 | Only retreating mobs navigate, and the start check is cheap. The shared periodic pass is counted under revenge. |
| Believability | 3 | A wounded animal fleeing is believable. A zombie or skeleton doing it is a stretch for vanilla, and bosses doing it is worse. |
| Vanilla and mod compatibility | 3 | It changes core combat pacing and can clash with combat or boss mods. It is toggleable. |

**Weighted score: 3.10. Adjustment: 0.00. Final score: 3.10. Tier: good fit.**

### 3.4 Flee

**Description.** Passive animals run from three things: a remembered attacker within 10 blocks (`passiveFleeRadius`), the nearest monster within 10 blocks, and a player within 7 blocks (`waryPlayerRadius`) who is sprinting or holding a sword or axe in the main hand (`waryOfArmedPlayers`, default `true`). They flee 10 blocks away at speed 1.25 for at least 30 ticks (1.5 seconds), extend the flee while the threat stays close, and stop when the threat is more than 15 blocks away. With `tryToHide` on (the default), an animal tries to run to a point the threat cannot see, checking the straight-away point first and then 30, 60 and 90 degrees to either side at the same distance. Leashed animals, animals that are riding something, and animals in love are skipped. Tamed pets do not treat their owner as a threat. The flag is `fleeEnabled`, default `true`.

**Difficulty.** Level 1 and up is the base behaviour, so animals on the daylight surface of a new world run from a visible threat from the first day. Level 3 and up also uses the wider `waryPlayerRadiusHigh` (10) instead of 7. `fleeLevels` ([1, 3]) holds the lowest level of each step. Its reason is the surroundings and the world's age. Darkness is the first: at night, and anywhere daylight does not reach, an animal sees a threat later, so it runs sooner and keeps its distance from anything armed. In an older world the same holds in the open, because more monsters are hardened and more groups follow a leader, both of which the player can see. Vanilla has no passive animals in the Nether or the End, so animals reach levels 3 and 4 through caves and through the world stage, not through the place alone.

**How the player notices it.** Cows, pigs and sheep bolt before you swing if you sprint at them with a sword. They also scatter when a zombie is nearby. Tamed wolves and cats do not run from their owner.

**Implementation sketch.** The custom flee goal is added to every animal when it loads. To find the threat it checks the remembered attacker first, then looks for the nearest monster and the nearest player in a box around the animal, and picks the nearest of those. A small rule decides whether a player counts as threatening. The destination is a point 10 blocks away from the threat; at the start it chooses among straight away and 30, 60 and 90 degrees to either side, keeping the first of the seven points the threat cannot see when `tryToHide` is on and the straight-away point otherwise. No mixins are needed.

**Main risks.**
- The threat check runs every tick for every animal with the goal and performs up to three entity queries each time. That is the biggest performance risk in the mod. A large animal farm pays for it constantly. Decide on an interval between checks, or on event-driven triggers, before building.
- Any monster within 10 blocks counts, even through a wall or in a cage. Animals near a caged zombie or a spawner may never settle. A line-of-sight check or a settling rule is needed.
- An animal with a rider, such as a saddled pig or horse, is not the same as an animal that is riding something, so the goal can fight the rider's steering. Add a check for having a rider.
- Tamed horses are not covered by the vanilla owner check, which applies to pets such as wolves and cats. Without an owner check for horses, a player holding a sword near their own horse may scare it.
- The flee point is a straight line. Danger-aware pathing (4.16) skips destinations at lava, fire, cactus, sweet berry bush, powder snow or a drop deeper than `safePathMaxDrop`, but the path to the point can still cross a hazard, water or a fence.
- Armed players within 7 blocks are enough to scare animals, even if the player is walking and not looking at them. This can make farms and pens annoying.
- The goal only applies to animals. Fish and squid are not included.

**Suggested config.** `flee.enabled` (true), `flee.tryToHide` (true), `passiveFleeRadius` (10), `waryPlayerRadius` (7), `waryOfArmedPlayers` (true), `fleeLevels` ([1, 3]), `waryPlayerRadiusHigh` (10).

**Grades.**

| Criterion | Grade | Why |
|---|---|---|
| Player-visible impact | 5 | This is a 5 because animals running before you hit them is immediately visible, and the cause is easy to read. |
| Cool factor | 3 | It is a nice detail, but not a story moment on its own. |
| Balance safety | 3 | Passive mobs are not a threat, but making them hard to catch can frustrate hunting and farms. It is toggleable and tunable. |
| Ease of implementation | 4 | One goal plus a few simple rules. No mixins. |
| Performance cost | 2 | Per-tick entity queries for every animal scale badly. This is the main reason it is not higher. |
| Believability | 4 | Prey animals avoiding threats is believable. Fleeing from a monster through a wall is not. |
| Vanilla and mod compatibility | 4 | Server-side and toggleable. It changes vanilla animal behaviour, which may surprise farm or animal mods. |

**Weighted score: 3.60. Adjustment: 0.00. Final score: 3.60. Tier: good fit.**

### 3.5 Summary

| Mechanic | Impact | Cool | Balance | Ease | Perf | Believ. | Compat | Weighted | Adjustment | Final | Tier |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Revenge | 3 | 3 | 4 | 5 | 3 | 4 | 4 | 3.65 | 0.00 | 3.65 | Good fit |
| Reinforcements | 4 | 4 | 3 | 4 | 4 | 4 | 4 | 3.80 | 0.00 | 3.80 | Good fit |
| Retreat | 4 | 3 | 2 | 3 | 4 | 3 | 3 | 3.10 | 0.00 | 3.10 | Good fit |
| Flee | 5 | 3 | 3 | 4 | 2 | 4 | 4 | 3.60 | 0.00 | 3.60 | Good fit |

## 4. New mechanic ideas

The ideas below are sketches, not commitments. Each one has since received its difficulty paragraph, with its steps, numbers per pressure level and in-world reason, when it was implemented; the built behaviour is summarized in [BEHAVIOUR.md](BEHAVIOUR.md) and [ARCHITECTURE.md](ARCHITECTURE.md). Each one lists the player-facing effect, a technical sketch, the main risks, suggested config options and grades. Where I was unsure whether the current Minecraft or Fabric API makes something cheap, the sketch says so. The grades use the criteria and weights from section 2.

### 4.1 Flanking and encircling

**Description.** When several hostile monsters share a target and a living leader zombie is within `flankLeaderRadius` (16 blocks by default) of the target, they pick different approach angles instead of stacking in a line. At most `maxFlankers` (6) monsters of the group flank, chosen nearest the target first; the rest behave normally. Any living `Monster` sharing the target can be a flanker, not only the same type; types in `revenge.skippedTypes` are left out. Each flanker aims for a point at melee distance (2.5 blocks) around the target, offset from the straight line to the target by its own slot angle: the nearest flanker takes the straight line (0 degrees), the next +90/-90, the next +45/-45, the next +135/-135, and so on, drawn from `flankAngleSpread` (180 degrees by default, both sides used with positive and negative sides alternating; values from 0 to 360). The flankers move through their own navigation at the `flankSpeed` multiplier (1.1, no attribute change), re-issued on each `flankCheckTicks` (20) pass while the target is farther than 2.5 blocks; inside melee range steering stops and vanilla attack takes over. The approach point is checked with the shared danger-aware rules; if it is unsafe the next flank angle is tried, and if none is safe the monster is not steered that pass. It never sets or clears a target and does not run while a vanilla attack or panic goal is actively moving the monster, or while another behaviour owns it (retreat, recovery, search, patrol, place-memory detour, backoff, hesitation, kiting, shelter, cover or a giving-up cooldown). If the leader dies or moves out of range, all flanking of that group stops. The flag is `flank.enabled`, default `true`.

**Difficulty.** At pressure level 1 flanking does nothing, so a new world's daylight surface keeps vanilla's conga line. Level 2 and up is the base behaviour: 16-block leader radius and up to 6 flankers. From the second step of `flankLevels` ([2, 3]) and up, `flankLeaderRadiusHigh` (24) replaces 16 and `maxFlankersHigh` (8) replaces 6. `flankLevels` holds the lowest pressure level of each step. The level is taken when a monster's flank steering starts and kept until it ends. Its in-world reason is a leader: surrounding a target takes coordination, and only a living leader zombie brings it about. Without a leader the monsters stack in a line as in vanilla; killing the leader or leading it away ends the flanking of its group at once. The group is also more likely to gather around a leader in the caves, at night, in the Nether and the End and in older worlds, where the pressure level is higher and leaders are more common.

**How the player notices it.** In a group fight, zombies approach from two or three sides instead of forming a conga line. It is most obvious in open terrain and around a player who is backing away. Killing or luring away the leader makes the group fall back into a line.

**Implementation sketch.** No new goal and no custom `PathNavigation` are needed: each pass re-issues the monster's own navigation to its approach point, which vanilla pathfinding handles. Work happens on an interval from the players: every `flankCheckTicks`, each player has the monsters with a target within `flankQueryRadius` (24) queried in one bounded box, and at most the `maxAffectedMonsters` (16) nearest per player are evaluated. A per-server active set of flankers is re-checked on the same pass. Each candidate or active monster makes one bounded query around its target of radius `max(flankRadius, leader radius)` for the monsters sharing that target within `flankRadius` (12) and a living leader within the leader radius; the shared-target monsters are ordered nearest the target first, capped at `maxFlankers` for the level and given slots, and the nearest leader is kept for the death hook. The slot's approach point is built from the target and the monster's position; the candidate angles are checked through the shared danger-aware helper, at most `maxFlankersHigh` columns per pass. Nothing runs per tick and no scan of loaded mobs is made.

**Main risks.** Surrounding a player is strong and can feel unfair in caves. Mobs may jitter between slots as allies move in and out of the group or approach from a different side, and the target point rotates as the monster moves, though the 20-tick interval and the melee stop limit it. Pathfinding may not reach the chosen point, and the danger check covers only the destination column, never the whole path. It can clash with other AI mods and with the front and back line formation when both mechanics steer the same group.

**Suggested config.** `flank.enabled` (true), `flank.flankLeaderRadius` (16), `flank.flankLeaderRadiusHigh` (24), `flank.flankRadius` (12), `flank.flankAngleSpread` (180 degrees), `flank.maxFlankers` (6), `flank.maxFlankersHigh` (8), `flank.flankSpeed` (1.1), `flank.flankLevels` ([2, 3]), `flank.flankCheckTicks` (20), `flank.flankQueryRadius` (24), `flank.maxAffectedMonsters` (16). It reuses `revenge.skippedTypes`.

**Grades.**

| Criterion | Grade | Why |
|---|---|---|
| Player-visible impact | 4 | Being surrounded is obvious. |
| Cool factor | 4 | It reads as coordinated hunting. |
| Balance safety | 2 | Multiple angles make escape much harder, especially with reinforcements. |
| Ease of implementation | 2 | Needs group state and custom approach points. Vanilla goals do not expose slots. |
| Performance cost | 3 | Group queries and per-mob target points, but only for mobs in combat. |
| Believability | 4 | Pack predators do this. Zombies less so, but it still reads as intent. |
| Vanilla and mod compatibility | 3 | Changes combat movement and may clash with other AI mods. |

**Weighted score: 3.15. Adjustment: 0.00. Final score: 3.15. Tier: good fit.**

### 4.2 Front and back line

**Description.** Ranged mobs such as skeletons hold position behind melee allies instead of walking into melee range. If a melee ally is between the skeleton and the target, the skeleton stops and shoots. If the player pushes past the melee line, the skeleton repositions. Melee allies also bunch together in front, so zombies form a loose block rather than a single line and the skeletons use that block as a moving shield. Skeletons aim past their allies, so they do not shoot them.

**How the player notices it.** Skeleton groups feel organised: zombies clump in front and skeletons stay behind the clump. You have to break the line to reach the archers.

**Difficulty.** At pressure level 1 nothing happens, so daylight surface mobs in a new world do not form a line. Level 2 and up is the base formation, and from the second entry of `battleLinesLevels` ([2, 3]) the standoff distance rises from `rangedStandoffDistance` (8) to `rangedStandoffDistanceHigh` (12) and the leader radius from `leaderRadius` (16) to `leaderRadiusHigh` (24). The level is taken when a monster joins the formation and kept until it leaves. Its in-world reason is a leader: a formation is trained behaviour that only a living vanilla leader zombie within the leader radius makes happen, and killing the leader or moving out of its range ends the formation it enabled. Nothing happens at any level without a leader. Types in `revenge.skippedTypes` never take part. The formation reuses `battleLinesCheckTicks` for its periodic work.

**Implementation sketch.** Work runs on an interval from the players rather than in a per-tick `Goal`. Each player has one bounded query around them; for every ranged or melee monster considered, a small query finds the allies sharing its target and a leader check looks for a living leader. A pure rule chooses the ranged standing point behind the nearest melee ally (or says the line is outside the standoff and leaves vanilla alone) and the melee group centre with distinct lateral offsets. The server code moves the monster through its own navigation at a speed multiplier, re-issuing the destination on the pass, and yields whenever the vanilla goal is busy or in melee range. The pure rules are separate from the server code and unit-tested; the game tests use a real server. The hard part is stopping two skeletons from choosing the same spot, which the member selection and the offset geometry handle.

**As built.** The `formation` package adds no goal, mixin, attribute, sound or attack to mobs. A formation belongs to a living leader zombie (recognised by the game's `leader_zombie_bonus` modifier) within `leaderRadius` (16, or `leaderRadiusHigh` 24 from the second `battleLinesLevels` entry) of the monster; nothing happens without one. Every `battleLinesCheckTicks` (20), each player has the monsters within `battleLinesRadius` (24) queried in one bounded box, capped at the `maxAffectedMonsters` (16) nearest per player, and active members are re-checked from a small per-server set on the same pass. Monsters sharing the same target are split into melee (`Monster`, not a `RangedAttackMob`, not in `revenge.skippedTypes`) and ranged (`RangedAttackMob`), up to `maxLineAllies` (4) nearest the target of each kind. A ranged monster with at least one melee ally sharing its target moves through its own navigation at the `battleLinesSpeed` multiplier (1.1, no attribute change) to a standing point about two blocks behind the nearest melee ally on the line from the target through the ally, at most `rangedStandoffDistance` (8, or `rangedStandoffDistanceHigh` 12) from the target; when the nearest melee ally is at or beyond the standoff distance it stays with the line and lets the vanilla ranged attack goal work. While the vanilla ranged goal is busy in its attack (`isUsingItem`, drawing or charging), navigation is not called and the move is issued only between shots; if the player pushes past the line the point is recomputed on the next pass. A melee monster with at least one other melee ally sharing its target within `cohesionRadius` (6), when `meleeCohesionEnabled` is true and its target is farther than 2.5 blocks (outside vanilla attack range), steers toward the group's centre: the average position of the selected melee members nudged 0.5 blocks toward the target, with a distinct lateral offset of 0.4 blocks per slot so members do not stack on one block. Both destinations are re-issued each pass. Steering ends when the monster loses its target, the leader dies or moves out of range, the target is in melee attack range, the vanilla goal is busy, the nearest ally is at or beyond the standoff, the monster loses its ally or place in the cap, it dies, leaves the level, or the mechanic is off. Aiming past allies so skeletons do not shoot them is not changed. Cost: no per-tick work and no scan of loaded mobs; each pass does one bounded query per player, then each considered monster (the capped new ones plus the active set) does at most one ally query of radius `rangedStandoffDistanceHigh` or `cohesionRadius` and one leader query of radius `leaderRadiusHigh`.

**Main risks.** Skeletons may stop shooting while repositioning. Tight caves leave no room for a back line. Clumping makes area attacks and sweep attacks stronger against the mobs, and a tight group can block its own path. It makes ranged groups stronger. The mod does not add a positioning goal, so vanilla movement goals can compete with the navigation call between passes, and skeletons still shoot past the line only as vanilla aiming allows.

**Suggested config.** `battleLines.enabled` (true), `leaderRadius` (16), `leaderRadiusHigh` (24), `rangedStandoffDistance` (8), `rangedStandoffDistanceHigh` (12), `maxLineAllies` (4), `meleeCohesionEnabled` (true), `cohesionRadius` (6), `battleLinesRadius` (24), `battleLinesSpeed` (1.1), `battleLinesLevels` ([2, 3]), `battleLinesCheckTicks` (20), `maxAffectedMonsters` (16). It reuses `revenge.skippedTypes`.

**Grades.**

| Criterion | Grade | Why |
|---|---|---|
| Player-visible impact | 3 | Visible in mixed groups, easy to miss in a solo fight. |
| Cool factor | 3 | It looks tactical, but quietly. |
| Balance safety | 3 | Stronger groups, but the player can still break the line. |
| Ease of implementation | 3 | A custom positioning goal on top of the existing ranged attack. |
| Performance cost | 3 | Ally queries for ranged mobs in combat. |
| Believability | 4 | Ranged units staying behind melee is a real tactic. |
| Vanilla and mod compatibility | 4 | Server-side, no client, limited overlap. |

**Weighted score: 3.15. Adjustment: 0.00. Final score: 3.15. Tier: good fit.**

### 4.3 Searching the last-seen position

**Description.** When a mob loses sight of its target, it goes to the last place it saw the target and looks around for a few seconds. It may choose a nearby spot with a clear line of sight to that position instead of standing on the exact block, so it can attack if the target is still there. It does not know where the target moved after it broke line of sight. When it reaches the position and cannot see the target, or can see that the target is not there, it stops searching and returns to normal behaviour. This replaces instant forgetting with a short, bounded search.

**Difficulty.** At pressure level 1 the search does nothing, so a daylight surface mob in a new world loses its target as vanilla does. Level 2 and up is the base behaviour: the mob walks to the last-seen position and looks around for `searchDurationTicks` (100) within `searchRadius` (8). Level 4 and up uses the longer `searchDurationTicksHigh` (200) and the wider `searchRadiusHigh` (12). `searchLevels` ([2, 4]) holds the lowest level of each step; the level is taken when the search starts and kept until it ends. Its reason is the surroundings and the world's age. Darkness and night are where a player hides from a mob, so a mob that loses sight behind a corner searches where it last saw the player; in an older world mobs are more persistent and do the same in the open. Types in `revenge.skippedTypes` never search; retreating monsters never search, and a retreat abandons a running search. The search reuses `general.tickIntervalTicks` for its periodic work.

**How the player notices it.** You break line of sight behind a wall, and the zombie walks to the corner where it last saw you, checks the likely angle, then leaves when you are not there. Hiding still works if you move away.

**Implementation sketch.** Store the last-seen position and time in the mob's memory record. A `Goal` moves to that position, or to a nearby candidate with line of sight to it, then plays a look-around behaviour by rotating the look control or wandering in a small radius. Before re-targeting, check line of sight to the target, not just distance. No mixins are needed. The main uncertainty is how to make the mob look around convincingly and how to pick a good attack position without a custom pathfinder.

**As built.** The mechanic adds no goal to mobs. `MobMemory` records the last-seen position, the time it was seen and the target's UUID; a hit records a visible attacker (as revenge already did), and the giving-up chase tracker updates it whenever a monster near a player can see its current target, on the same bounded per-player query capped by `maxTrackedMobs`. A per-server watch set of those monsters is checked on `general.tickIntervalTicks` for a lost target; a monster at level 2 or higher with a last-seen position younger than `searchMemorySeconds` (30, 600 ticks) starts searching at the level taken at that moment, unless it is a skipped type, retreating, backing off under strength in numbers or threat assessment (or hesitating), or still in a giving-up cooldown; a backoff blocks the start for its whole duration and once it ends a search can start only if a fresh last-seen position is still remembered, with no target carried across the backoff. The mob navigates through its own navigation at the `searchSpeed` multiplier (1.0, no attribute change) to the last-seen block or, with `searchAttackPosition` on (the default), to the first standing point with a clear block path and line of sight to it: four cardinal offsets and the diagonals one block away, then the same directions on a ring at `searchRadius` (or `searchRadiusHigh`), nearest first, at most sixteen candidates checked once at the start, falling back to the last-seen block. When it arrives it stops navigating and every interval turns its look control toward the next of four directions around the last-seen position, repeating, until `searchDurationTicks` (or `searchDurationTicksHigh`) from the start. It ends early when the mob sees the lost target again (one entity lookup and line-of-sight check per searching mob per interval), gets any new target, starts a retreat, dies or leaves the level, or when the mechanic is off; the search never sets a target and never makes a mob chase through a wall. With `searchRequiresLineOfSight` false the mob records the target's position and treats it as seen through walls (kept for parity with the option list above; the default true is the normal behaviour). With `searchAttackPosition` false it always walks to the exact last-seen block. The pure end state `SearchEnd.FINISHED_NOT_FOUND` (recorded by `SearchManager.lastEnd`) is the clean hook for the patrol in 4.21: after a search that ends by its duration without finding the target, a patrol around the same last-seen position may follow at the patrol's own levels. Cost: no entity queries and no per-tick work; the watch set is bounded by the chase tracker's capped per-player results, each interval does one map lookup per watched mob and one entity lookup and sight check per searching mob, and a start checks at most sixteen candidates with bounded block rays once.

**Main risks.** Mobs may cluster at the last-seen spot. The search can keep a mob in a fight longer than expected. It may interact with vanilla `HurtByTargetGoal`. Revenge and reinforcements re-target through walls unless they get the same line-of-sight check, so this search does not remove clairvoyance on its own. A longer patrol after the search is covered in 4.21.

**Suggested config.** `search.enabled` (true), `searchMemorySeconds` (30), `searchDurationTicks` (100), `searchDurationTicksHigh` (200), `searchRadius` (8), `searchRadiusHigh` (12), `searchSpeed` (1.0), `searchLevels` ([2, 4]), `searchRequiresLineOfSight` (true), `searchAttackPosition` (true). It also reuses `general.tickIntervalTicks` and `revenge.skippedTypes`.

**Grades.**

| Criterion | Grade | Why |
|---|---|---|
| Player-visible impact | 3 | Noticeable when hiding, less so in open combat. |
| Cool factor | 4 | "It is looking for me" is a strong moment. |
| Balance safety | 4 | Adds tension without a large power increase. |
| Ease of implementation | 3 | One new memory field and a goal. |
| Performance cost | 4 | No per-tick scans. Only mobs that lost a target search. |
| Believability | 4 | Animals and hunters search for lost prey. |
| Vanilla and mod compatibility | 4 | Server-side and toggleable. |

**Weighted score: 3.65. Adjustment: 0.00. Final score: 3.65. Tier: good fit.**

### 4.4 Threat assessment

**Description.** A mob looks at the opponent's armour, main-hand weapon, health and nearby allies before deciding to attack, wait for help or back off. A lone zombie may hesitate against a fully armoured player, while three zombies may commit. The decision is coarse and readable, not a full combat sim. The mechanic is off by default.

**Difficulty.** Nothing happens at pressure levels 1 and 2. From the first entry of `threatLevels` ([3, 4]) a monster with a visible target within `threatAssessRadius` is the base behaviour: a lone monster weighs the opponent's armour, weapon and health against its own health and nearby living allies, and waits or backs off when the opponent is clearly stronger. From the second entry and up the `levelBonus` is 0.5, added to the margin so monsters commit more readily in harder places, and any monster type counts as an ally (in place of same-type only). The level is taken when the hesitation or backoff starts and kept until it ends. Its in-world reason is experience: reading an opponent is the mark of monsters that have survived fights in home ground such as caves, the Nether and the End, or in older worlds where the same monsters are more hardened, not of fresh daylight mobs.

**How the player notices it.** Mobs sometimes hold back when you are clearly stronger, and press when they outnumber you. It is subtle but changes how groups feel.

**Implementation sketch.** A pure helper scores the opponent as `opponentStrength = armourPoints / 20 * threatArmourWeight + weaponScore + (1 - opponentHealthFraction) * 0.5`, where `weaponScore` is 1.0 for a sword or axe, 0.6 for a bow, crossbow or trident and 0.2 for any other item, including an empty hand. It scores the monster as `ownStrength = 0.5 + min(nearbyAllies, 6) * threatAllyWeight + ownHealthFraction * 0.5`, where `nearbyAllies` counts living monsters within `threatAllyRadius` (default 12), same type plus any other `Monster` from the second step up, excluding types in `revenge.skippedTypes`. The margin is `opponentStrength - ownStrength + levelBonus` (the 0.5 bonus from the second step up). A margin above 0 and at or below `threatBackOffMargin` (default 1.0) means wait; above that margin it means back off; equal or negative means attack as normal. A waiting monster clears its target, stands its ground and looks at the opponent for up to `threatHesitationTicks` (default 40), and ends the wait early when the opponent is farther than `threatAssessRadius` (default 12), re-assessment is no longer a wait, it is attacked again, the opponent dies or leaves, or the mechanic is off. A backing-off monster clears its target and moves through its own navigation at speed 1.1 to `threatBackOffDistance` (default 10) away from the opponent, re-chosen each pass with the shared danger-aware destination check, for up to `threatBackOffTicks` (default 60); after a backoff that times out, `threatCooldownTicks` (default 100) must pass before it hesitates or backs off again. Revenge's re-acquire pass skips a hesitating or backing-off monster, while a new hit still targets at once. No goal, mixin, attribute, sound or ability is added. The server work runs on `threatCheckTicks` (default 20) from the players: one bounded query per player of `threatAssessRadiusHigh` (default 16) for monsters with a target, capped at `maxAssessedMonsters` (default 16 nearest per player per pass), then one bounded ally query within `threatAllyRadius` per assessed monster; active hesitations and backoffs are re-checked from a per-server set with no entity query, and nothing runs per tick or scans loaded mobs. Worst case per pass is one monster query per player plus `maxAssessedMonsters` evaluated monsters per player (each one ally query and one line-of-sight check to its target) plus the active set.

**Main risks.** Mobs may refuse to fight, which feels broken. It can trivialise fights for geared players. Bad thresholds can make mobs suicidally brave or cowardly. The check works from the players, so a monster with a target far from every player is not assessed.

**Suggested config.** `threat.enabled` (false), `threatArmourWeight` (0.5), `threatAllyWeight` (0.5), `threatBackOffMargin` (1.0), `threatHesitationTicks` (40), `threatBackOffTicks` (60), `threatBackOffDistance` (10), `threatCooldownTicks` (100), `threatAllyRadius` (12), `threatAssessRadius` (12), `threatAssessRadiusHigh` (16), `threatLevels` ([3, 4]), `threatCheckTicks` (20), `maxAssessedMonsters` (16).

**Grades.**

| Criterion | Grade | Why |
|---|---|---|
| Player-visible impact | 3 | Players notice hesitation, but may read it as a bug. |
| Cool factor | 4 | It makes mobs feel like they are thinking. |
| Balance safety | 3 | Can make fights too easy or too swingy depending on tuning. |
| Ease of implementation | 2 | Many inputs and a delicate integration with targeting. |
| Performance cost | 3 | Small per-mob checks, but they run in combat. |
| Believability | 4 | Animals do assess threats. |
| Vanilla and mod compatibility | 3 | Changes targeting, which many mods also touch. |

**Weighted score: 3.15. Adjustment: 0.00. Final score: 3.15. Tier: good fit.**

### 4.5 Retreating to recover

**Description.** A hurt mob does not just run for two seconds. It breaks line of sight, waits out of range, and only returns when it has recovered enough or after a fixed rest. This is an extension of the core retreat, not a separate behaviour. It gives the retreat a purpose beyond a short pause.

**How the player notices it.** A wounded zombie disappears behind a tree or a corner, waits for up to ten seconds, then comes back. If you chase it, it keeps running. If you leave, it may return later. No healing is applied: the wait is the recovery, and it is a waiting game rather than regeneration.

**Difficulty.** Nothing happens at pressure levels 1, 2 and 3: a retreat there ends as in 3.3. Level 4 only is the single step, `recoverLevels` ([4]). That covers the End, the late-game structures and every place in an old world from world stage 4, as well as caves and night in an older world. Its in-world reason is the world's age and the place: in the hardest places and oldest worlds a wounded monster has somewhere to lurk and waits out its wound instead of running straight back. A fresh world's daylight surface never recovers, so it stays close to vanilla.

**Implementation sketch.** This extends the retreat of 3.3 in the `retreat` package rather than adding a separate behaviour or a goal. When a retreat ends by its duration (not because the threat got too far, the mob died or left, or the mechanic was switched off) and the monster's health is still strictly below `recoverHealthFraction` at the pressure level kept from the retreat start, the retreat's per-server state holds a recovering entry instead of setting the cooldown. The target stays cleared. If the threat can see the monster when recovery starts, the monster moves once through its own navigation at the `recoverSpeed` multiplier, with no attribute change, to the best safe point from the existing hiding candidates around the threat at `retreatDistance`, using the shared hiding and danger-aware helpers; if the threat cannot see it, it holds position and does not move. Recovery lasts at most `recoverMaxTicks` on the existing `general.tickIntervalTicks` pass and ends early when the threat is farther than `recoverSafeDistance` or gone, when a new hit from a living attacker lands (which restarts the normal reaction, and a new retreat may start if its cooldown allows), when the monster dies or leaves the level, or when the mechanic is off. The retreat cooldown starts when the recovery ends, so the total wait is the retreat duration plus the recovery and the monster cannot chain recoveries without a new hit. Revenge's re-acquire pass and the other movement behaviours skip a recovering monster, while a new hit still reacts at once. No healing is added: the mod never applies effects or changes stats, and natural regeneration stays whatever the game gives the mob. Cost is bounded: the recovering set is a small per-server map checked on `tickIntervalTicks`, with one map lookup per recovering mob plus at most one line-of-sight check and a few destination block reads once at the start, no scan of loaded mobs and no per-tick work.

**Main risks.** Long chases become tedious. Mobs may hide forever. It overlaps the core retreat and could make fights drag. Recovery at level 4 only limits it to the hardest places and oldest worlds; it is a bounded wait, not infinite hiding.

**Suggested config.** `recover.enabled` (true), `recover.recoverHealthFraction` (0.6), `recover.recoverMaxTicks` (200), `recover.recoverSafeDistance` (16), `recover.recoverSpeed` (1.0), `recover.recoverLevels` ([4]).

**Grades.**

| Criterion | Grade | Why |
|---|---|---|
| Player-visible impact | 3 | Noticeable, but similar to the core retreat. |
| Cool factor | 3 | A smarter retreat, not a new idea. |
| Balance safety | 2 | Longer fights and more kiting. |
| Ease of implementation | 3 | Builds on the core retreat, but needs a recovery rule. |
| Performance cost | 4 | Only for retreating mobs. |
| Believability | 4 | Wounded animals rest and return. |
| Vanilla and mod compatibility | 3 | Changes combat pacing. |

**Weighted score: 3.00. Adjustment: -0.10. Final score: 2.90. Tier: weak fit.**

It builds on retreat, which has a balance grade of 2 and has to share its target with revenge, so its score assumes a base that needs careful decisions before it works well. The deduction reflects that dependency; it is not larger because the idea itself is sound once the base is solid.

### 4.6 Strength in numbers

**Description.** A monster compares the number of nearby players it can see with the number of nearby allies it can see. On a `numbersCheckTicks` interval (20 ticks by default) it works from the players: each monster within `numbersRadius` (12) of a player is evaluated, with at most `maxAffectedMobs` (16) nearest monsters per player per pass. A player counts when it is alive, in the same level, not creative or spectator, within `numbersRadius` of the monster and in line of sight from the monster's eyes to the player's eyes. An ally counts when it is a living monster within `numbersRadius` in line of sight, excluding the monster itself: first a monster of the same entity type, and from pressure level 4 any `Monster`, except types in `revenge.skippedTypes` (the Wither, the Warden and the Zombified Piglin by default). Alarmed, fleeing or other state does not change a count. The monster is outnumbered when `visiblePlayers > visibleAllies + advantage`, where the advantage is `numbersAdvantage` (2) below the second entry of `numbersLevels` and `numbersAdvantageHigh` (1) at the second entry and above. So a lone monster facing three players backs off at the base step, facing two it stands, and a pack of three monsters facing four players stands.

An outnumbered monster backs off: it clears its target, stops its current navigation and moves through its own navigation at the `numbersBackoffSpeed` multiplier (1.1, no attribute change) toward a point `numbersBackoffDistance` (10) from the nearest counted player on the ray away from that player (or one block further away when it is already at least that far; +X when positions coincide), for `numbersBackoffTicks` (60). The destination is re-checked on the same interval. The backoff ends early when the monster is no longer outnumbered, gets a target (starts an attack; a new hit still targets at once as usual), dies, leaves the level, the mechanic is off, or another behaviour takes over (a retreat, a search, a giving-up cooldown, or a vanilla panic or avoid goal; those are left to move the monster). It never sets a target and never changes how reinforcements, revenge or retreat start. After a backoff ends by its duration, `numbersCooldownTicks` (100) must pass before the monster backs off again. While a monster is backing off, revenge's re-acquire pass skips it (a new hit still targets at once), consistent with retreat. The flag is `numbers.enabled`, default `true`; types in `revenge.skippedTypes` never back off and never count as allies.

The same mechanic gathers a group before the attack. A melee monster or a creeper (`Monster` that is not a `RangedAttackMob`; ranged monsters such as skeletons keep shooting and never wait) that has a valid living player target it can see within `numbersGatherRadius` (12) and has arrived within `numbersHoldDistance` (6) of the player waits for its allies instead of engaging, when at least one other monster targeting that player or already waiting for it is within `numbersGatherRadius`, the group of arrived or waiting monsters is below the group size target, and an ally is still coming. It does not start while the monster is backing off, retreating or recovering, searching, patrolling, hesitating, kiting, under cover, sheltering, breaching, in a giving-up cooldown or in a threat or pack state. The group size target is `numbersGatherGroupSize` (3) below the second `numbersGatherLevels` entry and `numbersGatherGroupSizeHigh` (4) at that entry and above, plus `numbersGatherLeaderBonus` (2) when a living leader zombie is within `reinforcementRadius` of the player. A monster that arrives while the others are still coming waits only when the arrived or waiting group is below the target; as soon as enough are there, or no other ally within the radius is still coming, the group is released. While waiting the monster clears its target (so vanilla attack goals and the creeper fuse do not run), stops its navigation, stands at its hold position (when closer to the player than `numbersHoldDistance` it steps back to that distance on the ray away from the player through its own navigation at speed 1.0; at or beyond it holds still) and looks at the player. A creeper therefore holds at least `numbersHoldDistance` (6) blocks away, outside its 3-block swell range, and does not start its fuse. The wait lasts at most `numbersGatherWaitTicks` (80) below the second `numbersGatherLevels` entry and `numbersGatherWaitTicksHigh` (120) at that entry and above, and ends early when the group is released, nobody else targeting the player is left in the radius after others waited together, a living attacker hits the monster (it reacts at once as a new hit does), the player comes within `numbersHoldDistance` of it, the monster dies or leaves the level, the target dies or leaves, another behaviour takes over, or the gathering behaviour is off. On release the monster gets its remembered target back only when it is still valid and in line of sight, with the same validity as revenge (no creative or spectator players); otherwise it drops the wait and normal behaviour takes over, where a search can start. While waiting the monster is skipped by revenge's re-acquire pass, does not start a search, is not tracked as a chase for giving up, and is not backed off by the strength-in-numbers backoff or threat assessment. It never changes how the count works; because its target is cleared while waiting it counts as an ally only through its target. A lone monster never waits: with no other monster targeting the player within the radius it attacks at once. The flag is `numbersGatherEnabled`, default `true`; types in `revenge.skippedTypes` never wait.

**Difficulty.** Nothing happens at pressure level 1, so a new world on the daylight surface keeps vanilla's numbers. Level 2 and up is the base behaviour (`numbersLevels` [2, 3]): same-type allies count and the advantage is `numbersAdvantage` (2). Gathering runs from its own base step (`numbersGatherLevels` [2, 4]): from level 2 melee monsters and creepers wait in groups of `numbersGatherGroupSize` (3) for up to `numbersGatherWaitTicks` (80), and at level 4 and up the group target rises to `numbersGatherGroupSizeHigh` (4) and the wait to `numbersGatherWaitTicksHigh` (120). At the second entry (level 3 and up) the advantage falls to `numbersAdvantageHigh` (1), so a lone monster backs off from two players as well as three. At pressure level 4 and up any `Monster` counts as an ally, not only the same entity type, except the types in `revenge.skippedTypes`, so mixed groups stand together. `numbersLevels` and `numbersGatherLevels` hold the lowest level of each step; the level is taken when the backoff or wait starts and kept until it ends. The reason is the surroundings, the world's age and its leaders: fighters and prey read numbers, so in caves and at night a lone monster backs off from a group while a pack waits for its stragglers before jumping in together, and in harder places and older worlds monsters stand together, wait in larger groups and follow a leader's orders (`numbersGatherLeaderBonus` 2). The player can see the cause: the counted players and allies are in sight, a backing-off monster turns away without a target, and a waiting monster stands facing the player with no target while its group gathers. The options are `numbers.enabled` (true), `numbersRadius` (12), `numbersAdvantage` (2), `numbersAdvantageHigh` (1), `numbersLevels` ([2, 3]), `numbersBackoffTicks` (60), `numbersBackoffDistance` (10), `numbersBackoffSpeed` (1.1), `numbersCooldownTicks` (100), `numbersCheckTicks` (20), `maxAffectedMobs` (16), `numbersGatherEnabled` (true), `numbersGatherLevels` ([2, 4]), `numbersGatherRadius` (12), `numbersGatherGroupSize` (3), `numbersGatherGroupSizeHigh` (4), `numbersGatherLeaderBonus` (2), `numbersGatherWaitTicks` (80), `numbersGatherWaitTicksHigh` (120) and `numbersHoldDistance` (6).

**How the player notices it.** A single zombie backs off when three players approach, and at level 3 and up even from two. A pack of three holds its ground against four, and in a harder place or older world a mixed group of zombies and skeletons stands together. In a cave or at night the nearest zombie, or a creeper outside six blocks, stops and faces the player until its pack arrives, then the group attacks together. It makes group size matter.

**Implementation sketch.** A pure rule in the `numbers` package decides the comparison, the advantage and ally rule per level, the backoff destination, the start and end conditions and the cooldown, and a sibling pure rule decides the gathering start and end conditions, the hold position, the group size target with a leader and the target restore rule; unit tests cover those without a server. On the server the check runs every `numbersCheckTicks`: each player has the monsters within the largest of `numbersRadius`, `numbersGatherRadius` and `reinforcementRadius` queried in one bounded box, sorted by distance; up to `maxAffectedMobs` nearest are evaluated for a backoff per player and active backoffs are re-checked from a small per-server active set on the same pass, while the same list gives the gather group counts and the leader check, and up to `maxAffectedMobs` nearest arriving monsters are evaluated for waiting. Each evaluated backoff monster does one bounded player query and one bounded monster query in a box of `numbersRadius` around itself; line of sight is vanilla's eye-to-eye check. A per-server map holds active backoffs and cooldowns by mob UUID, and a per-server waiting set holds waiting mobs by UUID; revenge's re-acquire pass asks `NumbersManager.isBackingOff` and `NumbersManager.isWaiting`, and the backoff, threat, search and chase passes ask `NumbersManager.isWaiting`. No goals are added to mobs and no mixins are needed.

**Main risks.**
- Mobs may flee too often if the advantage is set too low, making fights feel empty.
- Line of sight means a wall hides both players and allies, so counts do not come from through walls.
- At level 4 mixed types count as allies and can stack with reinforcements; the cap and the options allow tuning.
- A backing-off monster has no target; while it is still outnumbered it clears a new target again on the next check, though the new hit targets at once as usual.
- Waiting monsters can look passive while standing at the hold distance; the wait is bounded, a hit or the player stepping within the hold distance releases them at once, and a lone monster never waits.
- The gather group counts monsters within `numbersGatherRadius` of the player without line of sight, so the group can wait for an ally that is still walking around a corner.

**Suggested config.** `numbers.enabled` (true), `numbersRadius` (12), `numbersAdvantage` (2), `numbersAdvantageHigh` (1), `numbersLevels` ([2, 3]), `numbersBackoffTicks` (60), `numbersBackoffDistance` (10), `numbersBackoffSpeed` (1.1), `numbersCooldownTicks` (100), `numbersCheckTicks` (20), `maxAffectedMobs` (16), `numbersGatherEnabled` (true), `numbersGatherLevels` ([2, 4]), `numbersGatherRadius` (12), `numbersGatherGroupSize` (3), `numbersGatherGroupSizeHigh` (4), `numbersGatherLeaderBonus` (2), `numbersGatherWaitTicks` (80), `numbersGatherWaitTicksHigh` (120), `numbersHoldDistance` (6). It reuses `revenge.skippedTypes`.

**Grades.**

| Criterion | Grade | Why |
|---|---|---|
| Player-visible impact | 4 | Group behaviour changes are visible. |
| Cool factor | 4 | It makes numbers feel meaningful. |
| Balance safety | 3 | Can make fights too easy or too hard depending on the threshold. |
| Ease of implementation | 3 | Simple counts, but needs a caching layer. |
| Performance cost | 3 | Periodic AABB queries. |
| Believability | 4 | Animals and people do read numbers. |
| Vanilla and mod compatibility | 4 | Server-side and toggleable. |

**Weighted score: 3.55. Adjustment: 0.00. Final score: 3.55. Tier: good fit.**

### 4.7 Villagers run to the nearest iron golem

**Description.** When a villager is threatened, it runs toward the nearest iron golem instead of only panicking in place. If no golem is nearby, it uses the normal flee behaviour. This makes villages feel like they have a plan.

**Difficulty.** At pressure level 1 nothing changes, so a fresh surface village in a new world panics as in vanilla. Level 2 and up is the base behaviour: a panicking villager runs to the nearest iron golem within `golemSearchRadius` (24) blocks. From the second step at level 3 and up the search radius is `golemSearchRadiusHigh` (32) instead. `villageShelterLevels` ([2, 3]) holds the lowest level of each step; the level is taken when the shelter run starts and kept until it ends. Its reason is the people and their defender: villagers run to their golems, and a village learns to depend on its golems at night and in harder places, and in older worlds in daylight too, looking for them sooner and from farther away. The options are `villageShelter.enabled` (true), `golemSearchRadius` (24), `golemSearchRadiusHigh` (32), `villagerShelterDuration` (200), `villagerShelterCooldownTicks` (100), `villagerRunSpeed` (1.2), `villageShelterLevels` ([2, 3]), `villageShelterCheckTicks` (20) and `maxAffectedVillagers` (16).

**How the player notices it.** During a raid or a zombie attack, villagers cluster around the golem. It is easy to see and easy to understand.

**Implementation sketch.** A `Goal` for `Villager` that finds the nearest `IronGolem` within a radius and moves to it. Villagers already have panic and avoid goals, so this can be a higher-priority goal while a threat is near. The golem already targets hostile mobs, so no new combat code is needed.

**Main risks.** Villagers may bunch up and block each other. They may run past a closer safe house. Golems can be kited away, leaving the villagers exposed.

**Suggested config.** `villageShelter.enabled` (true), `golemSearchRadius` (24), `golemSearchRadiusHigh` (32), `villagerShelterDuration` (200), `villagerShelterCooldownTicks` (100), `villagerRunSpeed` (1.2), `villageShelterLevels` ([2, 3]), `villageShelterCheckTicks` (20), `maxAffectedVillagers` (16).

**Grades.**

| Criterion | Grade | Why |
|---|---|---|
| Player-visible impact | 4 | Visible in every raid. |
| Cool factor | 4 | Villagers acting with a plan is a good moment. |
| Balance safety | 3 | Makes villages safer, which can trivialise raids or make them longer. |
| Ease of implementation | 3 | A goal plus a golem query. |
| Performance cost | 3 | Queries only for panicking villagers. |
| Believability | 4 | People run to defenders. |
| Vanilla and mod compatibility | 4 | Server-side, fits vanilla village design. |

**Weighted score: 3.55. Adjustment: 0.00. Final score: 3.55. Tier: good fit.**

### 4.8 Animals spread the alarm

**Description.** When one animal starts to flee, other animals of the same type nearby also start to flee, even if they have not seen the threat. Each newly alarmed animal then passes the alarm on to same-type animals it can see within a shorter hop distance, so the alarm can travel along a chain of animals that can see each other, any distance, until there is a gap with no visible herd-mate in range. The herd reacts as a group. The effect fades after a short time and a cooldown stops an animal being alarmed again. An alarmed animal uses the same hiding rule as flee when it chooses where to run.

**How the player notices it.** You approach one cow and the whole field bolts. It is one of the most visible changes in the list.

**Implementation sketch.** On a real flee start, query `Animal` entities of the same type in `herdAlarmRadius` and give them a short alarm memory or a direct flee trigger by distance only, up to `herdAlarmMax` nearest first. On each flee check pass after an animal was alarmed, that animal queries same-type animals within `herdAlarmHopDistance`, checks eye-to-eye line of sight with a vanilla raycast and alarms up to `herdAlarmMax` nearest visible ones; they pass it on in the following pass. The chain uses the same skipped-animal rules, pressure level and per-animal cooldown, so it cannot loop or re-trigger inside the cooldown. Alarmed animals never start another distance-only ring.

**Main risks.** Hunting becomes harder. Large farms may constantly stampede. The first ring spreads through walls, and the alarm no longer stops after one radius: it travels as far as a line-of-sight chain of herd-mates reaches and stops where animals cannot see each other or no herd-mate is within the hop distance. Each alarmed animal costs one bounded query and up to `herdAlarmMax` line-of-sight checks on the next pass.

**Suggested config.** `herdAlarmEnabled` (true), `herdAlarmRadius` (12), `herdAlarmHopDistance` (12), `herdAlarmMax` (8), `herdAlarmCooldownTicks` (100).

**Grades.**

| Criterion | Grade | Why |
|---|---|---|
| Player-visible impact | 5 | This is a 5 because a whole herd moving at once is impossible to miss. |
| Cool factor | 4 | It is a classic herd moment. |
| Balance safety | 3 | Passive mobs only, but harder hunting and farms. |
| Ease of implementation | 4 | Reuses the reinforcement query and the memory record. |
| Performance cost | 3 | One query per flee start, with a cap. Panic can still spread. |
| Believability | 5 | This is a 5 because herd animals really do this. The alarm is local and short, so it does not remove the player's ability to hunt. |
| Vanilla and mod compatibility | 4 | Server-side and toggleable. |

**Weighted score: 4.00. Adjustment: 0.00. Final score: 4.00. Tier: strong fit.**

### 4.9 Parents defend young

**Description.** Hitting a baby animal makes nearby adults of the same species turn on the attacker. Adults without an attack goal would need one added, so this changes passive mobs into occasional threats. It is memorable but risky.

**How the player notices it.** You hit a baby cow and the adults nearby come at you. It is surprising the first time.

**Implementation sketch.** On damage to a baby `AgeableMob`, find nearby adults of the same type and give them a temporary attack goal or set their target. Passive mobs do not have melee goals by default, so this needs a small custom goal and a damage source. It is doable, but it touches combat for species that were never meant to fight.

**Main risks.** Cows and pigs attacking players is odd. Farms become dangerous. It can be exploited to pull animals into a fight. It may clash with mods that add passive animals.

**Suggested config.** `defendYoungEnabled` (false), `defendYoungRadius` (10), `defendYoungDamage` (2.0), `defendYoungDurationTicks` (100).

**Grades.**

| Criterion | Grade | Why |
|---|---|---|
| Player-visible impact | 4 | A parent charging is memorable. |
| Cool factor | 4 | It is a strong story moment. |
| Balance safety | 2 | Turning passive mobs into attackers can be unfair and breaks farm expectations. |
| Ease of implementation | 2 | Needs a new attack goal for mobs that have none. |
| Performance cost | 4 | Only on damage to a baby. |
| Believability | 4 | Real parents defend young, but cows charging a player is a stretch. |
| Vanilla and mod compatibility | 3 | Changes passive mob behaviour and may clash with animal mods. |

**Weighted score: 3.25. Adjustment: 0.00. Final score: 3.25. Tier: good fit.**

### 4.10 Shelter from sunlight

**Description.** Undead mobs that the game burns in daylight (`BURN_IN_DAYLIGHT`) move toward shade, water or a roof before they catch fire. They do not become smarter fighters; they just avoid a predictable death. On a `sunShelterSearchTicks` interval (40 by default) the mechanic works from the players: each player has the sun-burning undead within `sunShelterRadiusHigh` (12) queried in one bounded box and at most `maxAffectedSunMobs` (16) nearest are evaluated, with active runs re-checked from a small per-server set. An evaluated mob at the first `sunShelterLevels` entry (2) or above looks for the nearest usable point within `sunShelterRadius` (8, or `sunShelterRadiusHigh` from the second entry): a standing position where sky light does not reach its head (a roof, tree, overhang or cave mouth) or water it can stand in. The search samples sixteen angles on three rings at half, three quarters and the full radius at the mob's own height, nearest first, at most a fixed 48 candidate checks, using the level's own sky-light query. If none is usable, nothing happens; no blocks are placed or broken. The mob moves through its own navigation at the `sunShelterSpeed` multiplier (1.1, no attribute change) to the point. The run ends when it no longer burns (night, rain, shade or water), when it is attacked by a living attacker (directly or by projectile) and reacts as usual, when it dies, leaves the level, or when the mechanic is off; after a run ends, `sunShelterCooldownTicks` (60) must pass before it searches again. A mob already in water does nothing, and a mob whose vanilla goal is already moving it (an attack, panic or other moving goal) is skipped for that pass. Vanilla daylight burning is unchanged.

**Difficulty.** At pressure level 1 nothing happens, so a new world's daylight surface lets undead burn as in vanilla. Level 2 and up is the base behaviour with `sunShelterRadius` (8). From the second entry of `sunShelterLevels` ([2, 3]) at level 3 and up the search radius is `sunShelterRadiusHigh` (12). The level is taken when the run starts and kept until it ends. Its reason is survival: avoiding burning is something undead can learn. In an older world the daylight surface is level 2, where the undead have learned to wait out the day under trees and roofs; the Nether has no sun and caves have no daylight, so the behaviour does not run there. Types in `revenge.skippedTypes` are skipped.

**How the player notices it.** Zombies and skeletons linger under trees or in water instead of burning away at sunrise. Some may seek a cave mouth. The player sees the mob walk to shade and stop, and can still attack it or remove the shade.

**Implementation sketch.** The pure rules are in `sun/SunShelterRules` (start and end conditions, candidate geometry, shade and water choice, cooldown), covered by unit tests, with the options in `sun/SunShelterTuning`. On the server `sun/SunShelterManager` runs the interval query from the players, samples the bounded candidate positions and checks each one once with the level's own sky-light query (`Level.canSeeSky`) and block states for standability and water, then steers the mob through its own navigation. No goal is added, no mixin is needed and nothing runs per tick. The cost is one bounded entity query per player every `sunShelterSearchTicks`, at most `maxAffectedSunMobs` evaluated per player, at most 48 candidate checks per evaluated mob that is burning, and the active set of runs that started within the cooldown.

**Main risks.** Undead survive the day and accumulate. A shelter inside the radius that does not lie on a sampled point is missed, and the sampling checks the mob's own height only, so a pool one block lower is found only through its water column while a cave mouth below is not. A busy pass is skipped, so other goals take priority.

**Suggested config.** `sunShelter.enabled` (true), `sunShelterRadius` (8), `sunShelterRadiusHigh` (12), `sunShelterSearchTicks` (40), `sunShelterSpeed` (1.1), `sunShelterLevels` ([2, 3]), `sunShelterCooldownTicks` (60), `maxAffectedSunMobs` (16). It reuses `revenge.skippedTypes`.

**Grades.**

| Criterion | Grade | Why |
|---|---|---|
| Player-visible impact | 4 | Daytime undead behaviour is very visible. |
| Cool factor | 4 | It makes undead feel like they want to survive. |
| Balance safety | 3 | More surviving undead can make the surface harder, but it also removes free daytime cleanup. |
| Ease of implementation | 3 | A goal is easy; cheap shade detection is not. |
| Performance cost | 2 | Naive shade searches are costly. |
| Believability | 4 | Avoiding burning is believable. |
| Vanilla and mod compatibility | 3 | Changes daylight burning, a vanilla rule. |

**Weighted score: 3.40. Adjustment: 0.00. Final score: 3.40. Tier: good fit.**

### 4.11 Keeping distance

**Description.** Ranged mobs back away when a player gets too close, then shoot again once there is space. They do not kite forever; they stop at a maximum distance or when cornered. This makes skeletons feel like they understand their weapon. It applies to `RangedAttackMob` monsters such as skeletons, strays, bogged and pillagers and their kind. As section 6 recommends for a mechanic that can frustrate melee players, `kiting.enabled` is false by default.

**How the player notices it.** A skeleton steps back as you close in, and you have to corner it to land hits.

**Difficulty.** Pressure level 1 does nothing. Level 2 and up is the base behaviour, and from the second step (`kitingLevels`, [2, 3]) `rangedMaxDistanceHigh` (16) replaces `rangedMaxDistance` (12). The level is taken when the kiting move starts and kept until it ends. Its in-world reason is experience and the surroundings: ranged fighters understand their weapon and keep their distance where there is room. In caves, at night and in older worlds they do it more often and keep more space, while on a fresh daylight surface they fight as in vanilla.

**As built.** The `kiting` package adds no goal to mobs. On every `kitingCheckTicks` (20, range 2 to 200) it works from the players: each player has the living `RangedAttackMob`s with a target within `rangedMaxDistanceHigh` queried in one bounded box, nearest first, and at most `maxAffectedArchers` (16) are evaluated per player; active kiting moves are re-checked from a small per-server active set on the same pass. A ranged monster whose target is horizontally closer than `rangedMinDistance` (4), at pressure level 2 or higher and with no other behaviour owning it, moves through its own navigation at the `rangedKiteSpeed` multiplier (1.1, no attribute change). The destination is the point on the ray from the target through the monster at the maximum distance for its kept level; if it is already at or beyond that distance there is no move. When that point is unsafe by the shared danger-aware rules (lava, fire, cactus, sweet berry bush, powder snow, or a drop deeper than `safePathMaxDrop`), the next safe candidate among the same seven angles as fleeing is used (straight, then 30, 60 and 90 degrees to either side at the same distance); if no candidate is safe it is cornered and does not move. The destination is re-issued on each interval pass while the move lasts. It never sets or clears a target. While a running vanilla ranged attack goal is drawing or charging a shot, navigation is not called and the destination is re-issued on the next pass. The move ends when the target is at least the maximum distance away (within the navigation's waypoint tolerance), when the target is lost or dies, when the monster dies or leaves the level, when it starts a retreat, numbers backoff, search, patrol, sun shelter or a giving-up cooldown, or when the mechanic is switched off. It reads each considered monster's candidate columns through `SafePathCheck` at most once per pass, with the same seven-candidate choice through `SafePath`, and it changes no attribute, sound or ability.

**Implementation sketch.** Unlike the goal sketched originally, the build uses the same no-goal interval pass as the other mechanics so the cost stays bounded and no vanilla goal conflict is created. Destination selection reuses `HidePoint`, `SafePath` and `SafePathCheck`; the pure package holds `KitingRules`, `KitingTuning` and `KitingEnd`, and `KitingManager` holds the tick, death and unload hooks. Cost, worst case: every `kitingCheckTicks` (20 by default), one bounded entity query per player of box side `2 * rangedMaxDistanceHigh` (32 blocks at the default 16) over mobs, capped at `maxAffectedArchers` (16) nearest ranged monsters with a target per player per pass, plus the active kiting set re-checked on the same pass. Each considered or active monster calls the shared safe-path helper at most once per pass: at most seven candidate columns with at most `2 + safePathMaxDrop + 1` block reads each (42 reads at the default drop limit 3, up to 133 at the maximum 16), or none when `safePathing.enabled` is false. There is no per-tick work and no scan of loaded mobs beyond the bounded query.

**Main risks.** Skeletons that kite are hard to melee and can be frustrating, which is why the mechanic starts off. They may back into hazards; the destination check covers the destination column only, never the whole path, so a monster can still cross a hazard on its way. It also does not kite when the terrain gives it no safe destination. In tight spaces the mechanic does nothing. It yields while the monster is sheltering from the sun through section 4.10.

**Suggested config.** `kiting.enabled` (false), `kiting.rangedMinDistance` (4), `kiting.rangedMaxDistance` (12), `kiting.rangedMaxDistanceHigh` (16), `kiting.rangedKiteSpeed` (1.1), `kiting.kitingLevels` ([2, 3]), `kiting.kitingCheckTicks` (20), `kiting.maxAffectedArchers` (16).

**Grades.**

| Criterion | Grade | Why |
|---|---|---|
| Player-visible impact | 3 | Noticeable, but only for ranged mobs. |
| Cool factor | 3 | It reads as competence. |
| Balance safety | 2 | Kiting ranged mobs are a known frustration. |
| Ease of implementation | 3 | A positioning goal on top of ranged attack. |
| Performance cost | 4 | Only ranged mobs in combat. |
| Believability | 4 | Ranged fighters keep distance. |
| Vanilla and mod compatibility | 3 | Changes a core combat matchup. |

**Weighted score: 3.00. Adjustment: 0.00. Final score: 3.00. Tier: good fit.**

### 4.12 Dodging projectiles

**Description.** Mobs try to sidestep an arrow, spectral arrow or trident that is about to hit them. The dodge is short, sideways and has a per-monster cooldown, so it is rolled by chance and is not a guaranteed miss. It makes ranged combat feel less one-sided, but it starts switched off (`dodge.enabled` false) because it makes ranged combat unreliable.

**Difficulty.** Pressure level 1 does nothing, so a fresh daylight surface keeps vanilla reactions to being shot. Level 2 and up is the base behaviour: `dodgeChance` (0.35) and `dodgeRadius` (3). From the second step (`dodgeLevels` = [2, 3]) `dodgeChanceHigh` (0.5) replaces the base chance and `dodgeRadiusHigh` (4) replaces the base radius. The level is taken when a dodge starts and kept until it ends. Its in-world reason is experience and the surroundings: reacting to a projectile is the skill of a creature that has been shot at before, so it belongs to caves and night and to an old world, not to a fresh daylight surface.

**How the player notices it.** You shoot a zombie and it steps aside. Sometimes the roll fails or the cooldown has not passed, so it takes the hit; that keeps it fair.

**As built.** The `dodge` package adds no goal to mobs and no mixin, and never alters a projectile. Every `dodgeCheckTicks` (5, range 1 to 20) it works from the players: each player has one bounded query of radius `dodgeQueryRadius` (16) around it for moving projectiles (`AbstractArrow`: arrows, spectral arrows and tridents) that are not stuck (their delta movement is non-zero), sorted nearest first and capped at `maxProjectiles` (32) per player per pass. For each such projectile it predicts the straight path from its current position along its delta movement for the next `dodgeLookaheadTicks` (5, range 1 to 20) ticks, and makes one small bounded query around that path for living monsters, capped at the `maxDodgingMobs` (8) nearest. A monster is a target when its bounding box is within the dodge radius for its level of the predicted path and the projectile is heading toward it (the closest point on the predicted segment is ahead of the projectile and within the radius). A monster is rolled once for each projectile (the same projectile is not rolled again for that monster). When the monster is at pressure level 2 or higher, its type is not in `revenge.skippedTypes`, it is not already dodging and its cooldown has passed, it is not retreating, recovering, searching, patrolling, backing off, hesitating, kiting, sheltering from the sun or in a giving-up cooldown, and no vanilla attack or panic goal is busy, the roll succeeds with the chance for its level. On success it sidesteps `dodgeDistance` (2.5) blocks perpendicular to the projectile's horizontal direction, through its own navigation at the `dodgeSpeed` multiplier (1.3, no attribute change), to the left side first or the right side when the left is unsafe; if both sides are unsafe by the shared danger-aware rules (lava, fire, cactus, sweet berry bush, powder snow or a drop deeper than `safePathMaxDrop`) it does not dodge. A projectile with no horizontal velocity falls back to +X as its forward direction. Each monster has a per-server cooldown of `dodgeCooldownTicks` (40, range 0 to 1200) between dodges, taken when the dodge starts. The dodge ends when it arrives or its navigation finishes, when another behaviour takes over, when a vanilla attack or panic goal moves the monster, when it dies or leaves the level, or when the mechanic is switched off. It never sets or clears a target, changes no attribute or sound and makes no new ability. Detection cost, worst case: every `dodgeCheckTicks` (5 by default), one bounded projectile query per player, at most `maxProjectiles` predictions and one bounded monster query per projectile capped at `maxDodgingMobs`, with at most one navigation call per dodging monster and at most two destination-column safety checks per dodge start; there is no per-tick work and no scan of loaded mobs beyond those bounded queries.

**Implementation sketch.** The pure `DodgeGeometry` holds the straight-line prediction and heading test, and `DodgeRules` holds the level gate, per-level chance and radius, roll, cooldown, side choice with the unsafe fallback and the end conditions; `DodgeTuning` carries the options and `DodgeEnd` names the end reasons. `DodgeManager` holds the interval pass, the player projectile queries, the capped monster query per projectile, the per-monster roll/cooldown/last-projectile record, the active dodge set and the navigation call, and is registered from `Startup`. No goals and no mixins are needed.

**Main risks.** Missing repeatedly is frustrating and it weakens bows, a core tool, which is why it starts off. A slow monster can still be hit during the short move; the dodge is a chance roll, not a teleport. The destination check covers the destination column only, never the whole path, so a monster can still cross a hazard on the way. Vanilla attack and panic goals take priority, so a chasing or panicking monster does not dodge. The per-projectile query runs on an interval from the players and is capped at both projectile and monster caps, so the cost grows with players and projectiles near them rather than loaded mobs.

**Suggested config.** `dodge.enabled` (false), `dodgeChance` (0.35), `dodgeChanceHigh` (0.5), `dodgeRadius` (3), `dodgeRadiusHigh` (4), `dodgeDistance` (2.5), `dodgeSpeed` (1.3), `dodgeLookaheadTicks` (5), `dodgeCooldownTicks` (40), `dodgeLevels` ([2, 3]), `dodgeCheckTicks` (5), `dodgeQueryRadius` (16), `maxProjectiles` (32), `maxDodgingMobs` (8). It reuses `revenge.skippedTypes`.

**Grades.**

| Criterion | Grade | Why |
|---|---|---|
| Player-visible impact | 3 | Visible when it happens. |
| Cool factor | 4 | Dodging is a strong moment. |
| Balance safety | 2 | Can make ranged combat unreliable. |
| Ease of implementation | 2 | Projectile detection and timing are fiddly. |
| Performance cost | 2 | Several bounded queries per projectile on an interval; timing is fiddly. |
| Believability | 3 | Some creatures dodge, but zombies less so. |
| Vanilla and mod compatibility | 3 | Changes ranged combat and may clash with combat mods. |

**Weighted score: 2.75. Adjustment: 0.00. Final score: 2.75. Tier: weak fit.**

### 4.13 Hide and ambush

**Description.** A creeper stays out of sight while the player is looking, then approaches from behind or from cover when the player looks away. It waits for the right moment instead of walking straight at the player. This is a horror beat, and it is deliberately unfair. In this build it is off by default (`ambush.enabled` false).

**Difficulty.** Nothing runs at pressure levels 1 and 2. Level 3 and up is the base behaviour, with the per-target roll at `ambushChance` (0.25) and hiding candidates within `ambushRepositionRadius` (6). From the second step (`ambushLevels` = [3, 4]) `ambushChanceHigh` (0.5) applies and `ambushRepositionRadiusHigh` (8) replaces 6. The level is taken when an ambush episode starts and kept until it ends. Its in-world reason is that stalking is the mark of a creature that knows its prey: it belongs to caves and the Nether from the start and to the surface only in an old world, never to a fresh daylight one.

**How the player notices it.** You turn around and a creeper is suddenly close. Or you hear it and cannot see it.

**Implementation sketch.** In this build the `ambush` package runs player-driven interval passes without adding goals, mixins, attributes, sounds, abilities or new explosion control. Every `ambushCheckTicks` (20) each player has the living creepers targeting it within `ambushMaxDistance` (16) queried in one bounded box, capped at the nearest `maxAffectedCreepers` (8) per player, plus the active stalkers re-checked from a small per-server active set. When a creeper has a player target between `ambushMinDistance` (6) and `ambushMaxDistance` (16), at level 3 or higher, it rolls once per creeper and target UUID against the chance for its level; a failed roll leaves it vanilla for that target, and the roll is used up by a hit or a break-off. A player watches the creeper when the game's own look check (tolerance 0.25, a fixed dot-product cone of 0.75) and a block-collider line-of-sight raycast say the player sees it. While watched, the stalker stops advancing and, once per watch episode, tries the first safe hidden point among seven candidates around itself within the level's radius using the shared hiding candidates, raycast and danger-aware check; when it cannot hide it holds still. Watched time is bounded by `ambushWaitTicks` (100), after which the episode ends and vanilla behaviour takes over for `ambushCooldownTicks` (200). While unwatched, the stalker moves through its own navigation at `ambushSpeed` (1.0, no attribute change) toward the point about two blocks behind the player, or to a safe hidden candidate near the player when the behind point is dangerous, holding still when neither is usable; the destination is re-issued each pass. At three blocks (the vanilla swell range) the episode breaks off and vanilla creeper behaviour takes over completely. The mod never sets or clears a target, never triggers or extends a fuse, and ends the episode when the target is lost or far, the creeper is hit, dies or leaves the level, the mechanic is off, or the creeper is retreating, recovering, searching, patrolling, backing off, hesitating, under cover, in a flanking group or sheltering. Types in `revenge.skippedTypes` are skipped. Cost, worst case: one bounded query per player per pass of radius `ambushMaxDistance` capped at `maxAffectedCreepers`, plus the active stalkers; each active stalker makes at most one look check with one block raycast per pass, and at most seven hidden-candidate raycasts and danger columns once per watch episode or when the behind point is unsafe. There is no per-tick work and no scan of loaded mobs.

**Main risks.** Creepers are already lethal. An ambush with no warning is very likely to frustrate, especially with no sound cue, so the mechanic starts off. It is hard to tune and hard to test. It can clash with horror or AI mods and temporarily suspends the creeper's vanilla MOVE goals during an episode so its chase does not overwrite the stalk navigation.

**Suggested config.** `ambush.enabled` (false), `ambushMinDistance` (6), `ambushMaxDistance` (16), `ambushChance` (0.25), `ambushChanceHigh` (0.5), `ambushWaitTicks` (100), `ambushCooldownTicks` (200), `ambushRepositionRadius` (6), `ambushRepositionRadiusHigh` (8), `ambushSpeed` (1.0), `ambushLevels` ([3, 4]), `ambushCheckTicks` (20), `maxAffectedCreepers` (8).

**Grades.**

| Criterion | Grade | Why |
|---|---|---|
| Player-visible impact | 4 | A creeper appearing behind you is very noticeable. |
| Cool factor | 5 | This is a 5 because it is the most retellable idea in the list. |
| Balance safety | 1 | This is a 1 because an unseen creeper is close to an unavoidable death, and the mod should not make the game unfair in an obvious way. |
| Ease of implementation | 2 | Sightline checks, cover search and timing. |
| Performance cost | 3 | Line-of-sight and cover checks for creepers only. |
| Believability | 2 | A creeper that understands sightlines is gamey, not animal-like. |
| Vanilla and mod compatibility | 2 | Fights vanilla creeper design and can clash with horror or AI mods. |

**Weighted score: 2.90. Adjustment: 0.00. Final score: 2.90. Tier: weak fit.**

### 4.14 Place memory

**Description.** Mobs avoid a spot where several of their kind died recently. The memory is local and temporary. It makes a kill zone feel like a kill zone, without changing combat stats. In this build the memory is session-only: it is kept in server memory, never saved to disk, and dropped when the server stops.

**Difficulty.** At pressure level 1 nothing runs: no death is recorded and no spot forms, so the daylight surface of a new world stays as vanilla. Level 2 and up is the base behaviour: deaths of the same entity type in one dimension within `placeMemoryRadius` (8) of each other inside `placeMemoryDecaySeconds` (300) form a danger spot once `placeMemoryThreshold` (3) deaths are in it, and a monster of that type detours around it. From the second step (`placeMemoryLevels` = [2, 4]) `placeMemoryRadiusHigh` (12) replaces 8 and `placeMemoryDecaySecondsHigh` (600) replaces 300. The level is taken when a detour starts and kept until it ends; deaths are recorded at the dying mob's level. Its in-world reason is the surroundings and the world's age: animals and monsters avoid places where others of their kind died, which belongs to caves and night and grows in an older world, while the fresh daylight surface is untouched. Types in `revenge.skippedTypes` are left alone.

**How the player notices it.** After you kill a group of zombies in a corridor, new zombies path around it for a while. Farms may slow down. The danger spot fades when its newest death has decayed, or when the server restarts.

**Implementation sketch.** In this build the mechanic adds no goal, mixin, attribute, sound or ability. When a mob dies (`ServerLivingEntityEvents.AFTER_DEATH`), the server records its position, entity type, dimension and the game time in a session-only `PlaceMemory` store; a living killer is not required, so falls, lava and farms count. A death joins the nearest spot of the same type and dimension within the radius for its level and decay time, or starts a pending spot; a spot becomes active when its deaths still inside the decay time reach `placeMemoryThreshold`, and stays active until its newest death decays. The store is capped at `maxRememberedSpots` (256), evicting the oldest spot first when full, and is cleared when the server stops. Deaths at level 1 and of skipped types are ignored.

Work runs on an interval from the players, not in a per-tick goal: every `placeMemoryCheckTicks` (20), each player has the monsters within `placeMemoryCheckRadius` (16) queried in one bounded box, only for entity types with an active spot within that radius of the player, and at most the `maxAffectedMonsters` (16) nearest are evaluated; active detours are re-checked from a small per-server active set on the same pass. A monster with a target outside its melee range, not already attacking (not aggressive, not using an item and not running a vanilla attack goal), not running a vanilla panic or avoid goal, and not retreating, recovering, searching, patrolling, backing off, hesitating or sheltering from the sun, whose straight line to its target crosses an active spot of its type, gets one of two tangent waypoints at `placeMemoryRadius` from the spot centre, on the side nearest the straight line; the two candidates go through the shared danger-aware pathing check so the detour is not itself hazardous. The monster moves through its own navigation at the `placeMemorySpeed` multiplier (1.0, no attribute change) and the waypoint is re-issued on each pass until it is past the spot, the line no longer crosses it, the spot decays, another behaviour takes over, or `placeMemoryDetourTicks` (100) runs out. It never sets or clears a target. A new hit clears its detour at once, and revenge's re-acquire pass skips a detouring monster while a new hit still targets at once. Flee, retreat, herd alarm, numbers backoff, threat-assessment backoff, kiting and formation destination choices also skip candidates inside an active danger spot of the mob's type when the spot is closer than the radius for its level to the candidate. Cost: a death costs map operations and one pressure-level read, no entity query; the store is capped at `maxRememberedSpots`; each pass does one bounded query per player capped at `maxAffectedMonsters`, plus map operations per considered monster, at most two danger-checked tangent candidate columns per detour start and the active detour set, with no per-tick work and no scan of loaded mobs.

**Main risks.** Mobs may refuse to enter farms or traps. The map can grow without the `maxRememberedSpots` cap. Because the memory is session-only in this build, spots vanish on a restart; persistent data would need saved world data and more care. It may clash with spawner or farm mods. A mob's own vanilla attack goal takes precedence over the detour, so a monster already attacking does not divert.

**Suggested config.** `placeMemory.enabled` (true), `placeMemoryRadius` (8), `placeMemoryRadiusHigh` (12), `placeMemoryDecaySeconds` (300), `placeMemoryDecaySecondsHigh` (600), `placeMemoryThreshold` (3), `placeMemoryCheckTicks` (20), `placeMemoryCheckRadius` (16), `placeMemorySpeed` (1.0), `placeMemoryDetourTicks` (100), `placeMemoryLevels` ([2, 4]), `maxRememberedSpots` (256), `maxAffectedMonsters` (16). It reuses `revenge.skippedTypes`.

**Grades.**

| Criterion | Grade | Why |
|---|---|---|
| Player-visible impact | 3 | Noticeable around kill zones, invisible elsewhere. |
| Cool factor | 4 | The world remembering deaths is a good idea. |
| Balance safety | 4 | It does not make mobs stronger. It may make farms less efficient, which is a player convenience issue, not fairness. |
| Ease of implementation | 2 | Persistent position data and avoidance are not trivial. |
| Performance cost | 3 | A small map and lookups, but path avoidance can be expensive. |
| Believability | 4 | Animals avoid places where others died. |
| Vanilla and mod compatibility | 3 | Can interfere with farms and spawners. |

**Weighted score: 3.35. Adjustment: 0.00. Final score: 3.35. Tier: good fit.**

### 4.15 Giving up

**Description.** A chase ends after a time or distance limit. The mob stops, looks around, and returns to normal behaviour. It does not follow a player across the world forever. This is a quality-of-life rule more than a combat trick.

**Difficulty.** Pressure levels 1 and 2 use the base limits `giveUpSeconds` (30) and `giveUpDistance` (48): a chase ends when the target has been followed for longer than the time limit, or is farther than the distance limit from where the mob was when the chase started. Level 3 and up uses `giveUpSecondsHigh` (60) and `giveUpDistanceHigh` (96), and level 4 and up uses `giveUpSecondsMax` (120) and `giveUpDistanceMax` (192). `giveUpLevels` ([3, 4]) holds the lowest level of each step; the base step runs at every level below the first entry, so giving up also applies at level 1 to vanilla chases. The level is taken when the chase starts and kept until it ends. Its reason is the surroundings and the world's age: a predator or a patrol gives up when the chase has dragged too far from where it started, and in harder places and older worlds the mob's patience is longer. The other options are `giveUpCooldownTicks` (100), `giveUpCheckTicks` (20), `giveUpTrackingRadius` (64) and `maxTrackedMobs` (32), and types listed in `revenge.skippedTypes` are not tracked for giving up either.

**How the player notices it.** You run away and the zombie eventually stops instead of trailing you for minutes. It makes escape feel real.

**Implementation sketch.** Track chase start time and distance in the mob's memory record, reset on a new hit, and clear the target when either limit is exceeded. The rule is pure and testable. No mixins.

**Main risks.** Players may use it to cheese mobs by running in circles. The limit must be generous enough that normal fights are unaffected.

**Suggested config.** `giveUp.enabled` (true), `giveUpSeconds` (30), `giveUpDistance` (48), `giveUpSecondsHigh` (60), `giveUpDistanceHigh` (96), `giveUpSecondsMax` (120), `giveUpDistanceMax` (192), `giveUpLevels` ([3, 4]), `giveUpCooldownTicks` (100), `giveUpCheckTicks` (20), `giveUpTrackingRadius` (64), `maxTrackedMobs` (32).

**Grades.**

| Criterion | Grade | Why |
|---|---|---|
| Player-visible impact | 3 | Players notice when a chase ends, but not every fight. |
| Cool factor | 2 | Useful, not exciting. |
| Balance safety | 5 | This is a 5 because it can only reduce frustration. It makes the game slightly easier, but it cannot make it unfair or trivial in an obvious way. |
| Ease of implementation | 4 | Timers and a target clear. |
| Performance cost | 5 | This is a 5 because it stores a couple of numbers per mob and does no entity scans. |
| Believability | 4 | Predators give up when prey is gone. |
| Vanilla and mod compatibility | 4 | Fits vanilla and is easy to toggle. |

**Weighted score: 3.70. Adjustment: +0.10. Final score: 3.80. Tier: good fit.**

The grades treat this as one quiet rule, but it also stops revenge, search and retreat from turning every chase into an endless one. The bonus is small because the rule itself is simple and easy to toggle.

### 4.16 Danger-aware pathing

**Description.** Fleeing animals, retreating monsters, animals alarmed by the herd alarm and backing-off monsters in strength in numbers avoid obviously fatal destinations when choosing where to run or step. Each behaviour still considers the same candidate destination points in the existing order: the seven points around the threat for flee, retreat and alarmed animals, and the seven points around the nearest counted player for numbers. A candidate at lava, fire (including soul fire), cactus, sweet berry bush or powder snow, or over a drop deeper than `safePathMaxDrop` blocks, is skipped and the next safe candidate in the existing order is tried. Among safe candidates the hiding preference is kept: a hidden safe point still wins over an earlier visible one. When every candidate is dangerous, the behaviour falls back to the straight-away point so a cornered mob still moves. The check reads the block column at each candidate destination only and never scans along the whole path, so a mob may still cross a hazard on the way to a safe point. With `safePathing.enabled` false destination choice is exactly as before.

**Difficulty.** This is safety, not a harder behaviour, so it has no pressure level or levels of its own. It runs wherever the behaviours it serves run: flee from level 1, the herd alarm from its level, retreat from level 3 (or its configured step), and numbers from its first step. Its in-world reason is that animals and mobs avoid fire, lava and cliffs.

**How the player notices it.** Mobs in the Nether stop choosing a landing spot in lava while fleeing. Animals do not run toward a cliff as often. It is subtle until you notice it.

**Implementation sketch.** The shared pure rule `SafePath` takes the danger facts of each candidate in order and returns the chosen index: it skips dangerous candidates, keeps the hiding preference among safe ones, and falls back to index 0 when every candidate is dangerous or the option is off. `HidePoint.choose` uses it with the existing seven candidates and hiding facts, keeping the old selection when `safePathing.enabled` is false. `SafePathCheck` is the small server helper next to `HideSight`: for each candidate column it reads the block at and one above the destination for hazards (lava, fire including soul fire, cactus, sweet berry bush and powder snow), then looks down at most `safePathMaxDrop + 1` blocks for ground; a column in an unloaded chunk is treated as safe and is not loaded. The check is wired into the shared candidate selection of flee (including alarmed animals and chained alarms), retreat and the numbers backoff. For once-chosen destinations (flee, retreat and alarmed animals) it runs once at the start; for the numbers destination re-issued each pass it runs on each numbers pass. No pathfinder changes and no mixins are needed. Cost, worst case: at most seven candidates per start or numbers pass, each reading at most `2 + safePathMaxDrop + 1` blocks (6 reads per candidate and 42 per start at the default `safePathMaxDrop` 3; up to 19 reads per candidate and 133 per start at the maximum 16). With `safePathing.enabled` false no block is read. `safePathing.hazardCheckTicks` is not added: flee destinations are chosen once at the start and flee passes already run on `fleeCheckTicks`, retreat checks on `general.tickIntervalTicks`, and numbers re-issues and re-checks its destination on `numbersCheckTicks`.

**Main risks.** Avoidance can trap mobs in corners, although the straight-away fallback still lets a cornered mob move. The check covers the destination only, so a mob may still cross lava, fire, cactus, a sweet berry bush, powder snow or a drop on the way. Extra block checks add cost, bounded by the seven candidates and the look-down depth. Pathfinding itself is unchanged, so hooks stay compatible.

**Suggested config.** `safePathing.enabled` (true), `safePathing.safePathMaxDrop` (3, range 0 to 16).

**Grades.**

| Criterion | Grade | Why |
|---|---|---|
| Player-visible impact | 3 | Noticeable when it prevents a silly death. |
| Cool factor | 3 | It is sensible, not spectacular. |
| Balance safety | 4 | Prevents mob self-destruction. It slightly helps players who rely on lava traps, but that is a minor loss. |
| Ease of implementation | 2 | Pathfinding changes are fragile. |
| Performance cost | 2 | Block checks per candidate or path node. |
| Believability | 4 | Animals avoid danger. |
| Vanilla and mod compatibility | 3 | Pathfinding hooks can clash. |

**Weighted score: 3.05. Adjustment: 0.00. Final score: 3.05. Tier: good fit.**

### 4.17 Pack hunting

**Description.** Predators such as wild wolves, foxes and hoglins coordinate when hunting animals. When at least two wild hunters of the same entity type share the same prey target and are within `packHuntRadius` of the prey, they form a small pack of at most `packHuntMax` hunters, nearest the prey first. Tamed wolves never join. Only `Animal` targets whose entity id is in `packHuntPreyTypes` (default sheep, rabbit and chicken) count as prey; the mod does not give a hunter a new target and only coordinates hunters that already share the prey as their target. One hunter, the nearest to the prey, takes the cut-off role while the others keep their normal chase. It moves through its own navigation at the `packHuntSpeed` multiplier (1.1, no attribute change) to a point `packHuntInterceptDistance` (4) blocks from the prey on the far side of the prey from the nearest other hunter, re-issued on each pass; if that point is dangerous by the shared danger-aware rules, the next candidate around the prey at the same distance, nearest to the far-side point first, is tried (four candidates in all), and if none is safe nobody cuts off that pass. Within 2.5 blocks of the prey steering stops and vanilla attack takes over. Other pack members are not steered. The mechanic has no leader requirement: its coordinators are predator animals, and a pack of at least two same-type hunters is its own coordinator. It never sets or clears a target and yields while the hunter is retreating, recovering, searching, patrolling, backing off, hesitating, kiting, under cover or sheltering, or in a giving-up cooldown, or while a vanilla attack or panic goal is moving it. The flag is `packHunt.enabled`, default `true`.

**Difficulty.** At pressure level 1 pack hunting does nothing, so a fresh daylight surface keeps its single predators and vanilla chases. Level 2 and up is the base behaviour: a 16-block pack radius around the prey and up to 4 hunters. From the second step of `packHuntLevels` ([2, 3]) and up, `packHuntRadiusHigh` (20) replaces 16 and `packHuntMaxHigh` (6) replaces 4. The level is taken when a cut-off starts and kept until it ends. Its in-world reason is the pack and the surroundings: pack hunters herd prey together, and that coordination belongs to woods and caves at night, the Nether and old worlds, not to a fresh daylight surface where animals hunt alone.

**How the player notices it.** You see a wolf pack split up around a sheep: one wolf runs ahead to the far side of the prey while the others chase. The prey is herded away from its escape line and may be cornered more often, while your own tamed wolves ignore the pack.

**Implementation sketch.** The `pack` package holds the pure rules in `PackHuntRules` and the options in `PackHuntTuning`, separate from the server pass in `PackHuntManager`; no goal, mixin or attribute is added. Every `packHuntCheckTicks` (20), each player has the wild wolves, foxes and hoglins within `packHuntQueryRadius` (24) queried in one bounded box, capped at the `maxAffectedHunters` (16) nearest per player. Each hunter's target is then read from the entity without another query; a hunter whose target is an `Animal` of an allowed prey type makes one bounded query around the prey for same-type wild hunters sharing that target within the pack radius for its level, capped at the pack hunter cap. The nearest hunter is the cut-off role and the others are not steered. The cut-off point is built from the prey, the cut-off hunter and the nearest pack-mate; up to four candidate destinations around the prey are checked through the shared `SafePathCheck` when `safePathing.enabled` is on. The cut-off hunter's own navigation is re-issued each pass, and the active cut-off set is re-checked on the same pass. Tamed wolves (`TamableAnimal.isTame` or an owned `OwnableEntity`) never join. It never sets or clears a target, yields to the other behaviours and to running vanilla attack or panic goals, and changes no attribute. Nothing runs per tick and no scan of loaded mobs is made. Cost, worst case per pass: one bounded predator query per player, plus the active cut-off set and at most `maxAffectedHunters` evaluated hunters per player, each hunter with a prey target making one bounded same-type query around the prey of radius `packHuntRadiusHigh` (20) capped at `packHuntMaxHigh` (6), and at most four safe-candidate checks per started or updated cut-off.

**Main risks.** Wolves may become too effective and wipe out local animals. It can clash with tame wolf behaviour and with vanilla wolf, fox and hoglin AI; the build only re-issues navigation on the interval pass, never sets a target and yields to vanilla attack goals. It overlaps flanking. The danger check covers the destination column only, never the path, and brain-based hoglins may keep their vanilla brain movement.

**Suggested config.** `packHunt.enabled` (true), `packHunt.packHuntRadius` (16), `packHunt.packHuntRadiusHigh` (20), `packHunt.packHuntMax` (4), `packHunt.packHuntMaxHigh` (6), `packHunt.packHuntPreyTypes` (sheep, rabbit, chicken), `packHunt.packHuntSpeed` (1.1), `packHunt.packHuntInterceptDistance` (4), `packHunt.packHuntLevels` ([2, 3]), `packHunt.packHuntCheckTicks` (20), `packHunt.packHuntQueryRadius` (24), `packHunt.maxAffectedHunters` (16). It reuses `revenge.skippedTypes`.

**Grades.**

| Criterion | Grade | Why |
|---|---|---|
| Player-visible impact | 3 | Visible if you watch animals, easy to miss otherwise. |
| Cool factor | 4 | Pack hunting is a strong nature moment. |
| Balance safety | 3 | Can depopulate animals near wolves, but the effect is local. |
| Ease of implementation | 2 | Group state plus predator and prey rules. |
| Performance cost | 3 | Group queries for predators only. |
| Believability | 4 | Pack hunters do this. |
| Vanilla and mod compatibility | 3 | Wolf AI is complex and other mods touch it. |

**Weighted score: 3.15. Adjustment: -0.10. Final score: 3.05. Tier: good fit.**

Once flanking exists, this is a narrower version of the same idea with a different cast, so it adds less distinct behaviour than its own grades suggest. The deduction is small because pack hunting is cheaper and more believable than full flanking.

### 4.18 Alarm calls you can hear

**Description.** When reinforcements are called or a herd alarms, the mob plays its own vanilla ambient sound that players can hear. The sound is the feedback that makes the behaviour readable. It does not add new audio files; it reuses the mob's existing ambient sound. This is a supporting mechanic, but it makes the core behaviours much easier to understand.

**Difficulty.** Sounds are feedback, not a behaviour of their own, so this mechanic has no pressure level or levels of its own. It follows the behaviours that trigger it: the leader's alert sound follows reinforcements, and the herd alarm sounds follow the herd alarm and flee. With `alarmSounds.enabled` false no alarm sound plays at all, including the leader's, and the behaviours are unchanged.

**How the player notices it.** You hit a zombie and hear the leader call; the group answers. You approach a herd and hear one animal alarm the herd before you see them all run.

**Implementation notes.** The server plays the mob's own vanilla ambient sound from the mob's position at the configured volume and its normal voice pitch, so an unmodified client hears it; no sound file or client install is added. When an animal starts a herd alarm, the animal that saw the threat plays its sound. On each chain pass, at most one sound plays, from the newly alarmed animal nearest the threat. When reinforcements alert monsters and a living leader is present, the leader plays its sound. One shared per-server cooldown of `alarmSoundCooldownTicks` gates every alarm sound together, so a sound within the cooldown is skipped. `alarmSoundVolume` is the volume passed to the vanilla sound call, from 0 to 4; a volume of 0 effectively turns the sound off. The rule is a pure helper with unit tests, the server call is thin, and the mechanic changes behaviour only: no attribute or ability changes, and no queries or per-tick work are added, only one sound event per alert or alarm pass when the cooldown allows it.

**Main risks.** Sound spam in large fights, bounded by the shared cooldown. The wrong sound can be confusing. Volume and cooldown need tuning.

**Suggested config.** `alarmSounds.enabled` (true), `alarmSoundVolume` (1.0), `alarmSoundCooldownTicks` (40).

**Grades.**

| Criterion | Grade | Why |
|---|---|---|
| Player-visible impact | 5 | This is a 5 because sound is immediate and works even when the mob is behind you. |
| Cool factor | 3 | It supports a cool moment more than it creates one. |
| Balance safety | 4 | No combat effect, but it warns the player, which is fair. |
| Ease of implementation | 4 | A sound call at the reinforcement and flee trigger points. |
| Performance cost | 4 | A sound event per alarm, with a cooldown. |
| Believability | 4 | Animals and mobs make noise when alarmed. |
| Vanilla and mod compatibility | 5 | This is a 5 because it uses vanilla sounds, runs server-side and needs no client install. |

**Weighted score: 4.05. Adjustment: -0.10. Final score: 3.95. Tier: good fit.**

The cool grade notes that it supports a moment rather than creating one, but the criteria do not capture that its value disappears entirely when reinforcements or flee are off or never trigger. The deduction is small because the feature is cheap and still improves readability when those behaviours do run.

### 4.19 Mobbing: breaching obstacles

**Description.** When a group of hostile mobs cannot reach its target because a wall or other block is in the way, a creeper in the group moves to the obstacle and starts its own vanilla fuse, opening a path for the others. A lone creeper behaves as it does in vanilla. The behaviour runs only on a leader's orders: a living vanilla leader zombie must be within `breachLeaderRadius` (16 blocks, or `breachLeaderRadiusHigh` 24 at the second step), and at least `breachMinGroup` (3, counting the creeper) non-skipped monsters sharing the creeper's player target must be within `breachGroupRadius` (8) of it. The target position is where the player is now when at least one monster targeting that player can see them, and otherwise the most recent last-seen position of the player stored in the mod's memory when it is fresh within `breachLastSeenSeconds` (30); with no fresh last-seen position nothing breaches. The obstacle is the first collidable block on a block-collider raycast from the creeper's eyes toward the target position, up to `breachRadius` (6, or `breachRadiusHigh` 8 at the second step): it must have blast resistance at most `breachMaxBlastResistance` (3.0, or `breachMaxBlastResistanceHigh` 6.0 at the second step), must not be air, liquid, bedrock, barrier or a block entity, and must not be the block the creeper stands in or the block directly under the target. A clear line or a first blocking block that is too strong leaves the creeper alone, and when the server's `mobGriefing` game rule is false breaching does not start and an approaching creeper stops before its fuse, because the explosion would open nothing. The creeper moves through its own navigation at the `breachSpeed` multiplier (1.1, no attribute change) until within about two blocks of the obstacle face, then starts its own normal fuse and waits for it; the mod never creates an explosion, changes the fuse length or explosion power, or stops a creeper already swelling. Once the fuse has started the vanilla explosion happens, which can kill the creeper and hurt allies. While moving to breach or waiting on the fuse the creeper is marked as breaching and the other steering mechanics leave it alone. The flag is `breach.enabled`, default `true`; it destroys blocks and can be switched off.

**Difficulty.** At pressure level 1 breaching does nothing, so a fresh daylight surface keeps vanilla creepers. Level 2 and up is the base behaviour: a 16-block leader radius, a 6-block obstacle raycast and a blast-resistance limit of 3.0. From the second entry of `breachLevels` ([2, 3]) and up, `breachLeaderRadiusHigh` (24), `breachRadiusHigh` (8) and `breachMaxBlastResistanceHigh` (6.0) apply instead. The level is taken when a creeper's breaching order starts and kept until it ends. Its in-world reason is a leader: ordering the group's creeper to open a way is a leader's command, and a fresh daylight group has no leader; killing the leader or leading it out of range stops an approaching creeper before its fuse starts. Types in `revenge.skippedTypes` never breach and never count in a group or as a leader.

**How the player notices it.** You hide in a house or behind a wall. Zombies gather outside, a creeper walks up to the wall, and the blast opens a hole for the group. It is dramatic, and the cause is easy to read. Removing the leader makes the group fall back to vanilla behaviour.

**Implementation sketch.** The `breach` package separates the pure rules in `BreachRules` and the options in `BreachTuning` from the server pass in `BreachManager`; no goal, mixin or access-widener change is needed, because the creeper's own `ignite()` starts its normal fuse. Every `breachCheckTicks` (20), each player has one bounded query within `breachQueryRadius` (24) for monsters targeting that player, used both to test line of sight to the player and to pick the nearest maxAffectedCreepers (8) creepers; active breachers are re-checked from a small per-server set on the same pass. Each considered or active creeper makes one bounded query for the same-target group within `breachGroupRadius` (8), one bounded leader query within the leader radius for its level and one block-collider raycast of at most `breachRadiusHigh` (8) blocks. A small order state machine approaches, ignites within two blocks of the face, then waits on the fuse; if leader, target, group or obstacle stop holding before the fuse starts, the creeper simply stops being steered and vanilla behaviour continues. `BreachManager.isBreaching(Entity)` is the cheap map lookup other mechanics use to skip it. Nothing runs per tick and no scan of loaded mobs is made. Cost, worst case per pass: players × (one bounded query within `breachQueryRadius` plus up to `maxAffectedCreepers` considered creepers) plus active breachers, each creeper with one group query, one leader query and one raycast of at most `breachRadiusHigh` blocks.

**Main risks.** It destroys terrain and player builds, which is a large change even if vanilla creepers can do it. It can kill the creeper and its allies, and it may be used to grief. Protected areas and creeper or griefing mods may not expect it. Block entity containers, bedrock, barriers and liquids are left alone, but ordinary low-resistance builds are not protected. The last-seen position is shared with search and revenge; a creeper can use a group-mate's memory of the player, so killing the group or letting the memory expire stops it. Tuning the trigger so it does not fire in every fight is hard.

**Suggested config.** `breach.enabled` (true), `breach.breachLeaderRadius` (16), `breach.breachLeaderRadiusHigh` (24), `breach.breachMinGroup` (3), `breach.breachGroupRadius` (8), `breach.breachRadius` (6), `breach.breachRadiusHigh` (8), `breach.breachMaxBlastResistance` (3.0), `breach.breachMaxBlastResistanceHigh` (6.0), `breach.breachSpeed` (1.1), `breach.breachLevels` ([2, 3]), `breach.breachCheckTicks` (20), `breach.breachQueryRadius` (24), `breach.maxAffectedCreepers` (8), `breach.breachLastSeenSeconds` (30). It reuses `revenge.skippedTypes`.

**Grades.**

| Criterion | Grade | Why |
|---|---|---|
| Player-visible impact | 4 | An explosion opening your wall is obvious. |
| Cool factor | 4 | A group using a creeper as a breaching charge is memorable. |
| Balance safety | 2 | It removes cover and can destroy builds or kill the player through a wall. |
| Ease of implementation | 2 | Needs group state, block selection and control of the explosion. |
| Performance cost | 3 | Checks only for creepers in a group with a target, on an interval. |
| Believability | 3 | Creepers explode, but a deliberate breach is gamey. |
| Vanilla and mod compatibility | 3 | Server-side and toggleable, but terrain damage can clash with protection and griefing mods. |

**Weighted score: 3.05. Adjustment: 0.00. Final score: 3.05. Tier: good fit.**

### 4.20 Advancing under cover

**Description.** A hostile mob with a target tries to keep a solid block or a terrain feature between itself and the player for as much of its approach as possible, then breaks cover to attack. It does not stay hidden forever; cover is a way to get closer, not a new ambush. The behaviour is most visible in ranged fights and around walls, trees and ridges.

**Difficulty.** Nothing runs at pressure level 1. From the first entry of `coverLevels` (2) the base behaviour runs; from the second entry (4) `coverSearchRadiusHigh` (12) replaces `coverSearchRadius` (8). The level is taken when cover steering starts and kept until it ends. Its in-world reason is experience and the surroundings: using terrain for cover while stalking is learned behaviour of experienced monsters in caves, at night and in old worlds. The mechanic starts off by default until the cover search is shown not to stall mobs.

**How the player notices it.** A zombie walks along the far side of a wall or behind a row of trees instead of crossing open ground. It comes around the corner when it is close. Skeletons may appear from an unexpected angle.

**Implementation sketch.** The pure `CoverRules` and `CoverTuning` in the `cover` package hold the waypoint choice, progress and stall rules, start and end conditions and per-level values; `CoverManager` is the server pass, with no goal, mixin or attribute change. Every `coverCheckTicks` (20) the pass works from the players: one bounded query per player finds monsters with a target within `coverQueryRadius` (24), capped at the `maxAffectedMonsters` (16) nearest per player, and the active steering set is re-checked on the same pass. A monster at level 2 or higher with a target farther than `coverMinDistance` (4) and not in melee range tries at most sixteen candidate standing points around its block: eight directions at half and full `coverSearchRadius` (8, or `coverSearchRadiusHigh` 12 at level 4), nearest first. A candidate is usable when it is safe by the shared danger-aware `SafePathCheck`, outside an active place-memory danger spot of its type when that package is present and active, no farther than `coverMaxDetour` (12) blocks of extra horizontal distance over the current distance to the target, and hidden from the target's eye by the shared `HideSight` block raycast. A candidate also hidden at feet height is preferred; otherwise the nearest candidate hidden at the monster's eye height is used. If none exists the monster is left to normal movement for `coverCooldownTicks` (100). The monster walks through its own navigation at `coverSpeed` (1.1, no attribute change) and re-evaluates from the new position on each pass. Steering stops when the target is within `coverMinDistance` or melee range (breaking cover to attack), when the target is lost, on death or leaving the level, while retreating, recovering, searching, patrolling, backing off, hesitating, sheltering from the sun, kiting or in a giving-up cooldown, and while a vanilla attack or panic goal is moving the monster; navigation is never called in those cases and the mechanic never sets or clears a target. Stall protection: if the monster has not moved at least one block toward its current waypoint within `coverStallTicks` (40), the waypoint is dropped and steering stops for `coverCooldownTicks`; a monster that cannot reach two waypoints in a row also stops for the cooldown. Types in `revenge.skippedTypes` are skipped, and revenge's re-acquire pass skips a monster moving under cover (a new hit still targets at once). Cost, worst case: per pass one bounded query per player of side `2 * coverQueryRadius` (48 at the default 24) capped at `maxAffectedMonsters` (16) nearest per player, plus the active set; each considered or steered monster checks at most 16 candidates with the shared destination-column safety reads, one optional place-memory lookup and at most two block-collider raycasts each, at most 32 raycasts per steered monster per pass (within the 112 bound of seven per candidate). There is no per-tick work and no scan of loaded mobs.

**Main risks.** Mobs may take long paths and never arrive, which looks like a pathfinding bug. They may stall in open terrain or behind cover and stop threatening the player. Ranged mobs can become much harder to hit. The goal can fight with other movement goals. Cover quality is hard to define and test. The build addresses stalling with `coverStallTicks`, the two-unreachable-waypoint cooldown and the off-by-default setting; the pure rules and game tests check the waypoint choice, the level gate and the stall and resume cycle.

**Suggested config.** `coverApproach.enabled` (false), `coverSearchRadius` (8), `coverSearchRadiusHigh` (12), `coverMinDistance` (4), `coverMaxDetour` (12), `coverSpeed` (1.1), `coverLevels` ([2, 4]), `coverCheckTicks` (20), `coverQueryRadius` (24), `coverStallTicks` (40), `coverCooldownTicks` (100), `maxAffectedMonsters` (16).

**Grades.**

| Criterion | Grade | Why |
|---|---|---|
| Player-visible impact | 3 | Noticeable in some terrain, easy to miss in open ground. |
| Cool factor | 4 | A mob using cover is a strong, readable moment. |
| Balance safety | 3 | It makes mobs harder to hit, but also slower to arrive. |
| Ease of implementation | 2 | Cover scoring and waypoint navigation are complex. |
| Performance cost | 3 | A few line-of-sight and block checks per mob on an interval. |
| Believability | 4 | Soldiers and hunters use cover; zombies less so, but it reads as intent. |
| Vanilla and mod compatibility | 3 | Changes combat movement and may clash with other AI mods. |

**Weighted score: 3.15. Adjustment: 0.00. Final score: 3.15. Tier: good fit.**

### 4.21 Patrolling the last-seen area

**Description.** After a mob loses sight of its target and searches the last-seen position, some mob types do not give up at once. They patrol a small area around that position for a while, walking between a few points and checking corners, before returning to normal behaviour. The patrol uses the same last-seen memory as 4.3; it is not a second memory system.

**How the player notices it.** You hide behind a wall and see the zombie pacing near where it last saw you, checking the same corners. It eventually leaves. Hiding feels tense but still works.

**Difficulty.** Pressure levels 1 and 2 do nothing, so the search of 4.3 at level 2 ends without a patrol. Level 3 and up is the base patrol, and level 4 and up uses the longer `patrolDurationTicksHigh` (400) and the wider `patrolRadiusHigh` (12). `patrolLevels` ([3, 4]) holds the lowest level of each step; the level is the one the search ran at, taken when the search started and kept for the patrol. Its in-world reason is the surroundings and the world's age: predators and guards keep watch over the ground where they lost their quarry, and that persistence belongs to home ground (the Nether, the End, and caves from stage 2) and to an old world, not to a fresh surface. Types in `revenge.skippedTypes` never patrol, and a patrol does not start while the monster is retreating, backing off or in a giving-up cooldown. The patrol reuses `general.tickIntervalTicks` for its periodic work and `revenge.skippedTypes`.

**Implementation sketch.** Reuse the last-seen position and search fields from 4.3. Add a patrol state with two to four waypoints around the last-seen point, a duration and a give-up rule. Standard navigation can move between the points. The main uncertainty is making the patrol look purposeful instead of like random wandering, and stopping it from looping when the mob cannot reach a point.

**As built.** The `patrol` package adds no goal to mobs and listens for the clean `SearchEnd.FINISHED_NOT_FOUND` end of a search through `SearchManager`'s public end listener. At the first `patrolLevels` entry (3) and up, when the mechanic is on, the type is not skipped and there is no target, retreat, backoff, giving-up cooldown or patrol cooldown, the mob patrols around the search's last-seen position using the search's level and lost target; the last-seen position and time are the search memory's, not a second memory. `patrolPoints` (3, from 1 to 4) waypoints are spaced evenly around the last-seen position at `patrolRadius` (`patrolRadiusHigh` from level 4), starting in the direction the monster came from and falling back to +X when the direction is unknown. The mob walks to each waypoint through its own navigation at the `patrolSpeed` multiplier (1.0, no attribute change), pauses `patrolWaypointPauseTicks` (20) on arrival while turning its look control around, then goes on to the next, wrapping around the ring. A waypoint whose navigation finished early or that makes no progress for 40 ticks is skipped; a full ring of unreachable waypoints ends the patrol. The patrol lasts `patrolDurationTicks` (200), or `patrolDurationTicksHigh` (400) at the second `patrolLevels` entry, and ends early when the monster sees its lost target again (one entity lookup and sight check per interval), gets a new target, starts a retreat or backoff, becomes a skipped type, dies, leaves the level, or when the mechanic is off. The patrol never sets a target and never chases through a wall. After it ends, `patrolCooldownTicks` (200) blocks another patrol for the same mob. Revenge's re-acquire pass skips a patrolling monster, while a new hit still targets at once. Cost: no entity query and no per-tick work; the active set holds only mobs actually patrolling, and each interval does one map lookup per patrolling mob, one entity lookup and sight check for its lost target and at most one navigation, look or pause call; a start builds at most four waypoints and issues one navigation move with no raycast.

**Main risks.** Mobs linger near hiding spots and make stealth frustrating. Patrols can stack with revenge and reinforcements and turn a small mistake into a long fight. Revenge can re-target through walls unless it gets the same line-of-sight check as 4.3; without that check a patrol can be cut short or send the mob to the wrong place. The behaviour overlaps the search in 4.3 and must have a clear timeout. It may keep a mob in an area longer than a player expects.

**Suggested config.** `patrol.enabled` (true), `patrolRadius` (8), `patrolRadiusHigh` (12), `patrolPoints` (3), `patrolDurationTicks` (200), `patrolDurationTicksHigh` (400), `patrolSpeed` (1.0), `patrolWaypointPauseTicks` (20), `patrolCooldownTicks` (200), `patrolLevels` ([3, 4]). It also reuses `general.tickIntervalTicks` and `revenge.skippedTypes`.

**Grades.**

| Criterion | Grade | Why |
|---|---|---|
| Player-visible impact | 3 | Visible when hiding, less so in open combat. |
| Cool factor | 4 | A mob pacing the area where it lost you is a strong moment. |
| Balance safety | 3 | Makes hiding harder and can feel like camping, but the timeout limits it. |
| Ease of implementation | 3 | Reuses the search state and adds a simple patrol goal. |
| Performance cost | 4 | Only searching mobs navigate, and there are no per-tick scans. |
| Believability | 4 | Predators and guards patrol a likely area. |
| Vanilla and mod compatibility | 4 | Server-side and toggleable. |

**Weighted score: 3.45. Adjustment: 0.00. Final score: 3.45. Tier: good fit.**

## 5. Comparison table

Sorted by final score, highest first. Final score = weighted score + adjustment. Grades use the criteria in section 2. Ties are ordered by section.

| Mechanic | Impact | Cool | Balance | Ease | Perf | Believ. | Compat | Weighted | Adjustment | Final | Tier | Verdict |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Animals spread the alarm | 5 | 4 | 3 | 4 | 3 | 5 | 4 | 4.00 | 0.00 | 4.00 | Strong fit | Visible herd behaviour. Add with a cap. |
| Alarm calls you can hear | 5 | 3 | 4 | 4 | 4 | 4 | 5 | 4.05 | -0.10 | 3.95 | Good fit | Cheap, audible feedback; support-only. |
| Reinforcements | 4 | 4 | 3 | 4 | 4 | 4 | 4 | 3.80 | 0.00 | 3.80 | Good fit | Solid base. Tune the cap. |
| Giving up | 3 | 2 | 5 | 4 | 5 | 4 | 4 | 3.70 | +0.10 | 3.80 | Good fit | Safe quality-of-life. Low risk. |
| Revenge | 3 | 3 | 4 | 5 | 3 | 4 | 4 | 3.65 | 0.00 | 3.65 | Good fit | Overlaps vanilla. Needs a sight check. |
| Searching the last-seen position | 3 | 4 | 4 | 3 | 4 | 4 | 4 | 3.65 | 0.00 | 3.65 | Good fit | Strong next step for memory. Needs a sight check. |
| Flee | 5 | 3 | 3 | 4 | 2 | 4 | 4 | 3.60 | 0.00 | 3.60 | Good fit | Visible, but the scan cost needs a bound. |
| Strength in numbers | 4 | 4 | 3 | 3 | 3 | 4 | 4 | 3.55 | 0.00 | 3.55 | Good fit | Good group texture. Tune thresholds. |
| Villagers run to the nearest iron golem | 4 | 4 | 3 | 3 | 3 | 4 | 4 | 3.55 | 0.00 | 3.55 | Good fit | Fits villages. Watch raid balance. |
| Patrolling the last-seen area | 3 | 4 | 3 | 3 | 4 | 4 | 4 | 3.45 | 0.00 | 3.45 | Good fit | Keeps hiding tense. Timeout is the key. |
| Shelter from sunlight | 4 | 4 | 3 | 3 | 2 | 4 | 3 | 3.40 | 0.00 | 3.40 | Good fit | Good idea. Shade search is the risk. |
| Place memory | 3 | 4 | 4 | 2 | 3 | 4 | 3 | 3.35 | 0.00 | 3.35 | Good fit | Interesting. Persistence is the cost. |
| Parents defend young | 4 | 4 | 2 | 2 | 4 | 4 | 3 | 3.25 | 0.00 | 3.25 | Good fit | Fun, but unfair. Keep optional. |
| Flanking and encircling | 4 | 4 | 2 | 2 | 3 | 4 | 3 | 3.15 | 0.00 | 3.15 | Good fit | Cool, but risky and complex. |
| Front and back line | 3 | 3 | 3 | 3 | 3 | 4 | 4 | 3.15 | 0.00 | 3.15 | Good fit | Mobbing formation: zombies screen skeletons. |
| Threat assessment | 3 | 4 | 3 | 2 | 3 | 4 | 3 | 3.15 | 0.00 | 3.15 | Good fit | Smart, but easy to misread. |
| Advancing under cover | 3 | 4 | 3 | 2 | 3 | 4 | 3 | 3.15 | 0.00 | 3.15 | Good fit | Strong movement, but cover search is fiddly. |
| Retreat | 4 | 3 | 2 | 3 | 4 | 3 | 3 | 3.10 | 0.00 | 3.10 | Good fit | Needs a boss filter and a rule for the revenge conflict. |
| Danger-aware pathing | 3 | 3 | 4 | 2 | 2 | 4 | 3 | 3.05 | 0.00 | 3.05 | Good fit | Sensible, but pathing is fragile. |
| Pack hunting | 3 | 4 | 3 | 2 | 3 | 4 | 3 | 3.15 | -0.10 | 3.05 | Good fit | Nature flavour. Redundant with flanking. |
| Mobbing: breaching obstacles | 4 | 4 | 2 | 2 | 3 | 3 | 3 | 3.05 | 0.00 | 3.05 | Good fit | Dramatic, but destroys terrain. Built on by default with a warning. |
| Keeping distance | 3 | 3 | 2 | 3 | 4 | 4 | 3 | 3.00 | 0.00 | 3.00 | Good fit | Can frustrate. Tune carefully. |
| Retreating to recover | 3 | 3 | 2 | 3 | 4 | 4 | 3 | 3.00 | -0.10 | 2.90 | Weak fit | Depends on retreat being solid. Watch kiting. |
| Hide and ambush | 4 | 5 | 1 | 2 | 3 | 2 | 2 | 2.90 | 0.00 | 2.90 | Weak fit | Great story, bad fairness. |
| Dodging projectiles | 3 | 4 | 2 | 2 | 2 | 3 | 3 | 2.75 | 0.00 | 2.75 | Weak fit | Fun to watch, annoying to fight. |

## 6. Recommendations

Status note: Parents defend young is not planned for this mod because it breaks rule 1 of `docs/DESIGN-PRINCIPLES.md` (a new attack for passive mobs); Mobbing: breaching obstacles is now built and on by default with the warning that it destroys blocks and can be switched off. The other mechanics below are built, and hide and ambush and dodging projectiles stay off by default.

1. Add "Animals spread the alarm" first. It has the highest final score (4.00), is visible and believable, and needs only a cap and a cooldown.
2. Then add "Alarm calls you can hear" (3.95). It is cheap and safe, but it only supports other behaviours, so it should follow the behaviours it makes readable.
3. Then add "Giving up" (3.80, tied with reinforcements) and "Searching the last-seen position" (3.65). Both are low risk and testable. The search also needs the line-of-sight check listed under revenge in 3.1.
4. Add "Patrolling the last-seen area" (3.45) after the search. It builds directly on the same memory and should share its timeout.
5. Keep revenge, reinforcements and flee on by default. Build them with a clear role for revenge against vanilla `HurtByTargetGoal` and with the line-of-sight check built in. Keep retreat on by default only if the boss filter and the rule for the revenge conflict are built in from the start. Without them, retreat should be off by default.
6. Make these optional and off by default where built: hide and ambush, dodging projectiles, keeping distance and threat assessment. They are unfair, easy to misread, or both. Parents defend young is not planned because it breaks rule 1 (see the note above). Mobbing: breaching obstacles is built and on by default at the owner's request, with the warning that it destroys blocks and can be switched off.
7. Make these optional but on by default: flanking, front and back line, strength in numbers, villagers run to golems, shelter from sunlight, place memory and danger-aware pathing. Each changes a core behaviour and needs a toggle. Advancing under cover should start off until the cover search is shown not to stall mobs.
8. Pack hunting (3.05 after the adjustment) followed flanking, as its narrower version, and retreating to recover followed retreat once it was solid. Hide and ambush and dodging projectiles are built and stay off by default: hide and ambush has a balance grade of 1, and dodging is 2.75 and fragile. Mobbing: breaching obstacles is built and on by default at the owner's request, with the terrain-destruction warning and its own switch.

## 7. Open questions

- Does revenge change anything a player can notice over vanilla `HurtByTargetGoal`? If not, should it be merged with reinforcements or given a clearer role? Should it check line of sight before re-targeting?
- Should retreat apply to bosses such as the Wither, and how does it feel in a real fight against them? Does goal-based behaviour affect brain-based mobs such as the Warden at all?
- Are the per-tick flee queries acceptable on a server with many animals? This needs a profile, not a guess.
- Do animals near a caged monster or a spawner settle down, or do they panic forever?
- Is there a cheap shade query for shelter from sunlight, or does it need a custom cache?
- Can danger-aware pathing be done without a custom pathfinder or a mixin?
- How much does flanking change pathing in caves, where there is no room to spread out?
- What is the right reinforcement cap for caves and raids? Six may be too high.
- Should armed players scare animals only when they are sprinting or approaching, so farmers can hold a sword in peace?
- Can advancing under cover be done with vanilla navigation, or does it need a custom pathfinder?
- Should creeper breaching respect protected blocks and stay off by default on servers?
- How long should a patrol last before it feels like the mob is camping the player?
- Does the last-seen search need a separate attack-position check, or is the last-seen block enough?
- Are the weights right? The ranking is sensitive to the 20/20/20 block for impact, cool and balance.
- Do we agree with the four adjustments, or should some be removed or resized? They are the most subjective part of the document and can be ignored by readers who prefer the weighted scores.
