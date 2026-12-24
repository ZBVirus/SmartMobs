package dev.zbvirus.smartmobs.core.alert;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.OrganizationProfile;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.Vec3;

/**
 * Pure alert routing policy with per-source cooldown and two-hop/40-tick loop caps.
 * Tamed pets, bosses, and peaceful hostiles never participate.
 */
public final class AlertRouter {
	public static final int DEFAULT_SOURCE_COOLDOWN_TICKS = 10;
	public static final int DEFAULT_MAX_HOPS = 2;
	public static final int DEFAULT_MAX_PROPAGATION_TICKS = 40;
	public static final int DEFAULT_MAX_TRACKED_SOURCES = 256;

	private final int defaultSourceCooldownTicks;
	private final int maxHops;
	private final int maxPropagationTicks;
	private final int maxTrackedSources;
	private final Map<CooldownKey, Long> lastDispatched = new HashMap<>();

	public AlertRouter() {
		this(DEFAULT_SOURCE_COOLDOWN_TICKS, DEFAULT_MAX_HOPS, DEFAULT_MAX_PROPAGATION_TICKS,
				DEFAULT_MAX_TRACKED_SOURCES);
	}

	public AlertRouter(int defaultSourceCooldownTicks, int maxHops, int maxPropagationTicks) {
		this(defaultSourceCooldownTicks, maxHops, maxPropagationTicks, DEFAULT_MAX_TRACKED_SOURCES);
	}

	public AlertRouter(int defaultSourceCooldownTicks, int maxHops, int maxPropagationTicks,
			int maxTrackedSources) {
		if (defaultSourceCooldownTicks < 0 || maxPropagationTicks < 0) {
			throw new IllegalArgumentException("tick settings must be non-negative");
		}
		if (maxHops < 1) {
			throw new IllegalArgumentException("maxHops must be at least 1");
		}
		if (maxTrackedSources < 1) {
			throw new IllegalArgumentException("maxTrackedSources must be at least 1");
		}
		this.defaultSourceCooldownTicks = defaultSourceCooldownTicks;
		this.maxHops = maxHops;
		this.maxPropagationTicks = maxPropagationTicks;
		this.maxTrackedSources = maxTrackedSources;
	}

	/** Routes a newly raised alert (first hop). */
	public List<Alert> route(AlertKind kind, EntityRef source, ResolvedProfile sourceProfile, EntityRef target,
			Vec3 position, String levelKey, long now, List<EntityObservation> nearby, GroupView group,
			RuleSnapshot rules) {
		return route(kind, source, sourceProfile, target, position, levelKey, now, nearby, Map.of(), group, rules);
	}

	public List<Alert> route(AlertKind kind, EntityRef source, ResolvedProfile sourceProfile, EntityRef target,
			Vec3 position, String levelKey, long now, List<EntityObservation> nearby,
			Map<EntityRef, String> recipientLevels, GroupView group, RuleSnapshot rules) {
		Objects.requireNonNull(kind, "kind");
		Objects.requireNonNull(source, "source");
		Objects.requireNonNull(sourceProfile, "sourceProfile");
		Objects.requireNonNull(levelKey, "levelKey");
		Objects.requireNonNull(nearby, "nearby");
		Objects.requireNonNull(recipientLevels, "recipientLevels");
		Objects.requireNonNull(group, "group");
		Objects.requireNonNull(rules, "rules");
		validate(levelKey, now);
		if (!sourceAllowed(kind, sourceProfile, rules)) {
			return List.of();
		}
		long cooldown = effectiveCooldown(group);
		if (inCooldown(source, kind, now, cooldown)) {
			return List.of();
		}
		return dispatch(kind, source, sourceProfile, target, position, levelKey, now, now, 1, nearby,
				recipientLevels, group, rules, cooldown, java.util.Set.of(), false);
	}

	/** Relays an incoming alert to the next hop, enforcing hop and time caps. */
	public List<Alert> relay(Alert incoming, EntityRef source, ResolvedProfile sourceProfile, Vec3 position, long now,
			List<EntityObservation> nearby, GroupView group, RuleSnapshot rules) {
		return relay(incoming, source, sourceProfile, position, now, nearby, Map.of(), group, rules);
	}

