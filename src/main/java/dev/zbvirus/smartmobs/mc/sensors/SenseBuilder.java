package dev.zbvirus.smartmobs.mc.sensors;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

import dev.zbvirus.smartmobs.core.api.DestinationCandidate;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.MemoryView;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.OrganizationProfile;
import dev.zbvirus.smartmobs.core.api.ProjectileThreat;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.SenseSnapshot;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import dev.zbvirus.smartmobs.mc.entity.EntityAdapter;
import dev.zbvirus.smartmobs.mc.entity.MobAccess;
import dev.zbvirus.smartmobs.mc.leader.LeaderSystem;
import dev.zbvirus.smartmobs.runtime.MobBrain;
import dev.zbvirus.smartmobs.runtime.ProjectileThreatProvider;
import dev.zbvirus.smartmobs.runtime.SchedulerPolicy;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/**
 * Builds a bounded {@link SenseSnapshot}, memory view, and group view for one budgeted
 * decision. Performs no pathfinding and never runs per tick or inside event callbacks.
 */
public final class SenseBuilder {
	public static final int MAX_THREATS = 12;
	public static final int MAX_BOARD_FACTS = 8;
	public static final int MAX_BOARD_OBSERVATIONS = 6;
	public static final int MAX_VISIBLE = 8;
	private static final int MAX_PROJECTILES = 16;

	private final Function<UUID, Entity> entityResolver;
	private final Supplier<ProjectileThreatProvider> projectileProvider;
	private final DestinationSensor destinationSensor = new DestinationSensor();

	public SenseBuilder(Function<UUID, Entity> entityResolver, Supplier<ProjectileThreatProvider> projectileProvider) {
		this.entityResolver = Objects.requireNonNull(entityResolver, "entityResolver");
		this.projectileProvider = Objects.requireNonNull(projectileProvider, "projectileProvider");
	}

