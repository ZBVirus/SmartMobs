package dev.zbvirus.smartmobs.mc.sensors;

import java.util.ArrayList;
import java.util.List;

import dev.zbvirus.smartmobs.core.api.DestinationCandidate;
import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.mc.combat.CoverGeometry;
import dev.zbvirus.smartmobs.mc.entity.EntityAdapter;
import dev.zbvirus.smartmobs.mc.special.VillagerGolemPolicy;
import dev.zbvirus.smartmobs.runtime.DestinationScoring;
import dev.zbvirus.smartmobs.runtime.SchedulerPolicy;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.phys.AABB;

/**
 * Generates a bounded set of safe destination candidates around a mob without pathfinding.
 * Every candidate is checked for solid floor, headroom, no lava/fire/void/liquid, and
 * kind-specific cover/sky/line-of-sight conditions.
 */
public final class DestinationSensor {
	private static final double SELF_EYE_HEIGHT = 1.5;
	private static final double TARGET_EYE_HEIGHT = 1.0;
	private static final double KITE_PREFERRED_DISTANCE = 8.0;
	private static final int MAX_KITE = 4;
	private static final int MAX_ESCAPE = 5;
	private static final int MAX_SAFE = 4;
	private static final int MAX_HIDE = 4;
	private static final int MAX_SHADE = 4;
	private static final int MAX_COVER = 4;
	private static final int MAX_FLANK = 3;
	private static final int MAX_RALLY = 2;
	private static final int MAX_GOLEM = 2;

	public List<DestinationCandidate> generate(Mob mob, ServerLevel level, ResolvedProfile profile, Vec3 selfPos,
			double healthFraction, EntityObservation currentTarget, Vec3 threatPos, Vec3 combatTargetPos,
			Vec3 leaderPos, boolean selfIsLeader, boolean hasFlankSlot, List<EntityObservation> nearby,
			GroupView group, boolean villagerThreatened, SmartMobsConfig config, long now) {
		int limit = SchedulerPolicy.maxDestinations(config.performanceProfile());
		double mobHeight = mob.getBbHeight();
		double mobWidth = mob.getBbWidth();
		List<DestinationCandidate> out = new ArrayList<>(Math.min(limit, 24));

		Vec3 threatEye = threatPos == null ? null
				: WorldSafety.eyeAbove(threatPos, TARGET_EYE_HEIGHT);
		Vec3 combatTargetEye = combatTargetPos == null ? null
				: WorldSafety.eyeAbove(combatTargetPos, TARGET_EYE_HEIGHT);

		// Leader kite positions first: preferred distance with line of sight when visible,
		// otherwise kiting away from the last-known/known threat position.
		if (selfIsLeader && combatTargetPos != null && out.size() < limit) {
			addKite(out, level, selfPos, combatTargetPos, combatTargetEye, currentTarget != null, limit, mobHeight, mobWidth);
		}

		// Escape positions away from the current threat.
		if (threatPos != null && out.size() < limit
				&& (profile.has(MobCapability.FLEE) || profile.has(MobCapability.RETREAT)
						|| profile.has(MobCapability.PROJECTILE_DODGE))) {
			addEscape(out, level, selfPos, threatPos, limit, mobHeight, mobWidth);
		}

		// Flank positions beside/behind the target for allocated group flankers. Flank slots
		// generate after kite/escape priority and before shade/cover/hide/rally/safe.
		if (combatTargetPos != null && !selfIsLeader && hasFlankSlot && group.leader().isPresent()
				&& group.organizationTier() >= 1 && out.size() < limit) {
			addFlank(out, level, selfPos, combatTargetPos, limit, mobHeight, mobWidth);
		}

		// Villager golem refuge when threatened.
		if (villagerThreatened && profile.has(MobCapability.VILLAGER) && out.size() < limit) {
			addGolem(out, mob, level, selfPos, nearby, profile, limit);
		}

		// Shade positions under real sky occlusion.
		if (profile.has(MobCapability.SHADE_SEEKER) && out.size() < limit) {
			addShade(out, level, selfPos, limit, mobHeight, mobWidth);
		}

		// Cover positions occluded from the combat target.
		if (profile.has(MobCapability.COVER_APPROACH) && combatTargetPos != null
				&& combatTargetEye != null && out.size() < limit) {
			addCover(out, level, selfPos, combatTargetPos, combatTargetEye, limit, mobHeight, mobWidth);
		}

		// Hide positions occluded from the threat.
		if (profile.has(MobCapability.HIDE) && (threatPos != null || healthFraction <= 0.5)
				&& out.size() < limit) {
			addHide(out, level, selfPos, threatPos, threatEye, limit, mobHeight, mobWidth);
		}

		// Rally positions near leader or same-type allies.
		if (!selfIsLeader && out.size() < limit
				&& (leaderPos != null || !group.sameTypeAllies().isEmpty())) {
			addRally(out, level, selfPos, leaderPos, group, nearby, limit, mobHeight, mobWidth);
		}

		// Safe fallback points; leader safe points require line of sight while targeted.
		if (out.size() < limit
				&& (profile.has(MobCapability.FLEE) || profile.has(MobCapability.RETREAT)
						|| profile.has(MobCapability.HIDE) || profile.has(MobCapability.PROJECTILE_DODGE)
						|| selfIsLeader)) {
			addSafePoints(out, level, selfPos, threatPos, combatTargetPos, combatTargetEye,
					selfIsLeader, currentTarget != null, limit, mobHeight, mobWidth);
		}
		return out;
	}

