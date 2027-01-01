package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.DirectiveAuthority;
import dev.zbvirus.smartmobs.core.api.DirectiveKind;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.FlankWhy;
import dev.zbvirus.smartmobs.core.api.GroupAuthority;
import dev.zbvirus.smartmobs.core.api.GroupDirective;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.GroupWhy;
import dev.zbvirus.smartmobs.core.api.LeaderWhy;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.explain.ChangeCause;
import dev.zbvirus.smartmobs.core.explain.ChangeDomain;
import dev.zbvirus.smartmobs.core.explain.ChangeExplanation;
import dev.zbvirus.smartmobs.core.explain.DirectiveChangeKind;
import dev.zbvirus.smartmobs.core.explain.DirectiveRationale;
import dev.zbvirus.smartmobs.core.explain.FlankReason;
import dev.zbvirus.smartmobs.core.explain.LeaderAssignmentReason;
import dev.zbvirus.smartmobs.core.explain.TriggerSource;
import dev.zbvirus.smartmobs.core.profile.MobProfileRegistry;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import org.junit.jupiter.api.Test;

class GroupDirectiveIntegrationTest {
	private static final EntityRef LEADER_A = ref(1);
	private static final EntityRef LEADER_B = ref(2);
	private static final EntityRef TARGET = new EntityRef(new UUID(0L, 20L), EntityKind.PLAYER);
	private static final EntityRef OTHER_TARGET = new EntityRef(new UUID(0L, 21L), EntityKind.PLAYER);
	private static final Vec3 DESTINATION = new Vec3(6, 64, 0);

	private static EntityRef ref(int id) {
		return new EntityRef(new UUID(0L, id), EntityKind.HOSTILE_MOB);
	}

	private static MobBrain brain() {
		UUID id = new UUID(0L, 99L);
		return new MobBrain(id, new EntityRef(id, EntityKind.HOSTILE_MOB),
				ProtectionPolicy.wild(MobProfileRegistry.vanillaDefaults().resolve("minecraft:zombie")));
	}

	private static GroupView leaderGroup(GroupDirective directive) {
		return new GroupView(Optional.of(LEADER_A), List.of(), List.of(), 1,
				Optional.ofNullable(directive), directive == null ? 0 : directive.issuedAtTick());
	}

	private static DirectiveAuthority authority(GroupDirective directive, boolean applies, long lease) {
		DirectiveRationale rationale = switch (directive.kind()) {
			case RETREAT -> DirectiveRationale.LOW_HEALTH;
			case SEEK_COVER -> DirectiveRationale.COVER;
			default -> DirectiveRationale.TARGET;
		};
		return new DirectiveAuthority(directive, 1, lease, directive.issuedAtTick(),
				directive.issuedAtTick(), rationale, applies);
	}

