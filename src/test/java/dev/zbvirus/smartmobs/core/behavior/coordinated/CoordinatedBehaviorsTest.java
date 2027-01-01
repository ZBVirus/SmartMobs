package dev.zbvirus.smartmobs.core.behavior.coordinated;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.DestinationCandidate;
import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.Difficulty;
import dev.zbvirus.smartmobs.core.api.DirectiveKind;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupAuthority;
import dev.zbvirus.smartmobs.core.api.GroupDirective;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.LeaderDetector;
import dev.zbvirus.smartmobs.core.api.MemoryView;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.MobProfile;
import dev.zbvirus.smartmobs.core.api.PackAuthority;
import dev.zbvirus.smartmobs.core.api.PackTargetAuthority;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.SenseSnapshot;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.decision.DecisionEngine;
import dev.zbvirus.smartmobs.core.decision.DecisionResult;
import dev.zbvirus.smartmobs.core.decision.DecisionState;
import dev.zbvirus.smartmobs.core.explain.PackTargetReason;
import org.junit.jupiter.api.Test;

class CoordinatedBehaviorsTest {
	private static final UUID U1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID U2 = UUID.fromString("00000000-0000-0000-0000-000000000002");
	private static final UUID U3 = UUID.fromString("00000000-0000-0000-0000-000000000003");
	private static final UUID U4 = UUID.fromString("00000000-0000-0000-0000-000000000004");
	private static final UUID U5 = UUID.fromString("00000000-0000-0000-0000-000000000005");
	private static final UUID U6 = UUID.fromString("00000000-0000-0000-0000-000000000006");
	private static final UUID U7 = UUID.fromString("00000000-0000-0000-0000-000000000007");
	private static final UUID U9 = UUID.fromString("00000000-0000-0000-0000-000000000009");
	private static final String OVERWORLD = "minecraft:overworld";
	private static final Vec3 ORIGIN = new Vec3(0, 64, 0);

	private static EntityRef ref(UUID id, EntityKind kind) {
		return new EntityRef(id, kind);
	}

	private static EntityRef mob(UUID id) {
		return ref(id, EntityKind.HOSTILE_MOB);
	}

	private static MobProfile zombieBase() {
		return new MobProfile("minecraft:zombie", MobCategory.MONSTER,
				Set.of(MobCapability.OVERWORLD_HOSTILE, MobCapability.LEADER_CAPABLE, MobCapability.MELEE),
				0.23, 20.0);
	}

	private static ResolvedProfile zombie() {
		return new ResolvedProfile(zombieBase(), false, null, false, false, false, false, true);
	}

	private static ResolvedProfile creeper() {
		MobProfile base = new MobProfile("minecraft:creeper", MobCategory.MONSTER,
				Set.of(MobCapability.OVERWORLD_HOSTILE, MobCapability.CREEPER_DEMOLITION), 0.25, 20.0);
		return new ResolvedProfile(base, false, null, false, false, false, false, true);
	}

	private static ResolvedProfile wolf() {
		MobProfile base = new MobProfile("minecraft:wolf", MobCategory.ANIMAL,
				Set.of(MobCapability.PACK_HUNTER, MobCapability.TAMEABLE), 0.3, 8.0);
		return new ResolvedProfile(base, false, null, false, false, false, false, true);
	}

	private static ResolvedProfile tamedWolf() {
		MobProfile base = new MobProfile("minecraft:wolf", MobCategory.ANIMAL,
				Set.of(MobCapability.PACK_HUNTER, MobCapability.TAMEABLE), 0.3, 8.0);
		return new ResolvedProfile(base, true, U9, false, false, false, false, true);
	}

	private static ResolvedProfile babyWolf() {
		MobProfile base = new MobProfile("minecraft:wolf", MobCategory.ANIMAL,
				Set.of(MobCapability.PACK_HUNTER, MobCapability.TAMEABLE), 0.3, 8.0);
		return new ResolvedProfile(base, false, null, true, false, false, false, true);
	}