	private void addKite(List<DestinationCandidate> out, ServerLevel level, Vec3 selfPos, Vec3 targetPos,
			Vec3 targetEye, boolean requireLos, int limit, double height, double width) {
		double awayAngle = Math.atan2(selfPos.z() - targetPos.z(), selfPos.x() - targetPos.x());
		double[] angleOffsets = {0.0, 0.55, -0.55, 1.05, -1.05};
		int added = 0;
		for (double offset : angleOffsets) {
			if (added >= MAX_KITE || out.size() >= limit) {
				break;
			}
			double angle = awayAngle + offset;
			double x = targetPos.x() + Math.cos(angle) * KITE_PREFERRED_DISTANCE;
			double z = targetPos.z() + Math.sin(angle) * KITE_PREFERRED_DISTANCE;
			Vec3 candidate = WorldSafety.findSafeCandidate(level, x, z, selfPos.y(), 3, height, width);
			if (candidate == null) {
				continue;
			}
			Vec3 candEye = WorldSafety.eyeAbove(candidate, SELF_EYE_HEIGHT);
			boolean hasLos = targetEye != null && WorldSafety.hasLineOfSight(level, candEye, targetEye);
			double quality;
			if (hasLos) {
				quality = DestinationScoring.kiteQuality(true, candidate.distance(targetPos),
						KITE_PREFERRED_DISTANCE, 1.0);
			} else if (requireLos) {
				continue;
			} else {
				quality = DestinationScoring.kiteKnownQuality(candidate.distance(targetPos),
						KITE_PREFERRED_DISTANCE, 1.0);
			}
			if (quality <= 0.0) {
				continue;
			}
			out.add(new DestinationCandidate(candidate, DestinationKind.KITE, quality));
			added++;
		}
	}

	private void addEscape(List<DestinationCandidate> out, ServerLevel level, Vec3 selfPos, Vec3 threatPos,
			int limit, double height, double width) {
		double awayAngle = Math.atan2(selfPos.z() - threatPos.z(), selfPos.x() - threatPos.x());
		double[] angleOffsets = {0.0, 0.65, -0.65, 1.3, -1.3};
		double selfThreatDistance = selfPos.distance(threatPos);
		int added = 0;
		for (double offset : angleOffsets) {
			if (added >= MAX_ESCAPE || out.size() >= limit) {
				break;
			}
			double angle = awayAngle + offset;
			double distance = added == 0 ? 10.0 : 6.5;
			double x = selfPos.x() + Math.cos(angle) * distance;
			double z = selfPos.z() + Math.sin(angle) * distance;
			Vec3 candidate = WorldSafety.findSafeCandidate(level, x, z, selfPos.y(), 2, height, width);
			if (candidate == null) {
				continue;
			}
			double gain = candidate.distance(threatPos) - selfThreatDistance;
			double quality = DestinationScoring.escapeQuality(gain, 1.0);
			out.add(new DestinationCandidate(candidate, DestinationKind.ESCAPE, quality));
			added++;
		}
	}

	private void addShade(List<DestinationCandidate> out, ServerLevel level, Vec3 selfPos, int limit,
			double height, double width) {
		int added = 0;
		for (int i = 0; i < 8 && added < MAX_SHADE && out.size() < limit; i++) {
			double angle = i * (Math.PI / 4.0);
			double distance = (i % 2 == 0) ? 4.0 : 7.0;
			double x = selfPos.x() + Math.cos(angle) * distance;
			double z = selfPos.z() + Math.sin(angle) * distance;
			Vec3 candidate = WorldSafety.findSafeCandidate(level, x, z, selfPos.y(), 2, height, width);
			if (candidate == null) {
				continue;
			}
			if (WorldSafety.hasSkyExposure(level, candidate)) {
				continue;
			}
			double quality = DestinationScoring.shadeQuality(true, 1.0);
			out.add(new DestinationCandidate(candidate, DestinationKind.SHADE, quality));
			added++;
		}
	}

