package dev.zbvirus.smartmobs.core.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.explain.ChangeCause;
import dev.zbvirus.smartmobs.core.explain.ChangeDomain;
import dev.zbvirus.smartmobs.core.explain.DirectiveChangeKind;
import dev.zbvirus.smartmobs.core.explain.DirectiveRationale;
import dev.zbvirus.smartmobs.core.explain.FlankReason;
import dev.zbvirus.smartmobs.core.explain.LeaderAssignmentReason;
import dev.zbvirus.smartmobs.core.explain.PackAlphaReason;
import dev.zbvirus.smartmobs.core.explain.PackStatusReason;
import dev.zbvirus.smartmobs.core.explain.PackTargetReason;
import org.junit.jupiter.api.Test;

class CoreContractTest {
	private static final EntityRef SELF = new EntityRef(new UUID(0L, 1), EntityKind.HOSTILE_MOB);
	private static final EntityRef OTHER = new EntityRef(new UUID(0L, 2), EntityKind.PLAYER);

	@Test
	void groupAuthorityAndWhyRecordsValidateAndDefault() {
		assertTrue(GroupAuthority.none().directive().isEmpty());
		assertTrue(GroupAuthority.none().pack().isEmpty());

		GroupDirective directive = new GroupDirective(DirectiveKind.FOCUS_TARGET, SELF, OTHER, null,
				Urgency.TACTICAL, 50);
		DirectiveAuthority directiveAuthority = new DirectiveAuthority(directive, 1, 370, 50, 60,
				DirectiveRationale.TARGET, false);
		assertEquals(directive, directiveAuthority.directive());
		assertEquals(1, directiveAuthority.epoch());
		assertFalse(directiveAuthority.appliesToSelf());
		assertThrows(IllegalArgumentException.class, () -> new DirectiveAuthority(directive, -1, 370,
				50, 60, DirectiveRationale.TARGET, true));

		PackTargetAuthority targetAuthority = new PackTargetAuthority(OTHER, new Vec3(1, 2, 3),
				PackTargetReason.PREY_NEAREST, 10, 330);
		PackAuthority packAuthority = new PackAuthority(SELF, Optional.of(targetAuthority));
		GroupAuthority authority = new GroupAuthority(Optional.of(directiveAuthority),
				Optional.of(packAuthority));
		assertTrue(authority.directive().isPresent());
		assertTrue(authority.pack().isPresent());

		LeaderWhy leaderWhy = new LeaderWhy(SELF, true, 2, true, LeaderAssignmentReason.SELF, 5, 0);
		assertEquals(2, leaderWhy.tier());
		assertEquals(0, leaderWhy.rosterGraceUntilTick());
		LeaderWhy leaderWhyWithRosterGrace = new LeaderWhy(SELF, true, 2, true,
				LeaderAssignmentReason.OUT_OF_RANGE_GRACE, 5, 60, 50);
		assertEquals(60, leaderWhyWithRosterGrace.graceUntilTick());
		assertEquals(50, leaderWhyWithRosterGrace.rosterGraceUntilTick());
		assertThrows(IllegalArgumentException.class, () -> new LeaderWhy(SELF, true, 5, true,
				LeaderAssignmentReason.SELF, 5, 0));
		assertThrows(IllegalArgumentException.class, () -> new LeaderWhy(SELF, true, 2, true,
				LeaderAssignmentReason.SELF, 5, 0, -1));

		FlankWhy flankWhy = new FlankWhy(1, 2, FlankReason.ASSIGNED, 8);
		assertEquals("ASSIGNED", flankWhy.reason().name());
		assertEquals(0, flankWhy.graceUntilTick());
		FlankWhy flankWhyWithGrace = new FlankWhy(1, 2, FlankReason.RETAINED, 8, 48);
		assertEquals(48, flankWhyWithGrace.graceUntilTick());
		assertThrows(IllegalArgumentException.class, () -> new FlankWhy(3, 2, FlankReason.ASSIGNED, 8));
		assertThrows(IllegalArgumentException.class, () -> new FlankWhy(1, 2, FlankReason.ASSIGNED, 8, -1));

		PackWhy packWhy = new PackWhy(SELF, true, 3, 20, PackStatusReason.ACTIVE,
				PackAlphaReason.INITIAL, 20, Optional.of(targetAuthority));
		assertEquals(3, packWhy.memberCount());
		assertThrows(IllegalArgumentException.class, () -> new PackWhy(SELF, true, 0, 20,
				PackStatusReason.ACTIVE, PackAlphaReason.INITIAL, 20, Optional.empty()));

		GroupWhy why = new GroupWhy(SELF, 100, Optional.of(leaderWhy),
				Optional.of(directiveAuthority), Optional.of(flankWhy), Optional.of(packWhy));
		assertEquals(100, why.tick());
		assertTrue(GroupWhy.empty(SELF, 5).leader().isEmpty());
		assertThrows(IllegalArgumentException.class, () -> GroupWhy.empty(SELF, -1));
	}