	public SenseBundle build(Mob mob, ServerLevel level, EntityRef selfRef, ResolvedProfile profile,
			MobBrain brain, long now, RuleSnapshot rules, SmartMobsConfig config, LeaderSystem leaderSystem) {
		Vec3 selfPos = EntityAdapter.toVec3(mob);
		double healthFraction = EntityAdapter.healthFraction(mob);
		String levelKey = EntityAdapter.levelKey(level);

		// Current target observation only when visible with line of sight.
		EntityObservation currentTarget = buildCurrentTarget(mob, level, selfRef, profile);
		List<EntityObservation> nearby = collectNearby(mob, level, selfPos, config);

		// Resolve group/pack from nearby and leader index.
		GroupView group = leaderSystem.resolveGroup(mob, selfRef, profile, selfPos, nearby, rules, now, config);

		// Board shared knowledge within the organization's shared radius.
		String selfLevelKey = levelKey;
		double sharedRadius = 0.0;
		if (group.leader().isPresent() && group.organizationTier() >= OrganizationProfile.MIN_TIER) {
			sharedRadius = OrganizationProfile.forTier(group.organizationTier()).sharedKnowledgeRadius();
		}
		List<EntityObservation> boardObservations = new ArrayList<>(MAX_BOARD_OBSERVATIONS);
		if (sharedRadius > 0.0) {
			List<ThreatFact> facts = leaderSystem.sharedThreats(selfPos, sharedRadius, now, config);
			int handled = 0;
			double sharedRadiusSq = sharedRadius * sharedRadius;
			for (ThreatFact fact : facts) {
				if (handled >= MAX_BOARD_FACTS) {
					break;
				}
				if (fact == null || fact.target().id().equals(selfRef.id()) || !selfLevelKey.equals(fact.levelKey())) {
					continue;
				}
				Entity boardEntity = entityResolver.apply(fact.target().id());
				if (boardEntity == null && leaderSystem.isRecentlyDead(fact.target().id(), now)) {
					continue;
				}
				handled++;
				Entity targetEntity = entityResolver.apply(fact.target().id());
				if (!(targetEntity instanceof LivingEntity living) || !living.isAlive() || living.isRemoved()
						|| living.level() != level || living instanceof Player p && p.isSpectator()) {
					continue;
				}
				ResolvedProfile targetProfile = EntityAdapter.profileOf(living);
				if (ProtectionPolicy.isUnknownFallback(targetProfile) || targetProfile.tamed()
						|| targetProfile.has(MobCapability.BOSS)) {
					continue;
				}
				Vec3 targetPos = EntityAdapter.toVec3(living);
				if (selfPos.distanceSquared(targetPos) > sharedRadiusSq) {
					continue;
				}
				// Board sightings update last-known memory and observations only; they are
				// never direct attacker facts and never enter SenseSnapshot.threats.
				brain.memory().recordLastKnown(fact);
				if (boardObservations.size() < MAX_BOARD_OBSERVATIONS) {
					boardObservations.add(new EntityObservation(fact.target(), targetPos, targetProfile,
							EntityAdapter.healthFraction(living)));
				}
			}
		}

		// Memory view with shared death sites from the level knowledge board.
		List<dev.zbvirus.smartmobs.core.api.DeathSiteMemory> externalDeathSites = leaderSystem.knowledgeBoard()
				.deathSitesInRadius(selfPos, levelKey, config.memoryDeathSiteRadius(), now);
		MemoryView memoryView = filterDeadMemory(brain.memory().view(now, config, externalDeathSites), selfRef,
				level, levelKey, leaderSystem, now);

		// Threats are strictly own direct-attacker grudges/recent attacks; sightings and
		// shared board facts remain last-known knowledge only.
		Map<UUID, ThreatFact> threatMap = new LinkedHashMap<>();
		for (ThreatFact fact : memoryView.attackerGrudges()) {
			if (fact == null || fact.target().id().equals(selfRef.id()) || !selfLevelKey.equals(fact.levelKey())) {
				continue;
			}
			ThreatFact existing = threatMap.get(fact.target().id());
			threatMap.put(fact.target().id(), existing == null ? fact : ThreatFact.selectMostRecent(existing, fact));
		}
		List<ThreatFact> threats = new ArrayList<>(threatMap.values());
		threats.sort(ThreatFact.PRECEDENCE);
		if (threats.size() > MAX_THREATS) {
			threats = new ArrayList<>(threats.subList(0, MAX_THREATS));
		}

		// Nearby observations include board-shared targets when not already present.
		int maxNearby = SchedulerPolicy.maxNearbyEntities(config.performanceProfile());
		Set<UUID> nearbyIds = new HashSet<>();
		List<EntityObservation> finalNearby = new ArrayList<>(Math.min(maxNearby + MAX_BOARD_OBSERVATIONS, 48));
		for (EntityObservation obs : nearby) {
			if (obs != null && nearbyIds.add(obs.entity().id())) {
				finalNearby.add(obs);
			}
		}
		for (EntityObservation obs : boardObservations) {
			if (obs != null && finalNearby.size() < maxNearby + MAX_BOARD_OBSERVATIONS
					&& nearbyIds.add(obs.entity().id())) {
				finalNearby.add(obs);
			}
		}
		// Ensure the group leader is represented in nearby observations when present.
		if (group.leader().isPresent() && !group.leader().get().id().equals(selfRef.id())
				&& nearbyIds.add(group.leader().get().id())
				&& finalNearby.size() < maxNearby + MAX_BOARD_OBSERVATIONS + 1) {
			Entity leaderEntity = entityResolver.apply(group.leader().get().id());
			if (leaderEntity instanceof LivingEntity leaderLiving && leaderLiving.isAlive()
					&& !leaderLiving.isRemoved() && leaderLiving.level() == level) {
				finalNearby.add(EntityAdapter.observationOf(leaderLiving));
			}
		}

		// Bounded visibility checks (current target plus a few nearest).
		List<EntityRef> visible = new ArrayList<>(MAX_VISIBLE);
		if (currentTarget != null) {
			visible.add(currentTarget.entity());
		}
		int losBudget = SchedulerPolicy.maxLineOfSightChecks(config.performanceProfile());
		for (EntityObservation obs : finalNearby) {
			if (visible.size() >= MAX_VISIBLE || losBudget <= 0) {
				break;
			}
			if (currentTarget != null && obs.entity().id().equals(currentTarget.entity().id())) {
				continue;
			}
			Entity live = entityResolver.apply(obs.entity().id());
			if (live instanceof LivingEntity living && living.isAlive() && !living.isRemoved()
					&& living.level() == level) {
				losBudget--;
				if (mob.hasLineOfSight(living)) {
					visible.add(obs.entity());
				}
			}
		}

		List<ProjectileThreat> projectiles = collectProjectiles(mob, level, selfRef, selfPos, now);

		// Pressure-context positions for destination generation.
		Vec3 combatTargetPos = null;
		if (currentTarget != null) {
			combatTargetPos = currentTarget.position();
		} else if (!threats.isEmpty()) {
			combatTargetPos = threats.get(0).lastKnownPosition();
		}
		Vec3 threatPos = findThreatPosition(selfRef, profile, selfPos, currentTarget, threats, finalNearby,
				memoryView);
		boolean villagerThreatened = isVillagerThreatened(mob, profile, now, currentTarget, threats, finalNearby);
		Vec3 leaderPos = null;
		if (group.leader().isPresent()) {
			Entity leaderEntity = entityResolver.apply(group.leader().get().id());
			if (leaderEntity != null && leaderEntity.isAlive()) {
				leaderPos = EntityAdapter.toVec3(leaderEntity);
			}
		}
		boolean selfIsLeader = group.leader().map(leader -> leader.equals(selfRef)).orElse(false);
		boolean hasFlankSlot = false;
		if (!selfIsLeader && group.leader().isPresent() && group.organizationTier() >= 1) {
			List<EntityRef> candidates = new ArrayList<>(group.members());
			if (!candidates.contains(selfRef)) {
				candidates.add(selfRef);
			}
			int maxFlankers = OrganizationProfile.forTier(group.organizationTier()).maxFlankers();
			List<EntityRef> slots = dev.zbvirus.smartmobs.core.group.DirectiveResolver.allocateSlots(
					candidates, group.leader().get(), maxFlankers);
			hasFlankSlot = slots.contains(selfRef);
		}

		List<DestinationCandidate> destinations = destinationSensor.generate(mob, level, profile, selfPos,
				healthFraction, currentTarget, threatPos, combatTargetPos, leaderPos, selfIsLeader,
				hasFlankSlot, finalNearby, group, villagerThreatened, config, now);

		boolean exposedToSunBurn = false;
		if (profile.has(MobCapability.SHADE_SEEKER)) {
			try {
				exposedToSunBurn = MobAccess.isSunBurnTick(mob);
			} catch (RuntimeException ignored) {
				exposedToSunBurn = false;
			}
		}

		SenseSnapshot senses = new SenseSnapshot(selfPos, now, threats, visible, healthFraction,
				exposedToSunBurn, currentTarget, finalNearby, destinations, projectiles);
		return new SenseBundle(senses, memoryView, group);
	}