	public List<Alert> relay(Alert incoming, EntityRef source, ResolvedProfile sourceProfile, Vec3 position, long now,
			List<EntityObservation> nearby, Map<EntityRef, String> recipientLevels, GroupView group,
			RuleSnapshot rules) {
		Objects.requireNonNull(incoming, "incoming");
		Objects.requireNonNull(source, "source");
		Objects.requireNonNull(sourceProfile, "sourceProfile");
		Objects.requireNonNull(nearby, "nearby");
		Objects.requireNonNull(recipientLevels, "recipientLevels");
		Objects.requireNonNull(group, "group");
		Objects.requireNonNull(rules, "rules");
		validate(incoming.levelKey(), now);
		if (incoming.hop() >= maxHops) {
			return List.of();
		}
		if (now < incoming.createdAtTick() || now - incoming.createdAtTick() > maxPropagationTicks) {
			return List.of();
		}
		if (!sourceAllowed(incoming.kind(), sourceProfile, rules)) {
			return List.of();
		}
		long cooldown = effectiveCooldown(group);
		if (inCooldown(source, incoming.kind(), now, cooldown)) {
			return List.of();
		}
		java.util.Set<UUID> excluded = new java.util.HashSet<>();
		excluded.add(incoming.source().id());
		excluded.add(incoming.recipient().id());
		group.leader().ifPresent(leader -> excluded.add(leader.id()));
		return dispatch(incoming.kind(), source, sourceProfile, incoming.target(), position, incoming.levelKey(),
				incoming.createdAtTick(), now, incoming.hop() + 1, nearby, recipientLevels, group, rules, cooldown,
				excluded, true);
	}

	private List<Alert> dispatch(AlertKind kind, EntityRef source, ResolvedProfile sourceProfile, EntityRef target,
			Vec3 position, String levelKey, long createdAtTick, long now, int hop, List<EntityObservation> nearby,
			Map<EntityRef, String> recipientLevels, GroupView group, RuleSnapshot rules, long cooldown,
			java.util.Set<UUID> excluded, boolean relayed) {
		Map<UUID, EntityRef> recipients = new LinkedHashMap<>();
		MobCategory category = sourceProfile.base().category();

		if (category == MobCategory.ANIMAL && !sourceProfile.has(MobCapability.VILLAGER)) {
			if (kind == AlertKind.FLEEING) {
				for (int i = 0; i < nearby.size(); i++) {
					EntityObservation obs = nearby.get(i);
					if (!sameLevel(obs.entity(), levelKey, recipientLevels) || !eligibleAnimalRecipient(obs)) {
						continue;
					}
					ResolvedProfile recipientProfile = obs.profile();
					if (recipientProfile.has(MobCapability.PACK_HUNTER)) {
						continue; // predators never join prey panic
					}
					if (recipientProfile.has(MobCapability.SMALL_PREY) || recipientProfile.has(MobCapability.FLEE)) {
						addRecipient(recipients, source, obs.entity(), excluded);
					}
				}
			} else if (kind == AlertKind.ATTACKED || kind == AlertKind.SIGHTING) {
				String sourceId = sourceProfile.base().id();
				for (int i = 0; i < nearby.size(); i++) {
					EntityObservation obs = nearby.get(i);
					if (!sameLevel(obs.entity(), levelKey, recipientLevels) || !eligibleAnimalRecipient(obs)) {
						continue;
					}
					if (sourceId.equals(obs.profile().base().id())) {
						addRecipient(recipients, source, obs.entity(), excluded);
					}
				}
			}
		} else if (category == MobCategory.MONSTER) {
			if (!rules.peaceful() && !sourceProfile.neutral() && !sourceProfile.has(MobCapability.BOSS)) {
				if (kind == AlertKind.ATTACKED || kind == AlertKind.SIGHTING) {
					String sourceId = sourceProfile.base().id();
					for (int i = 0; i < nearby.size(); i++) {
						EntityObservation obs = nearby.get(i);
						if (!sameLevel(obs.entity(), levelKey, recipientLevels) || !eligibleMonsterRecipient(obs)) {
							continue;
						}
						if (sourceId.equals(obs.profile().base().id())) {
							addRecipient(recipients, source, obs.entity(), excluded);
						}
					}
					Optional<EntityRef> leader = group.leader();
					if (leader.isPresent() && !relayed) {
						EntityRef leaderRef = leader.get();
						if (!leaderRef.id().equals(source.id())
								&& sameLevel(leaderRef, levelKey, recipientLevels)) {
							addRecipient(recipients, source, leaderRef, excluded);
						}
					}
				}
			}
		}

		if (recipients.isEmpty()) {
			return List.of();
		}
		List<Alert> alerts = new ArrayList<>(recipients.size());
		for (EntityRef recipient : recipients.values()) {
			alerts.add(new Alert(kind, source, recipient, target, position, levelKey, createdAtTick, hop));
		}
		lastDispatched.put(new CooldownKey(source.id(), kind), now);
		trimCooldownMap();
		return alerts;
	}