	private static ResolvedProfile cow() {
		MobProfile base = new MobProfile("minecraft:cow", MobCategory.ANIMAL,
				Set.of(MobCapability.SMALL_PREY), 0.2, 10.0);
		return new ResolvedProfile(base, false, null, false, false, false, false, true);
	}

	private static ResolvedProfile player() {
		MobProfile base = new MobProfile("minecraft:player", MobCategory.MONSTER, Set.of(), 0.1, 20.0);
		return new ResolvedProfile(base, false, null, false, false, false, false, true);
	}

	private static LeaderDetector detectorFor(EntityRef leaderEntity) {
		return new LeaderDetector() {
			@Override
			public boolean isLeader(EntityRef entity, ResolvedProfile profile) {
				return entity.equals(leaderEntity);
			}

			@Override
			public boolean isBoss(ResolvedProfile profile) {
				return profile.has(MobCapability.BOSS);
			}

			@Override
			public boolean isOverworldHostile(ResolvedProfile profile) {
				return profile.has(MobCapability.OVERWORLD_HOSTILE);
			}
		};
	}

	private static GroupView group(EntityRef leader, List<EntityRef> members, int tier, GroupDirective directive) {
		return new GroupView(Optional.ofNullable(leader), members, members, tier, Optional.ofNullable(directive),
				directive == null ? 0 : directive.issuedAtTick());
	}

	private static EntityObservation obs(EntityRef entity, Vec3 position, ResolvedProfile profile) {
		return new EntityObservation(entity, position, profile, 1.0);
	}

	private static SenseSnapshot senses(
			double health,
			EntityObservation currentTarget,
			List<EntityObservation> nearby,
			List<DestinationCandidate> destinations,
			List<ThreatFact> threats) {
		return new SenseSnapshot(ORIGIN, 100, threats, List.of(), health, false, currentTarget, nearby,
				destinations, List.of());
	}

	private static DecisionContext ctx(
			EntityRef self,
			ResolvedProfile profile,
			SenseSnapshot senses,
			MemoryView memory,
			GroupView group,
			RuleSnapshot rules) {
		return new DecisionContext(self, profile, senses, memory, group, rules, 100);
	}

	private static MemoryView emptyMemory() {
		return new MemoryView(List.of(), List.of(), List.of(), 100);
	}

	private static RuleSnapshot rules(boolean mobGriefing) {
		return new RuleSnapshot(mobGriefing, true, Difficulty.NORMAL, 100);
	}

	@Test
	void catalogExposesAllCoordinatedBehaviorsWithoutStaticState() {
		CoordinatedBehaviors catalog = new CoordinatedBehaviors(detectorFor(mob(U1)),
				SmartMobsConfig.defaults());
		List<Behavior> behaviors = catalog.behaviors();
		assertEquals(8, behaviors.size());
		for (Behavior behavior : behaviors) {
			assertNotNull(behavior);
		}
		assertTrue(CoordinatedBehaviors.defaults(detectorFor(mob(U1))).behaviors().size() == 8);
	}

	@Test
	void noLeaderMeansNoCoordinatedTactics() {
		EntityRef self = mob(U2);
		EntityRef ally = mob(U3);
		EntityRef target = ref(U9, EntityKind.PLAYER);
		GroupDirective focus = new GroupDirective(DirectiveKind.FOCUS_TARGET, mob(U1), target, null,
				Urgency.TACTICAL, 50);
		GroupView leaderless = new GroupView(Optional.empty(), List.of(self, ally), List.of(self, ally), 1,
				Optional.of(focus), 50);
		List<DestinationCandidate> destinations = List.of(
				new DestinationCandidate(new Vec3(2, 64, 0), DestinationKind.FLANK, 0.8),
				new DestinationCandidate(new Vec3(3, 64, 0), DestinationKind.COVER, 0.8),
				new DestinationCandidate(new Vec3(4, 64, 0), DestinationKind.ESCAPE, 0.8));
		SenseSnapshot senses = senses(1.0, obs(target, new Vec3(5, 64, 0), player()), List.of(),
				destinations, List.of());
		DecisionContext zombieCtx = ctx(self, zombie(), senses, emptyMemory(), leaderless, rules(true));

		assertTrue(new WaitForBackupBehavior().propose(zombieCtx).isEmpty());
		assertTrue(new FlankBehavior().propose(zombieCtx).isEmpty());
		assertTrue(new FocusTargetBehavior().propose(zombieCtx).isEmpty());
		assertTrue(new RetreatBehavior().propose(zombieCtx).isEmpty());
		assertTrue(new SeekCoverBehavior().propose(zombieCtx).isEmpty());
		assertTrue(new LeaderPostureBehavior(detectorFor(mob(U1))).propose(zombieCtx).isEmpty());

		DecisionContext creeperCtx = ctx(self, creeper(), senses, emptyMemory(), leaderless, rules(true));
		assertTrue(new CreeperDemolishBehavior().propose(creeperCtx).isEmpty());

		DecisionContext wolfCtx = ctx(self, wolf(),
				senses(1.0, null, List.of(obs(ref(U4, EntityKind.PASSIVE_MOB), new Vec3(2, 64, 0), cow())),
						destinations, List.of()),
				emptyMemory(), leaderless, rules(true));
		assertTrue(new PackHuntBehavior().propose(wolfCtx).isEmpty());
	}