	private MemoryView filterDeadMemory(MemoryView raw, EntityRef selfRef, ServerLevel level, String levelKey,
			LeaderSystem leaderSystem, long now) {
		List<ThreatFact> grudges = filterLiveFacts(raw.attackerGrudges(), selfRef, level, levelKey, leaderSystem,
				now);
		List<ThreatFact> known = filterLiveFacts(raw.lastKnownPositions(), selfRef, level, levelKey, leaderSystem,
				now);
		if (grudges.size() == raw.attackerGrudges().size()
				&& known.size() == raw.lastKnownPositions().size()) {
			return raw;
		}
		return new MemoryView(grudges, known, raw.deathSites(), raw.capturedAtTick());
	}

	private List<ThreatFact> filterLiveFacts(List<ThreatFact> facts, EntityRef selfRef, ServerLevel level,
			String levelKey, LeaderSystem leaderSystem, long now) {
		List<ThreatFact> filtered = new ArrayList<>(facts.size());
		for (ThreatFact fact : facts) {
			if (fact == null || fact.target().id().equals(selfRef.id()) || !levelKey.equals(fact.levelKey())) {
				continue;
			}
			Entity entity = entityResolver.apply(fact.target().id());
			if (entity != null) {
				if (!(entity instanceof LivingEntity living) || !living.isAlive() || living.isRemoved()
						|| living.level() != level
						|| living instanceof Player player && player.isSpectator()) {
					continue;
				}
			} else if (leaderSystem.isRecentlyDead(fact.target().id(), now)) {
				continue;
			}
			filtered.add(fact);
		}
		return filtered;
	}

