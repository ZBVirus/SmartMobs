package dev.zbvirus.smartmobs.mc.leader;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

import dev.zbvirus.smartmobs.core.alert.Alert;
import dev.zbvirus.smartmobs.core.alert.AlertKind;
import dev.zbvirus.smartmobs.core.alert.AlertRouter;
import dev.zbvirus.smartmobs.core.api.DestinationCandidate;
import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupDirective;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.OrganizationProfile;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.SenseSnapshot;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.group.DirectiveResolver;
import dev.zbvirus.smartmobs.core.group.GroupCoordinator;
import dev.zbvirus.smartmobs.core.group.LeaderCandidate;
import dev.zbvirus.smartmobs.core.group.LeaderCluster;
import dev.zbvirus.smartmobs.core.leader.LeaderKnowledgePolicy;
import dev.zbvirus.smartmobs.core.leader.LeaderPosturePolicy;
import dev.zbvirus.smartmobs.core.memory.DefaultKnowledgeBoard;
import dev.zbvirus.smartmobs.core.pack.PackAlphaPolicy;
import dev.zbvirus.smartmobs.core.pack.PackCandidate;
import dev.zbvirus.smartmobs.core.pack.PackCoordinator;
import dev.zbvirus.smartmobs.core.pack.PackGroup;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import dev.zbvirus.smartmobs.mc.debug.ServerDebugManager;
import dev.zbvirus.smartmobs.mc.entity.EntityAdapter;
import dev.zbvirus.smartmobs.runtime.DeadTargetPolicy;
import dev.zbvirus.smartmobs.runtime.LeaderClusterPolicy;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/**
 * Per-level leader coordination: leader index, local clustering/tiering, shared knowledge
 * board, pack cache, directives, and alert routing.
 */
public final class LeaderSystem {
	public static final double BASE_CLUSTER_RADIUS = 32.0;
	public static final long DIRECTIVE_TTL_TICKS = 80L;
	/** Maximum local linking/assignment window (tier 4 shared radius). */
	public static final double MAX_LOCAL_RADIUS = OrganizationProfile.forTier(OrganizationProfile.MAX_TIER)
			.sharedKnowledgeRadius();
	private static final int MAX_MEMBERS = 12;
	private static final int MAX_ALLIES = 12;
	private static final int CLUSTER_CACHE_TTL_TICKS = 20;
	private static final int MAX_CLUSTER_CACHE_ENTRIES = 256;
	private static final double CLUSTER_POSITION_TOLERANCE_SQ = 4.0;
	private static final int MAX_DEAD_ENTRIES = 1024;
	private static final int MAX_QUERY_CANDIDATES = 48;
	private static final int MAX_PACK_CANDIDATES = 32;

	private final ServerLevel level;
	private final String levelKey;
	private final Function<UUID, Entity> resolver;
	private final Consumer<UUID> tombstoneEvictionPurge;
	private SmartMobsConfig config;
	private final McLeaderDetector detector;
	private final LeaderIndex index = new LeaderIndex();
	private final DefaultKnowledgeBoard board;
	private final AlertRouter alertRouter = new AlertRouter();
	private final PackCoordinator packCoordinator = new PackCoordinator();
	private final SpawnNeedCache spawnNeedCache = new SpawnNeedCache();
	private final Map<UUID, GroupDirective> directivesByIssuer = new HashMap<>();
	private final Map<UUID, EntityRef> knownRefs = new HashMap<>();
	private final Map<UUID, CachedCluster> clusterCache = new HashMap<>();
	private final Map<UUID, Long> deadAt = new HashMap<>();

	public LeaderSystem(ServerLevel level, Function<UUID, Entity> resolver, SmartMobsConfig config) {
		this(level, resolver, config, null);
	}

	public LeaderSystem(ServerLevel level, Function<UUID, Entity> resolver, SmartMobsConfig config,
			Consumer<UUID> tombstoneEvictionPurge) {
		this.level = Objects.requireNonNull(level, "level");
		this.resolver = Objects.requireNonNull(resolver, "resolver");
		this.tombstoneEvictionPurge = tombstoneEvictionPurge;
		this.config = Objects.requireNonNull(config, "config");
		this.levelKey = EntityAdapter.levelKey(level);
		this.detector = new McLeaderDetector(resolver);
		this.board = new DefaultKnowledgeBoard(config);
		this.board.setActiveLevel(levelKey);
	}

