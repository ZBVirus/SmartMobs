package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.DirectiveAuthority;
import dev.zbvirus.smartmobs.core.api.DirectiveKind;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.FlankWhy;
import dev.zbvirus.smartmobs.core.api.GroupDirective;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.GroupWhy;
import dev.zbvirus.smartmobs.core.api.LeaderWhy;
import dev.zbvirus.smartmobs.core.api.PackTargetAuthority;
import dev.zbvirus.smartmobs.core.api.PackWhy;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.explain.ChangeCause;
import dev.zbvirus.smartmobs.core.explain.ChangeDomain;
import dev.zbvirus.smartmobs.core.explain.ChangeExplanation;
import dev.zbvirus.smartmobs.core.explain.DirectiveChangeKind;
import dev.zbvirus.smartmobs.core.explain.DirectiveRationale;
import dev.zbvirus.smartmobs.core.explain.FlankReason;
import dev.zbvirus.smartmobs.core.explain.LeaderAssignmentReason;
import dev.zbvirus.smartmobs.core.explain.PackAlphaReason;
import dev.zbvirus.smartmobs.core.explain.PackStatusReason;
import dev.zbvirus.smartmobs.core.explain.PackTargetReason;
import dev.zbvirus.smartmobs.core.explain.TriggerSource;
import dev.zbvirus.smartmobs.core.profile.MobProfileRegistry;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import dev.zbvirus.smartmobs.mc.leader.LeaderSystem;
import org.junit.jupiter.api.Test;

class GroupPackCompletionRegressionTest {
	private static final EntityRef LEADER_A = ref(1);
	private static final EntityRef LEADER_B = ref(2);
	private static final EntityRef FOLLOWER = ref(3);
	private static final EntityRef ALPHA = ref(4);
	private static final EntityRef OTHER_ALPHA = ref(5);
	private static final EntityRef TARGET = new EntityRef(new UUID(0L, 20L), EntityKind.PLAYER);
	private static final EntityRef OTHER_TARGET = new EntityRef(new UUID(0L, 21L), EntityKind.PLAYER);
	private static final EntityRef PREY = new EntityRef(new UUID(0L, 22L), EntityKind.PASSIVE_MOB);

	private static EntityRef ref(int id) {
		return new EntityRef(new UUID(0L, id), EntityKind.HOSTILE_MOB);
	}

	private static MobBrain brain() {
		UUID id = new UUID(0L, 99L);
		return new MobBrain(id, new EntityRef(id, EntityKind.HOSTILE_MOB),
				ProtectionPolicy.wild(MobProfileRegistry.vanillaDefaults().resolve("minecraft:zombie")));
	}

	private static GroupView leaderGroup(EntityRef leader) {
		return new GroupView(Optional.of(leader), List.of(), List.of(), 1, Optional.empty(), 0);
	}

	private static GroupWhy followerWhy(EntityRef leader, boolean onRoster,
			Optional<DirectiveAuthority> directive) {
		LeaderWhy leaderWhy = new LeaderWhy(leader, false, 1, onRoster,
				LeaderAssignmentReason.INITIAL, 100, 0);
		return new GroupWhy(FOLLOWER, 100, Optional.of(leaderWhy), directive, Optional.empty(),
				Optional.empty());
	}

	private static DirectiveAuthority authority(long epoch, long lease, DirectiveRationale rationale) {
		GroupDirective focus = new GroupDirective(DirectiveKind.FOCUS_TARGET, LEADER_A, TARGET, null,
				Urgency.TACTICAL, 100);
		return new DirectiveAuthority(focus, epoch, lease, 100, 100, rationale, true);
	}

	private static GroupWhy packWhy(EntityRef member, PackWhy pack) {
		return new GroupWhy(member, 100, Optional.empty(), Optional.empty(), Optional.empty(),
				Optional.of(pack));
	}

	private static PackWhy pack(EntityRef alpha, boolean selfAlpha, int members, long formed,
			PackStatusReason status, PackAlphaReason alphaReason, Optional<PackTargetAuthority> target) {
		return new PackWhy(alpha, selfAlpha, members, formed, status, alphaReason, formed, target);
	}

