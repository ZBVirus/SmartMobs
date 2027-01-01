package dev.zbvirus.smartmobs.mc.leader;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

import dev.zbvirus.smartmobs.core.alert.Alert;
import dev.zbvirus.smartmobs.core.alert.AlertKind;
import dev.zbvirus.smartmobs.core.alert.AlertRouter;
import dev.zbvirus.smartmobs.core.api.DestinationCandidate;
import dev.zbvirus.smartmobs.core.api.DirectiveAuthority;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.FlankWhy;
import dev.zbvirus.smartmobs.core.api.GroupAuthority;
import dev.zbvirus.smartmobs.core.api.GroupDirective;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.GroupWhy;
import dev.zbvirus.smartmobs.core.api.LeaderWhy;
import dev.zbvirus.smartmobs.core.api.MemoryView;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.OrganizationProfile;
import dev.zbvirus.smartmobs.core.api.PackAuthority;
import dev.zbvirus.smartmobs.core.api.PackTargetAuthority;
import dev.zbvirus.smartmobs.core.api.PackWhy;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.SenseSnapshot;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.explain.DirectiveChangeKind;
import dev.zbvirus.smartmobs.core.explain.DirectiveRationale;
import dev.zbvirus.smartmobs.core.explain.FlankReason;
import dev.zbvirus.smartmobs.core.explain.LeaderAssignmentReason;
import dev.zbvirus.smartmobs.core.group.DirectivePlan;
import dev.zbvirus.smartmobs.core.group.DirectivePlanPolicy;
import dev.zbvirus.smartmobs.core.group.FlankSlotPolicy;
import dev.zbvirus.smartmobs.core.group.GroupCoordinator;
import dev.zbvirus.smartmobs.core.group.LeaderAssignmentPolicy;
import dev.zbvirus.smartmobs.core.group.LeaderCandidate;
import dev.zbvirus.smartmobs.core.group.LeaderCluster;
import dev.zbvirus.smartmobs.core.group.RosterPolicy;
import dev.zbvirus.smartmobs.core.leader.LeaderKnowledgePolicy;
import dev.zbvirus.smartmobs.core.leader.LeaderPosturePolicy;
import dev.zbvirus.smartmobs.core.memory.DefaultKnowledgeBoard;
import dev.zbvirus.smartmobs.core.pack.PackAlphaPolicy;
import dev.zbvirus.smartmobs.core.pack.PackCandidate;
import dev.zbvirus.smartmobs.core.pack.PackGroup;
import dev.zbvirus.smartmobs.core.pack.PackRefreshTrigger;
import dev.zbvirus.smartmobs.core.pack.PackStabilityPolicy;
import dev.zbvirus.smartmobs.core.pack.PackStateStore;
import dev.zbvirus.smartmobs.core.pack.PackTargetIncumbentPolicy;
import dev.zbvirus.smartmobs.core.pack.PackTargetPolicy;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import dev.zbvirus.smartmobs.mc.debug.ServerDebugManager;
import dev.zbvirus.smartmobs.mc.entity.EntityAdapter;
import dev.zbvirus.smartmobs.mc.sensors.WorldSafety;
import dev.zbvirus.smartmobs.runtime.DeadTargetPolicy;
import dev.zbvirus.smartmobs.runtime.LeaderClusterPolicy;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/**
 * Per-level leader coordination: leader index, local clustering/tiering, shared knowledge
 * board, pack cache, leader-scoped assignment, command rosters, flank slots, directive
 * plans, and alert routing.
 */
public final class LeaderSystem {
	public static final double BASE_CLUSTER_RADIUS = 32.0;
	/** Legacy constant retained for compatibility; directive leases use the policy value. */
	public static final long DIRECTIVE_TTL_TICKS = 80L;
	/** Maximum local linking/assignment window (tier 4 shared radius). */
	public static final double MAX_LOCAL_RADIUS = OrganizationProfile.forTier(OrganizationProfile.MAX_TIER)
			.sharedKnowledgeRadius();
	public static final int MAX_LEADERS = LeaderIndex.MAX_LEADERS;
	private static final int MAX_MEMBERS = RosterPolicy.ROSTER_MAX_MEMBERS;
	private static final int MAX_ALLIES = 12;
	private static final int CLUSTER_CACHE_TTL_TICKS = 20;
	private static final int MAX_CLUSTER_CACHE_ENTRIES = 256;
	private static final double CLUSTER_POSITION_TOLERANCE_SQ = 4.0;
	private static final int MAX_DEAD_ENTRIES = 1024;
	private static final int MAX_MEMBER_STATE_ENTRIES = 1024;
	private static final int MAX_LEADER_STATE_ENTRIES = 1024;
	/** Bounded retention for unloaded member/leader group state after lazy grace. */
	private static final int UNLOAD_STATE_TTL_TICKS = Math.max(
			LeaderAssignmentPolicy.LEADER_LOSS_GRACE_TICKS, RosterPolicy.ROSTER_LEAVE_GRACE_TICKS);
	private static final int MAX_QUERY_CANDIDATES = 48;
	private static final int MAX_PACK_CANDIDATES = 32;
	private static final int MAX_PENDING_PACK_PROPOSALS =
			PackTargetIncumbentPolicy.MAX_PACK_TARGET_PROPOSALS * 2;

	/** Cleanup reason distinguishing lazy unload grace from hard clears. */
	public enum CleanupReason {
		UNLOAD,
		DEAD,
		PROTECTED,
		RUNTIME_CLEAR
	}

	/** Coordination lane kind resolved for one entity. */
	public enum CoordinationKind {
		NONE,
		LEADER,
		PACK
	}

	/**
	 * Immutable runtime coordination result for one decision.
	 *
	 * @param group resolved group view
	 * @param why group/pack explanation snapshot
	 * @param authority group authority passed to the decision context
	 * @param flankAssigned whether the entity currently holds a flank slot
	 * @param kind whether this result is a leader group, pack, or none
	 */
	public record CoordinationResult(
			GroupView group,
			GroupWhy why,
			GroupAuthority authority,
			boolean flankAssigned,
			CoordinationKind kind) {
		public CoordinationResult {
			Objects.requireNonNull(group, "group");
			Objects.requireNonNull(why, "why");
			Objects.requireNonNull(authority, "authority");
			Objects.requireNonNull(kind, "kind");
		}

		public static CoordinationResult ungrouped(EntityRef self, long now) {
			return new CoordinationResult(GroupView.ungrouped(), GroupWhy.empty(self, now),
					GroupAuthority.none(), false, CoordinationKind.NONE);
		}

		public static CoordinationResult fromLegacyGroup(GroupView group, GroupWhy why) {
			Objects.requireNonNull(group, "group");
			return new CoordinationResult(group, why == null ? GroupWhy.empty(group.leader()
					.orElse(new EntityRef(new UUID(0L, 0L), EntityKind.OTHER)), 0L) : why,
					GroupAuthority.none(), false, group.leader().isPresent()
							? CoordinationKind.LEADER : CoordinationKind.NONE);
		}

		public GroupView groupView() {
			return group;
		}

		public GroupWhy groupWhy() {
			return why;
		}

		public GroupAuthority groupAuthority() {
			return authority;
		}

		public boolean hasFlankSlot() {
			return flankAssigned;
		}

		public boolean selfIsLeader() {
			return why.leader().map(LeaderWhy::selfLeader).orElse(false);
		}
	}

	private record MemberState(
			EntityRef self,
			LeaderAssignmentPolicy.Incumbent incumbent,
			LeaderAssignmentReason reason,
			long updatedTick) {
	}

	private record FlankStatus(int slot, int maxSlots, FlankReason reason, long sinceTick) {
	}

	private record PackProposalKey(UUID observer, UUID target) {
	}

	/** Per-plan termination metadata retained after a directive plan ends. */
	public record DirectiveEnd(
			DirectiveChangeKind kind,
			DirectiveRationale rationale,
			long endedEpoch,
			long endedTick) {
		public DirectiveEnd {
			Objects.requireNonNull(kind, "kind");
			Objects.requireNonNull(rationale, "rationale");
			if (endedEpoch < 0) {
				throw new IllegalArgumentException("endedEpoch must be non-negative");
			}
			if (endedTick < 0) {
				throw new IllegalArgumentException("endedTick must be non-negative");
			}
		}
	}

	/** Package-visible target probe used by the testable directive target classifier. */
	record DirectiveTargetProbe(boolean loaded, boolean hardInvalid) {
	}

	private static final class LeaderGroupState {
		private EntityRef leader;
		private int tier = 1;
		private long createdTick;
		private long lastTouchedTick;
		private boolean rosterInitialized;
		private long rosterRefreshedTick = -1L;
		private long rosterStructuralVersion = -1L;
		private boolean rosterDirty = true;
		private List<RosterPolicy.RosterMember> roster = List.of();
		private List<FlankSlotPolicy.FlankSlot> flankSlots = List.of();
		private Map<UUID, FlankStatus> flankStatus = new HashMap<>();
		private DirectivePlan plan;
		private DirectiveChangeKind lastDirectiveChangeKind;
		private DirectiveRationale lastDirectiveRationale;
		private long lastDirectiveChangeTick = -1L;

		private LeaderGroupState(EntityRef leader, int tier, long now) {
			this.leader = leader;
			this.tier = tier < 1 ? 1 : tier;
			this.createdTick = Math.max(0L, now);
			this.lastTouchedTick = this.createdTick;
		}
	}

	private final ServerLevel level;
	private final String levelKey;
	private final Function<UUID, Entity> resolver;
	private final Consumer<UUID> tombstoneEvictionPurge;
	private SmartMobsConfig config;
	private final McLeaderDetector detector;
	private final LeaderIndex index = new LeaderIndex();
	private final DefaultKnowledgeBoard board;
	private final AlertRouter alertRouter = new AlertRouter();
	private final PackStateStore packStateStore = new PackStateStore();
	private final SpawnNeedCache spawnNeedCache = new SpawnNeedCache();
	private final Map<UUID, MemberState> memberStates = new HashMap<>();
	private final Map<UUID, LeaderGroupState> leaderStates = new HashMap<>();
	private final Map<UUID, EntityRef> knownRefs = new HashMap<>();
	private final Map<UUID, CachedCluster> clusterCache = new HashMap<>();
	private final Map<UUID, Long> deadAt = new HashMap<>();
	private final Map<UUID, Long> hardClearedAt = new HashMap<>();
	private final Map<UUID, DirectiveEnd> directiveEnds = new HashMap<>();
	private final Map<UUID, Long> memberUnloadedAt = new HashMap<>();
	private final Map<UUID, Long> leaderUnloadedAt = new HashMap<>();
	private final Map<Long, LinkedHashMap<PackProposalKey, Boolean>> pendingPackProposals = new LinkedHashMap<>();
	private long lastStatePruneTick = -1L;
	private long lastPackPruneTick = -1L;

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

