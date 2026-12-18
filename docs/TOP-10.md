# The 10 best mechanics

**Status:** all listed mechanics are implemented; Parents defend young is not planned; see [BEHAVIOUR.md](BEHAVIOUR.md).

This is the shortlist of mechanics with the highest final scores in [MECHANICS.md](MECHANICS.md). Final score is the weighted score plus the adjustment. The full grades, risks and config notes are in that document. Ties are ordered by section number in MECHANICS.md.

| Rank | Mechanic | Weighted | Adjustment | Final | Tier | Why it is here |
|---|---|---|---|---|---|---|---
| 1 | Animals spread the alarm | 4.00 | 0.00 | 4.00 | Strong fit | Visible herd reaction that is cheap to add with a cap. |
| 2 | Alarm calls you can hear | 4.05 | -0.10 | 3.95 | Good fit | Makes alarms audible, but only supports reinforcements and flee. |
| 3 | Reinforcements | 3.80 | 0.00 | 3.80 | Good fit | Very legible in groups, and capped so it stays controllable. |
| 4 | Giving up | 3.70 | +0.10 | 3.80 | Good fit | Ends endless chases and makes the other chase rules playable. |
| 5 | Revenge | 3.65 | 0.00 | 3.65 | Good fit | Core memory behaviour, though it overlaps vanilla and needs a sight check. |
| 6 | Searching the last-seen position | 3.65 | 0.00 | 3.65 | Good fit | Turns memory into a visible search and stops the mob knowing where you moved. |
| 7 | Flee | 3.60 | 0.00 | 3.60 | Good fit | Very visible, but the per-tick scan needs a bound. |
| 8 | Strength in numbers | 3.55 | 0.00 | 3.55 | Good fit | Makes group size matter with simple counts. |
| 9 | Villagers run to the nearest iron golem | 3.55 | 0.00 | 3.55 | Good fit | Fits villages and is visible in raids. |
| 10 | Patrolling the last-seen area | 3.45 | 0.00 | 3.45 | Good fit | Keeps a lost target's area under watch and builds on the search memory. |

There is no tie at the rank 10 and rank 11 boundary. Shelter from sunlight is rank 11 at 3.40.

## Suggested order of work

1. Build the four core mechanics first: revenge, reinforcements, retreat and flee. Build in the design decisions from section 3 of MECHANICS.md: the line-of-sight check for revenge and reinforcements, the boss filter for retreat, the rule for the retreat and revenge conflict, a bound on the flee scan, the reinforcement cap and revenge's role against vanilla. Every chase mechanic depends on this base.
2. Add "Animals spread the alarm" (4.00). It depends on flee working well, so do it once the flee scan cost is acceptable.
3. Add "Alarm calls you can hear" (3.95). It depends on reinforcements and flee triggering, so it follows them.
4. Add "Giving up" (3.80). It is independent and makes the other chase rules less frustrating.
5. Add "Searching the last-seen position" (3.65). It builds on the memory record from revenge and needs the line-of-sight check.
6. Add "Strength in numbers" (3.55). It needs cached ally and player counts.
7. Add "Villagers run to the nearest iron golem" (3.55). It needs a villager goal and a golem query.
8. Add "Patrolling the last-seen area" (3.45). It builds directly on the search memory and should share its timeout. Shelter from sunlight (3.40) is rank 11 and depends on a cheap shade check, which is still an open question.