	private void addCover(List<DestinationCandidate> out, ServerLevel level, Vec3 selfPos, Vec3 targetPos,
			Vec3 targetEye, int limit, double height, double width) {
		List<Vec3> points = CoverGeometry.coverApproachPoints(selfPos, targetPos, MAX_COVER + 2);
		double distanceBefore = selfPos.distance(targetPos);
		int added = 0;
		for (Vec3 point : points) {
			if (added >= MAX_COVER || out.size() >= limit) {
				break;
			}
			Vec3 candidate = WorldSafety.findSafeCandidate(level, point.x(), point.z(), selfPos.y(), 2, height, width);
			if (candidate == null) {
				continue;
			}
			Vec3 candEye = WorldSafety.eyeAbove(candidate, SELF_EYE_HEIGHT);
			if (!WorldSafety.isOccluded(level, candEye, targetEye)) {
				continue;
			}
			double quality = CoverGeometry.scoreCover(true, distanceBefore, candidate.distance(targetPos), 1.0);
			if (quality <= 0.0) {
				continue;
			}
			out.add(new DestinationCandidate(candidate, DestinationKind.COVER, quality));
			added++;
		}
	}

	private void addHide(List<DestinationCandidate> out, ServerLevel level, Vec3 selfPos, Vec3 threatPos,
			Vec3 threatEye, int limit, double height, double width) {
		int added = 0;
		for (int i = 0; i < 6 && added < MAX_HIDE && out.size() < limit; i++) {
			double angle = i * (Math.PI / 3.0) + Math.PI / 6.0;
			double distance = (i % 2 == 0) ? 5.0 : 8.0;
			double x = selfPos.x() + Math.cos(angle) * distance;
			double z = selfPos.z() + Math.sin(angle) * distance;
			Vec3 candidate = WorldSafety.findSafeCandidate(level, x, z, selfPos.y(), 2, height, width);
			if (candidate == null) {
				continue;
			}
			boolean occluded = false;
			if (threatPos != null && threatEye != null) {
				Vec3 candEye = WorldSafety.eyeAbove(candidate, SELF_EYE_HEIGHT);
				occluded = WorldSafety.isOccluded(level, candEye, threatEye);
				if (!occluded && WorldSafety.hasSkyExposure(level, candidate)) {
					continue;
				}
			}
			double threatDistance = threatPos == null ? 0.0 : candidate.distance(threatPos);
			double quality = DestinationScoring.hideQuality(occluded, threatDistance, 1.0);
			out.add(new DestinationCandidate(candidate, DestinationKind.HIDE, quality));
			added++;
		}
	}

	private void addFlank(List<DestinationCandidate> out, ServerLevel level, Vec3 selfPos, Vec3 targetPos,
			int limit, double height, double width) {
		double dx = selfPos.x() - targetPos.x();
		double dz = selfPos.z() - targetPos.z();
		double length = Math.sqrt(dx * dx + dz * dz);
		if (length < 0.001) {
			dx = 1.0;
			dz = 0.0;
		} else {
			dx /= length;
			dz /= length;
		}
		double[] xs = {
				targetPos.x() - dx * 4.5,
				targetPos.x() - dz * 4.5,
				targetPos.x() + dz * 4.5
		};
		double[] zs = {
				targetPos.z() - dz * 4.5,
				targetPos.z() + dx * 4.5,
				targetPos.z() - dx * 4.5
		};
		int added = 0;
		for (int i = 0; i < xs.length && added < MAX_FLANK && out.size() < limit; i++) {
			Vec3 candidate = WorldSafety.findSafeCandidate(level, xs[i], zs[i], targetPos.y(), 3, height, width);
			if (candidate == null) {
				continue;
			}
			double distance = candidate.distance(targetPos);
			if (distance < 2.0 || distance > 8.0) {
				continue;
			}
			double quality = DestinationScoring.flankQuality(true, distance, 1.0);
			out.add(new DestinationCandidate(candidate, DestinationKind.FLANK, quality));
			added++;
		}
	}

	private void addRally(List<DestinationCandidate> out, ServerLevel level, Vec3 selfPos, Vec3 leaderPos,
			GroupView group, List<EntityObservation> nearby, int limit, double height, double width) {
		Vec3 anchor = leaderPos;
		if (anchor == null) {
			for (EntityObservation obs : nearby) {
				if (obs != null && group.sameTypeAllies().contains(obs.entity())) {
					anchor = obs.position();
					break;
				}
			}
		}
		if (anchor == null) {
			return;
		}
		int added = 0;
		double[] offsets = {0.0, 2.5};
		for (int i = 0; i < offsets.length && added < MAX_RALLY && out.size() < limit; i++) {
			double x = anchor.x() + (i == 0 ? 0.0 : offsets[i]);
			double z = anchor.z();
			Vec3 candidate = WorldSafety.findSafeCandidate(level, x, z, anchor.y(), 3, height, width);
			if (candidate == null) {
				continue;
			}
			double quality = DestinationScoring.rallyQuality(candidate.distance(selfPos), 1.0);
			out.add(new DestinationCandidate(candidate, DestinationKind.RALLY, quality));
			added++;
		}
	}