	private boolean eligibleAnimalRecipient(EntityObservation obs) {
		ResolvedProfile p = obs.profile();
		if (!p.alive() || p.tamed() || p.neutral() || p.has(MobCapability.BOSS)
				|| p.has(MobCapability.VILLAGER)) {
			return false;
		}
		return p.base().category() == MobCategory.ANIMAL;
	}

	private boolean eligibleMonsterRecipient(EntityObservation obs) {
		ResolvedProfile p = obs.profile();
		if (!p.alive() || p.tamed() || p.has(MobCapability.BOSS) || p.neutral()) {
			return false;
		}
		return p.base().category() == MobCategory.MONSTER;
	}

	private static boolean sameLevel(EntityRef entity, String levelKey, Map<EntityRef, String> recipientLevels) {
		if (recipientLevels.isEmpty()) {
			return true;
		}
		String recipientLevel = recipientLevels.get(entity);
		if (recipientLevel == null) {
			recipientLevel = recipientLevels.get(new EntityRef(entity.id(), entity.kind()));
		}
		return recipientLevel == null || levelKey.equals(recipientLevel);
	}

	private static void addRecipient(Map<UUID, EntityRef> recipients, EntityRef source, EntityRef recipient,
			java.util.Set<UUID> excluded) {
		if (recipient == null || recipient.id().equals(source.id())) {
			return;
		}
		if (excluded != null && excluded.contains(recipient.id())) {
			return;
		}
		recipients.putIfAbsent(recipient.id(), recipient);
	}

	private boolean sourceAllowed(AlertKind kind, ResolvedProfile sourceProfile, RuleSnapshot rules) {
		if (!sourceProfile.alive() || sourceProfile.tamed() || sourceProfile.has(MobCapability.BOSS)) {
			return false;
		}
		MobCategory category = sourceProfile.base().category();
		if (rules.peaceful() && category == MobCategory.MONSTER) {
			return false;
		}
		if (category == MobCategory.ANIMAL) {
			if (sourceProfile.has(MobCapability.VILLAGER)) {
				return false;
			}
			if (kind == AlertKind.FLEEING) {
				return true;
			}
			return kind == AlertKind.ATTACKED || kind == AlertKind.SIGHTING;
		}
		if (category == MobCategory.MONSTER) {
			if (sourceProfile.neutral()) {
				return false;
			}
			return kind == AlertKind.ATTACKED || kind == AlertKind.SIGHTING;
		}
		return false;
	}

	private long effectiveCooldown(GroupView group) {
		if (group.organizationTier() >= OrganizationProfile.MIN_TIER) {
			return OrganizationProfile.forTier(group.organizationTier()).alertCooldownTicks();
		}
		return defaultSourceCooldownTicks;
	}

	private boolean inCooldown(EntityRef source, AlertKind kind, long now, long cooldownTicks) {
		if (cooldownTicks <= 0) {
			return false;
		}
		Long last = lastDispatched.get(new CooldownKey(source.id(), kind));
		if (last == null) {
			return false;
		}
		return now >= last && now - last < cooldownTicks;
	}

	private void trimCooldownMap() {
		if (lastDispatched.size() <= maxTrackedSources) {
			return;
		}
		while (lastDispatched.size() > maxTrackedSources) {
			CooldownKey oldestKey = null;
			long oldestTick = Long.MAX_VALUE;
			for (Map.Entry<CooldownKey, Long> entry : lastDispatched.entrySet()) {
				if (entry.getValue() < oldestTick) {
					oldestTick = entry.getValue();
					oldestKey = entry.getKey();
				}
			}
			if (oldestKey == null) {
				break;
			}
			lastDispatched.remove(oldestKey);
		}
	}

	private static void validate(String levelKey, long now) {
		if (levelKey == null || levelKey.isBlank()) {
			throw new IllegalArgumentException("levelKey must not be blank");
		}
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}
	}

	public void clear() {
		lastDispatched.clear();
	}

	public int trackedSourceCount() {
		return lastDispatched.size();
	}

	/** Maximum hop count configured for this router. */
	public int maxHops() {
		return maxHops;
	}

	private record CooldownKey(UUID sourceId, AlertKind kind) {
	}
}