	public McLeaderDetector detector() {
		return detector;
	}

	public DefaultKnowledgeBoard knowledgeBoard() {
		return board;
	}

	public AlertRouter alertRouter() {
		return alertRouter;
	}

	public PackCoordinator packCoordinator() {
		return packCoordinator;
	}

	public LeaderIndex leaderIndex() {
		return index;
	}

	public String levelKey() {
		return levelKey;
	}

	public void updateConfig(SmartMobsConfig config) {
		if (config != null) {
			this.config = config;
			board.setConfig(config);
		}
	}

	public void onEntityLoad(Entity entity, EntityRef ref, ResolvedProfile profile, long now) {
		knownRefs.put(ref.id(), ref);
		if (isStructuralLeader(entity, profile)) {
			boolean added = index.put(ref, EntityAdapter.toVec3(entity), now);
			if (added) {
				spawnNeedCache.invalidateAll();
			}
			ServerDebugManager.get().reportLeader(entity);
		}
	}

	public void onLeaderSpawned(Entity entity, EntityRef ref, ResolvedProfile profile, long now) {
		knownRefs.put(ref.id(), ref);
		spawnNeedCache.invalidateAll();
		if (isStructuralLeader(entity, profile)) {
			index.put(ref, EntityAdapter.toVec3(entity), now);
			ServerDebugManager.get().reportLeader(entity);
		}
	}

	public void refreshLeader(Mob mob, EntityRef ref, ResolvedProfile profile, long now) {
		knownRefs.put(ref.id(), ref);
		if (isStructuralLeader(mob, profile)) {
			boolean added = index.put(ref, EntityAdapter.toVec3(mob), now);
			if (added) {
				spawnNeedCache.invalidateAll();
			}
			ServerDebugManager.get().reportLeader(mob);
		} else if (index.remove(ref)) {
			spawnNeedCache.invalidateAll();
		}
	}

	private boolean isStructuralLeader(Entity entity, ResolvedProfile profile) {
		if (!(entity instanceof LivingEntity living) || !living.isAlive() || living.isRemoved()) {
			return false;
		}
		if (profile == null || !profile.alive() || profile.tamed() || profile.neutral()
				|| profile.has(MobCapability.BOSS)) {
			return false;
		}
		if (!profile.has(MobCapability.LEADER_CAPABLE)
				|| !profile.has(MobCapability.OVERWORLD_HOSTILE)) {
			return false;
		}
		if (!detector.isOverworldHostile(profile)) {
			return false;
		}
		return McLeaderDetector.hasLeaderModifier(living);
	}

	public void cleanup(UUID id, boolean invalidateBoardTarget) {
		if (id == null) {
			return;
		}
		EntityRef ref = knownRefs.remove(id);
		boolean removedLeader = index.remove(id);
		if (removedLeader) {
			spawnNeedCache.invalidateAll();
		}
		clusterCache.remove(id);
		directivesByIssuer.remove(id);
		if (ref != null) {
			packCoordinator.remove(ref);
			if (invalidateBoardTarget) {
				board.invalidateTarget(ref);
			}
		}
	}

	/** Records that an entity died so in-flight memory facts can be filtered cheaply. */
	public void markDead(EntityRef ref, long now) {
		if (ref == null) {
			return;
		}
		int ttl = deadTtlTicks();
		deadAt.entrySet().removeIf(entry -> !DeadTargetPolicy.isDead(entry.getValue(), now, ttl));
		if (deadAt.size() >= MAX_DEAD_ENTRIES && !deadAt.containsKey(ref.id())) {
			UUID oldest = null;
			long oldestAt = Long.MAX_VALUE;
			for (Map.Entry<UUID, Long> entry : deadAt.entrySet()) {
				if (entry.getValue() < oldestAt) {
					oldestAt = entry.getValue();
					oldest = entry.getKey();
				}
			}
			if (oldest != null) {
				deadAt.remove(oldest);
				purgeEvictedTombstone(oldest);
			}
		}
		deadAt.put(ref.id(), now);
		directivesByIssuer.entrySet().removeIf(entry -> entry.getValue() != null
				&& entry.getValue().target() != null
				&& entry.getValue().target().id().equals(ref.id()));
	}