	@Test
	void decisionContextAddsGroupAuthorityAdditivelyAndDefaultsToNone() {
		MobProfile base = new MobProfile("minecraft:zombie", MobCategory.MONSTER,
				Set.of(MobCapability.OVERWORLD_HOSTILE), 0.23, 20.0);
		ResolvedProfile profile = new ResolvedProfile(base, false, null, false, false, false, false, true);
		RuleSnapshot rules = new RuleSnapshot(true, true, Difficulty.NORMAL, 0);
		SenseSnapshot senses = SenseSnapshot.empty(new Vec3(0, 64, 0), 5);
		MemoryView memory = new MemoryView(List.of(), List.of(), List.of(), 5);

		DecisionContext legacy7 = new DecisionContext(SELF, profile, senses, memory,
				GroupView.ungrouped(), rules, 5);
		assertEquals(GroupAuthority.none(), legacy7.groupAuthority());
		DecisionContext legacy8 = new DecisionContext(SELF, profile, senses, memory,
				GroupView.ungrouped(), rules, 5, TargetView.empty());
		assertEquals(GroupAuthority.none(), legacy8.groupAuthority());

		GroupAuthority authority = new GroupAuthority(Optional.empty(),
				Optional.of(new PackAuthority(SELF, Optional.empty())));
		DecisionContext withAuthority = new DecisionContext(SELF, profile, senses, memory,
				GroupView.ungrouped(), rules, 5, TargetView.empty(), authority);
		assertEquals(authority, withAuthority.groupAuthority());
		assertEquals(authority, legacy8.withGroupAuthority(authority).groupAuthority());
		assertThrows(NullPointerException.class, () -> new DecisionContext(SELF, profile, senses,
				memory, GroupView.ungrouped(), rules, 5, TargetView.empty(), null));
	}

	@Test
	void inspectionApiExposesEmptyExplainGroupDefault() {
		InspectionApi api = new InspectionApi() {
			@Override
			public Optional<MobInspection> inspect(EntityRef entity) {
				return Optional.empty();
			}

			@Override
			public RuntimeStats stats() {
				return null;
			}
		};
		assertTrue(api.explainGroup(SELF).isEmpty());
	}

	@Test
	void newExplainEnumsAndChangeDomainsAndCausesArePresent() {
		assertEquals(8, LeaderAssignmentReason.values().length);
		assertEquals(6, FlankReason.values().length);
		assertEquals(14, DirectiveRationale.values().length);
		assertTrue(java.util.Arrays.asList(FlankReason.values()).contains(FlankReason.CAP_FULL));
		assertTrue(java.util.Arrays.asList(DirectiveRationale.values())
				.contains(DirectiveRationale.LEFT_ROSTER));
		assertTrue(java.util.Arrays.asList(DirectiveRationale.values())
				.contains(DirectiveRationale.LEADER_CHANGED));
		assertEquals(5, DirectiveChangeKind.values().length);
		assertEquals(6, PackAlphaReason.values().length);
		assertEquals(8, PackTargetReason.values().length);
		assertEquals(4, PackStatusReason.values().length);
		assertTrue(java.util.Arrays.asList(ChangeDomain.values()).contains(ChangeDomain.GROUP));
		assertTrue(java.util.Arrays.asList(ChangeDomain.values()).contains(ChangeDomain.PACK));
		for (ChangeCause cause : List.of(ChangeCause.DIRECTIVE_ISSUED, ChangeCause.DIRECTIVE_CHANGED,
				ChangeCause.DIRECTIVE_EXPIRED, ChangeCause.DIRECTIVE_CLEARED, ChangeCause.DIRECTIVE_ORDER,
				ChangeCause.LEADER_ASSIGNED, ChangeCause.LEADER_SWITCHED, ChangeCause.LEADER_LOST,
				ChangeCause.LEADER_TIER_CHANGED, ChangeCause.FLANK_SLOT_ASSIGNED,
				ChangeCause.FLANK_SLOT_RELEASED, ChangeCause.PACK_FORMED, ChangeCause.PACK_DISSOLVED,
				ChangeCause.PACK_ALPHA_CHANGED, ChangeCause.PACK_TARGET_ACQUIRED,
				ChangeCause.PACK_TARGET_CHANGED, ChangeCause.PACK_TARGET_LOST)) {
			assertEquals(cause, ChangeCause.valueOf(cause.name()));
		}
	}
}