	private EntityObservation buildCurrentTarget(Mob mob, ServerLevel level, EntityRef selfRef,
			ResolvedProfile selfProfile) {
		LivingEntity target = mob.getTarget();
		if (target == null || target == mob || !target.isAlive() || target.isRemoved()) {
			return null;
		}
		if (target.level() != level) {
			return null;
		}
		if (target instanceof Player player && player.isSpectator()) {
			return null;
		}
		if (target.getUUID().equals(selfRef.id())) {
			return null;
		}
		ResolvedProfile targetProfile = EntityAdapter.profileOf(target);
		if (ProtectionPolicy.isUnknownFallback(targetProfile) || targetProfile.tamed()
				|| targetProfile.has(MobCapability.BOSS)) {
			return null;
		}
		if (ProtectionPolicy.isOwner(selfProfile, new EntityRef(target.getUUID(), EntityAdapter.kindOf(target)))) {
			return null;
		}
		double dx = target.getX() - mob.getX();
		double dy = target.getY() - mob.getY();
		double dz = target.getZ() - mob.getZ();
		if (dx * dx + dy * dy + dz * dz > 64.0 * 64.0) {
			return null;
		}
		if (!mob.hasLineOfSight(target)) {
			return null;
		}
		return new EntityObservation(EntityAdapter.refOf(target), EntityAdapter.toVec3(target), targetProfile,
				EntityAdapter.healthFraction(target));
	}