	@Test
	void focusAuthorityDropsWhenTargetRejectedWhileRetreatKeepsDestinationWithoutStaleTarget() {
		GroupDirective focus = new GroupDirective(DirectiveKind.FOCUS_TARGET, LEADER_A, TARGET, null,
				Urgency.TACTICAL, 100);
		GroupView focusGroup = leaderGroup(focus);
		GroupAuthority base = new GroupAuthority(
				Optional.of(authority(focus, true, 420)), Optional.empty());
		GroupView sanitizedFocus = LevelRuntime.sanitizeDirectiveTarget(focusGroup, true, false,
				OTHER_TARGET);
		assertEquals(OTHER_TARGET, sanitizedFocus.directive().orElseThrow().target());
		GroupAuthority dropped = LevelRuntime.sanitizeDirectiveAuthority(sanitizedFocus, base, 105);
		assertTrue(dropped.directive().isEmpty());

		// Accepted focus keeps its authority.
		GroupView acceptedFocus = LevelRuntime.sanitizeDirectiveTarget(focusGroup, true, true, TARGET);
		GroupAuthority keptFocus = LevelRuntime.sanitizeDirectiveAuthority(acceptedFocus, base, 105);
		assertTrue(keptFocus.directive().isPresent());
		assertEquals(TARGET, keptFocus.directive().orElseThrow().directive().target());

		GroupDirective retreat = new GroupDirective(DirectiveKind.RETREAT, LEADER_A, TARGET, DESTINATION,
				Urgency.SURVIVAL, 100);
		GroupView retreatGroup = leaderGroup(retreat);
		GroupAuthority retreatBase = new GroupAuthority(
				Optional.of(authority(retreat, true, 420)), Optional.empty());
		GroupView sanitizedRetreat = LevelRuntime.sanitizeDirectiveTarget(retreatGroup, true, false, null);
		assertTrue(sanitizedRetreat.directive().orElseThrow().target() == null);
		GroupAuthority keptRetreat = LevelRuntime.sanitizeDirectiveAuthority(sanitizedRetreat, retreatBase,
				105);
		assertTrue(keptRetreat.directive().isPresent());
		assertTrue(keptRetreat.directive().orElseThrow().directive().target() == null);
		assertEquals(DESTINATION, keptRetreat.directive().orElseThrow().directive().destination());

		// Expired lease or appliesToSelf=false never produces authority.
		assertTrue(LevelRuntime.sanitizeDirectiveAuthority(sanitizedRetreat, retreatBase, 421)
				.directive().isEmpty());
		GroupAuthority notForSelf = new GroupAuthority(
				Optional.of(authority(retreat, false, 420)), Optional.empty());
		assertTrue(LevelRuntime.sanitizeDirectiveAuthority(sanitizedRetreat, notForSelf, 105)
				.directive().isEmpty());
	}