	@Test
	void waitForBackupRequiresLeaderAlliesAndRiskWithoutFixedTimer() {
		EntityRef leader = mob(U1);
		EntityRef self = mob(U2);
		EntityRef ally = mob(U3);
		EntityRef target = ref(U9, EntityKind.PLAYER);
		GroupView withAllies = group(leader, List.of(self, ally), 1, null);
		EntityObservation targetObs = obs(target, new Vec3(5, 64, 0), player());

		DecisionContext lowHealth = ctx(self, zombie(),
				senses(0.2, targetObs, List.of(), List.of(), List.of()),
				emptyMemory(), withAllies, rules(true));
		Optional<ScoredIntent> waited = new WaitForBackupBehavior().propose(lowHealth);
		assertTrue(waited.isPresent());
		assertEquals(IntentKind.WAIT_FOR_BACKUP, waited.get().intent().kind());
		assertEquals(Urgency.SURVIVAL, waited.get().intent().urgency());
		assertTrue(WaitForBackupBehavior.shouldWait(lowHealth));

		DecisionContext healthy = ctx(self, zombie(),
				senses(0.8, targetObs, List.of(), List.of(), List.of()),
				emptyMemory(), withAllies, rules(true));
		assertTrue(new WaitForBackupBehavior().propose(healthy).isEmpty());
		assertFalse(WaitForBackupBehavior.shouldWait(healthy));

		List<ThreatFact> manyThreats = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			EntityRef threat = ref(UUID.nameUUIDFromBytes(("t" + i).getBytes()), EntityKind.PLAYER);
			manyThreats.add(new ThreatFact(threat, new Vec3(i + 1, 64, 0), 99, self, OVERWORLD, 0.9));
		}
		GroupView oneAlly = group(leader, List.of(self), 1, null);
		DecisionContext outnumbered = ctx(self, zombie(),
				senses(0.8, null, List.of(), List.of(), manyThreats),
				emptyMemory(), oneAlly, rules(true));
		Optional<ScoredIntent> tacticalWait = new WaitForBackupBehavior().propose(outnumbered);
		assertTrue(tacticalWait.isPresent());
		assertEquals(Urgency.TACTICAL, tacticalWait.get().intent().urgency());