	private List<EntityObservation> collectNearby(Mob mob, ServerLevel level, Vec3 selfPos,
			SmartMobsConfig config) {
		double radius = SchedulerPolicy.nearbyRadius(config.performanceProfile());
		double radiusSq = radius * radius;
		int maxNearby = SchedulerPolicy.maxNearbyEntities(config.performanceProfile());
		AABB area = mob.getBoundingBox().inflate(radius);
		List<EntityObservation> observations = new ArrayList<>();
		for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, area,
				e -> e != null && e != mob && e.isAlive() && !e.isRemoved()
						&& !(e instanceof Player p && p.isSpectator()))) {
			EntityRef ref = EntityAdapter.refOf(living);
			ResolvedProfile profile = EntityAdapter.profileOf(living);
			if (ProtectionPolicy.isUnknownFallback(profile) || profile.tamed()
					|| profile.has(MobCapability.BOSS)) {
				continue;
			}
			Vec3 pos = EntityAdapter.toVec3(living);
			if (selfPos.distanceSquared(pos) > radiusSq) {
				continue;
			}
			observations.add(new EntityObservation(ref, pos, profile, EntityAdapter.healthFraction(living)));
		}
		observations.sort(Comparator
				.comparingDouble((EntityObservation o) -> selfPos.distanceSquared(o.position()))
				.thenComparing(o -> o.entity().id()));
		if (observations.size() > maxNearby) {
			return new ArrayList<>(observations.subList(0, maxNearby));
		}
		return observations;
	}

	private List<ProjectileThreat> collectProjectiles(Mob mob, ServerLevel level, EntityRef selfRef, Vec3 selfPos,
			long now) {
		ProjectileThreatProvider provider = projectileProvider.get();
		if (provider == null) {
			return List.of();
		}
		try {
			List<ProjectileThreat> raw = provider.projectilesFor(mob, level, selfRef, selfPos, now);
			if (raw == null || raw.isEmpty()) {
				return List.of();
			}
			List<ProjectileThreat> bounded = new ArrayList<>(Math.min(raw.size(), MAX_PROJECTILES));
			for (ProjectileThreat threat : raw) {
				if (threat != null && bounded.size() < MAX_PROJECTILES) {
					bounded.add(threat);
				}
			}
			return bounded;
		} catch (RuntimeException e) {
			return List.of();
		}
	}

	private Vec3 findThreatPosition(EntityRef selfRef, ResolvedProfile profile, Vec3 selfPos,
			EntityObservation currentTarget, List<ThreatFact> threats, List<EntityObservation> nearby,
			MemoryView memory) {
		if (currentTarget != null) {
			return currentTarget.position();
		}
		if (!threats.isEmpty()) {
			return threats.get(0).lastKnownPosition();
		}
		if (memory != null) {
			ThreatFact bestKnown = null;
			for (ThreatFact fact : memory.lastKnownPositions()) {
				if (!isEligibleThreatPositionFact(selfRef, profile, fact, nearby)) {
					continue;
				}
				if (bestKnown == null || ThreatFact.PRECEDENCE.compare(fact, bestKnown) < 0) {
					bestKnown = fact;
				}
			}
			if (bestKnown != null) {
				return bestKnown.lastKnownPosition();
			}
		}
		EntityObservation nearest = null;
		double bestDistanceSq = Double.POSITIVE_INFINITY;
		for (EntityObservation obs : nearby) {
			if (!isThreateningObservation(selfRef, profile, obs)) {
				continue;
			}
			double d = selfPos.distanceSquared(obs.position());
			if (d < bestDistanceSq) {
				bestDistanceSq = d;
				nearest = obs;
			}
		}
		return nearest == null ? null : nearest.position();
	}

	private boolean isEligibleThreatPositionFact(EntityRef selfRef, ResolvedProfile selfProfile,
			ThreatFact fact, List<EntityObservation> nearby) {
		if (fact == null || fact.target() == null || fact.target().id().equals(selfRef.id())) {
			return false;
		}
		EntityRef target = fact.target();
		if (target.kind() == EntityKind.BOSS || target.kind() == EntityKind.TAMED_PET
				|| target.kind() == EntityKind.PROJECTILE || target.kind() == EntityKind.VILLAGER
				|| target.kind() == EntityKind.GOLEM) {
			return false;
		}
		if (ProtectionPolicy.isOwner(selfProfile, target)) {
			return false;
		}
		for (EntityObservation obs : nearby) {
			if (obs == null || !obs.entity().id().equals(target.id())) {
				continue;
			}
			if (!obs.profile().alive() || obs.profile().tamed() || obs.profile().neutral()
					|| obs.profile().has(MobCapability.BOSS)
					|| ProtectionPolicy.isUnknownFallback(obs.profile())) {
				return false;
			}
			if (target.kind() == EntityKind.PLAYER) {
				return true;
			}
			return isThreateningObservation(selfRef, selfProfile, obs);
		}
		return target.kind() == EntityKind.PLAYER || target.kind() == EntityKind.HOSTILE_MOB
				|| target.kind() == EntityKind.PASSIVE_MOB;
	}

	private boolean isThreateningObservation(EntityRef selfRef, ResolvedProfile selfProfile,
			EntityObservation obs) {
		if (obs == null || !obs.profile().alive() || obs.profile().tamed()
				|| obs.profile().has(MobCapability.BOSS) || ProtectionPolicy.isUnknownFallback(obs.profile())) {
			return false;
		}
		if (obs.entity().id().equals(selfRef.id())) {
			return false;
		}
		if (ProtectionPolicy.isOwner(selfProfile, obs.entity())) {
			return false;
		}
		if (obs.entity().kind() == EntityKind.PLAYER) {
			return true;
		}
		if (obs.profile().base().category() == MobCategory.MONSTER) {
			return !obs.profile().neutral();
		}
		return obs.profile().has(MobCapability.PACK_HUNTER)
				&& !obs.profile().base().id().equals(selfProfile.base().id());
	}

	private boolean isVillagerThreatened(Mob mob, ResolvedProfile profile, long now,
			EntityObservation currentTarget, List<ThreatFact> threats, List<EntityObservation> nearby) {
		if (!profile.has(MobCapability.VILLAGER)) {
			return false;
		}
		if (mob.hurtTime > 0 || currentTarget != null || !threats.isEmpty()) {
			return true;
		}
		if (mob.getLastHurtByMob() != null && now >= mob.getLastHurtByMobTimestamp()
				&& now - mob.getLastHurtByMobTimestamp() <= 100L) {
			return true;
		}
		for (EntityObservation obs : nearby) {
			if (obs == null || !obs.profile().alive() || obs.profile().tamed()
					|| obs.profile().neutral() || obs.profile().has(MobCapability.BOSS)) {
				continue;
			}
			if (obs.profile().base().category() == MobCategory.MONSTER) {
				return true;
			}
		}
		return false;
	}
}