	private static PackTargetAuthority target(EntityRef target, PackTargetReason reason, long lease) {
		return new PackTargetAuthority(target, new Vec3(3, 64, 0), reason, 100, lease);
	}

	private static ChangeExplanation latestDomain(MobBrain brain, ChangeDomain domain) {
		for (ChangeExplanation change : brain.changeLog().snapshot()) {
			if (change.domain() == domain) {
				return change;
			}
		}
		return null;
	}

	@Test
	void packSemanticChangesEmitFormationAlphaTargetAndDissolutionWithoutDoubleEntries() {
		MobBrain brain = brain();
		GroupView ungrouped = GroupView.ungrouped();
		PackWhy formed = pack(ALPHA, false, 2, 100, PackStatusReason.FORMED,
				PackAlphaReason.INITIAL, Optional.empty());
		LevelRuntime.recordGroupSemanticChanges(brain, ungrouped, packWhy(ALPHA, formed),
				Optional.empty(), 100);
		assertEquals(1, brain.changeLog().size());
		assertEquals(ChangeCause.PACK_FORMED, brain.changeLog().latest().orElseThrow().cause());
		assertEquals(ChangeDomain.PACK, brain.changeLog().latest().orElseThrow().domain());
		assertTrue(brain.changeLog().latest().orElseThrow().detail().contains("initial pack alpha"));

		// Reason, member-count, status, and lease-only changes emit nothing.
		PackWhy reasonOnly = pack(ALPHA, false, 3, 100, PackStatusReason.ACTIVE,
				PackAlphaReason.RETAINED_TENURE, Optional.empty());
		LevelRuntime.recordGroupSemanticChanges(brain, ungrouped, packWhy(ALPHA, reasonOnly),
				Optional.empty(), 110);
		assertEquals(1, brain.changeLog().size());

		PackWhy acquiredPack = pack(ALPHA, false, 2, 100, PackStatusReason.ACTIVE,
				PackAlphaReason.RETAINED_TENURE,
				Optional.of(target(PREY, PackTargetReason.PREY_NEAREST, 140)));
		LevelRuntime.recordGroupSemanticChanges(brain, ungrouped, packWhy(ALPHA, acquiredPack),
				Optional.empty(), 115);
		assertEquals(ChangeCause.PACK_TARGET_ACQUIRED, brain.changeLog().latest().orElseThrow().cause());
		assertTrue(brain.changeLog().latest().orElseThrow().detail().contains("nearest prey chosen"));

		// Lease renewal only: no new pack target event.
		PackWhy leaseRenewed = pack(ALPHA, false, 2, 100, PackStatusReason.ACTIVE,
				PackAlphaReason.RETAINED_TENURE,
				Optional.of(target(PREY, PackTargetReason.RETAINED_GRACE, 180)));
		int beforeLease = brain.changeLog().size();
		LevelRuntime.recordGroupSemanticChanges(brain, ungrouped, packWhy(ALPHA, leaseRenewed),
				Optional.empty(), 120);
		assertEquals(beforeLease, brain.changeLog().size());

		PackWhy changedTarget = pack(ALPHA, false, 2, 100, PackStatusReason.ACTIVE,
				PackAlphaReason.RETAINED_TENURE,
				Optional.of(target(OTHER_TARGET, PackTargetReason.NEWER_ATTACKER, 180)));
		LevelRuntime.recordGroupSemanticChanges(brain, ungrouped, packWhy(ALPHA, changedTarget),
				Optional.empty(), 125);
		assertEquals(ChangeCause.PACK_TARGET_CHANGED, brain.changeLog().latest().orElseThrow().cause());

		PackWhy alphaChanged = pack(OTHER_ALPHA, true, 2, 100, PackStatusReason.ACTIVE,
				PackAlphaReason.CHANGED_HEALTH,
				Optional.of(target(OTHER_TARGET, PackTargetReason.INCUMBENT_RETAINED, 180)));
		LevelRuntime.recordGroupSemanticChanges(brain, ungrouped, packWhy(OTHER_ALPHA, alphaChanged),
				Optional.empty(), 130);
		assertEquals(ChangeCause.PACK_ALPHA_CHANGED, brain.changeLog().latest().orElseThrow().cause());
		assertTrue(brain.changeLog().latest().orElseThrow().detail()
				.contains("alpha changed to a healthier member"));

		PackWhy lostTarget = pack(OTHER_ALPHA, true, 2, 100, PackStatusReason.ACTIVE,
				PackAlphaReason.CHANGED_HEALTH, Optional.empty());
		LevelRuntime.recordGroupSemanticChanges(brain, ungrouped, packWhy(OTHER_ALPHA, lostTarget),
				Optional.empty(), 135);
		assertEquals(ChangeCause.PACK_TARGET_LOST, brain.changeLog().latest().orElseThrow().cause());

		LevelRuntime.recordGroupSemanticChanges(brain, ungrouped, GroupWhy.empty(ALPHA, 140),
				Optional.empty(), 140);
		assertEquals(ChangeCause.PACK_DISSOLVED, brain.changeLog().latest().orElseThrow().cause());
		assertTrue(brain.lastPackSemantic().equals(MobBrain.PackSemanticKey.empty()));
	}

