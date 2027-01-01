package dev.zbvirus.smartmobs.core.behavior.coordinated;

import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.OrganizationProfile;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.leader.LeaderRole;

/**
 * Proposes {@link IntentKind#WAIT_FOR_BACKUP} in a leader group when the monster is at low
 * health or outnumbered while allies are nearby. There is no fixed wait timer; the intent
 * disappears as soon as the condition no longer holds.
 */
public final class WaitForBackupBehavior implements Behavior {
	@Override
	public Optional<ScoredIntent> propose(DecisionContext ctx) {
		if (ctx == null) {
			return Optional.empty();
		}
		if (CoordinatedSupport.hasActiveDirective(ctx)) {
			return Optional.empty();
		}
		if (!CoordinatedSupport.isLeaderGroup(ctx.group())) {
			return Optional.empty();
		}
		if (LeaderRole.isGroupLeader(ctx.self(), ctx.group())) {
			// A leader kites/commands; it never waits-for-backup with a null regroup destination.
			return Optional.empty();
		}
		if (CoordinatedSupport.threatCount(ctx.senses()) == 0) {
			return Optional.empty();
		}
		Set<EntityRef> allies = CoordinatedSupport.allies(ctx.group(), ctx.self());
		if (allies.isEmpty()) {
			return Optional.empty();
		}
		OrganizationProfile organization = OrganizationProfile.forTier(ctx.group().organizationTier());
		boolean lowHealth = ctx.senses().healthFraction() <= organization.retreatHealthThreshold();
		int threatCount = CoordinatedSupport.threatCount(ctx.senses());
		boolean outnumbered = threatCount > allies.size() + 1;
		if (!lowHealth && !outnumbered) {
			return Optional.empty();
		}
		EntityRef target = CoordinatedSupport.effectiveTarget(ctx).orElse(null);
		Urgency urgency = lowHealth ? Urgency.SURVIVAL : Urgency.TACTICAL;
		double score = lowHealth ? 72.0 : 58.0;
		String reason = lowHealth ? "wait-for-backup-low-health" : "wait-for-backup-outnumbered";
		Intent intent = new Intent(IntentKind.WAIT_FOR_BACKUP, urgency, target, null, null, 1.0, reason);
		return Optional.of(new ScoredIntent(intent, score));
	}

	/** Pure predicate for callers/tests mirroring {@link #propose(DecisionContext)} gating. */
	public static boolean shouldWait(DecisionContext ctx) {
		Objects.requireNonNull(ctx, "ctx");
		if (CoordinatedSupport.hasActiveDirective(ctx)) {
			return false;
		}
		if (!CoordinatedSupport.isLeaderGroup(ctx.group())) {
			return false;
		}
		if (LeaderRole.isGroupLeader(ctx.self(), ctx.group())) {
			return false;
		}
		int threatCount = CoordinatedSupport.threatCount(ctx.senses());
		if (threatCount == 0) {
			return false;
		}
		Set<EntityRef> allies = CoordinatedSupport.allies(ctx.group(), ctx.self());
		if (allies.isEmpty()) {
			return false;
		}
		OrganizationProfile organization = OrganizationProfile.forTier(ctx.group().organizationTier());
		boolean lowHealth = ctx.senses().healthFraction() <= organization.retreatHealthThreshold();
		return lowHealth || threatCount > allies.size() + 1;
	}
}