		GroupView leaderAlone = group(leader, List.of(), 1, null);
		DecisionContext noAllies = ctx(leader, zombie(),
				senses(0.2, targetObs, List.of(), List.of(), List.of()),
				emptyMemory(), leaderAlone, rules(true));
		assertTrue(new WaitForBackupBehavior().propose(noAllies).isEmpty());
	}

	@Test
	void flankRequiresLeaderGroupTierFollowerAndFlankDestination() {
		EntityRef leader = mob(U1);
		EntityRef self = mob(U2);
		EntityRef ally = mob(U3);
		EntityRef target = ref(U9, EntityKind.PLAYER);
		GroupView tier1 = group(leader, List.of(self, ally), 1, null);
		List<DestinationCandidate> flankDest = List.of(
				new DestinationCandidate(new Vec3(2, 64, 0), DestinationKind.FLANK, 0.7));
		SenseSnapshot senses = senses(1.0, obs(target, new Vec3(5, 64, 0), player()), List.of(),
				flankDest, List.of());

		Optional<ScoredIntent> flank = new FlankBehavior().propose(
				ctx(self, zombie(), senses, emptyMemory(), tier1, rules(true)));
		assertTrue(flank.isPresent());
		assertEquals(IntentKind.FLANK, flank.get().intent().kind());
		assertEquals(new Vec3(2, 64, 0), flank.get().intent().destination());

		assertTrue(new FlankBehavior().propose(
				ctx(leader, zombie(), senses, emptyMemory(), tier1, rules(true))).isEmpty());
		assertTrue(new FlankBehavior().propose(
				ctx(self, zombie(), senses, emptyMemory(), group(leader, List.of(self), 0, null),
						rules(true))).isEmpty());
		SenseSnapshot noFlankDest = senses(1.0, obs(target, new Vec3(5, 64, 0), player()), List.of(),
				List.of(new DestinationCandidate(new Vec3(2, 64, 0), DestinationKind.COVER, 0.9)),
				List.of());
		assertTrue(new FlankBehavior().propose(
				ctx(self, zombie(), noFlankDest, emptyMemory(), tier1, rules(true))).isEmpty());
		GroupView leaderless = new GroupView(Optional.empty(), List.of(self, ally), List.of(self, ally), 1,
				Optional.empty(), 0);
		assertTrue(new FlankBehavior().propose(
				ctx(self, zombie(), senses, emptyMemory(), leaderless, rules(true))).isEmpty());
	}

	@Test
	void directiveBehaviorsFollowFocusRetreatSeekCover() {
		EntityRef leader = mob(U1);
		EntityRef self = mob(U2);
		EntityRef ally = mob(U3);
		EntityRef target = ref(U9, EntityKind.PLAYER);
		GroupView baseGroup = group(leader, List.of(self, ally), 1, null);
		EntityObservation targetObs = obs(target, new Vec3(5, 64, 0), player());
		SenseSnapshot baseSenses = senses(1.0, targetObs, List.of(), List.of(), List.of());

		GroupDirective focus = new GroupDirective(DirectiveKind.FOCUS_TARGET, leader, target, null,
				Urgency.TACTICAL, 50);
		DecisionContext focusCtx = ctx(self, zombie(), baseSenses, emptyMemory(),
				group(leader, List.of(self, ally), 1, focus), rules(true));
		Optional<ScoredIntent> engage = new FocusTargetBehavior().propose(focusCtx);
		assertTrue(engage.isPresent());
		assertEquals(IntentKind.ENGAGE, engage.get().intent().kind());
		assertEquals(target, engage.get().intent().target());

		GroupDirective focusNoTarget = new GroupDirective(DirectiveKind.FOCUS_TARGET, leader, null, null,
				Urgency.TACTICAL, 50);
		Optional<ScoredIntent> fallback = new FocusTargetBehavior().propose(
				ctx(self, zombie(), baseSenses, emptyMemory(),
						group(leader, List.of(self, ally), 1, focusNoTarget), rules(true)));
		assertTrue(fallback.isPresent());
		assertEquals(target, fallback.get().intent().target());
		assertTrue(new FocusTargetBehavior().propose(
				ctx(self, zombie(), baseSenses, emptyMemory(), baseGroup, rules(true))).isEmpty());

		Vec3 retreatDestination = new Vec3(-4, 64, 0);
		GroupDirective retreat = new GroupDirective(DirectiveKind.RETREAT, leader, null, retreatDestination,
				Urgency.SURVIVAL, 60);
		Optional<ScoredIntent> retreatIntent = new RetreatBehavior().propose(
				ctx(self, zombie(), baseSenses, emptyMemory(),
						group(leader, List.of(self, ally), 1, retreat), rules(true)));
		assertTrue(retreatIntent.isPresent());
		assertEquals(IntentKind.RETREAT, retreatIntent.get().intent().kind());
		assertEquals(retreatDestination, retreatIntent.get().intent().destination());

		GroupDirective retreatNoDest = new GroupDirective(DirectiveKind.RETREAT, leader, null, null,
				Urgency.SURVIVAL, 60);
		SenseSnapshot escapeSenses = senses(1.0, targetObs, List.of(),
				List.of(new DestinationCandidate(new Vec3(-5, 64, 0), DestinationKind.ESCAPE, 0.7)),
				List.of());
		Optional<ScoredIntent> retreatEscape = new RetreatBehavior().propose(
				ctx(self, zombie(), escapeSenses, emptyMemory(),
						group(leader, List.of(self, ally), 1, retreatNoDest), rules(true)));
		assertTrue(retreatEscape.isPresent());
		assertEquals(new Vec3(-5, 64, 0), retreatEscape.get().intent().destination());

		// No directive destination and no retreat/escape/safe destination: never emit null.
		SenseSnapshot noRetreatDest = senses(1.0, targetObs, List.of(), List.of(), List.of());
		assertTrue(new RetreatBehavior().propose(
				ctx(self, zombie(), noRetreatDest, emptyMemory(),
						group(leader, List.of(self, ally), 1, retreatNoDest), rules(true))).isEmpty());

		GroupDirective cover = new GroupDirective(DirectiveKind.SEEK_COVER, leader, null, null,
				Urgency.SURVIVAL, 70);
		SenseSnapshot coverSenses = senses(1.0, targetObs, List.of(),
				List.of(new DestinationCandidate(new Vec3(1, 65, 1), DestinationKind.COVER, 0.9)),
				List.of());
		Optional<ScoredIntent> coverIntent = new SeekCoverBehavior().propose(
				ctx(self, zombie(), coverSenses, emptyMemory(),
						group(leader, List.of(self, ally), 1, cover), rules(true)));
		assertTrue(coverIntent.isPresent());
		assertEquals(IntentKind.SEEK_COVER, coverIntent.get().intent().kind());
		assertEquals(new Vec3(1, 65, 1), coverIntent.get().intent().destination());
		assertTrue(new SeekCoverBehavior().propose(
				ctx(self, zombie(), baseSenses, emptyMemory(),
						group(leader, List.of(self, ally), 1, cover), rules(true))).isEmpty());
	}

	@Test
	void creeperDemolishRequiresLeaderGroupMobGriefingFollowerTargetAndDestination() {
		EntityRef leader = mob(U1);
		EntityRef self = mob(U2);
		EntityRef target = ref(U9, EntityKind.PLAYER);
		GroupView leaderGroup = group(leader, List.of(self), 1, null);
		EntityObservation targetObs = obs(target, new Vec3(5, 64, 0), player());
		SenseSnapshot senses = senses(1.0, targetObs, List.of(), List.of(), List.of());

		DecisionContext normal = ctx(self, creeper(), senses, emptyMemory(), leaderGroup, rules(true));
		Optional<ScoredIntent> demolish = new CreeperDemolishBehavior().propose(normal);
		assertTrue(demolish.isPresent());
		assertEquals(IntentKind.DEMOLISH, demolish.get().intent().kind());
		assertEquals(target, demolish.get().intent().target());
		assertEquals(new Vec3(5, 64, 0), demolish.get().intent().destination());

		assertTrue(new CreeperDemolishBehavior().propose(
				ctx(self, creeper(), senses, emptyMemory(), leaderGroup, rules(false))).isEmpty());
		assertTrue(new CreeperDemolishBehavior().propose(
				ctx(leader, creeper(), senses, emptyMemory(), leaderGroup, rules(true))).isEmpty());
		GroupView leaderless = new GroupView(Optional.empty(), List.of(self), List.of(self), 1,
				Optional.empty(), 0);
		assertTrue(new CreeperDemolishBehavior().propose(
				ctx(self, creeper(), senses, emptyMemory(), leaderless, rules(true))).isEmpty());
		assertTrue(new CreeperDemolishBehavior().propose(
				ctx(self, creeper(), SenseSnapshot.empty(ORIGIN, 100), emptyMemory(), leaderGroup,
						rules(true))).isEmpty());

		ThreatFact lastKnown = new ThreatFact(target, new Vec3(7, 64, 0), 90, self, OVERWORLD, 0.8);
		MemoryView memory = new MemoryView(List.of(), List.of(lastKnown), List.of(), 100);
		Optional<ScoredIntent> fromMemory = new CreeperDemolishBehavior().propose(
				ctx(self, creeper(), SenseSnapshot.empty(ORIGIN, 100), memory, leaderGroup, rules(true)));
		assertTrue(fromMemory.isPresent());
		assertEquals(new Vec3(7, 64, 0), fromMemory.get().intent().destination());

		DecisionContext notCreeper = ctx(self, zombie(), senses, emptyMemory(), leaderGroup, rules(true));
		assertTrue(new CreeperDemolishBehavior().propose(notCreeper).isEmpty());
	}

	@Test
	void packHuntUsesOnlyPackAuthoritySharedTargetAndPositionFallback() {
		EntityRef alpha = mob(U1);
		EntityRef self = mob(U2);
		EntityRef ally = mob(U3);
		EntityRef player = ref(U9, EntityKind.PLAYER);
		EntityRef prey = ref(U4, EntityKind.PASSIVE_MOB);
		GroupView pack = group(alpha, List.of(self, ally), 1, null);
		EntityObservation preyObs = obs(prey, new Vec3(3, 64, 0), cow());
		EntityObservation playerObs = obs(player, new Vec3(5, 64, 0), player());

		DecisionContext preyCtx = ctx(self, wolf(),
				senses(1.0, null, List.of(preyObs), List.of(), List.of()),
				emptyMemory(), pack, rules(true))
				.withGroupAuthority(packAuthority(alpha, prey, new Vec3(1, 64, 0),
						PackTargetReason.PREY_NEAREST));
		Optional<ScoredIntent> hunt = new PackHuntBehavior().propose(preyCtx);
		assertTrue(hunt.isPresent());
		assertEquals(IntentKind.PACK_HUNT, hunt.get().intent().kind());
		assertEquals(prey, hunt.get().intent().target());
		assertEquals(new Vec3(3, 64, 0), hunt.get().intent().destination());
		assertEquals("wild-pack-hunt", hunt.get().intent().reason());

		// Shared target without any sensory position falls back to last-known position.
		DecisionContext fallbackCtx = ctx(self, wolf(), senses(1.0, null, List.of(), List.of(), List.of()),
				emptyMemory(), pack, rules(true))
				.withGroupAuthority(packAuthority(alpha, player, new Vec3(5, 64, 0),
						PackTargetReason.DIRECT_ATTACKER));
		Optional<ScoredIntent> fallback = new PackHuntBehavior().propose(fallbackCtx);
		assertTrue(fallback.isPresent());
		assertEquals(player, fallback.get().intent().target());
		assertEquals(new Vec3(5, 64, 0), fallback.get().intent().destination());

		// Shared target position prefers senses/memory over authority last-known.
		ThreatFact remembered = new ThreatFact(prey, new Vec3(7, 64, 0), 90, ally, OVERWORLD, 0.8);
		MemoryView memory = new MemoryView(List.of(), List.of(remembered), List.of(), 100);
		DecisionContext memoryCtx = new DecisionContext(self, wolf(),
				senses(1.0, null, List.of(), List.of(), List.of()), memory, pack, rules(true), 100,
				dev.zbvirus.smartmobs.core.api.TargetView.empty(),
				packAuthority(alpha, prey, new Vec3(1, 64, 0), PackTargetReason.PREY_NEAREST));
		Optional<ScoredIntent> fromMemory = new PackHuntBehavior().propose(memoryCtx);
		assertTrue(fromMemory.isPresent());
		assertEquals(new Vec3(7, 64, 0), fromMemory.get().intent().destination());

		// No shared target means no PACK_HUNT even with nearby legal prey/players.
		GroupAuthority noTarget = new GroupAuthority(Optional.empty(),
				Optional.of(new PackAuthority(alpha, Optional.empty())));
		assertTrue(new PackHuntBehavior().propose(ctx(self, wolf(),
				senses(1.0, null, List.of(preyObs, playerObs), List.of(), List.of()),
				emptyMemory(), pack, rules(true)).withGroupAuthority(noTarget)).isEmpty());
		// No pack authority at all means no PACK_HUNT.
		assertTrue(new PackHuntBehavior().propose(ctx(self, wolf(),
				senses(1.0, null, List.of(preyObs), List.of(), List.of()),
				emptyMemory(), pack, rules(true))).isEmpty());
		assertTrue(new PackHuntBehavior().propose(ctx(self, wolf(),
				senses(1.0, null, List.of(playerObs), List.of(), List.of()),
				emptyMemory(), pack, rules(true))).isEmpty());

		// Pack authority works with a leaderless pack group view (alpha is not a leader).
		GroupView packView = new GroupView(Optional.empty(), List.of(alpha, self, ally),
				List.of(alpha, self, ally), 1, Optional.empty(), 0);
		DecisionContext packViewCtx = ctx(self, wolf(),
				senses(1.0, null, List.of(preyObs), List.of(), List.of()), emptyMemory(), packView,
				rules(true))
				.withGroupAuthority(packAuthority(alpha, prey, new Vec3(1, 64, 0),
						PackTargetReason.PREY_NEAREST));
		assertTrue(new PackHuntBehavior().propose(packViewCtx).isPresent());

		// Tamed and baby pack hunters never hunt; leaderless non-pack contexts stay empty.
		GroupAuthority preyAuthority = packAuthority(alpha, prey, new Vec3(1, 64, 0),
				PackTargetReason.PREY_NEAREST);
		assertTrue(new PackHuntBehavior().propose(ctx(self, tamedWolf(),
				senses(1.0, null, List.of(preyObs), List.of(), List.of()), emptyMemory(), pack,
				rules(true)).withGroupAuthority(preyAuthority)).isEmpty());
		assertTrue(new PackHuntBehavior().propose(ctx(self, babyWolf(),
				senses(1.0, null, List.of(preyObs), List.of(), List.of()), emptyMemory(), pack,
				rules(true)).withGroupAuthority(preyAuthority)).isEmpty());
		GroupView leaderless = new GroupView(Optional.empty(), List.of(self, ally), List.of(self, ally), 1,
				Optional.empty(), 0);
		assertTrue(new PackHuntBehavior().propose(ctx(self, wolf(),
				senses(1.0, null, List.of(preyObs), List.of(), List.of()), emptyMemory(), leaderless,
				rules(true))).isEmpty());
	}

	private static GroupAuthority packAuthority(EntityRef alpha, EntityRef target, Vec3 lastKnown,
			PackTargetReason reason) {
		return new GroupAuthority(Optional.empty(), Optional.of(new PackAuthority(alpha,
				Optional.of(new PackTargetAuthority(target, lastKnown, reason, 50, 370)))));
	}

	@Test
	void leaderIsExcludedFromWaitForBackupAndLeaderPostureWins() {
		EntityRef leader = mob(U1);
		EntityRef member = mob(U2);
		EntityRef target = ref(U9, EntityKind.PLAYER);
		GroupView group = group(leader, List.of(leader, member), 1, null);
		EntityObservation targetObs = obs(target, new Vec3(5, 64, 0), player());
		List<DestinationCandidate> destinations = List.of(
				new DestinationCandidate(new Vec3(-4, 64, 0), DestinationKind.KITE, 0.8));
		DecisionContext leaderLowHealth = ctx(leader, zombie(),
				senses(0.2, targetObs, List.of(), destinations, List.of()),
				emptyMemory(), group, rules(true));

		assertTrue(new WaitForBackupBehavior().propose(leaderLowHealth).isEmpty());
		assertFalse(WaitForBackupBehavior.shouldWait(leaderLowHealth));

		DecisionEngine engine = new DecisionEngine(() -> List.of(new WaitForBackupBehavior(),
				new LeaderPostureBehavior(detectorFor(leader))), new java.util.Random(1L));
		DecisionResult result = engine.decide(leaderLowHealth, DecisionState.initial());
		assertEquals(IntentKind.KITE, result.chosen().intent().kind());
	}
}

