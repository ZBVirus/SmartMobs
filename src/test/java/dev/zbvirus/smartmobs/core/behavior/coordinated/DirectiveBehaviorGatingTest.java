package dev.zbvirus.smartmobs.core.behavior.coordinated;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.BehaviorCatalog;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.Difficulty;
import dev.zbvirus.smartmobs.core.api.DirectiveAuthority;
import dev.zbvirus.smartmobs.core.api.DirectiveKind;
import dev.zbvirus.smartmobs.core.api.DestinationCandidate;
import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupAuthority;
import dev.zbvirus.smartmobs.core.api.GroupDirective;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.MemoryView;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.MobProfile;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.SenseSnapshot;
import dev.zbvirus.smartmobs.core.api.TargetView;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.decision.DecisionEngine;
import dev.zbvirus.smartmobs.core.decision.DecisionResult;
import dev.zbvirus.smartmobs.core.decision.DecisionState;
import dev.zbvirus.smartmobs.core.explain.DirectiveRationale;
import org.junit.jupiter.api.Test;

class DirectiveBehaviorGatingTest {
	private static final String OVERWORLD = "minecraft:overworld";
	private static final Vec3 ORIGIN = new Vec3(0, 64, 0);

	private static EntityRef mob(int id) {
		return new EntityRef(new UUID(0L, id), EntityKind.HOSTILE_MOB);
	}

	private static EntityRef player(int id) {
		return new EntityRef(new UUID(0L, id), EntityKind.PLAYER);
	}

	private static ResolvedProfile zombie() {
		MobProfile base = new MobProfile("minecraft:zombie", MobCategory.MONSTER,
				Set.of(MobCapability.OVERWORLD_HOSTILE, MobCapability.LEADER_CAPABLE, MobCapability.MELEE),
				0.23, 20.0);
		return new ResolvedProfile(base, false, null, false, false, false, false, true);
	}

	private static ResolvedProfile creeper() {
		MobProfile base = new MobProfile("minecraft:creeper", MobCategory.MONSTER,
				Set.of(MobCapability.OVERWORLD_HOSTILE, MobCapability.CREEPER_DEMOLITION), 0.25, 20.0);
		return new ResolvedProfile(base, false, null, false, false, false, false, true);
	}

	private static ResolvedProfile playerProfile() {
		MobProfile base = new MobProfile("minecraft:player", MobCategory.MONSTER, Set.of(), 0.1, 20.0);
		return new ResolvedProfile(base, false, null, false, false, false, false, true);
	}

	private static RuleSnapshot rules() {
		return new RuleSnapshot(true, true, Difficulty.NORMAL, 100);
	}

	private static GroupView group(EntityRef leader, EntityRef self, EntityRef ally) {
		return new GroupView(Optional.of(leader), List.of(self, ally), List.of(self, ally), 1,
				Optional.empty(), 0);
	}

	private static DecisionContext context(EntityRef self, ResolvedProfile profile, GroupView group,
			SenseSnapshot senses, DirectiveAuthority authority) {
		GroupAuthority groupAuthority = authority == null
				? GroupAuthority.none()
				: new GroupAuthority(Optional.of(authority), Optional.empty());
		return new DecisionContext(self, profile, senses,
				new MemoryView(List.of(), List.of(), List.of(), 100), group, rules(), 100,
				TargetView.empty(), groupAuthority);
	}

	private static DirectiveAuthority retreatAuthority(boolean appliesToSelf, long leaseExpiresAtTick) {
		GroupDirective directive = new GroupDirective(DirectiveKind.RETREAT, mob(1), null,
				new Vec3(6, 64, 0), Urgency.SURVIVAL, 50);
		return new DirectiveAuthority(directive, 1, leaseExpiresAtTick, 50, 50,
				DirectiveRationale.LOW_HEALTH, appliesToSelf);
	}

	private static SenseSnapshot lowHealthSenses(EntityRef self, EntityRef target) {
		EntityObservation targetObs = new EntityObservation(target, new Vec3(5, 64, 0), playerProfile(), 1.0);
		EntityObservation allyObs = new EntityObservation(mob(3), new Vec3(2, 64, 0), zombie(), 1.0);
		return new SenseSnapshot(ORIGIN, 100, List.of(), List.of(), 0.2, false, targetObs,
				List.of(allyObs), List.of(new DestinationCandidate(new Vec3(6, 64, 0),
						DestinationKind.ESCAPE, 0.7)), List.of());
	}