	@Test
	void packFormationAndDissolutionSuppressTargetSubEvents() {
		MobBrain formation = brain();
		PackWhy formedWithTarget = pack(ALPHA, false, 2, 100, PackStatusReason.FORMED,
				PackAlphaReason.INITIAL,
				Optional.of(target(PREY, PackTargetReason.PREY_NEAREST, 140)));
		LevelRuntime.recordGroupSemanticChanges(formation, GroupView.ungrouped(),
				packWhy(ALPHA, formedWithTarget), Optional.empty(), 100);
		assertEquals(1, formation.changeLog().size());
		assertEquals(ChangeCause.PACK_FORMED, formation.changeLog().latest().orElseThrow().cause());

		MobBrain dissolution = brain();
		LevelRuntime.recordGroupSemanticChanges(dissolution, GroupView.ungrouped(),
				packWhy(ALPHA, pack(ALPHA, false, 2, 100, PackStatusReason.FORMED,
						PackAlphaReason.INITIAL, Optional.of(target(PREY, PackTargetReason.PREY_NEAREST, 140)))),
				Optional.empty(), 100);
		int afterForm = dissolution.changeLog().size();
		LevelRuntime.recordGroupSemanticChanges(dissolution, GroupView.ungrouped(),
				GroupWhy.empty(ALPHA, 110), Optional.empty(), 110);
		assertEquals(afterForm + 1, dissolution.changeLog().size());
		assertEquals(ChangeCause.PACK_DISSOLVED,
				dissolution.changeLog().latest().orElseThrow().cause());
		assertEquals(ChangeDomain.PACK, dissolution.changeLog().latest().orElseThrow().domain());
	}

	@Test
	void packLaneNeverEmitsLeaderOrDirectiveSemantics() {
		MobBrain brain = brain();
		GroupWhy packSnapshot = packWhy(ALPHA, pack(ALPHA, false, 2, 100, PackStatusReason.FORMED,
				PackAlphaReason.INITIAL, Optional.empty()));
		assertTrue(LevelRuntime.groupSemanticKey(packSnapshot).equals(MobBrain.GroupSemanticKey.empty()));
		LevelRuntime.recordGroupSemanticChanges(brain, GroupView.ungrouped(), packSnapshot,
				Optional.empty(), 100);
		for (ChangeExplanation change : brain.changeLog().snapshot()) {
			assertEquals(ChangeDomain.PACK, change.domain());
		}
		assertFalse(brain.changeLog().snapshot().stream().anyMatch(
				change -> change.cause() == ChangeCause.LEADER_ASSIGNED
						|| change.cause() == ChangeCause.DIRECTIVE_ISSUED));
	}

	@Test
	void packCausesAreIncludedInChangeDebugAllowList() {
		for (ChangeCause cause : List.of(ChangeCause.PACK_FORMED, ChangeCause.PACK_DISSOLVED,
				ChangeCause.PACK_ALPHA_CHANGED, ChangeCause.PACK_TARGET_ACQUIRED,
				ChangeCause.PACK_TARGET_CHANGED, ChangeCause.PACK_TARGET_LOST)) {
			ChangeExplanation change = new ChangeExplanation(100, ChangeDomain.PACK, cause,
					TriggerSource.RUNTIME, "", "", "", Optional.empty());
			assertTrue(LevelRuntime.shouldEmitChangeDebug(change), cause.name());
		}
	}