	private void addGolem(List<DestinationCandidate> out, Mob mob, ServerLevel level, Vec3 selfPos,
			List<EntityObservation> nearby, ResolvedProfile profile, int limit) {
		boolean trading = mob instanceof AbstractVillager villager && villager.isTrading();
		boolean inLove = mob instanceof net.minecraft.world.entity.animal.Animal animal && animal.isInLove();
		if (!VillagerGolemPolicy.canSeekRefuge(true, trading, mob.isSleeping(), mob.isLeashed(),
				mob.isPassenger(), mob.isNoAi(), inLove, profile.tamed())) {
			return;
		}
		List<VillagerGolemPolicy.GolemCandidate> candidates = new ArrayList<>();
		for (EntityObservation obs : nearby) {
			if (obs != null && obs.entity().kind() == dev.zbvirus.smartmobs.core.api.EntityKind.GOLEM) {
				candidates.add(new VillagerGolemPolicy.GolemCandidate(obs.entity(), obs.position()));
			}
		}
		if (candidates.isEmpty()) {
			double radius = VillagerGolemPolicy.DEFAULT_GOLEM_SEARCH_RADIUS;
			AABB area = mob.getBoundingBox().inflate(radius);
			for (IronGolem golem : level.getEntitiesOfClass(IronGolem.class, area,
					e -> e != null && e.isAlive() && !e.isRemoved())) {
				candidates.add(new VillagerGolemPolicy.GolemCandidate(EntityAdapter.refOf(golem),
						EntityAdapter.toVec3(golem)));
			}
		}
		java.util.Optional<VillagerGolemPolicy.GolemCandidate> nearest = VillagerGolemPolicy.nearestGolem(
				selfPos, candidates, VillagerGolemPolicy.DEFAULT_GOLEM_SEARCH_RADIUS);
		if (nearest.isEmpty()) {
			return;
		}
		Vec3 golemPos = nearest.get().position();
		int added = 0;
		double[] dxs = {0.0, 1.5, -1.5};
		double[] dzs = {0.0, 1.5, -1.5};
		for (int i = 0; i < dxs.length && added < MAX_GOLEM && out.size() < limit; i++) {
			Vec3 candidate = WorldSafety.findSafeCandidate(level, golemPos.x() + dxs[i],
					golemPos.z() + dzs[i], golemPos.y(), 3, mob.getBbHeight(), mob.getBbWidth());
			if (candidate == null) {
				continue;
			}
			double quality = DestinationScoring.golemQuality(candidate.distance(selfPos), 1.0);
			out.add(new DestinationCandidate(candidate, DestinationKind.GOLEM, quality));
			added++;
		}
	}

	private void addSafePoints(List<DestinationCandidate> out, ServerLevel level, Vec3 selfPos, Vec3 threatPos,
			Vec3 combatTargetPos, Vec3 combatTargetEye, boolean selfIsLeader, boolean requireTargetLos,
			int limit, double height, double width) {
		double[] angles = {0.0, Math.PI / 2.0, Math.PI, 3.0 * Math.PI / 2.0};
		int added = 0;
		for (double angle : angles) {
			if (added >= MAX_SAFE || out.size() >= limit) {
				break;
			}
			double x = selfPos.x() + Math.cos(angle) * 5.0;
			double z = selfPos.z() + Math.sin(angle) * 5.0;
			Vec3 candidate = WorldSafety.findSafeCandidate(level, x, z, selfPos.y(), 2, height, width);
			if (candidate == null) {
				continue;
			}
			if (selfIsLeader && requireTargetLos && combatTargetPos != null && combatTargetEye != null) {
				Vec3 candEye = WorldSafety.eyeAbove(candidate, SELF_EYE_HEIGHT);
				if (!WorldSafety.hasLineOfSight(level, candEye, combatTargetEye)) {
					continue;
				}
			}
			double threatDistance = threatPos == null ? 0.0 : candidate.distance(threatPos);
			double quality = DestinationScoring.safePointQuality(1.0, threatDistance);
			out.add(new DestinationCandidate(candidate, DestinationKind.SAFE_POINT, quality));
			added++;
		}
	}
}