	/**
	 * Purges a tombstone that was evicted by the bounded tombstone cap: its board facts,
	 * directives, and loaded-brain memory/alerts are removed so the dead target cannot
	 * re-enter shared knowledge from stale state after losing its tombstone.
	 */
	private void purgeEvictedTombstone(UUID evictedId) {
		if (evictedId == null) {
			return;
		}
		board.invalidateTarget(new EntityRef(evictedId, EntityKind.OTHER), levelKey);
		directivesByIssuer.entrySet().removeIf(entry -> entry.getValue() != null
				&& entry.getValue().target() != null
				&& entry.getValue().target().id().equals(evictedId));
		if (tombstoneEvictionPurge != null) {
			tombstoneEvictionPurge.accept(evictedId);
		}
	}

	public boolean isRecentlyDead(UUID id, long now) {
		if (id == null) {
			return false;
		}
		Long deathTick = deadAt.get(id);
		if (deathTick == null) {
			return false;
		}
		Entity live = resolver.apply(id);
		boolean livePresent = live instanceof LivingEntity;
		LivingEntity living = livePresent ? (LivingEntity) live : null;
		boolean sameLevel = living != null && living.level() == level;
		if (DeadTargetPolicy.clearsTombstone(livePresent,
				living != null && living.isAlive(),
				living != null && living.isRemoved(), sameLevel)) {
			deadAt.remove(id);
			return false;
		}
		if (!DeadTargetPolicy.isDead(deathTick, now, deadTtlTicks())) {
			deadAt.remove(id);
			return false;
		}
		return true;
	}

	private int deadTtlTicks() {
		SmartMobsConfig current = config;
		if (current == null) {
			current = SmartMobsConfig.defaults();
		}
		return DeadTargetPolicy.ttlTicks(current.memoryAttackerGrudgeTicks(), current.memoryLastKnownTicks());
	}

	public SpawnNeedCache.Need spawnNeed(ServerLevel serverLevel, Vec3 position, SmartMobsConfig config,
			UUID excludeId, long now) {
		return spawnNeedCache.needFor(serverLevel, position, config, excludeId, now);
	}

	public void invalidateSpawnNeed() {
		spawnNeedCache.invalidateAll();
	}

	public void recordBoardThreat(ThreatFact fact, long now, SmartMobsConfig config) {
		if (fact == null || config == null) {
			return;
		}
		if (fact.target().id().equals(fact.observer().id())
				|| isRecentlyDead(fact.target().id(), now)) {
			return;
		}
		LeaderKnowledgePolicy.reportSighting(board, fact, now, config.memoryLastKnownTicks());
	}

	public void reportSighting(EntityRef observer, EntityRef target, Vec3 position, long observedAtTick,
			long now, SmartMobsConfig config) {
		if (observer == null || target == null || config == null || observer.id().equals(target.id())
				|| isRecentlyDead(target.id(), now)) {
			return;
		}
		LeaderKnowledgePolicy.reportSighting(board, observer, target, position, observedAtTick, levelKey, 1.0,
				now, config.memoryLastKnownTicks());
	}

	public List<ThreatFact> sharedThreats(Vec3 center, double radius, long now, SmartMobsConfig config) {
		if (center == null || config == null || radius <= 0.0) {
			return List.of();
		}
		return board.threatsInRadius(center, levelKey, radius, now, config.memoryLastKnownTicks());
	}

	public List<Alert> routeAlert(AlertKind kind, EntityRef source, ResolvedProfile sourceProfile, EntityRef target,
			Vec3 position, long now, List<EntityObservation> nearby, GroupView group, RuleSnapshot rules) {
		if (kind == null || source == null || sourceProfile == null || nearby == null || group == null
				|| rules == null) {
			return List.of();
		}
		return alertRouter.route(kind, source, sourceProfile, target, position, levelKey, now, nearby, group,
				rules);
	}

	public List<Alert> relayAlert(Alert incoming, EntityRef source, ResolvedProfile sourceProfile, Vec3 position,
			long now, List<EntityObservation> nearby, GroupView group, RuleSnapshot rules) {
		if (incoming == null || source == null || sourceProfile == null || nearby == null || group == null
				|| rules == null) {
			return List.of();
		}
		return alertRouter.relay(incoming, source, sourceProfile, position, now, nearby, group, rules);
	}