	@Test
	void resetAuthorityStateClearsPackSemanticKey() {
		MobBrain brain = brain();
		brain.setLastPackSemantic(new MobBrain.PackSemanticKey(true, Optional.of(ALPHA.id()),
				Optional.of(TARGET.id())));
		brain.resetAuthorityState();
		assertEquals(MobBrain.PackSemanticKey.empty(), brain.lastPackSemantic());
		assertEquals(MobBrain.GroupSemanticKey.empty(), brain.lastGroupSemantic());
	}

	@Test
	void followerDirectiveExpiryAndClearUseTerminationRationale() {
		MobBrain expired = brain();
		LevelRuntime.recordGroupSemanticChanges(expired, leaderGroup(LEADER_A),
				followerWhy(LEADER_A, true, Optional.of(authority(1, 420, DirectiveRationale.TARGET))),
				Optional.empty(), 100);
		assertEquals(ChangeCause.DIRECTIVE_ISSUED, expired.changeLog().latest().orElseThrow().cause());
		assertTrue(expired.changeLog().latest().orElseThrow().detail()
				.contains("focusing a target epoch 1"));

		LeaderSystem.DirectiveEnd expiryEnd = new LeaderSystem.DirectiveEnd(
				DirectiveChangeKind.EXPIRED, DirectiveRationale.LEASE_EXPIRED, 1, 530);
		LevelRuntime.recordGroupSemanticChanges(expired, leaderGroup(LEADER_A),
				followerWhy(LEADER_A, true, Optional.empty()), Optional.empty(),
				Optional.of(expiryEnd), 531);
		ChangeExplanation expiredChange = latestDomain(expired, ChangeDomain.DIRECTIVE);
		assertEquals(ChangeCause.DIRECTIVE_EXPIRED, expiredChange.cause());
		assertTrue(expiredChange.detail().contains("directive lease expired"));
		assertTrue(expiredChange.detail().contains("epoch 1"));

		MobBrain cleared = brain();
		LevelRuntime.recordGroupSemanticChanges(cleared, leaderGroup(LEADER_A),
				followerWhy(LEADER_A, true, Optional.of(authority(1, 420, DirectiveRationale.TARGET))),
				Optional.empty(), 100);
		LeaderSystem.DirectiveEnd targetLostEnd = new LeaderSystem.DirectiveEnd(
				DirectiveChangeKind.CLEARED, DirectiveRationale.TARGET_LOST, 1, 540);
		LevelRuntime.recordGroupSemanticChanges(cleared, leaderGroup(LEADER_A),
				followerWhy(LEADER_A, true, Optional.empty()), Optional.empty(),
				Optional.of(targetLostEnd), 541);
		ChangeExplanation clearedChange = latestDomain(cleared, ChangeDomain.DIRECTIVE);
		assertEquals(ChangeCause.DIRECTIVE_CLEARED, clearedChange.cause());
		assertTrue(clearedChange.detail().contains("target lost"));
	}