	@Test
	void semanticChangeLogRecordsLeaderDirectiveAndFlankTransitionsButNotRenewal() {
		MobBrain brain = brain();
		GroupView group = groupLeader(LEADER_A);
		GroupWhy base = why(LEADER_A, false, 1, LeaderAssignmentReason.INITIAL, true, Optional.empty(),
				Optional.empty());
		LevelRuntime.recordGroupSemanticChanges(brain, group, base, Optional.empty(), 100);
		assertEquals(ChangeCause.LEADER_ASSIGNED, brain.changeLog().latest().orElseThrow().cause());
		assertEquals(ChangeDomain.GROUP, brain.changeLog().latest().orElseThrow().domain());
		int afterAssign = brain.changeLog().size();

		// Identical snapshot produces no duplicate.
		LevelRuntime.recordGroupSemanticChanges(brain, group, base, Optional.empty(), 105);
		assertEquals(afterAssign, brain.changeLog().size());

		// Tier change.
		GroupWhy tier2 = why(LEADER_A, false, 2, LeaderAssignmentReason.RETAINED, true,
				Optional.empty(), Optional.empty());
		LevelRuntime.recordGroupSemanticChanges(brain, group, tier2,
				Optional.empty(), 110);
		assertEquals(ChangeCause.LEADER_TIER_CHANGED, brain.changeLog().latest().orElseThrow().cause());

		// Leader switch and loss.
		GroupWhy switched = why(LEADER_B, false, 1, LeaderAssignmentReason.SWITCHED, false,
				Optional.empty(), Optional.empty());
		LevelRuntime.recordGroupSemanticChanges(brain, group, switched, Optional.empty(), 120);
		assertEquals(ChangeCause.LEADER_SWITCHED, brain.changeLog().latest().orElseThrow().cause());
		LevelRuntime.recordGroupSemanticChanges(brain, group, GroupWhy.empty(LEADER_A, 130),
				Optional.empty(), 130);
		assertEquals(ChangeCause.LEADER_LOST, brain.changeLog().latest().orElseThrow().cause());

		// Directive issue, renewal (no change/log), change, expiry and clear.
		MobBrain directiveBrain = brain();
		GroupDirective focus = new GroupDirective(DirectiveKind.FOCUS_TARGET, LEADER_A, TARGET, null,
				Urgency.TACTICAL, 100);
		DirectiveAuthority focusAuth = authority(focus, true, 420);
		GroupWhy issued = why(LEADER_A, false, 1, LeaderAssignmentReason.INITIAL, true,
				Optional.of(focusAuth), Optional.empty());
		LevelRuntime.recordGroupSemanticChanges(directiveBrain, groupLeader(LEADER_A), issued,
				Optional.of(DirectiveChangeKind.ISSUED), 100);
		int afterIssue = directiveBrain.changeLog().size();
		assertEquals(ChangeCause.DIRECTIVE_ISSUED,
				directiveBrain.changeLog().latest().orElseThrow().cause());
		assertEquals(ChangeDomain.DIRECTIVE,
				directiveBrain.changeLog().latest().orElseThrow().domain());
		assertEquals(TriggerSource.GROUP_DIRECTIVE,
				directiveBrain.changeLog().latest().orElseThrow().source());

		DirectiveAuthority renewedAuth = new DirectiveAuthority(focus, 1, 520, 100, 200,
				DirectiveRationale.TARGET, true);
		GroupWhy renewed = why(LEADER_A, false, 1, LeaderAssignmentReason.INITIAL, true,
				Optional.of(renewedAuth), Optional.empty());
		LevelRuntime.recordGroupSemanticChanges(directiveBrain, groupLeader(LEADER_A), renewed,
				Optional.of(DirectiveChangeKind.RENEWED), 200);
		assertEquals(afterIssue, directiveBrain.changeLog().size());

		DirectiveAuthority retreatAuth = new DirectiveAuthority(
				new GroupDirective(DirectiveKind.RETREAT, LEADER_A, null, DESTINATION, Urgency.SURVIVAL, 210),
				2, 530, 210, 210, DirectiveRationale.LOW_HEALTH, true);
		GroupWhy changed = why(LEADER_A, false, 1, LeaderAssignmentReason.INITIAL, true,
				Optional.of(retreatAuth), Optional.empty());
		LevelRuntime.recordGroupSemanticChanges(directiveBrain, groupLeader(LEADER_A), changed,
				Optional.of(DirectiveChangeKind.CHANGED), 210);
		assertEquals(ChangeCause.DIRECTIVE_CHANGED,
				directiveBrain.changeLog().latest().orElseThrow().cause());

		GroupWhy absent = why(LEADER_A, false, 1, LeaderAssignmentReason.INITIAL, true,
				Optional.empty(), Optional.empty());
		LevelRuntime.recordGroupSemanticChanges(directiveBrain, groupLeader(LEADER_A), absent,
				Optional.of(DirectiveChangeKind.EXPIRED), 531);
		assertEquals(ChangeCause.DIRECTIVE_EXPIRED,
				directiveBrain.changeLog().latest().orElseThrow().cause());

		// Re-issue then clear explicitly.
		LevelRuntime.recordGroupSemanticChanges(directiveBrain, groupLeader(LEADER_A), issued,
				Optional.of(DirectiveChangeKind.ISSUED), 540);
		LevelRuntime.recordGroupSemanticChanges(directiveBrain, groupLeader(LEADER_A), absent,
				Optional.of(DirectiveChangeKind.CLEARED), 550);
		assertEquals(ChangeCause.DIRECTIVE_CLEARED,
				directiveBrain.changeLog().latest().orElseThrow().cause());

		// Flank assignment and release.
		MobBrain flankBrain = brain();
		GroupWhy noFlank = why(LEADER_A, false, 1, LeaderAssignmentReason.INITIAL, true,
				Optional.empty(), Optional.empty());
		LevelRuntime.recordGroupSemanticChanges(flankBrain, groupLeader(LEADER_A), noFlank,
				Optional.empty(), 100);
		GroupWhy flanked = why(LEADER_A, false, 1, LeaderAssignmentReason.INITIAL, true,
				Optional.empty(), Optional.of(new FlankWhy(1, 1, FlankReason.ASSIGNED, 100)));
		LevelRuntime.recordGroupSemanticChanges(flankBrain, groupLeader(LEADER_A), flanked,
				Optional.empty(), 100);
		ChangeExplanation assigned = flankBrain.changeLog().latest().orElseThrow();
		assertEquals(ChangeCause.FLANK_SLOT_ASSIGNED, assigned.cause());
		assertTrue(assigned.detail().contains("assigned flank slot"));
		assertFalse(assigned.detail().contains("_"));
		assertFalse(assigned.detail().contains("ASSIGNED"));
		GroupWhy released = why(LEADER_A, false, 1, LeaderAssignmentReason.INITIAL, true,
				Optional.empty(), Optional.of(new FlankWhy(0, 1, FlankReason.RELEASED_CAP, 120)));
		LevelRuntime.recordGroupSemanticChanges(flankBrain, groupLeader(LEADER_A), released,
				Optional.empty(), 120);
		ChangeExplanation releasedChange = flankBrain.changeLog().latest().orElseThrow();
		assertEquals(ChangeCause.FLANK_SLOT_RELEASED, releasedChange.cause());
		assertTrue(releasedChange.detail().contains("released flank slot"));
		assertFalse(releasedChange.detail().contains("_"));
		assertFalse(releasedChange.detail().contains("RELEASED"));
	}