	public GroupView resolveGroup(Mob self, EntityRef selfRef, ResolvedProfile selfProfile, Vec3 selfPos,
			List<EntityObservation> nearby, RuleSnapshot rules, long now, SmartMobsConfig config) {
		Objects.requireNonNull(self, "self");
		Objects.requireNonNull(selfRef, "selfRef");
		Objects.requireNonNull(selfProfile, "selfProfile");
		Objects.requireNonNull(selfPos, "selfPos");
		Objects.requireNonNull(nearby, "nearby");
		Objects.requireNonNull(rules, "rules");
		Objects.requireNonNull(config, "config");

		GroupView packView = resolvePackGroup(self, selfRef, selfProfile, selfPos, nearby, config, now);
		if (packView != null) {
			return packView;
		}
		if (!config.masterEnabled() || !config.leadersEnabled() || rules.peaceful()) {
			return GroupView.ungrouped();
		}
		if (selfProfile.tamed() || selfProfile.neutral() || selfProfile.has(MobCapability.BOSS)
				|| selfProfile.base().category() != MobCategory.MONSTER) {
			return GroupView.ungrouped();
		}

		List<LeaderCandidate> local = localLeaderCandidates(selfPos, MAX_LOCAL_RADIUS, now);
		if (local.isEmpty()) {
			return GroupView.ungrouped();
		}
		local.sort(Comparator
				.comparingDouble((LeaderCandidate candidate) -> selfPos.distanceSquared(candidate.position()))
				.thenComparing(candidate -> candidate.leader().id())
				.thenComparingInt(candidate -> candidate.leader().kind().ordinal()));

		LeaderCandidate chosenLeader = null;
		LeaderCluster cluster = null;
		Vec3 leaderPos = null;
		for (LeaderCandidate candidate : local) {
			LeaderCluster candidateCluster = clusterForLeader(candidate, now);
			double assignmentRadius = candidateCluster.organization().sharedKnowledgeRadius();
			if (selfPos.distanceSquared(candidate.position()) <= assignmentRadius * assignmentRadius) {
				chosenLeader = candidate;
				cluster = candidateCluster;
				leaderPos = candidate.position();
				break;
			}
		}
		if (chosenLeader == null || cluster == null) {
			return GroupView.ungrouped();
		}
		EntityRef leaderRef = chosenLeader.leader();
		OrganizationProfile organization = cluster.organization();
		double commandRadiusSq = organization.commandRadius() * organization.commandRadius();
		String selfSpecies = selfProfile.base().id();

		Set<EntityRef> members = new LinkedHashSet<>();
		Set<EntityRef> sameTypeAllies = new LinkedHashSet<>();
		for (EntityObservation obs : nearby) {
			if (obs == null) {
				continue;
			}
			EntityRef ref = obs.entity();
			if (ref.id().equals(selfRef.id()) || ref.id().equals(leaderRef.id())) {
				continue;
			}
			ResolvedProfile p = obs.profile();
			if (!isEligibleMonster(p)) {
				continue;
			}
			if (p.base().id().equals(selfSpecies) && sameTypeAllies.size() < MAX_ALLIES) {
				sameTypeAllies.add(ref);
			}
		}
		// Command membership is independent of the sensory nearby radius: query the same
		// level within the organization's command radius (bounded and sorted by distance).
		List<EntityObservation> commandCandidates = queryNearbyObservations(leaderPos,
				organization.commandRadius(), MAX_QUERY_CANDIDATES, this::isEligibleMonster);
		for (EntityObservation obs : commandCandidates) {
			EntityRef ref = obs.entity();
			if (ref.id().equals(selfRef.id()) || ref.id().equals(leaderRef.id())) {
				continue;
			}
			if (obs.position().distanceSquared(leaderPos) <= commandRadiusSq && members.size() < MAX_MEMBERS) {
				members.add(ref);
			}
		}

		Optional<GroupDirective> directive = resolveDirective(cluster, now);
		// Leaders command followers; their own posture behavior drives their movement.
		if (leaderRef.equals(selfRef)) {
			directive = Optional.empty();
		}
		long lastDirectiveTick = directive.map(GroupDirective::issuedAtTick).orElse(0L);
		return new GroupView(Optional.of(leaderRef), List.copyOf(members), List.copyOf(sameTypeAllies),
				cluster.tier(), directive, lastDirectiveTick);
	}