	@Test
	void followerDirectiveFallbackReasonsCoverLeaderAbsentChangedRosterLeftAndInconsistent() {
		// Leader now absent without a matching termination.
		MobBrain absent = brain();
		LevelRuntime.recordGroupSemanticChanges(absent, leaderGroup(LEADER_A),
				followerWhy(LEADER_A, true, Optional.of(authority(1, 420, DirectiveRationale.TARGET))),
				Optional.empty(), 100);
		LevelRuntime.recordGroupSemanticChanges(absent, leaderGroup(LEADER_A),
				GroupWhy.empty(FOLLOWER, 110), Optional.empty(), 110);
		assertEquals("leader no longer eligible",
				latestDomain(absent, ChangeDomain.DIRECTIVE).detail().split(" epoch ")[0]);
		assertEquals(ChangeCause.DIRECTIVE_CLEARED, latestDomain(absent, ChangeDomain.DIRECTIVE).cause());

		// Leader changed.
		MobBrain changed = brain();
		LevelRuntime.recordGroupSemanticChanges(changed, leaderGroup(LEADER_A),
				followerWhy(LEADER_A, true, Optional.of(authority(1, 420, DirectiveRationale.TARGET))),
				Optional.empty(), 100);
		LevelRuntime.recordGroupSemanticChanges(changed, leaderGroup(LEADER_B),
				followerWhy(LEADER_B, true, Optional.empty()), Optional.empty(), 110);
		assertTrue(latestDomain(changed, ChangeDomain.DIRECTIVE).detail().contains("leader changed"));

		// Same leader, follower left the command roster.
		MobBrain leftRoster = brain();
		LevelRuntime.recordGroupSemanticChanges(leftRoster, leaderGroup(LEADER_A),
				followerWhy(LEADER_A, true, Optional.of(authority(1, 420, DirectiveRationale.TARGET))),
				Optional.empty(), 100);
		LevelRuntime.recordGroupSemanticChanges(leftRoster, leaderGroup(LEADER_A),
				followerWhy(LEADER_A, false, Optional.empty()), Optional.empty(), 110);
		assertTrue(latestDomain(leftRoster, ChangeDomain.DIRECTIVE).detail()
				.contains("follower left the roster"));

		// Inconsistent state with no termination metadata falls back to a human label, never
		// an enum name, and ignores a stale termination for a different epoch.
		MobBrain inconsistent = brain();
		LevelRuntime.recordGroupSemanticChanges(inconsistent, leaderGroup(LEADER_A),
				followerWhy(LEADER_A, true, Optional.of(authority(1, 420, DirectiveRationale.TARGET))),
				Optional.empty(), 100);
		LeaderSystem.DirectiveEnd staleEnd = new LeaderSystem.DirectiveEnd(
				DirectiveChangeKind.EXPIRED, DirectiveRationale.LEASE_EXPIRED, 7, 120);
		LevelRuntime.recordGroupSemanticChanges(inconsistent, leaderGroup(LEADER_A),
				followerWhy(LEADER_A, true, Optional.empty()), Optional.empty(),
				Optional.of(staleEnd), 121);
		ChangeExplanation fallback = latestDomain(inconsistent, ChangeDomain.DIRECTIVE);
		assertEquals(ChangeCause.DIRECTIVE_CLEARED, fallback.cause());
		assertFalse(fallback.detail().contains("directive lease expired"));
		assertFalse(fallback.detail().contains("EXPIRED"));
		assertFalse(fallback.detail().contains("CLEARED"));
		assertFalse(fallback.detail().contains("TARGET"));
	}

	@Test
	void leaderDirectiveClearDoesNotUseRawEnumNameInDetail() {
		MobBrain brain = brain();
		GroupDirective retreat = new GroupDirective(DirectiveKind.RETREAT, LEADER_A, null,
				new Vec3(6, 64, 0), Urgency.SURVIVAL, 100);
		DirectiveAuthority auth = new DirectiveAuthority(retreat, 2, 500, 100, 100,
				DirectiveRationale.LOW_HEALTH, true);
		GroupWhy withDirective = new GroupWhy(FOLLOWER, 100,
				Optional.of(new LeaderWhy(LEADER_A, false, 1, true, LeaderAssignmentReason.INITIAL,
						100, 0)),
				Optional.of(auth), Optional.of(new FlankWhy(1, 2, FlankReason.ASSIGNED, 100)),
				Optional.empty());
		LevelRuntime.recordGroupSemanticChanges(brain, leaderGroup(LEADER_A), withDirective,
				Optional.empty(), 100);
		LevelRuntime.recordGroupSemanticChanges(brain, leaderGroup(LEADER_A),
				followerWhy(LEADER_A, true, Optional.empty()),
				Optional.of(DirectiveChangeKind.CLEARED), Optional.empty(), 531);
		ChangeExplanation change = latestDomain(brain, ChangeDomain.DIRECTIVE);
		assertEquals(ChangeCause.DIRECTIVE_CLEARED, change.cause());
		assertFalse(change.detail().contains("EXPIRED"));
		assertFalse(change.detail().contains("CLEARED"));
		assertFalse(change.detail().contains("DIRECTIVE_"));
	}
}