	@Test
	void changeDebugIncludesGroupAndDirectiveSemanticCauses() {
		ChangeExplanation directiveIssue = new ChangeExplanation(100, ChangeDomain.DIRECTIVE,
				ChangeCause.DIRECTIVE_ISSUED, TriggerSource.GROUP_DIRECTIVE, "", "focus", "", Optional.empty());
		assertTrue(LevelRuntime.shouldEmitChangeDebug(directiveIssue));
		ChangeExplanation directiveExpired = new ChangeExplanation(100, ChangeDomain.DIRECTIVE,
				ChangeCause.DIRECTIVE_EXPIRED, TriggerSource.GROUP_DIRECTIVE, "focus", "", "", Optional.empty());
		assertTrue(LevelRuntime.shouldEmitChangeDebug(directiveExpired));
		ChangeExplanation leaderAssigned = new ChangeExplanation(100, ChangeDomain.GROUP,
				ChangeCause.LEADER_ASSIGNED, TriggerSource.RUNTIME, "", "leader", "", Optional.empty());
		assertTrue(LevelRuntime.shouldEmitChangeDebug(leaderAssigned));
		ChangeExplanation flankAssigned = new ChangeExplanation(100, ChangeDomain.GROUP,
				ChangeCause.FLANK_SLOT_ASSIGNED, TriggerSource.RUNTIME, "", "slot 1", "", Optional.empty());
		assertTrue(LevelRuntime.shouldEmitChangeDebug(flankAssigned));
		ChangeExplanation runtime = new ChangeExplanation(100, ChangeDomain.RUNTIME,
				ChangeCause.RUNTIME_PAUSED, TriggerSource.RUNTIME, "", "", "", Optional.empty());
		assertFalse(LevelRuntime.shouldEmitChangeDebug(runtime));
	}

	private static GroupView groupLeader(EntityRef leader) {
		return new GroupView(Optional.of(leader), List.of(), List.of(), 1, Optional.empty(), 0);
	}

	private static GroupWhy why(EntityRef leader, boolean selfLeader, int tier,
			LeaderAssignmentReason reason, boolean onRoster, Optional<DirectiveAuthority> directive,
			Optional<FlankWhy> flank) {
		LeaderWhy leaderWhy = new LeaderWhy(leader, selfLeader, tier, onRoster, reason, 100,
				0);
		return new GroupWhy(LEADER_A, 100, Optional.of(leaderWhy), directive, flank, Optional.empty());
	}
}