	private List<LeaderCandidate> localLeaderCandidates(Vec3 center, double radius, long now) {
		List<LeaderIndex.Entry> entries = index.near(center, radius);
		if (entries.isEmpty()) {
			return List.of();
		}
		List<LeaderCandidate> candidates = new ArrayList<>(entries.size());
		for (LeaderIndex.Entry entry : entries) {
			Entity live = resolver.apply(entry.leader().id());
			if (!(live instanceof LivingEntity living) || !living.isAlive() || living.isRemoved()) {
				if (index.remove(entry.leader().id())) {
					spawnNeedCache.invalidateAll();
				}
				clusterCache.remove(entry.leader().id());
				continue;
			}
			ResolvedProfile profile = EntityAdapter.profileOf(living);
			if (!isStructuralLeader(living, profile)) {
				if (index.remove(entry.leader().id())) {
					spawnNeedCache.invalidateAll();
				}
				clusterCache.remove(entry.leader().id());
				continue;
			}
			Vec3 position = EntityAdapter.toVec3(living);
			if (entry.position().distanceSquared(position) > 1.0e-9) {
				index.updatePosition(entry.leader(), position, now);
			}
			EntityRef ref = EntityAdapter.refOf(living);
			candidates.add(new LeaderCandidate(ref, levelKey, position));
		}
		return candidates;
	}

	private LeaderCluster clusterForLeader(LeaderCandidate seed, long now) {
		CachedCluster cached = clusterCache.get(seed.leader().id());
		if (cached != null && cached.isValid(now, index)) {
			return cached.cluster();
		}
		Map<EntityRef, Vec3> localPositions = new HashMap<>();
		List<LeaderCandidate> local = localLeaderCandidates(seed.position(), MAX_LOCAL_RADIUS, now);
		for (LeaderCandidate candidate : local) {
			localPositions.put(candidate.leader(), candidate.position());
		}
		localPositions.putIfAbsent(seed.leader(), seed.position());
		List<EntityRef> members = LeaderClusterPolicy.clusterMembers(seed.leader(), localPositions);
		Optional<LeaderCluster> clusterOpt = GroupCoordinator.clusterForLevel(levelKey, members);
		if (clusterOpt.isEmpty()) {
			return LeaderCluster.of(levelKey, List.of(seed.leader()));
		}
		LeaderCluster cluster = clusterOpt.get();
		Map<EntityRef, Vec3> snapshot = new HashMap<>();
		for (EntityRef member : cluster.leaders()) {
			Vec3 pos = localPositions.get(member);
			if (pos != null) {
				snapshot.put(member, pos);
			}
		}
		if (clusterCache.size() >= MAX_CLUSTER_CACHE_ENTRIES && !clusterCache.containsKey(seed.leader().id())) {
			pruneClusterCache(now);
			if (clusterCache.size() >= MAX_CLUSTER_CACHE_ENTRIES) {
				UUID oldest = null;
				long oldestTick = Long.MAX_VALUE;
				for (Map.Entry<UUID, CachedCluster> entry : clusterCache.entrySet()) {
					if (entry.getValue().computedTick() < oldestTick) {
						oldestTick = entry.getValue().computedTick();
						oldest = entry.getKey();
					}
				}
				if (oldest != null) {
					clusterCache.remove(oldest);
				}
			}
		}
		clusterCache.put(seed.leader().id(),
				new CachedCluster(cluster, snapshot, now, index.structuralVersion()));
		return cluster;
	}

	private void pruneClusterCache(long now) {
		clusterCache.entrySet().removeIf(entry -> !entry.getValue().isValid(now, index));
	}