	/** Level-key constructor used by headless state tests; no world queries are available. */
	public LeaderSystem(String levelKey, Function<UUID, Entity> resolver, SmartMobsConfig config) {
		if (levelKey == null || levelKey.isBlank()) {
			throw new IllegalArgumentException("levelKey must not be blank");
		}
		this.level = null;
		this.resolver = resolver == null ? id -> null : resolver;
		this.tombstoneEvictionPurge = null;
		this.config = config == null ? SmartMobsConfig.defaults() : config;
		this.levelKey = levelKey;
		this.detector = new McLeaderDetector(this.resolver);
		this.board = new DefaultKnowledgeBoard(this.config);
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

	public PackStateStore packStateStore() {
		return packStateStore;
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
		memberUnloadedAt.remove(ref.id());
		leaderUnloadedAt.remove(ref.id());
		if (isStructuralLeader(entity, profile)) {
			confirmStructuralLeader(ref);
			boolean added = putLeader(ref, EntityAdapter.toVec3(entity), now);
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
			confirmStructuralLeader(ref);
			leaderUnloadedAt.remove(ref.id());
			putLeader(ref, EntityAdapter.toVec3(entity), now);
			ServerDebugManager.get().reportLeader(entity);
		}
	}

	private boolean putLeader(EntityRef ref, Vec3 position, long now) {
		if (!index.contains(ref.id()) && index.size() >= MAX_LEADERS) {
			return false;
		}
		return index.put(ref, position, now);
	}

	public void refreshLeader(Mob mob, EntityRef ref, ResolvedProfile profile, long now) {
		knownRefs.put(ref.id(), ref);
		memberUnloadedAt.remove(ref.id());
		if (isStructuralLeader(mob, profile)) {
			confirmStructuralLeader(ref);
			leaderUnloadedAt.remove(ref.id());
			boolean added = putLeader(ref, EntityAdapter.toVec3(mob), now);
			if (added) {
				spawnNeedCache.invalidateAll();
			}
			ServerDebugManager.get().reportLeader(mob);
		} else {
			boolean wasLeader = index.remove(ref);
			if (wasLeader) {
				spawnNeedCache.invalidateAll();
			}
			LeaderGroupState removedState = leaderStates.remove(ref.id());
			boolean hadState = removedState != null;
			leaderUnloadedAt.remove(ref.id());
			if (removedState != null && removedState.plan != null) {
				clearDirectiveTargetReference(removedState, now, DirectiveChangeKind.CLEARED,
						DirectiveRationale.LEADER_INELIGIBLE);
			}
			if (wasLeader || hadState) {
				clusterCache.remove(ref.id());
				hardClearedAt.put(ref.id(), Math.max(0L, now));
				pruneHardCleared();
				memberStates.remove(ref.id());
				memberUnloadedAt.remove(ref.id());
				hardClearMembersAssignedTo(ref.id());
				removeMemberFromRosters(ref, now);
			}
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

	private boolean isStructuralLeaderRef(EntityRef ref) {
		if (ref == null) {
			return false;
		}
		if (index.contains(ref.id())) {
			return true;
		}
		Entity live = resolver.apply(ref.id());
		if (live instanceof LivingEntity living) {
			return isStructuralLeader(living, EntityAdapter.profileOf(living));
		}
		return false;
	}

	public void cleanup(UUID id, boolean invalidateBoardTarget) {
		cleanup(id, CleanupReason.DEAD, invalidateBoardTarget);
	}

	/**
	 * Cleans up per-entity group state. Unload keeps roster/pack membership for lazy grace;
	 * death, protected, and runtime-clear paths hard-clear assignment, roster, flank, and
	 * directive state.
	 */
	public void cleanup(UUID id, CleanupReason reason, boolean invalidateBoardTarget) {
		cleanup(id, reason, invalidateBoardTarget, level != null ? level.getGameTime() : 0L);
	}

	/** Explicit-tick cleanup overload for lifecycle events and headless state tests. */
	void cleanup(UUID id, CleanupReason reason, boolean invalidateBoardTarget, long now) {
		if (id == null) {
			return;
		}
		CleanupReason effective = reason == null ? CleanupReason.DEAD : reason;
		EntityRef ref = resolveKnownRef(id);
		long safeNow = Math.max(0L, now);
		now = safeNow;
		if (effective == CleanupReason.UNLOAD) {
			knownRefs.remove(id);
			boolean removedLeader = index.remove(id);
			if (removedLeader) {
				spawnNeedCache.invalidateAll();
			}
			clusterCache.remove(id);
			if (memberStates.containsKey(id)) {
				memberUnloadedAt.put(id, Math.max(0L, now));
			}
			if (leaderStates.containsKey(id)) {
				leaderUnloadedAt.put(id, Math.max(0L, now));
			}
			if (ref != null) {
				packStateStore.recordUnload(ref, now);
			}
			// Retain member assignment, roster membership, directive plan, and pack cache so
			// the next lazy refresh applies unload/roster grace instead of a hard clear.
			if (ref != null && invalidateBoardTarget) {
				board.invalidateTarget(ref);
			}
			return;
		}
		hardClearedAt.remove(id);
		hardClearedAt.put(id, now);
		pruneHardCleared();
		knownRefs.remove(id);
		memberUnloadedAt.remove(id);
		leaderUnloadedAt.remove(id);
		boolean removedLeader = index.remove(id);
		if (removedLeader) {
			spawnNeedCache.invalidateAll();
		}
		clusterCache.remove(id);
		memberStates.remove(id);
		LeaderGroupState removedState = leaderStates.remove(id);
		if (removedState != null) {
			if (removedState.plan != null) {
				clearDirectiveTargetReference(removedState, now, DirectiveChangeKind.CLEARED,
						DirectiveRationale.LEADER_INELIGIBLE);
			}
			hardClearMembersAssignedTo(id);
		}
		if (ref != null) {
			removeMemberFromRosters(ref, now);
			packStateStore.removeMember(ref, now);
			if (invalidateBoardTarget) {
				board.invalidateTarget(ref);
			}
		}
	}

	/** Resolves a known entity reference, including pack-only members not yet in knownRefs. */
	private EntityRef resolveKnownRef(UUID id) {
		if (id == null) {
			return null;
		}
		EntityRef ref = knownRefs.get(id);
		if (ref != null) {
			return ref;
		}
		MemberState memberState = memberStates.get(id);
		if (memberState != null) {
			return memberState.self();
		}
		LeaderGroupState leaderState = leaderStates.get(id);
		if (leaderState != null) {
			return leaderState.leader;
		}
		for (PackStabilityPolicy.PackIncumbent incumbent : packStateStore.snapshots()) {
			if (incumbent.alpha().id().equals(id)) {
				return incumbent.alpha();
			}
			for (EntityRef follower : incumbent.followers()) {
				if (follower.id().equals(id)) {
					return follower;
				}
			}
		}
		return null;
	}

	private void hardClearMembersAssignedTo(UUID leaderId) {
		if (leaderId == null) {
			return;
		}
		memberStates.entrySet().removeIf(entry -> entry.getValue().incumbent().leader().id()
				.equals(leaderId));
	}

	private void pruneHardCleared() {
		while (hardClearedAt.size() > MAX_DEAD_ENTRIES) {
			UUID oldest = null;
			long oldestTick = Long.MAX_VALUE;
			for (Map.Entry<UUID, Long> entry : hardClearedAt.entrySet()) {
				long tick = entry.getValue();
				if (tick < oldestTick || (tick == oldestTick
						&& (oldest == null || entry.getKey().compareTo(oldest) < 0))) {
					oldestTick = tick;
					oldest = entry.getKey();
				}
			}
			if (oldest == null) {
				break;
			}
			hardClearedAt.remove(oldest);
		}
	}

	/** Clears a hard-clear marker once a leader is re-confirmed as a valid structural leader. */
	void confirmStructuralLeader(EntityRef ref) {
		if (ref != null) {
			hardClearedAt.remove(ref.id());
		}
	}

	private void putMemberState(MemberState state) {
		UUID id = state.self().id();
		if (!memberStates.containsKey(id) && memberStates.size() >= MAX_MEMBER_STATE_ENTRIES) {
			evictOldestMemberState();
		}
		memberStates.put(id, state);
	}

	private void evictOldestMemberState() {
		UUID oldest = null;
		long oldestTick = Long.MAX_VALUE;
		for (Map.Entry<UUID, MemberState> entry : memberStates.entrySet()) {
			long tick = entry.getValue().updatedTick();
			if (tick < oldestTick || (tick == oldestTick
					&& (oldest == null || entry.getKey().compareTo(oldest) < 0))) {
				oldestTick = tick;
				oldest = entry.getKey();
			}
		}
		if (oldest != null) {
			memberStates.remove(oldest);
			memberUnloadedAt.remove(oldest);
		}
	}

	private void evictOldestLeaderState() {
		UUID oldest = null;
		long oldestTick = Long.MAX_VALUE;
		for (Map.Entry<UUID, LeaderGroupState> entry : leaderStates.entrySet()) {
			long tick = entry.getValue().lastTouchedTick;
			if (tick < oldestTick || (tick == oldestTick
					&& (oldest == null || entry.getKey().compareTo(oldest) < 0))) {
				oldestTick = tick;
				oldest = entry.getKey();
			}
		}
		if (oldest != null) {
			LeaderGroupState removed = leaderStates.remove(oldest);
			leaderUnloadedAt.remove(oldest);
			clusterCache.remove(oldest);
			if (removed != null && removed.plan != null) {
				clearDirectiveTargetReference(removed, 0L, DirectiveChangeKind.CLEARED,
						DirectiveRationale.LEADER_INELIGIBLE);
			}
		}
	}

	private void maybePruneTransientStates(long now) {
		if (now < 0) {
			return;
		}
		if (lastStatePruneTick >= 0 && now >= lastStatePruneTick
				&& now - lastStatePruneTick < RosterPolicy.ROSTER_REFRESH_TICKS) {
			return;
		}
		pruneTransientStates(now);
		lastStatePruneTick = now;
	}

	/**
	 * Expires unloaded member/leader group state after the bounded assignment/roster grace
	 * and enforces deterministic oldest-eviction caps. Exposed for headless state tests.
	 */
	void pruneTransientStates(long now) {
		if (now < 0) {
			return;
		}
		List<UUID> expiredMembers = new ArrayList<>();
		for (Map.Entry<UUID, Long> entry : memberUnloadedAt.entrySet()) {
			Long since = entry.getValue();
			if (since == null || (now >= since && now - since >= UNLOAD_STATE_TTL_TICKS)) {
				expiredMembers.add(entry.getKey());
			}
		}
		for (UUID id : expiredMembers) {
			MemberState removed = memberStates.remove(id);
			memberUnloadedAt.remove(id);
			EntityRef ref = removed == null ? null : removed.self();
			if (ref == null) {
				ref = resolveKnownRef(id);
			}
			if (ref != null) {
				removeMemberFromRosters(ref, now);
			}
		}
		List<UUID> expiredLeaders = new ArrayList<>();
		for (Map.Entry<UUID, Long> entry : leaderUnloadedAt.entrySet()) {
			Long since = entry.getValue();
			if (since == null || (now >= since && now - since >= UNLOAD_STATE_TTL_TICKS)) {
				expiredLeaders.add(entry.getKey());
			}
		}
		for (UUID id : expiredLeaders) {
			LeaderGroupState removed = leaderStates.remove(id);
			leaderUnloadedAt.remove(id);
			clusterCache.remove(id);
			if (removed != null && removed.plan != null) {
				clearDirectiveTargetReference(removed, now, DirectiveChangeKind.CLEARED,
						DirectiveRationale.LEADER_INELIGIBLE);
			}
		}
		while (memberStates.size() > MAX_MEMBER_STATE_ENTRIES) {
			evictOldestMemberState();
		}
		while (leaderStates.size() > MAX_LEADER_STATE_ENTRIES) {
			evictOldestLeaderState();
		}
	}

	int memberStateCount() {
		return memberStates.size();
	}

	int leaderStateCount() {
		return leaderStates.size();
	}

	int hardClearedCount() {
		return hardClearedAt.size();
	}

	/** Removes a member from every leader roster and releases any flank slot it held. */
	private void removeMemberFromRosters(EntityRef member, long now) {
		if (member == null) {
			return;
		}
		for (LeaderGroupState state : leaderStates.values()) {
			removeMemberFromLeaderRosterState(state, member, now);
		}
	}

	/** Removes a member from one leader's roster/flank state and prunes off-roster status. */
	private void removeMemberFromLeaderRoster(EntityRef leader, EntityRef member, long now) {
		if (leader == null || member == null) {
			return;
		}
		LeaderGroupState state = leaderStates.get(leader.id());
		if (state != null) {
			removeMemberFromLeaderRosterState(state, member, now);
		}
	}

	private void removeMemberFromLeaderRosterState(LeaderGroupState state, EntityRef member, long now) {
		boolean present = false;
		for (RosterPolicy.RosterMember entry : state.roster) {
			if (entry.member().id().equals(member.id())) {
				present = true;
				break;
			}
		}
		if (present) {
			List<RosterPolicy.RosterMember> next = new ArrayList<>(state.roster.size());
			for (RosterPolicy.RosterMember entry : state.roster) {
				if (!entry.member().id().equals(member.id())) {
					next.add(entry);
				}
			}
			state.roster = List.copyOf(next);
			state.rosterDirty = true;
		}
		state.flankSlots = FlankSlotPolicy.release(state.flankSlots, member);
		state.flankStatus.remove(member.id());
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
		clearDirectivesTargeting(ref.id(), now, DirectiveChangeKind.CLEARED,
				DirectiveRationale.TARGET_LOST);
	}

	private void clearDirectivesTargeting(UUID targetId, long now, DirectiveChangeKind kind,
			DirectiveRationale rationale) {
		if (targetId == null) {
			return;
		}
		for (LeaderGroupState state : leaderStates.values()) {
			if (state.plan != null && state.plan.directive().target() != null
					&& state.plan.directive().target().id().equals(targetId)) {
				clearDirectiveTargetReference(state, now, kind, rationale);
			}
		}
	}

	private void clearDirectiveTargetReference(LeaderGroupState state, long now,
			DirectiveChangeKind kind, DirectiveRationale rationale) {
		DirectivePlan previous = state.plan;
		state.plan = null;
		state.lastDirectiveChangeKind = kind;
		state.lastDirectiveRationale = rationale;
		state.lastDirectiveChangeTick = now;
		if (previous != null) {
			recordDirectiveEnd(state.leader, previous.epoch(), kind, rationale, now);
		}
	}

	private void recordDirectiveEnd(EntityRef leader, long endedEpoch, DirectiveChangeKind kind,
			DirectiveRationale rationale, long endedTick) {
		if (leader == null || kind == null || rationale == null || endedTick < 0) {
			return;
		}
		DirectiveEnd end = new DirectiveEnd(kind, rationale, Math.max(0L, endedEpoch), endedTick);
		if (directiveEnds.size() >= MAX_DEAD_ENTRIES && !directiveEnds.containsKey(leader.id())) {
			UUID oldest = null;
			long oldestTick = Long.MAX_VALUE;
			for (Map.Entry<UUID, DirectiveEnd> entry : directiveEnds.entrySet()) {
				if (entry.getValue().endedTick() < oldestTick) {
					oldestTick = entry.getValue().endedTick();
					oldest = entry.getKey();
				}
			}
			if (oldest != null) {
				directiveEnds.remove(oldest);
			}
		}
		directiveEnds.put(leader.id(), end);
	}

	/** Returns the most recent terminated directive plan metadata for a leader, when any. */
	public Optional<DirectiveEnd> directiveEnd(EntityRef leader) {
		if (leader == null) {
			return Optional.empty();
		}
		return Optional.ofNullable(directiveEnds.get(leader.id()));
	}

	/** Purges a tombstone evicted by the bounded cap from directives and downstream state. */
	private void purgeEvictedTombstone(UUID evictedId) {
		if (evictedId == null) {
			return;
		}
		board.invalidateTarget(new EntityRef(evictedId, EntityKind.OTHER), levelKey);
		long now = level != null ? level.getGameTime() : 0L;
		clearDirectivesTargeting(evictedId, now, DirectiveChangeKind.CLEARED,
				DirectiveRationale.TARGET_LOST);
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
		boolean sameLevel = living != null && (level == null || living.level() == level);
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

	/** Legacy group-view wrapper preserving the previous entry point. */
	public GroupView resolveGroup(Mob self, EntityRef selfRef, ResolvedProfile selfProfile, Vec3 selfPos,
			List<EntityObservation> nearby, RuleSnapshot rules, long now, SmartMobsConfig config) {
		return coordinate(self, selfRef, selfProfile, selfPos, nearby, rules, now, config).group();
	}

	/**
	 * Resolves leader/pack coordination for one entity decision, including group view,
	 * explanation snapshot, authority, flank state, and lane kind.
	 */
	public CoordinationResult coordinate(Mob self, EntityRef selfRef, ResolvedProfile selfProfile, Vec3 selfPos,
			List<EntityObservation> nearby, RuleSnapshot rules, long now, SmartMobsConfig config) {
		return coordinate(self, selfRef, selfProfile, selfPos, nearby, null, rules, now, config);
	}

	/** Overload that also accepts the deciding entity's memory for pack threat proposals. */
	public CoordinationResult coordinate(Mob self, EntityRef selfRef, ResolvedProfile selfProfile, Vec3 selfPos,
			List<EntityObservation> nearby, MemoryView memory, RuleSnapshot rules, long now,
			SmartMobsConfig config) {
		Objects.requireNonNull(self, "self");
		Objects.requireNonNull(selfRef, "selfRef");
		Objects.requireNonNull(selfProfile, "selfProfile");
		Objects.requireNonNull(selfPos, "selfPos");
		Objects.requireNonNull(nearby, "nearby");
		Objects.requireNonNull(rules, "rules");
		Objects.requireNonNull(config, "config");

		memberUnloadedAt.remove(selfRef.id());
		leaderUnloadedAt.remove(selfRef.id());
		maybePruneTransientStates(now);
		CoordinationResult packResult = resolvePackGroup(self, selfRef, selfProfile, selfPos, nearby, memory,
				config, now);
		if (packResult != null) {
			return packResult;
		}
		if (!config.masterEnabled() || !config.leadersEnabled() || rules.peaceful()) {
			hardClearSelf(selfRef, now);
			return CoordinationResult.ungrouped(selfRef, now);
		}
		if (selfProfile.tamed() || selfProfile.neutral() || selfProfile.has(MobCapability.BOSS)
				|| selfProfile.base().category() != MobCategory.MONSTER) {
			hardClearSelf(selfRef, now);
			return CoordinationResult.ungrouped(selfRef, now);
		}

		boolean selfStructural = isStructuralLeader(self, selfProfile);
		List<LeaderCandidate> local = localLeaderCandidates(selfPos, MAX_LOCAL_RADIUS, now);
		List<LeaderAssignmentPolicy.Option> options = new ArrayList<>();
		Map<UUID, LeaderCluster> localClusters = new HashMap<>();
		for (LeaderCandidate candidate : local) {
			LeaderCluster candidateCluster = clusterForLeader(candidate, now);
			localClusters.put(candidate.leader().id(), candidateCluster);
			options.add(new LeaderAssignmentPolicy.Option(candidate, candidateCluster.tier(),
					candidateCluster.organization().sharedKnowledgeRadius()));
		}
		int selfTier = 1;
		if (selfStructural) {
			LeaderCluster selfCluster = localClusters.get(selfRef.id());
			if (selfCluster == null) {
				selfCluster = clusterForLeader(new LeaderCandidate(selfRef, levelKey, selfPos), now);
			}
			selfTier = selfCluster.tier();
		}
		MemberState previousState = memberStates.get(selfRef.id());
		boolean hardInvalid = false;
		if (previousState != null && !previousState.incumbent().leader().equals(selfRef)) {
			hardInvalid = isIncumbentHardInvalid(previousState.incumbent().leader(), now);
		}
		LeaderAssignmentPolicy.Decision decision = reconcileAssignment(selfRef, selfPos, selfStructural,
				selfTier, hardInvalid, now, options);
		Optional<LeaderAssignmentPolicy.Incumbent> incumbent = decision.incumbent();
		if (incumbent.isEmpty()) {
			return CoordinationResult.ungrouped(selfRef, now);
		}
		LeaderAssignmentPolicy.Incumbent assignment = incumbent.get();
		LeaderGroupState state = ensureLeaderState(assignment.leader(), assignment.tier(), now);
		setLeaderTier(state, assignment.tier(), now);
		boolean selfIsLeader = assignment.leader().equals(selfRef) && selfStructural;
		Vec3 leaderPos = selfIsLeader ? selfPos : resolveLeaderPosition(assignment.leader(), now);
		ensureRoster(state, leaderPos, now);

		EntityRef leaderRef = assignment.leader();
		boolean onRoster = !selfIsLeader
				&& RosterPolicy.receivesOrders(selfRef, leaderRef, leaderRef, state.roster);
		long rosterGraceUntil = rosterGraceUntilTick(state, selfRef, onRoster);
		DirectivePlan plan = activePlan(state, now);
		Optional<GroupDirective> visibleDirective = plan != null && !selfIsLeader && onRoster
				? Optional.of(plan.directive()) : Optional.empty();
		Optional<DirectiveAuthority> selfAuthority = visibleDirective.isPresent()
				? Optional.of(toAuthority(plan, true)) : Optional.empty();
		Optional<DirectiveAuthority> whyDirective = Optional.empty();
		if (plan != null) {
			if (selfIsLeader) {
				whyDirective = Optional.of(toAuthority(plan, false));
			} else if (onRoster) {
				whyDirective = Optional.of(toAuthority(plan, true));
			}
		}

		Set<EntityRef> members = new LinkedHashSet<>();
		for (RosterPolicy.RosterMember rosterMember : state.roster) {
			EntityRef ref = rosterMember.member();
			if (ref.id().equals(selfRef.id()) || ref.id().equals(leaderRef.id())) {
				continue;
			}
			if (isStructuralLeaderRef(ref)) {
				continue;
			}
			members.add(ref);
		}
		Set<EntityRef> sameTypeAllies = new LinkedHashSet<>();
		String selfSpecies = selfProfile.base().id();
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
			if (isStructuralLeaderRef(ref)) {
				continue;
			}
			if (p.base().id().equals(selfSpecies) && sameTypeAllies.size() < MAX_ALLIES) {
				sameTypeAllies.add(ref);
			}
		}

		long lastDirectiveTick = visibleDirective.map(GroupDirective::issuedAtTick).orElse(0L);
		GroupView view = new GroupView(Optional.of(leaderRef), List.copyOf(members),
				List.copyOf(sameTypeAllies), assignment.tier(), visibleDirective, lastDirectiveTick);

		long combinedGraceUntil = Math.max(graceUntilTick(assignment), rosterGraceUntil);
		LeaderWhy leaderWhy = new LeaderWhy(leaderRef, selfIsLeader, assignment.tier(), onRoster,
				decision.reason(), assignment.sinceTick(), combinedGraceUntil, rosterGraceUntil);
		Optional<FlankWhy> flankWhy = buildFlankWhy(state, selfRef, selfIsLeader, onRoster, assignment.tier(),
				rosterGraceUntil);
		GroupWhy why = new GroupWhy(selfRef, now, Optional.of(leaderWhy), whyDirective, flankWhy,
				Optional.empty());
		GroupAuthority authority = new GroupAuthority(selfAuthority, Optional.empty());
		boolean flankAssigned = !selfIsLeader && onRoster
				&& state.flankSlots.stream().anyMatch(slot -> slot.member().equals(selfRef));
		return new CoordinationResult(view, why, authority, flankAssigned, CoordinationKind.LEADER);
	}

	private void hardClearSelf(EntityRef selfRef, long now) {
		if (selfRef == null) {
			return;
		}
		memberStates.remove(selfRef.id());
		memberUnloadedAt.remove(selfRef.id());
		LeaderGroupState removedState = leaderStates.remove(selfRef.id());
		if (removedState != null) {
			leaderUnloadedAt.remove(selfRef.id());
			if (removedState.plan != null) {
				clearDirectiveTargetReference(removedState, now, DirectiveChangeKind.CLEARED,
						DirectiveRationale.LEADER_INELIGIBLE);
			}
			clusterCache.remove(selfRef.id());
			hardClearedAt.put(selfRef.id(), Math.max(0L, now));
			pruneHardCleared();
		}
		removeMemberFromRosters(selfRef, now);
	}

	/**
	 * Reconciles one member's leader assignment using the pure policy and stores the
	 * incumbent in LeaderSystem. Publicly exposed for headless runtime/state tests.
	 */
	public LeaderAssignmentPolicy.Decision reconcileAssignment(
			EntityRef self,
			Vec3 selfPos,
			boolean selfIsStructuralLeader,
			int selfTier,
			boolean incumbentHardInvalid,
			long now,
			Collection<LeaderAssignmentPolicy.Option> options) {
		Objects.requireNonNull(self, "self");
		Objects.requireNonNull(selfPos, "selfPos");
		Objects.requireNonNull(options, "options");
		MemberState previous = memberStates.get(self.id());
		Optional<LeaderAssignmentPolicy.Incumbent> incumbent = previous == null
				? Optional.empty() : Optional.of(previous.incumbent());
		LeaderAssignmentPolicy.Decision decision = LeaderAssignmentPolicy.reconcile(self, selfPos, levelKey,
				now, incumbent, selfIsStructuralLeader, selfTier, incumbentHardInvalid, options);
		Optional<EntityRef> previousLeader = previous == null ? Optional.empty()
				: Optional.of(previous.incumbent().leader());
		if (decision.incumbent().isPresent()) {
			LeaderAssignmentPolicy.Incumbent next = decision.incumbent().get();
			putMemberState(new MemberState(self, next, decision.reason(), now));
			memberUnloadedAt.remove(self.id());
			LeaderGroupState state = ensureLeaderState(next.leader(), next.tier(), now);
			setLeaderTier(state, next.tier(), now);
			boolean leaderChanged = previousLeader.isEmpty()
					|| !previousLeader.get().equals(next.leader());
			if (leaderChanged) {
				if (previousLeader.isPresent()) {
					EntityRef oldLeader = previousLeader.get();
					removeMemberFromLeaderRoster(oldLeader, self, now);
					LeaderGroupState oldState = leaderStates.get(oldLeader.id());
					if (oldState != null) {
						oldState.rosterDirty = true;
					}
				}
				state.rosterDirty = true;
			}
		} else {
			memberStates.remove(self.id());
			memberUnloadedAt.remove(self.id());
			if (previousLeader.isPresent()) {
				EntityRef oldLeader = previousLeader.get();
				removeMemberFromLeaderRoster(oldLeader, self, now);
				LeaderGroupState oldState = leaderStates.get(oldLeader.id());
				if (oldState != null) {
					oldState.rosterDirty = true;
				}
			}
		}
		return decision;
	}

	private LeaderGroupState ensureLeaderState(EntityRef leader, int tier, long now) {
		LeaderGroupState state = leaderStates.get(leader.id());
		if (state == null) {
			if (leaderStates.size() >= MAX_LEADER_STATE_ENTRIES) {
				evictOldestLeaderState();
			}
			state = new LeaderGroupState(leader, tier, now);
			leaderStates.put(leader.id(), state);
		} else {
			state.leader = leader;
		}
		state.lastTouchedTick = Math.max(state.lastTouchedTick, Math.max(0L, now));
		leaderUnloadedAt.remove(leader.id());
		confirmStructuralLeader(leader);
		return state;
	}

	private void setLeaderTier(LeaderGroupState state, int tier, long now) {
		if (tier < 1 || tier > OrganizationProfile.MAX_TIER || state.tier == tier) {
			return;
		}
		state.tier = tier;
		if (state.rosterInitialized || !state.roster.isEmpty()) {
			reconcileFlanks(state, now);
		}
	}

	boolean isIncumbentHardInvalid(EntityRef leader, long now) {
		if (leader == null) {
			return false;
		}
		if (isRecentlyDead(leader.id(), now)) {
			return true;
		}
		Entity entity = resolver.apply(leader.id());
		if (entity == null) {
			return hardClearedAt.containsKey(leader.id());
		}
		if (!(entity instanceof LivingEntity living)) {
			return true;
		}
		if (!living.isAlive() || living.isRemoved()
				|| (level != null && living.level() != level)) {
			return true;
		}
		ResolvedProfile profile = EntityAdapter.profileOf(living);
		if (!isStructuralLeader(living, profile)) {
			return true;
		}
		// The leader is re-confirmed as a valid loaded structural leader: clear any stale
		// hard-clear brand so followers keep their assignment instead of flip-flopping.
		confirmStructuralLeader(leader);
		return false;
	}

	private Vec3 resolveLeaderPosition(EntityRef leader, long now) {
		Entity entity = resolver.apply(leader.id());
		if (!(entity instanceof LivingEntity living) || !living.isAlive() || living.isRemoved()
				|| (level != null && living.level() != level)) {
			return null;
		}
		Vec3 pos = EntityAdapter.toVec3(living);
		LeaderIndex.Entry entry = index.entry(leader);
		if (entry == null || entry.position().distanceSquared(pos) > 1.0e-9) {
			if (index.contains(leader.id())) {
				index.updatePosition(leader, pos, now);
			}
		}
		return pos;
	}

	/**
	 * Applies one roster reconciliation for a leader and refreshes flank slots. Publicly
	 * exposed for headless runtime/state tests.
	 */
	public RosterPolicy.RosterResult reconcileRoster(
			EntityRef leader,
			Vec3 leaderPos,
			int tier,
			long now,
			Collection<RosterPolicy.MemberInput> observed) {
		Objects.requireNonNull(leader, "leader");
		Objects.requireNonNull(leaderPos, "leaderPos");
		Objects.requireNonNull(observed, "observed");
		if (tier < 1 || tier > OrganizationProfile.MAX_TIER) {
			throw new IllegalArgumentException("tier must be in [1, " + OrganizationProfile.MAX_TIER + "]");
		}
		LeaderGroupState state = ensureLeaderState(leader, tier, now);
		state.tier = tier;
		state.lastTouchedTick = Math.max(state.lastTouchedTick, Math.max(0L, now));
		OrganizationProfile organization = OrganizationProfile.forTier(tier);
		List<RosterPolicy.MemberInput> filteredObserved = new ArrayList<>(observed.size());
		for (RosterPolicy.MemberInput input : observed) {
			if (input == null) {
				throw new NullPointerException("observed must not contain null");
			}
			if (isAssignedRosterMember(leader, input.member())) {
				filteredObserved.add(input);
			}
		}
		List<RosterPolicy.RosterMember> incumbents = new ArrayList<>(state.roster.size());
		for (RosterPolicy.RosterMember entry : state.roster) {
			if (isAssignedRosterMember(leader, entry.member())) {
				incumbents.add(entry);
			}
		}
		RosterPolicy.RosterResult result = RosterPolicy.reconcile(leader, leaderPos,
				organization.commandRadius(), now, incumbents, filteredObserved);
		state.roster = result.members();
		state.rosterInitialized = true;
		state.rosterRefreshedTick = now;
		state.rosterStructuralVersion = index.structuralVersion();
		state.rosterDirty = false;
		reconcileFlanks(state, now);
		return result;
	}

	/** True only when the member's current assignment points at this leader (and is not self). */
	private boolean isAssignedRosterMember(EntityRef leader, EntityRef member) {
		if (leader == null || member == null || member.equals(leader)) {
			return false;
		}
		MemberState memberState = memberStates.get(member.id());
		return memberState != null && memberState.incumbent().leader().equals(leader);
	}

	private void ensureRoster(LeaderGroupState state, Vec3 leaderPos, long now) {
		if (level == null || leaderPos == null || state.tier < 1) {
			return;
		}
		boolean due = !state.rosterInitialized || state.rosterDirty
				|| state.rosterStructuralVersion != index.structuralVersion()
				|| now < state.rosterRefreshedTick
				|| now - state.rosterRefreshedTick >= RosterPolicy.ROSTER_REFRESH_TICKS;
		if (!due) {
			return;
		}
		OrganizationProfile organization = OrganizationProfile.forTier(state.tier);
		double queryRadius = organization.commandRadius() + RosterPolicy.ROSTER_LEAVE_HYSTERESIS_BLOCKS;
		List<EntityObservation> candidates = queryNearbyObservations(leaderPos, queryRadius,
				MAX_QUERY_CANDIDATES, this::isEligibleMonster);
		List<RosterPolicy.MemberInput> observed = new ArrayList<>(candidates.size());
		Set<UUID> observedIds = new HashSet<>();
		for (EntityObservation obs : candidates) {
			if (obs == null) {
				continue;
			}
			EntityRef ref = obs.entity();
			observedIds.add(ref.id());
			boolean structural = isStructuralLeaderRef(ref);
			if (!structural) {
				Entity live = resolver.apply(ref.id());
				if (live instanceof LivingEntity living) {
					structural = isStructuralLeader(living, obs.profile());
				}
			}
			observed.add(new RosterPolicy.MemberInput(ref, obs.position(), true, true, structural));
		}
		// Resolve existing incumbents directly even when outside the query radius, bounded to
		// the roster cap, so loaded out-of-range members are observed and leave immediately.
		int incumbentBudget = RosterPolicy.ROSTER_MAX_MEMBERS;
		for (RosterPolicy.RosterMember entry : state.roster) {
			if (incumbentBudget <= 0) {
				break;
			}
			incumbentBudget--;
			EntityRef member = entry.member();
			if (!isAssignedRosterMember(state.leader, member) || observedIds.contains(member.id())) {
				continue;
			}
			Entity live = resolver.apply(member.id());
			if (!(live instanceof LivingEntity living)) {
				continue;
			}
			if (level != null && living.level() != level) {
				continue;
			}
			if (living instanceof Player player && player.isSpectator()) {
				continue;
			}
			ResolvedProfile profile = EntityAdapter.profileOf(living);
			boolean eligible = isEligibleMonster(profile) && living.isAlive() && !living.isRemoved();
			boolean structural = isStructuralLeader(living, profile);
			observed.add(new RosterPolicy.MemberInput(member, EntityAdapter.toVec3(living), eligible,
					true, structural));
			observedIds.add(member.id());
		}
		reconcileRoster(state.leader, leaderPos, state.tier, now, observed);
	}

	private void reconcileFlanks(LeaderGroupState state, long now) {
		int maxFlankers = maxFlankersForTier(state.tier);
		List<EntityRef> rosterMembers = new ArrayList<>(state.roster.size());
		Map<UUID, FlankSlotPolicy.FlankSlot> oldByMember = new HashMap<>();
		for (FlankSlotPolicy.FlankSlot slot : state.flankSlots) {
			oldByMember.put(slot.member().id(), slot);
		}
		for (RosterPolicy.RosterMember entry : state.roster) {
			rosterMembers.add(entry.member());
		}
		List<FlankSlotPolicy.FlankSlot> next = FlankSlotPolicy.reconcile(now, maxFlankers,
				state.flankSlots, rosterMembers);
		Map<UUID, FlankSlotPolicy.FlankSlot> nextByMember = new HashMap<>();
		for (FlankSlotPolicy.FlankSlot slot : next) {
			nextByMember.put(slot.member().id(), slot);
		}
		Map<UUID, FlankStatus> status = new HashMap<>();
		Set<UUID> rosterIds = new HashSet<>();
		for (RosterPolicy.RosterMember entry : state.roster) {
			EntityRef member = entry.member();
			rosterIds.add(member.id());
			FlankSlotPolicy.FlankSlot nextSlot = nextByMember.get(member.id());
			if (nextSlot != null) {
				FlankSlotPolicy.FlankSlot oldSlot = oldByMember.get(member.id());
				boolean retained = oldSlot != null && oldSlot.slot() == nextSlot.slot();
				long since = retained ? oldSlot.sinceTick() : nextSlot.sinceTick();
				status.put(member.id(), new FlankStatus(nextSlot.slot(), maxFlankers,
						retained ? FlankReason.RETAINED : FlankReason.ASSIGNED, since));
			} else {
				FlankStatus oldStatus = state.flankStatus.get(member.id());
				if (oldByMember.containsKey(member.id())) {
					status.put(member.id(), new FlankStatus(0, maxFlankers, FlankReason.RELEASED_CAP,
							now));
				} else if (oldStatus != null && oldStatus.reason() == FlankReason.CAP_FULL) {
					status.put(member.id(), new FlankStatus(0, maxFlankers, FlankReason.CAP_FULL,
							oldStatus.sinceTick()));
				} else if (oldStatus != null && oldStatus.reason() == FlankReason.RELEASED_CAP) {
					status.put(member.id(), new FlankStatus(0, maxFlankers, FlankReason.RELEASED_CAP,
							oldStatus.sinceTick()));
				} else {
					status.put(member.id(), new FlankStatus(0, maxFlankers, FlankReason.CAP_FULL,
							entry.joinedAtTick()));
				}
			}
		}
		// Carry off-roster RELEASED_ROSTER status for assigned members that held a slot.
		List<Map.Entry<UUID, FlankStatus>> offRoster = new ArrayList<>();
		for (Map.Entry<UUID, FlankStatus> oldEntry : state.flankStatus.entrySet()) {
			UUID memberId = oldEntry.getKey();
			if (rosterIds.contains(memberId)) {
				continue;
			}
			MemberState memberState = memberStates.get(memberId);
			if (memberState == null || !memberState.incumbent().leader().equals(state.leader)) {
				continue;
			}
			FlankStatus oldStatus = oldEntry.getValue();
			boolean heldSlot = oldByMember.containsKey(memberId)
					|| oldStatus.slot() > 0
					|| oldStatus.reason() == FlankReason.RELEASED_CAP
					|| oldStatus.reason() == FlankReason.RELEASED_ROSTER;
			if (!heldSlot) {
				continue;
			}
			long since = oldStatus.reason() == FlankReason.RELEASED_ROSTER ? oldStatus.sinceTick() : now;
			offRoster.add(Map.entry(memberId, new FlankStatus(0, maxFlankers,
					FlankReason.RELEASED_ROSTER, since)));
		}
		offRoster.sort(Comparator
				.comparingLong((Map.Entry<UUID, FlankStatus> e) -> e.getValue().sinceTick())
				.thenComparing(e -> e.getKey()));
		int offRosterLimit = RosterPolicy.ROSTER_MAX_MEMBERS;
		for (Map.Entry<UUID, FlankStatus> entry : offRoster) {
			if (offRosterLimit-- <= 0) {
				break;
			}
			status.put(entry.getKey(), entry.getValue());
		}
		state.flankSlots = next;
		state.flankStatus = status;
	}

	private static int maxFlankersForTier(int tier) {
		int safeTier = Math.max(OrganizationProfile.MIN_TIER,
				Math.min(OrganizationProfile.MAX_TIER, tier));
		return OrganizationProfile.forTier(safeTier).maxFlankers();
	}

	private Optional<FlankWhy> buildFlankWhy(LeaderGroupState state, EntityRef selfRef,
			boolean selfIsLeader, boolean onRoster, int tier, long rosterGraceUntilTick) {
		if (selfIsLeader) {
			return Optional.empty();
		}
		int effectiveTier = state.tier >= 1 ? state.tier : tier;
		int maxSlots = maxFlankersForTier(effectiveTier);
		FlankStatus status = state.flankStatus.get(selfRef.id());
		if (!onRoster) {
			if (status != null && status.reason() == FlankReason.RELEASED_ROSTER) {
				return Optional.of(new FlankWhy(0, maxSlots, FlankReason.RELEASED_ROSTER,
						status.sinceTick(), 0L));
			}
			return Optional.empty();
		}
		if (status != null) {
			int slot = Math.max(0, Math.min(status.slot(), maxSlots));
			FlankReason reason = status.reason();
			if (slot == 0 && (reason == FlankReason.ASSIGNED || reason == FlankReason.RETAINED)) {
				reason = FlankReason.NOT_ELIGIBLE;
			}
			return Optional.of(new FlankWhy(slot, maxSlots, reason, status.sinceTick(),
					rosterGraceUntilTick));
		}
		long since = state.createdTick;
		for (RosterPolicy.RosterMember entry : state.roster) {
			if (entry.member().id().equals(selfRef.id())) {
				since = entry.joinedAtTick();
				break;
			}
		}
		return Optional.of(new FlankWhy(0, maxSlots, FlankReason.NOT_ELIGIBLE, since,
				rosterGraceUntilTick));
	}

	private static long rosterGraceUntilTick(LeaderGroupState state, EntityRef member, boolean onRoster) {
		if (!onRoster || state == null || member == null) {
			return 0L;
		}
		for (RosterPolicy.RosterMember entry : state.roster) {
			if (entry.member().equals(member)) {
				if (entry.unseenSinceTick() >= 0) {
					return entry.unseenSinceTick() + RosterPolicy.ROSTER_LEAVE_GRACE_TICKS;
				}
				return 0L;
			}
		}
		return 0L;
	}

	/** Returns an explanation snapshot for an entity from current group state. */
	public Optional<GroupWhy> explainGroup(EntityRef entity, long now) {
		if (entity == null) {
			return Optional.empty();
		}
		Optional<PackWhy> packWhy = packStateStore.why(entity);
		if (packWhy.isPresent()) {
			return Optional.of(new GroupWhy(entity, now, Optional.empty(), Optional.empty(),
					Optional.empty(), packWhy));
		}
		MemberState memberState = memberStates.get(entity.id());
		if (memberState != null) {
			LeaderGroupState state = leaderStates.get(memberState.incumbent().leader().id());
			if (state == null) {
				state = new LeaderGroupState(memberState.incumbent().leader(),
						Math.max(1, memberState.incumbent().tier()), now);
			}
			return Optional.of(buildGroupWhy(entity, memberState, state, now));
		}
		LeaderGroupState leaderState = leaderStates.get(entity.id());
		if (leaderState != null) {
			LeaderAssignmentPolicy.Incumbent incumbent = new LeaderAssignmentPolicy.Incumbent(entity, 0L,
					-1, leaderState.tier);
			MemberState selfState = new MemberState(entity, incumbent, LeaderAssignmentReason.SELF,
					leaderState.createdTick);
			return Optional.of(buildGroupWhy(entity, selfState, leaderState, now));
		}
		return Optional.empty();
	}

	private GroupWhy buildGroupWhy(EntityRef selfRef, MemberState memberState, LeaderGroupState state,
			long now) {
		LeaderAssignmentPolicy.Incumbent incumbent = memberState.incumbent();
		EntityRef leaderRef = incumbent.leader();
		boolean selfLeader = leaderRef.equals(selfRef);
		boolean onRoster = !selfLeader
				&& RosterPolicy.receivesOrders(selfRef, incumbent.leader(), state.leader, state.roster);
		long rosterGraceUntil = rosterGraceUntilTick(state, selfRef, onRoster);
		int leaderTier = state.tier >= 1 ? state.tier : incumbent.tier();
		long combinedGraceUntil = Math.max(graceUntilTick(incumbent), rosterGraceUntil);
		LeaderWhy leaderWhy = new LeaderWhy(leaderRef, selfLeader, leaderTier, onRoster,
				memberState.reason(), incumbent.sinceTick(), combinedGraceUntil, rosterGraceUntil);
		DirectivePlan plan = activePlan(state, now);
		Optional<DirectiveAuthority> directive = Optional.empty();
		if (plan != null) {
			if (selfLeader) {
				directive = Optional.of(toAuthority(plan, false));
			} else if (onRoster) {
				directive = Optional.of(toAuthority(plan, true));
			}
		}
		Optional<FlankWhy> flank = buildFlankWhy(state, selfRef, selfLeader, onRoster, leaderTier,
				rosterGraceUntil);
		return new GroupWhy(selfRef, now, Optional.of(leaderWhy), directive, flank, Optional.empty());
	}

	private static long graceUntilTick(LeaderAssignmentPolicy.Incumbent incumbent) {
		if (incumbent.invalidSinceTick() < 0) {
			return 0L;
		}
		return incumbent.invalidSinceTick() + LeaderAssignmentPolicy.LEADER_LOSS_GRACE_TICKS;
	}

	private DirectivePlan activePlan(LeaderGroupState state, long now) {
		if (state == null || state.plan == null) {
			return null;
		}
		if (now > state.plan.leaseExpiresAtTick()) {
			DirectivePlan expired = state.plan;
			state.plan = null;
			state.lastDirectiveChangeKind = DirectiveChangeKind.EXPIRED;
			state.lastDirectiveRationale = DirectiveRationale.LEASE_EXPIRED;
			state.lastDirectiveChangeTick = now;
			recordDirectiveEnd(state.leader, expired.epoch(), DirectiveChangeKind.EXPIRED,
					DirectiveRationale.LEASE_EXPIRED, now);
			return null;
		}
		return state.plan;
	}

	private static DirectiveAuthority toAuthority(DirectivePlan plan, boolean appliesToSelf) {
		return new DirectiveAuthority(plan.directive(), plan.epoch(), plan.leaseExpiresAtTick(),
				plan.adoptedAtTick(), plan.lastRenewedAtTick(), plan.rationale(), appliesToSelf);
	}

	/** Last non-renewal directive change kind recorded for a leader, when any. */
	public Optional<DirectiveChangeKind> lastDirectiveChangeKind(EntityRef leader) {
		if (leader == null) {
			return Optional.empty();
		}
		LeaderGroupState state = leaderStates.get(leader.id());
		return state == null ? Optional.empty() : Optional.ofNullable(state.lastDirectiveChangeKind);
	}

	/** Last non-renewal directive rationale recorded for a leader, when any. */
	public Optional<DirectiveRationale> lastDirectiveRationale(EntityRef leader) {
		if (leader == null) {
			return Optional.empty();
		}
		LeaderGroupState state = leaderStates.get(leader.id());
		return state == null ? Optional.empty() : Optional.ofNullable(state.lastDirectiveRationale);
	}

	/** Accessors used by tests and inspection. */
	public Optional<LeaderAssignmentPolicy.Incumbent> assignment(EntityRef member) {
		if (member == null) {
			return Optional.empty();
		}
		MemberState state = memberStates.get(member.id());
		return state == null ? Optional.empty() : Optional.of(state.incumbent());
	}

	public Optional<LeaderAssignmentReason> assignmentReason(EntityRef member) {
		if (member == null) {
			return Optional.empty();
		}
		MemberState state = memberStates.get(member.id());
		return state == null ? Optional.empty() : Optional.of(state.reason());
	}

	public List<RosterPolicy.RosterMember> roster(EntityRef leader) {
		if (leader == null) {
			return List.of();
		}
		LeaderGroupState state = leaderStates.get(leader.id());
		return state == null ? List.of() : state.roster;
	}

	public List<FlankSlotPolicy.FlankSlot> flankSlots(EntityRef leader) {
		if (leader == null) {
			return List.of();
		}
		LeaderGroupState state = leaderStates.get(leader.id());
		return state == null ? List.of() : state.flankSlots;
	}

	public Optional<DirectivePlan> directivePlan(EntityRef leader) {
		if (leader == null) {
			return Optional.empty();
		}
		LeaderGroupState state = leaderStates.get(leader.id());
		return state == null ? Optional.empty() : Optional.ofNullable(state.plan);
	}

	private List<LeaderCandidate> localLeaderCandidates(Vec3 center, double radius, long now) {
		List<LeaderIndex.Entry> entries = index.near(center, radius);
		if (entries.isEmpty()) {
			return List.of();
		}
		List<LeaderCandidate> candidates = new ArrayList<>(Math.min(entries.size(), MAX_QUERY_CANDIDATES));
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
		candidates.sort(Comparator
				.comparingDouble((LeaderCandidate candidate) -> center.distanceSquared(candidate.position()))
				.thenComparing(candidate -> candidate.leader().id())
				.thenComparingInt(candidate -> candidate.leader().kind().ordinal()));
		if (candidates.size() > MAX_QUERY_CANDIDATES) {
			return new ArrayList<>(candidates.subList(0, MAX_QUERY_CANDIDATES));
		}
		return candidates;
	}

	LeaderCluster clusterForLeader(LeaderCandidate seed, long now) {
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
				new CachedCluster(cluster, snapshot, now, index.structuralVersion(),
						index.positionVersion()));
		return cluster;
	}

	private void pruneClusterCache(long now) {
		clusterCache.entrySet().removeIf(entry -> !entry.getValue().isValid(now, index));
	}

	private CoordinationResult resolvePackGroup(Mob self, EntityRef selfRef, ResolvedProfile selfProfile,
			Vec3 selfPos, List<EntityObservation> nearby, MemoryView memory, SmartMobsConfig config, long now) {
		if (!isEligiblePackSelf(selfProfile)) {
			return null;
		}
		String speciesId = selfProfile.base().id();
		double selfHealth = EntityAdapter.healthFraction(self);
		List<EntityObservation> packNearby = queryNearbyObservations(selfPos,
				PackStabilityPolicy.PACK_LEAVE_RADIUS, MAX_PACK_CANDIDATES,
				profile -> profile.base().id().equals(speciesId)
						&& PackAlphaPolicy.isWildPackHunter(profile) && !profile.baby());
		List<PackStabilityPolicy.MemberObservation> observations = new ArrayList<>(
				Math.min(MAX_PACK_CANDIDATES, packNearby.size() + 1));
		observations.add(new PackStabilityPolicy.MemberObservation(selfRef, selfPos, selfHealth,
				selfProfile, levelKey, true));
		rememberKnownRef(selfRef);
		Set<UUID> seen = new HashSet<>();
		seen.add(selfRef.id());
		for (EntityObservation obs : packNearby) {
			if (obs == null || !seen.add(obs.entity().id())) {
				continue;
			}
			if (observations.size() >= MAX_PACK_CANDIDATES) {
				break;
			}
			observations.add(new PackStabilityPolicy.MemberObservation(obs.entity(), obs.position(),
					obs.healthFraction(), obs.profile(), levelKey, true));
			rememberKnownRef(obs.entity());
		}
		return resolvePackDecision(selfRef, selfProfile, selfPos, selfHealth, observations, nearby, memory,
				now, config);
	}

	private boolean isEligiblePackSelf(ResolvedProfile profile) {
		if (profile == null || profile.baby() || !PackAlphaPolicy.isWildPackHunter(profile)) {
			return false;
		}
		if (profile.neutral() || profile.has(MobCapability.BOSS)
				|| ProtectionPolicy.isUnknownFallback(profile)) {
			return false;
		}
		return true;
	}

	private void rememberKnownRef(EntityRef ref) {
		if (ref != null) {
			knownRefs.put(ref.id(), ref);
		}
	}

	/**
	 * Pure pack-state wiring for one member decision using caller-supplied observations.
	 * No world query is performed here; production builds the bounded query first.
	 */
	CoordinationResult resolvePackDecision(EntityRef selfRef, ResolvedProfile selfProfile, Vec3 selfPos,
			double selfHealthFraction, List<PackStabilityPolicy.MemberObservation> observations,
			List<EntityObservation> nearby, MemoryView memory, long now, SmartMobsConfig config) {
		return resolvePackDecision(selfRef, selfProfile, selfPos, selfHealthFraction, observations, nearby,
				memory, now, config, this::observeLoadedAttacker);
	}

	/** Overload with an injectable loaded-attacker observer used by headless regression tests. */
	CoordinationResult resolvePackDecision(EntityRef selfRef, ResolvedProfile selfProfile, Vec3 selfPos,
			double selfHealthFraction, List<PackStabilityPolicy.MemberObservation> observations,
			List<EntityObservation> nearby, MemoryView memory, long now, SmartMobsConfig config,
			Function<EntityRef, Optional<EntityObservation>> attackerObserver) {
		return resolvePackDecision(selfRef, selfProfile, selfPos, selfHealthFraction, observations, nearby,
				memory, now, config, attackerObserver, null);
	}

	/** Overload with an injectable loaded-target observer used by headless regression tests. */
	CoordinationResult resolvePackDecision(EntityRef selfRef, ResolvedProfile selfProfile, Vec3 selfPos,
			double selfHealthFraction, List<PackStabilityPolicy.MemberObservation> observations,
			List<EntityObservation> nearby, MemoryView memory, long now, SmartMobsConfig config,
			Function<EntityRef, Optional<EntityObservation>> attackerObserver,
			Function<EntityRef, Optional<EntityObservation>> targetObserver) {
		if (selfRef == null || selfProfile == null || selfPos == null || observations == null
				|| !isEligiblePackSelf(selfProfile)) {
			return null;
		}
		SmartMobsConfig effectiveConfig = config == null ? this.config : config;
		String speciesId = selfProfile.base().id();
		List<PackStabilityPolicy.MemberObservation> bounded = new ArrayList<>(
				Math.min(MAX_PACK_CANDIDATES, observations.size() + 1));
		boolean hasSelf = false;
		for (PackStabilityPolicy.MemberObservation obs : observations) {
			if (obs == null) {
				continue;
			}
			if (obs.entity().id().equals(selfRef.id())) {
				if (!hasSelf && bounded.size() < MAX_PACK_CANDIDATES) {
					bounded.add(new PackStabilityPolicy.MemberObservation(selfRef, selfPos,
							selfHealthFraction, selfProfile, levelKey, true));
					hasSelf = true;
				}
			} else if (bounded.size() < MAX_PACK_CANDIDATES) {
				bounded.add(obs);
			}
		}
		if (!hasSelf && bounded.size() < MAX_PACK_CANDIDATES) {
			bounded.add(new PackStabilityPolicy.MemberObservation(selfRef, selfPos, selfHealthFraction,
					selfProfile, levelKey, true));
		}
		rememberKnownRef(selfRef);
		for (PackStabilityPolicy.MemberObservation obs : bounded) {
			rememberKnownRef(obs.entity());
		}
		long packId = -1L;
		boolean alphaRefresh = false;
		Optional<Long> existingPackId = packStateStore.packIdOf(selfRef);
		if (existingPackId.isPresent()) {
			packId = existingPackId.get();
			Optional<PackStabilityPolicy.PackIncumbent> before = packStateStore.snapshot(packId);
			long beforeRefresh = before.map(PackStabilityPolicy.PackIncumbent::lastRefreshTick).orElse(-1L);
			if (before.isPresent()) {
				Set<EntityRef> packMembers = new HashSet<>(before.get().members());
				for (PackStabilityPolicy.MemberObservation obs : bounded) {
					if (packMembers.contains(obs.entity())) {
						packStateStore.recordObservation(packId, obs);
					}
				}
			}
			Optional<PackStabilityPolicy.PackIncumbent> after = packStateStore.refresh(now, packId,
					PackRefreshTrigger.PASS, bounded);
			if (after.isEmpty() || !isInPack(selfRef, packId)) {
				return null;
			}
			alphaRefresh = after.get().lastRefreshTick() != beforeRefresh;
		} else {
			long lowestObservedPackId = Long.MAX_VALUE;
			for (PackStabilityPolicy.MemberObservation obs : bounded) {
				Optional<Long> observedPackId = packStateStore.packIdOf(obs.entity());
				if (observedPackId.isPresent() && observedPackId.get() < lowestObservedPackId) {
					lowestObservedPackId = observedPackId.get();
				}
			}
			if (lowestObservedPackId != Long.MAX_VALUE) {
				Optional<PackStabilityPolicy.PackIncumbent> before = packStateStore.snapshot(
						lowestObservedPackId);
				long beforeRefresh = before.map(PackStabilityPolicy.PackIncumbent::lastRefreshTick)
						.orElse(-1L);
				Optional<PackStabilityPolicy.PackIncumbent> after = packStateStore.refresh(now,
						lowestObservedPackId, PackRefreshTrigger.PASS, bounded);
				if (after.isEmpty() || !isInPack(selfRef, lowestObservedPackId)) {
					return null;
				}
				packId = lowestObservedPackId;
				alphaRefresh = after.get().lastRefreshTick() != beforeRefresh;
			} else {
				int eligible = 0;
				for (PackStabilityPolicy.MemberObservation obs : bounded) {
					if (obs.loaded()
							&& PackStabilityPolicy.isEligiblePackHunter(obs, levelKey, speciesId)) {
						eligible++;
					}
				}
				if (eligible < 2) {
					return null;
				}
				Optional<PackStabilityPolicy.PackIncumbent> formed = packStateStore.formPack(now,
						levelKey, speciesId, bounded);
				if (formed.isEmpty() || packStateStore.packIdOf(selfRef).isEmpty()) {
					return null;
				}
				packId = formed.get().packId();
				alphaRefresh = true;
			}
		}
		maybePrunePackDissolves(now);
		if (!isInPack(selfRef, packId)) {
			return null;
		}
		submitPackThreatProposals(selfRef, selfPos, memory, nearby, now, effectiveConfig,
				attackerObserver);
		Optional<PackTargetAuthority> incumbent = packStateStore.why(selfRef)
				.flatMap(PackWhy::target);
		Optional<PackTargetIncumbentPolicy.TargetObservation> targetObservation = incumbent
				.map(authority -> observePackTarget(authority.target(), authority.lastKnownPosition(),
						now, targetObserver));
		packStateStore.resolveTarget(now, packId, alphaRefresh, targetObservation);
		if (alphaRefresh) {
			pendingPackProposals.remove(packId);
		}
		return packCoordination(selfRef, now).orElse(null);
	}

	private boolean isInPack(EntityRef member, long expectedPackId) {
		Optional<Long> actual = packStateStore.packIdOf(member);
		return actual.isPresent() && actual.get() == expectedPackId;
	}

	private void maybePrunePackDissolves(long now) {
		if (lastPackPruneTick >= 0 && now >= lastPackPruneTick
				&& now - lastPackPruneTick < PackStabilityPolicy.PACK_REFRESH_INTERVAL_TICKS) {
			return;
		}
		packStateStore.pruneDissolves(now);
		if (!pendingPackProposals.isEmpty()) {
			Set<Long> activePackIds = new HashSet<>();
			for (PackStabilityPolicy.PackIncumbent incumbent : packStateStore.snapshots()) {
				activePackIds.add(incumbent.packId());
			}
			pendingPackProposals.keySet().removeIf(id -> !activePackIds.contains(id));
		}
		lastPackPruneTick = now;
	}

	/** Records loaded/legal attacker and nearest legal prey proposals from one member decision. */
	public void recordPackThreatProposals(EntityRef member, Vec3 memberPosition, MemoryView memory,
			List<EntityObservation> nearby, long now, SmartMobsConfig config) {
		if (member == null || memberPosition == null || nearby == null) {
			return;
		}
		submitPackThreatProposals(member, memberPosition, memory, nearby, now,
				config == null ? this.config : config, this::observeLoadedAttacker);
	}

	private void submitPackThreatProposals(EntityRef member, Vec3 memberPosition, MemoryView memory,
			List<EntityObservation> nearby, long now, SmartMobsConfig config,
			Function<EntityRef, Optional<EntityObservation>> attackerObserver) {
		if (member == null || memberPosition == null) {
			return;
		}
		Optional<Long> packIdOpt = packStateStore.packIdOf(member);
		if (packIdOpt.isEmpty()) {
			return;
		}
		long packId = packIdOpt.get();
		Optional<EntityRef> incumbentTarget = packStateStore.why(member)
				.flatMap(PackWhy::target)
				.map(PackTargetAuthority::target);
		Optional<PackTargetIncumbentPolicy.PackTargetProposal> attacker = freshestLoadedLegalAttacker(
				member, memory, now, config, attackerObserver);
		// Direct-attacker proposals always take precedence, including an attacker that is
		// already the incumbent, so an alpha refresh cannot replace it with closer prey.
		if (attacker.isPresent()) {
			submitPendingProposal(packId, attacker.get());
		}
		Optional<PackTargetIncumbentPolicy.PackTargetProposal> prey = nearestLegalPreyProposal(member,
				memberPosition, nearby, now);
		if (prey.isPresent() && !isSamePackTarget(incumbentTarget, prey.get().target())) {
			submitPendingProposal(packId, prey.get());
		}
	}

	/** Deduplicates pending proposals by observer+target until the next alpha refresh. */
	private void submitPendingProposal(long packId, PackTargetIncumbentPolicy.PackTargetProposal proposal) {
		LinkedHashMap<PackProposalKey, Boolean> pending = pendingPackProposals.get(packId);
		if (pending == null) {
			if (pendingPackProposals.size() >= PackStateStore.MAX_PACKS) {
				Iterator<Long> packIterator = pendingPackProposals.keySet().iterator();
				if (packIterator.hasNext()) {
					packIterator.next();
					packIterator.remove();
				}
			}
			pending = new LinkedHashMap<>();
			pendingPackProposals.put(packId, pending);
		}
		PackProposalKey key = new PackProposalKey(proposal.observer().id(), proposal.target().id());
		Boolean priorDirect = pending.get(key);
		if (priorDirect != null) {
			if (!proposal.directAttacker()) {
				return;
			}
			// Refresh a pending direct-attacker proposal in place instead of dropping the
			// newer observation; it must stay competitive against newer prey proposals.
			pending.put(key, Boolean.TRUE);
			packStateStore.replaceTargetProposal(packId, proposal);
			return;
		}
		if (pending.size() >= MAX_PENDING_PACK_PROPOSALS) {
			Iterator<Map.Entry<PackProposalKey, Boolean>> iterator = pending.entrySet().iterator();
			if (iterator.hasNext()) {
				iterator.next();
				iterator.remove();
			}
		}
		pending.put(key, proposal.directAttacker());
		packStateStore.addTargetProposal(packId, proposal);
	}

	private static boolean isSamePackTarget(Optional<EntityRef> incumbent, EntityRef candidate) {
		return incumbent.isPresent() && candidate != null
				&& incumbent.get().id().equals(candidate.id());
	}

	private Optional<PackTargetIncumbentPolicy.PackTargetProposal> freshestLoadedLegalAttacker(
			EntityRef member, MemoryView memory, long now, SmartMobsConfig config,
			Function<EntityRef, Optional<EntityObservation>> attackerObserver) {
		if (memory == null || attackerObserver == null) {
			return Optional.empty();
		}
		int ttl = config.memoryAttackerGrudgeTicks();
		List<ThreatFact> candidates = new ArrayList<>();
		for (ThreatFact fact : memory.attackerGrudges()) {
			if (fact == null || !levelKey.equals(fact.levelKey())) {
				continue;
			}
			if (fact.target().kind() == EntityKind.TAMED_PET || fact.target().kind() == EntityKind.BOSS) {
				continue;
			}
			long age = now - fact.observedAtTick();
			if (age < 0 || age > ttl) {
				continue;
			}
			candidates.add(fact);
		}
		candidates.sort(ThreatFact.PRECEDENCE);
		for (ThreatFact fact : candidates) {
			EntityRef target = fact.target();
			if (target.id().equals(member.id()) || isRecentlyDead(target.id(), now)) {
				continue;
			}
			Optional<EntityObservation> observation = attackerObserver.apply(target);
			if (observation == null || observation.isEmpty()) {
				continue;
			}
			EntityObservation obs = observation.get();
			if (obs.entity() == null || ProtectionPolicy.isUnknownFallback(obs.profile())
					|| !PackTargetPolicy.canTarget(obs.entity(), obs.profile(), true)) {
				continue;
			}
			// The attacker is freshly observed now; stamp the current tick so older grudge
			// timestamps cannot let newer prey proposals crowd it out of the bounded set.
			return Optional.of(new PackTargetIncumbentPolicy.PackTargetProposal(obs.entity(),
					obs.position(), member, now, true, true, true));
		}
		return Optional.empty();
	}

	private Optional<EntityObservation> observeLoadedAttacker(EntityRef target) {
		if (target == null) {
			return Optional.empty();
		}
		Entity live = resolver.apply(target.id());
		if (!(live instanceof LivingEntity living) || !living.isAlive() || living.isRemoved()
				|| (level != null && living.level() != level)
				|| (living instanceof Player player && player.isSpectator())) {
			return Optional.empty();
		}
		ResolvedProfile profile = EntityAdapter.profileOf(living);
		if (ProtectionPolicy.isUnknownFallback(profile)) {
			return Optional.empty();
		}
		EntityRef targetRef = EntityAdapter.refOf(living);
		if (!PackTargetPolicy.canTarget(targetRef, profile, true)) {
			return Optional.empty();
		}
		return Optional.of(new EntityObservation(targetRef, EntityAdapter.toVec3(living), profile,
				EntityAdapter.healthFraction(living)));
	}

	private Optional<PackTargetIncumbentPolicy.PackTargetProposal> nearestLegalPreyProposal(
			EntityRef member, Vec3 memberPosition, List<EntityObservation> nearby, long now) {
		if (nearby == null || nearby.isEmpty()) {
			return Optional.empty();
		}
		EntityObservation best = null;
		double bestDistance = Double.POSITIVE_INFINITY;
		for (EntityObservation obs : nearby) {
			if (obs == null || obs.entity().id().equals(member.id())) {
				continue;
			}
			if (ProtectionPolicy.isUnknownFallback(obs.profile())
					|| isRecentlyDead(obs.entity().id(), now)) {
				continue;
			}
			if (!PackTargetPolicy.canTarget(obs, false)) {
				continue;
			}
			double distance = memberPosition.distanceSquared(obs.position());
			if (best == null || distance < bestDistance
					|| (distance == bestDistance && compareEntityRef(obs.entity(), best.entity()) < 0)) {
				best = obs;
				bestDistance = distance;
			}
		}
		if (best == null) {
			return Optional.empty();
		}
		return Optional.of(new PackTargetIncumbentPolicy.PackTargetProposal(best.entity(),
				best.position(), member, now, false, true, true));
	}

	private static int compareEntityRef(EntityRef left, EntityRef right) {
		int id = left.id().compareTo(right.id());
		if (id != 0) {
			return id;
		}
		return Integer.compare(left.kind().ordinal(), right.kind().ordinal());
	}

	/** Records damage, refreshes the pack alpha/membership, then applies direct retaliation. */
	public void recordPackDamage(EntityRef member, double healthFraction, EntityObservation attacker,
			long now) {
		if (member == null) {
			return;
		}
		packStateStore.recordDamage(member, now, healthFraction);
		Optional<Long> packIdOpt = packStateStore.packIdOf(member);
		if (packIdOpt.isEmpty()) {
			return;
		}
		long packId = packIdOpt.get();
		Optional<PackStabilityPolicy.PackIncumbent> refreshed = packStateStore.refresh(now, packId,
				PackRefreshTrigger.DAMAGE, List.of());
		if (refreshed.isEmpty() || attacker == null
				|| attacker.entity().id().equals(member.id())
				|| ProtectionPolicy.isUnknownFallback(attacker.profile())
				|| isRecentlyDead(attacker.entity().id(), now)) {
			return;
		}
		if (isInPack(attacker.entity(), packId)) {
			return;
		}
		if (!PackTargetPolicy.canTarget(attacker, true)) {
			return;
		}
		PackTargetIncumbentPolicy.PackTargetProposal proposal =
				new PackTargetIncumbentPolicy.PackTargetProposal(attacker.entity(), attacker.position(),
						member, now, true, true, true);
		PackTargetIncumbentPolicy.PackTargetDecision decision =
				packStateStore.reportDirectAttacker(now, packId, proposal, Optional.empty());
		if (decision.incumbent().isEmpty()) {
			// A lease-expired incumbent clears on the first resolve; retry so an immediate
			// direct attacker still wins the same damage event.
			packStateStore.reportDirectAttacker(now, packId, proposal, Optional.empty());
		}
	}

	/** Resolver-based damage overload: only a loaded/legal attacker is submitted. */
	public void recordPackDamage(EntityRef member, double healthFraction, EntityRef attacker, long now) {
		EntityObservation observation = null;
		if (attacker != null) {
			Entity live = resolver.apply(attacker.id());
			if (live instanceof LivingEntity living && living.isAlive() && !living.isRemoved()
					&& (level == null || living.level() == level)
					&& !(living instanceof Player player && player.isSpectator())) {
				observation = new EntityObservation(EntityAdapter.refOf(living),
						EntityAdapter.toVec3(living), EntityAdapter.profileOf(living),
						EntityAdapter.healthFraction(living));
			}
		}
		recordPackDamage(member, healthFraction, observation, now);
	}

	private PackTargetIncumbentPolicy.TargetObservation observePackTarget(EntityRef target,
			Vec3 lastKnownPosition, long now,
			Function<EntityRef, Optional<EntityObservation>> targetObserver) {
		if (target == null) {
			return new PackTargetIncumbentPolicy.TargetObservation(
					new EntityRef(new UUID(0L, 0L), EntityKind.OTHER),
					lastKnownPosition == null ? new Vec3(0, 0, 0) : lastKnownPosition, false, true);
		}
		Vec3 fallback = lastKnownPosition == null ? new Vec3(0, 0, 0) : lastKnownPosition;
		if (isRecentlyDead(target.id(), now)) {
			return new PackTargetIncumbentPolicy.TargetObservation(target, fallback, true, true);
		}
		if (targetObserver != null) {
			Optional<EntityObservation> observed = targetObserver.apply(target);
			if (observed == null || observed.isEmpty() || observed.get().entity() == null) {
				return new PackTargetIncumbentPolicy.TargetObservation(target, fallback, false, false);
			}
			EntityObservation obs = observed.get();
			boolean invalid = ProtectionPolicy.isUnknownFallback(obs.profile())
					|| !PackTargetPolicy.canTarget(obs.entity(), obs.profile(), true);
			return new PackTargetIncumbentPolicy.TargetObservation(target, obs.position(), true, invalid);
		}
		Entity live = resolver.apply(target.id());
		if (live == null) {
			return new PackTargetIncumbentPolicy.TargetObservation(target, fallback, false, false);
		}
		if (!(live instanceof LivingEntity living)) {
			return new PackTargetIncumbentPolicy.TargetObservation(target, fallback, true, true);
		}
		Vec3 pos = EntityAdapter.toVec3(living);
		if (!living.isAlive() || living.isRemoved()
				|| (level != null && living.level() != level)
				|| (living instanceof Player player && player.isSpectator())) {
			return new PackTargetIncumbentPolicy.TargetObservation(target, pos, true, true);
		}
		ResolvedProfile profile = EntityAdapter.profileOf(living);
		boolean invalid = ProtectionPolicy.isUnknownFallback(profile)
				|| !PackTargetPolicy.canTarget(EntityAdapter.refOf(living), profile, true);
		if (invalid) {
			return new PackTargetIncumbentPolicy.TargetObservation(target, pos, true, true);
		}
		return new PackTargetIncumbentPolicy.TargetObservation(target, pos, true, false);
	}

	/** Clears the pack shared target when the final PACK_HUNT legality gate rejects it. */
	public void invalidatePackTarget(EntityRef member, EntityRef target, long now) {
		if (member == null || target == null) {
			return;
		}
		packStateStore.invalidateTarget(member, target, now);
		Optional<Long> packId = packStateStore.packIdOf(member);
		if (packId.isPresent()) {
			LinkedHashMap<PackProposalKey, Boolean> pending = pendingPackProposals.get(packId.get());
			if (pending != null) {
				pending.keySet().removeIf(key -> key.target().equals(target.id()));
			}
		}
	}

	/** Builds the immutable pack group snapshot for a pack member. */
	public Optional<PackGroup> packGroup(EntityRef member) {
		if (member == null) {
			return Optional.empty();
		}
		Optional<Long> packId = packStateStore.packIdOf(member);
		if (packId.isEmpty()) {
			return Optional.empty();
		}
		return packStateStore.snapshot(packId.get())
				.map(incumbent -> new PackGroup(incumbent.alpha(), incumbent.followers(),
						incumbent.levelKey(), incumbent.speciesId()));
	}

	/** Builds the pack coordination result (leaderless group view, pack why, pack authority). */
	public Optional<CoordinationResult> packCoordination(EntityRef member, long now) {
		if (member == null) {
			return Optional.empty();
		}
		Optional<PackGroup> group = packGroup(member);
		Optional<PackWhy> packWhy = packStateStore.why(member);
		if (group.isEmpty() || packWhy.isEmpty()) {
			return Optional.empty();
		}
		GroupView view = group.get().toGroupView();
		GroupWhy why = new GroupWhy(member, now, Optional.empty(), Optional.empty(), Optional.empty(),
				packWhy);
		PackWhy whyPack = packWhy.get();
		GroupAuthority authority = new GroupAuthority(Optional.empty(),
				Optional.of(new PackAuthority(whyPack.alpha(), whyPack.target())));
		return Optional.of(new CoordinationResult(view, why, authority, false,
				CoordinationKind.PACK));
	}

	/**
	 * Bounded same-level nearby query independent of the sensory nearby radius.
	 */
	private List<EntityObservation> queryNearbyObservations(Vec3 center, double radius, int limit,
			Predicate<ResolvedProfile> filter) {
		if (level == null || center == null || !(radius > 0.0) || !Double.isFinite(radius) || limit <= 0) {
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

	/**
	 * Applies one leader directive plan resolution. Renewal extends the lease without marking
	 * a semantic change; issued/changed/expired/cleared updates record the change metadata.
	 */
	public DirectivePlanPolicy.Update updateDirectivePlan(EntityRef leaderRef,
			DirectivePlanPolicy.Request request) {
		Objects.requireNonNull(leaderRef, "leaderRef");
		Objects.requireNonNull(request, "request");
		int tier = request.organization().tier();
		LeaderGroupState state = ensureLeaderState(leaderRef, tier, request.now());
		state.lastTouchedTick = Math.max(state.lastTouchedTick, Math.max(0L, request.now()));
		setLeaderTier(state, tier, request.now());
		DirectivePlan previousPlan = state.plan;
		DirectivePlanPolicy.Update update = DirectivePlanPolicy.resolve(
				Optional.ofNullable(state.plan), request);
		state.plan = update.plan().orElse(null);
		if (update.changeKind() != DirectiveChangeKind.RENEWED) {
			state.lastDirectiveChangeKind = update.changeKind();
			state.lastDirectiveRationale = update.rationale();
			state.lastDirectiveChangeTick = request.now();
		}
		if (state.plan != null) {
			directiveEnds.remove(leaderRef.id());
		} else if (previousPlan != null) {
			recordDirectiveEnd(leaderRef, previousPlan.epoch(), update.changeKind(),
					update.rationale(), request.now());
		}
		return update;
	}

	public void updateDirective(Mob leader, EntityRef leaderRef, ResolvedProfile profile, SenseSnapshot senses,
			GroupView group, RuleSnapshot rules, long now, SmartMobsConfig config) {
		if (leaderRef == null || profile == null || senses == null || group == null || rules == null
				|| config == null) {
			return;
		}
		if (!config.masterEnabled() || !config.leadersEnabled() || rules.peaceful()) {
			LeaderGroupState disabled = leaderStates.get(leaderRef.id());
			if (disabled != null && disabled.plan != null) {
				clearDirectiveTargetReference(disabled, now, DirectiveChangeKind.CLEARED,
						DirectiveRationale.LEADER_INELIGIBLE);
			}
			return;
		}
		if (group.organizationTier() < OrganizationProfile.MIN_TIER || group.leader().isEmpty()
				|| !group.leader().get().equals(leaderRef)) {
			return;
		}
		LeaderGroupState state = ensureLeaderState(leaderRef, group.organizationTier(), now);
		setLeaderTier(state, group.organizationTier(), now);
		boolean eligible = detector.canLead(leaderRef, profile, rules)
				&& profile.has(MobCapability.LEADER_CAPABLE)
				&& profile.has(MobCapability.OVERWORLD_HOSTILE)
				&& isStructuralLeader(leader, profile);
		boolean hasFollowers = !group.members().isEmpty();
		EntityRef incumbentTarget = state.plan != null && state.plan.directive().target() != null
				? state.plan.directive().target() : null;
		Optional<DirectivePlanPolicy.TargetState> targetState = classifyDirectiveTarget(
				incumbentTarget, senses, this::probeDirectiveTarget);
		boolean currentDestinationSafe = true;
		if (state.plan != null && state.plan.directive().destination() != null) {
			currentDestinationSafe = isDestinationSafe(leader, state.plan.directive().destination());
		}
		OrganizationProfile organization = OrganizationProfile.forTier(group.organizationTier());
		DirectivePlanPolicy.Request request = new DirectivePlanPolicy.Request(now, leaderRef, eligible,
				hasFollowers, organization, senses.healthFraction(),
				profile.has(MobCapability.COVER_APPROACH), targetState, currentDestinationSafe,
				senses.destinations());
		updateDirectivePlan(leaderRef, request);
	}

	private DirectiveTargetProbe probeDirectiveTarget(EntityRef target) {
		if (target == null) {
			return new DirectiveTargetProbe(false, false);
		}
		Entity live = resolver.apply(target.id());
		if (live == null) {
			return new DirectiveTargetProbe(false, false);
		}
		if (!(live instanceof LivingEntity living)) {
			return new DirectiveTargetProbe(true, true);
		}
		boolean hardInvalid = !living.isAlive() || living.isRemoved()
				|| (level != null && living.level() != level)
				|| (living instanceof Player player && player.isSpectator());
		if (!hardInvalid) {
			ResolvedProfile targetProfile = EntityAdapter.profileOf(living);
			hardInvalid = !targetProfile.alive() || ProtectionPolicy.isUnknownFallback(targetProfile)
					|| targetProfile.tamed() || targetProfile.neutral()
					|| targetProfile.has(MobCapability.BOSS)
					|| target.kind() == EntityKind.TAMED_PET || target.kind() == EntityKind.BOSS;
		}
		return new DirectiveTargetProbe(true, hardInvalid);
	}

	/**
	 * Testable directive-focus target classifier combining incumbent retention with LOS
	 * observation and the shared 40-tick unavailable-target grace semantics.
	 */
	static Optional<DirectivePlanPolicy.TargetState> classifyDirectiveTarget(
			EntityRef incumbentTarget,
			SenseSnapshot senses,
			Function<EntityRef, DirectiveTargetProbe> probe) {
		Objects.requireNonNull(senses, "senses");
		Objects.requireNonNull(probe, "probe");
		Optional<EntityRef> sensed = LeaderPosturePolicy.targetRef(senses);
		EntityRef chosen;
		boolean requireObserved;
		if (incumbentTarget != null) {
			if (sensed.isPresent() && !sensed.get().equals(incumbentTarget)
					&& isObservedDirectiveTarget(senses, sensed.get())) {
				chosen = sensed.get();
				requireObserved = false;
			} else {
				chosen = incumbentTarget;
				requireObserved = true;
			}
		} else {
			if (sensed.isEmpty()) {
				return Optional.empty();
			}
			chosen = sensed.get();
			requireObserved = false;
		}
		DirectiveTargetProbe result = probe.apply(chosen);
		if (result == null || !result.loaded()) {
			if (result != null && result.hardInvalid()) {
				return Optional.of(new DirectivePlanPolicy.TargetState(chosen, false, false));
			}
			return Optional.of(new DirectivePlanPolicy.TargetState(chosen, true, false));
		}
		if (result.hardInvalid()) {
			return Optional.of(new DirectivePlanPolicy.TargetState(chosen, false, false));
		}
		boolean loaded = !requireObserved || isObservedDirectiveTarget(senses, chosen);
		return Optional.of(new DirectivePlanPolicy.TargetState(chosen, true, loaded));
	}

	private static boolean isObservedDirectiveTarget(SenseSnapshot senses, EntityRef target) {
		if (target == null) {
			return false;
		}
		if (senses.currentTarget() != null && senses.currentTarget().entity().equals(target)) {
			return true;
		}
		return senses.visibleEntities().contains(target);
	}

	private boolean isDestinationSafe(Mob leader, Vec3 point) {
		if (level == null || leader == null || point == null) {
			return true;
		}
		int bx = (int) Math.floor(point.x());
		int by = (int) Math.floor(point.y());
		int bz = (int) Math.floor(point.z());
		BlockPos pos = new BlockPos(bx, by, bz);
		if (level.isOutsideBuildHeight(pos)) {
			return false;
		}
		return WorldSafety.isSafeStandable(level, bx, by, bz, leader.getBbHeight(),
				leader.getBbWidth());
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
		packStateStore.clear();
		lastPackPruneTick = -1L;
		spawnNeedCache.invalidateAll();
		memberStates.clear();
		leaderStates.clear();
		knownRefs.clear();
		clusterCache.clear();
		deadAt.clear();
		hardClearedAt.clear();
		directiveEnds.clear();
		memberUnloadedAt.clear();
		leaderUnloadedAt.clear();
		pendingPackProposals.clear();
		lastStatePruneTick = -1L;
	}

	/** Package-visible cluster cache record validating structural, position, and TTL state. */
	record CachedCluster(LeaderCluster cluster, Map<EntityRef, Vec3> positions, long computedTick,
			long structuralVersion, long positionVersion) {
		boolean isValid(long now, LeaderIndex index) {
			if (now < computedTick || now - computedTick > CLUSTER_CACHE_TTL_TICKS) {
				return false;
			}
			if (index.structuralVersion() != structuralVersion) {
				return false;
			}
			if (index.positionVersion() != positionVersion) {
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