	@Test
	void waitForBackupReturnsEmptyWhenActiveDirectiveAuthorityApplies() {
		EntityRef leader = mob(1);
		EntityRef self = mob(2);
		EntityRef ally = mob(3);
		EntityRef target = player(20);
		SenseSnapshot senses = lowHealthSenses(self, target);
		GroupView group = group(leader, self, ally);

		DecisionContext active = context(self, zombie(), group, senses, retreatAuthority(true, 500));
		assertTrue(new WaitForBackupBehavior().propose(active).isEmpty());
		assertFalse(WaitForBackupBehavior.shouldWait(active));

		// Expired lease or appliesToSelf=false behaves like the legacy no-authority context.
		DecisionContext expired = context(self, zombie(), group, senses, retreatAuthority(true, 40));
		assertTrue(new WaitForBackupBehavior().propose(expired).isPresent());
		assertTrue(WaitForBackupBehavior.shouldWait(expired));
		DecisionContext notForSelf = context(self, zombie(), group, senses,
				retreatAuthority(false, 500));
		assertTrue(new WaitForBackupBehavior().propose(notForSelf).isPresent());
		assertTrue(WaitForBackupBehavior.shouldWait(notForSelf));

		assertTrue(new WaitForBackupBehavior().propose(
				context(self, zombie(), group, senses, null)).isPresent());
	}

	@Test
	void creeperDemolishReturnsEmptyWhenActiveDirectiveAuthorityApplies() {
		EntityRef leader = mob(1);
		EntityRef self = mob(2);
		EntityRef ally = mob(3);
		EntityRef target = player(20);
		EntityObservation targetObs = new EntityObservation(target, new Vec3(5, 64, 0), playerProfile(), 1.0);
		SenseSnapshot senses = new SenseSnapshot(ORIGIN, 100, List.of(), List.of(), 1.0, false, targetObs,
				List.of(), List.of(), List.of());
		GroupView group = group(leader, self, ally);

		DecisionContext active = context(self, creeper(), group, senses, retreatAuthority(true, 500));
		assertTrue(new CreeperDemolishBehavior().propose(active).isEmpty());

		DecisionContext expired = context(self, creeper(), group, senses, retreatAuthority(true, 40));
		assertTrue(new CreeperDemolishBehavior().propose(expired).isPresent());
		DecisionContext notForSelf = context(self, creeper(), group, senses,
				retreatAuthority(false, 500));
		assertTrue(new CreeperDemolishBehavior().propose(notForSelf).isPresent());
		assertTrue(new CreeperDemolishBehavior().propose(
				context(self, creeper(), group, senses, null)).isPresent());
	}

	@Test
	void retreatAuthorityBeatsWaitAndDemolishAndPersonalRetreatOverridesFocus() {
		EntityRef leader = mob(1);
		EntityRef self = mob(2);
		EntityRef ally = mob(3);
		EntityRef target = player(20);
		GroupDirective retreat = new GroupDirective(DirectiveKind.RETREAT, leader, null,
				new Vec3(6, 64, 0), Urgency.SURVIVAL, 50);
		GroupView retreatGroup = new GroupView(Optional.of(leader), List.of(self, ally),
				List.of(self, ally), 1, Optional.of(retreat), 50);
		DirectiveAuthority retreatAuthority = new DirectiveAuthority(retreat, 1, 500, 50, 50,
				DirectiveRationale.LOW_HEALTH, true);
		SenseSnapshot senses = lowHealthSenses(self, target);
		DecisionContext context = context(self, zombie(), retreatGroup, senses, retreatAuthority);
		DecisionEngine engine = new DecisionEngine(() -> List.of(new WaitForBackupBehavior(),
				new CreeperDemolishBehavior(), new RetreatBehavior(), new FocusTargetBehavior()),
				new Random(1L));
		DecisionResult result = engine.decide(context, DecisionState.initial());
		assertEquals(IntentKind.RETREAT, result.chosen().intent().kind());
		assertEquals(new Vec3(6, 64, 0), result.chosen().intent().destination());

		// Personal RETREAT (SURVIVAL) overrides a FOCUS_TARGET order.
		GroupDirective focus = new GroupDirective(DirectiveKind.FOCUS_TARGET, leader, target, null,
				Urgency.TACTICAL, 60);
		GroupView focusGroup = new GroupView(Optional.of(leader), List.of(self, ally),
				List.of(self, ally), 1, Optional.of(focus), 60);
		DirectiveAuthority focusAuthority = new DirectiveAuthority(focus, 1, 500, 60, 60,
				DirectiveRationale.TARGET, true);
		DecisionContext focusContext = context(self, zombie(), focusGroup,
				new SenseSnapshot(ORIGIN, 100, List.of(), List.of(), 1.0, false,
						new EntityObservation(target, new Vec3(5, 64, 0), playerProfile(), 1.0),
						List.of(), List.of(), List.of()),
				focusAuthority);
		BehaviorCatalog overrideCatalog = () -> List.of(new FocusTargetBehavior(),
				ctx -> Optional.of(new ScoredIntent(new Intent(IntentKind.RETREAT, Urgency.SURVIVAL,
						null, new Vec3(-4, 64, 0), null, 1.0, "personal-retreat"), 5.0)));
		DecisionResult override = new DecisionEngine(overrideCatalog, new Random(1L))
				.decide(focusContext, DecisionState.initial());
		assertEquals(IntentKind.RETREAT, override.chosen().intent().kind());
		assertEquals(new Vec3(-4, 64, 0), override.chosen().intent().destination());
	}
}