	private GroupView resolvePackGroup(Mob self, EntityRef selfRef, ResolvedProfile selfProfile, Vec3 selfPos,
			List<EntityObservation> nearby, SmartMobsConfig config, long now) {
		if (selfProfile.baby() || !PackAlphaPolicy.isWildPackHunter(selfProfile)) {
			return null;
		}
		double health = EntityAdapter.healthFraction(self);
		PackCandidate anchor = new PackCandidate(selfRef, selfProfile, selfPos, health, levelKey);
		String speciesId = selfProfile.base().id();
		List<EntityObservation> packNearby = queryNearbyObservations(selfPos, PackAlphaPolicy.PACK_RADIUS,
				MAX_PACK_CANDIDATES, profile -> profile.base().id().equals(speciesId)
						&& PackAlphaPolicy.isWildPackHunter(profile) && !profile.baby());
		List<PackCandidate> candidates = new ArrayList<>(packNearby.size() + 1);
		candidates.add(anchor);
		for (EntityObservation obs : packNearby) {
			if (obs == null || obs.entity().id().equals(selfRef.id())) {
				continue;
			}
			candidates.add(PackCandidate.fromObservation(obs, levelKey));
		}
		Optional<PackGroup> pack = packCoordinator.refresh(anchor, candidates, PackAlphaPolicy.PACK_RADIUS);
		if (pack.isEmpty() || pack.get().size() < 2) {
			return null;
		}
		return pack.get().toGroupView();
	}

	/**
	 * Bounded same-level nearby query independent of the sensory nearby radius. Used for
	 * command membership and wild pack candidates so larger organization/pack radii work
	 * under LOW/BALANCED/HIGH performance profiles.
	 */
	private List<EntityObservation> queryNearbyObservations(Vec3 center, double radius, int limit,
			java.util.function.Predicate<ResolvedProfile> filter) {
		if (center == null || !(radius > 0.0) || !Double.isFinite(radius) || limit <= 0) {
			return List.of();
		}
		double radiusSq = radius * radius;
		AABB area = new AABB(center.x() - radius, center.y() - radius, center.z() - radius,
				center.x() + radius, center.y() + radius, center.z() + radius);
		List<EntityObservation> found = new ArrayList<>();
		for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, area,
				e -> e != null && e.isAlive() && !e.isRemoved()
						&& !(e instanceof Player player && player.isSpectator()))) {
			ResolvedProfile profile = EntityAdapter.profileOf(living);
			if (ProtectionPolicy.isUnknownFallback(profile) || profile.tamed()
					|| profile.has(MobCapability.BOSS) || !filter.test(profile)) {
				continue;
			}
			Vec3 pos = EntityAdapter.toVec3(living);
			if (center.distanceSquared(pos) > radiusSq) {
				continue;
			}
			found.add(new EntityObservation(EntityAdapter.refOf(living), pos, profile,
					EntityAdapter.healthFraction(living)));
		}
		found.sort(Comparator
				.comparingDouble((EntityObservation o) -> center.distanceSquared(o.position()))
				.thenComparing(o -> o.entity().id()));
		if (found.size() > limit) {
			return new ArrayList<>(found.subList(0, limit));
		}
		return found;
	}

	private Optional<GroupDirective> resolveDirective(LeaderCluster cluster, long now) {
		List<GroupDirective> active = new ArrayList<>();
		Set<UUID> clusterIds = new HashSet<>();
		for (EntityRef leader : cluster.leaders()) {
			clusterIds.add(leader.id());
			GroupDirective directive = directivesByIssuer.get(leader.id());
			if (directive == null) {
				continue;
			}
			if (now < directive.issuedAtTick() || now - directive.issuedAtTick() > DIRECTIVE_TTL_TICKS
					|| (directive.target() != null && isRecentlyDead(directive.target().id(), now))) {
				directivesByIssuer.remove(leader.id());
				continue;
			}
			active.add(directive);
		}
		if (active.isEmpty()) {
			return Optional.empty();
		}
		return DirectiveResolver.resolveAll(active);
	}

	public void updateDirective(Mob leader, EntityRef leaderRef, ResolvedProfile profile, SenseSnapshot senses,
			GroupView group, RuleSnapshot rules, long now, SmartMobsConfig config) {
		if (!config.masterEnabled() || !config.leadersEnabled() || rules.peaceful() || senses == null
				|| group == null) {
			return;
		}
		if (group.organizationTier() < OrganizationProfile.MIN_TIER || group.leader().isEmpty()
				|| !group.leader().get().equals(leaderRef)) {
			return;
		}
		if (!detector.canLead(leaderRef, profile, rules) || !profile.has(MobCapability.LEADER_CAPABLE)
				|| !profile.has(MobCapability.OVERWORLD_HOSTILE)) {
			return;
		}
		Optional<EntityRef> target = LeaderPosturePolicy.targetRef(senses);
		if (target.isEmpty() || group.members().isEmpty()) {
			directivesByIssuer.remove(leaderRef.id());
			return;
		}
		OrganizationProfile organization = OrganizationProfile.forTier(group.organizationTier());
		DestinationCandidate cover = null;
		GroupDirective candidate;
		double health = senses.healthFraction();
		if (health <= organization.retreatHealthThreshold()) {
			DestinationCandidate escape = bestDestination(senses, DestinationKind.ESCAPE,
					DestinationKind.SAFE_POINT);
			if (escape == null) {
				directivesByIssuer.remove(leaderRef.id());
				return;
			}
			candidate = new GroupDirective(dev.zbvirus.smartmobs.core.api.DirectiveKind.RETREAT, leaderRef,
					target.get(), escape.position(), dev.zbvirus.smartmobs.core.api.Urgency.SURVIVAL, now);
		} else if (health < 0.65 && profile.has(MobCapability.COVER_APPROACH)
				&& (cover = bestDestination(senses, DestinationKind.COVER, DestinationKind.HIDE)) != null) {
			candidate = new GroupDirective(dev.zbvirus.smartmobs.core.api.DirectiveKind.SEEK_COVER, leaderRef,
					target.get(), cover.position(), dev.zbvirus.smartmobs.core.api.Urgency.TACTICAL, now);
		} else {
			candidate = new GroupDirective(dev.zbvirus.smartmobs.core.api.DirectiveKind.FOCUS_TARGET, leaderRef,
					target.get(), null, dev.zbvirus.smartmobs.core.api.Urgency.TACTICAL, now);
		}
		GroupDirective existing = directivesByIssuer.get(leaderRef.id());
		GroupDirective resolved = existing == null ? candidate : DirectiveResolver.resolve(existing, candidate);
		directivesByIssuer.put(leaderRef.id(), resolved);
	}

	private static DestinationCandidate bestDestination(SenseSnapshot senses, DestinationKind... kinds) {
		DestinationCandidate best = null;
		for (DestinationCandidate candidate : senses.destinations()) {
			if (candidate == null) {
				continue;
			}
			boolean matches = false;
			for (DestinationKind kind : kinds) {
				if (candidate.kind() == kind) {
					matches = true;
					break;
				}
			}
			if (!matches) {
				continue;
			}
			if (best == null || candidate.quality() > best.quality()) {
				best = candidate;
			}
		}
		return best;
	}

	private boolean isEligibleMonster(ResolvedProfile profile) {
		if (profile == null || !profile.alive() || profile.tamed() || profile.neutral()
				|| profile.has(MobCapability.BOSS)) {
			return false;
		}
		return profile.base().category() == MobCategory.MONSTER
				&& profile.has(MobCapability.OVERWORLD_HOSTILE);
	}

	public void clear() {
		index.clear();
		board.clearLevel(levelKey);
		board.clearActiveLevel();
		alertRouter.clear();
		packCoordinator.clear();
		spawnNeedCache.invalidateAll();
		directivesByIssuer.clear();
		knownRefs.clear();
		clusterCache.clear();
		deadAt.clear();
	}

	private record CachedCluster(LeaderCluster cluster, Map<EntityRef, Vec3> positions, long computedTick,
			long structuralVersion) {
		boolean isValid(long now, LeaderIndex index) {
			if (now < computedTick || now - computedTick > CLUSTER_CACHE_TTL_TICKS) {
				return false;
			}
			if (index.structuralVersion() != structuralVersion) {
				return false;
			}
			for (Map.Entry<EntityRef, Vec3> entry : positions.entrySet()) {
				LeaderIndex.Entry live = index.entry(entry.getKey());
				if (live == null) {
					return false;
				}
				if (live.position().distanceSquared(entry.getValue()) > CLUSTER_POSITION_TOLERANCE_SQ) {
					return false;
				}
			}
			return true;
		}
	}
}
