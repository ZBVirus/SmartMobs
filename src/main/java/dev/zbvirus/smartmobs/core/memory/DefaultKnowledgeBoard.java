package dev.zbvirus.smartmobs.core.memory;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.DeathSiteMemory;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.KnowledgeBoard;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Vec3;

/**
 * Shared bounded knowledge board with per-level threat facts and per-level death-site
 * ring buffers. Most recent observation wins; equal timestamps go to the lower observer
 * UUID. No facts are merged across dimensions.
 */
public final class DefaultKnowledgeBoard implements KnowledgeBoard {
	public static final int DEFAULT_MAX_THREATS_PER_LEVEL = 256;
	public static final int DEFAULT_MAX_RAW_DEATHS_PER_LEVEL = 256;
	public static final int DEFAULT_MAX_DEATH_SITES_PER_LEVEL = 64;

	private final int maxThreatsPerLevel;
	private final int maxRawDeathsPerLevel;
	private final int maxDeathSitesPerLevel;
	private final Map<String, Map<UUID, ThreatFact>> threatsByLevel = new HashMap<>();
	private final Map<String, Deque<DeathRecord>> rawDeathsByLevel = new HashMap<>();
	private final Map<String, List<DeathSiteMemory>> deathSitesByLevel = new HashMap<>();
	private String activeLevelKey;
	private MemorySettings settings;

	public DefaultKnowledgeBoard() {
		this(SmartMobsConfig.defaults());
	}

	public DefaultKnowledgeBoard(SmartMobsConfig config) {
		this(MemorySettings.fromConfig(Objects.requireNonNull(config, "config")),
				DEFAULT_MAX_THREATS_PER_LEVEL, DEFAULT_MAX_RAW_DEATHS_PER_LEVEL,
				DEFAULT_MAX_DEATH_SITES_PER_LEVEL);
	}

	public DefaultKnowledgeBoard(MemorySettings settings) {
		this(settings, DEFAULT_MAX_THREATS_PER_LEVEL, DEFAULT_MAX_RAW_DEATHS_PER_LEVEL,
				DEFAULT_MAX_DEATH_SITES_PER_LEVEL);
	}

	public DefaultKnowledgeBoard(MemorySettings settings, int maxThreatsPerLevel, int maxRawDeathsPerLevel,
			int maxDeathSitesPerLevel) {
		this.settings = Objects.requireNonNull(settings, "settings");
		if (maxThreatsPerLevel < 1 || maxRawDeathsPerLevel < 1 || maxDeathSitesPerLevel < 1) {
			throw new IllegalArgumentException("bounds must be at least 1");
		}
		this.maxThreatsPerLevel = maxThreatsPerLevel;
		this.maxRawDeathsPerLevel = maxRawDeathsPerLevel;
		this.maxDeathSitesPerLevel = maxDeathSitesPerLevel;
	}

	public void setConfig(SmartMobsConfig config) {
		this.settings = MemorySettings.fromConfig(Objects.requireNonNull(config, "config"));
	}

	public void updateConfig(SmartMobsConfig config) {
		setConfig(config);
	}

	public MemorySettings settings() {
		return settings;
	}

	@Override
	public void recordThreat(ThreatFact fact) {
		Objects.requireNonNull(fact, "fact");
		Map<UUID, ThreatFact> levelMap = threatsByLevel.computeIfAbsent(fact.levelKey(), k -> new HashMap<>());
		UUID key = fact.target().id();
		ThreatFact existing = levelMap.get(key);
		if (existing != null && ThreatFact.PRECEDENCE.compare(fact, existing) >= 0) {
			return;
		}
		levelMap.put(key, fact);
		if (levelMap.size() > maxThreatsPerLevel) {
			evictOldestThreat(levelMap);
		}
	}

	private void evictOldestThreat(Map<UUID, ThreatFact> levelMap) {
		UUID oldestKey = null;
		ThreatFact oldest = null;
		for (Map.Entry<UUID, ThreatFact> entry : levelMap.entrySet()) {
			if (oldest == null || entry.getValue().observedAtTick() < oldest.observedAtTick()) {
				oldest = entry.getValue();
				oldestKey = entry.getKey();
			}
		}
		if (oldestKey != null) {
			levelMap.remove(oldestKey);
		}
	}

	/**
	 * Selects the active/current level for unlevelled queries. When no explicit active level
	 * is set, a board holding exactly one level resolves to that level; when several levels
	 * exist the unlevelled query is treated as ambiguous and returns nothing rather than
	 * merging dimensions.
	 */
	public void setActiveLevel(String levelKey) {
		requireLevel(levelKey);
		this.activeLevelKey = levelKey;
	}

	public void clearActiveLevel() {
		this.activeLevelKey = null;
	}

	public Optional<String> activeLevel() {
		return Optional.ofNullable(activeLevelKey);
	}

	private String unlevelledScope() {
		if (activeLevelKey != null) {
			return activeLevelKey;
		}
		if (threatsByLevel.size() == 1) {
			return threatsByLevel.keySet().iterator().next();
		}
		return null;
	}

	@Override
	public Optional<ThreatFact> threatFor(EntityRef target, long now, int staleAfterTicks) {
		Objects.requireNonNull(target, "target");
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}
		if (staleAfterTicks < 0) {
			throw new IllegalArgumentException("staleAfterTicks must be non-negative");
		}
		String scope = unlevelledScope();
		if (scope == null) {
			return Optional.empty();
		}
		Map<UUID, ThreatFact> levelMap = threatsByLevel.get(scope);
		if (levelMap == null) {
			return Optional.empty();
		}
		ThreatFact fact = levelMap.get(target.id());
		if (fact == null || MobMemory.isExpired(now, fact.observedAtTick(), staleAfterTicks)) {
			return Optional.empty();
		}
		return Optional.of(fact);
	}

	public Optional<ThreatFact> threatFor(EntityRef target, String levelKey, long now, int staleAfterTicks) {
		Objects.requireNonNull(target, "target");
		requireLevel(levelKey);
		validateQuery(now, staleAfterTicks);
		Map<UUID, ThreatFact> levelMap = threatsByLevel.get(levelKey);
		if (levelMap == null) {
			return Optional.empty();
		}
		ThreatFact fact = levelMap.get(target.id());
		if (fact == null || MobMemory.isExpired(now, fact.observedAtTick(), staleAfterTicks)) {
			return Optional.empty();
		}
		return Optional.of(fact);
	}

	@Override
	public List<ThreatFact> threatsInRadius(Vec3 center, double radius, long now, int staleAfterTicks) {
		Objects.requireNonNull(center, "center");
		validateQuery(now, staleAfterTicks);
		validateRadius(radius);
		String scope = unlevelledScope();
		if (scope == null) {
			return List.of();
		}
		Map<UUID, ThreatFact> levelMap = threatsByLevel.get(scope);
		if (levelMap == null) {
			return List.of();
		}
		List<ThreatFact> result = new ArrayList<>();
		collectThreatsInRadius(levelMap, center, radius * radius, now, staleAfterTicks, result);
		result.sort(ThreatFact.PRECEDENCE);
		return result;
	}

	public List<ThreatFact> threatsInRadius(Vec3 center, String levelKey, double radius, long now,
			int staleAfterTicks) {
		Objects.requireNonNull(center, "center");
		requireLevel(levelKey);
		validateQuery(now, staleAfterTicks);
		validateRadius(radius);
		Map<UUID, ThreatFact> levelMap = threatsByLevel.get(levelKey);
		if (levelMap == null) {
			return List.of();
		}
		List<ThreatFact> result = new ArrayList<>();
		collectThreatsInRadius(levelMap, center, radius * radius, now, staleAfterTicks, result);
		result.sort(ThreatFact.PRECEDENCE);
		return result;
	}

	private void collectThreatsInRadius(Map<UUID, ThreatFact> levelMap, Vec3 center, double radiusSquared, long now,
			int staleAfterTicks, List<ThreatFact> out) {
		for (ThreatFact fact : levelMap.values()) {
			if (MobMemory.isExpired(now, fact.observedAtTick(), staleAfterTicks)) {
				continue;
			}
			if (fact.lastKnownPosition().distanceSquared(center) <= radiusSquared) {
				out.add(fact);
			}
		}
	}

	public boolean removeThreat(EntityRef target, String levelKey) {
		Objects.requireNonNull(target, "target");
		requireLevel(levelKey);
		Map<UUID, ThreatFact> levelMap = threatsByLevel.get(levelKey);
		return levelMap != null && levelMap.remove(target.id()) != null;
	}

	/**
	 * Invalidates a target. When an active level is set the removal is isolated to that
	 * level; otherwise this intentionally removes the target from every level as
	 * death/despawn cleanup.
	 */
	public boolean invalidateTarget(EntityRef target) {
		Objects.requireNonNull(target, "target");
		if (activeLevelKey != null) {
			return invalidateTarget(target, activeLevelKey);
		}
		boolean removed = false;
		for (Map<UUID, ThreatFact> levelMap : threatsByLevel.values()) {
			if (levelMap.remove(target.id()) != null) {
				removed = true;
			}
		}
		return removed;
	}

	/** Invalidates a target in a single level only. */
	public boolean invalidateTarget(EntityRef target, String levelKey) {
		Objects.requireNonNull(target, "target");
		requireLevel(levelKey);
		Map<UUID, ThreatFact> levelMap = threatsByLevel.get(levelKey);
		return levelMap != null && levelMap.remove(target.id()) != null;
	}

	@Override
	public void recordDeath(Vec3 position, String levelKey, long gameTime) {
		Objects.requireNonNull(position, "position");
		requireLevel(levelKey);
		if (gameTime < 0) {
			throw new IllegalArgumentException("gameTime must be non-negative");
		}
		MemorySettings current = settings;
		Deque<DeathRecord> raw = rawDeathsByLevel.computeIfAbsent(levelKey, k -> new ArrayDeque<>());
		raw.addLast(new DeathRecord(position, gameTime));

		long cutoff = gameTime - current.deathSiteWindowTicks();
		Iterator<DeathRecord> rawIterator = raw.iterator();
		while (rawIterator.hasNext()) {
			DeathRecord record = rawIterator.next();
			if (record.tick() < cutoff) {
				rawIterator.remove();
			}
		}
		while (raw.size() > maxRawDeathsPerLevel) {
			raw.removeFirst();
		}

		int count = 0;
		long earliest = gameTime;
		long latest = gameTime;
		double radiusSquared = current.deathSiteRadius() * current.deathSiteRadius();
		for (DeathRecord record : raw) {
			if (record.tick() > gameTime || gameTime - record.tick() > current.deathSiteWindowTicks()) {
				continue;
			}
			if (record.position().distanceSquared(position) > radiusSquared) {
				continue;
			}
			count++;
			if (record.tick() < earliest) {
				earliest = record.tick();
			}
			if (record.tick() > latest) {
				latest = record.tick();
			}
		}

		List<DeathSiteMemory> sites = deathSitesByLevel.computeIfAbsent(levelKey, k -> new ArrayList<>());
		pruneDeathSites(sites, gameTime, current.deathSiteMemoryTicks());
		if (count < current.deathSiteTriggerCount()) {
			return;
		}

		int mergeIndex = -1;
		for (int i = 0; i < sites.size(); i++) {
			if (sites.get(i).position().distanceSquared(position) <= radiusSquared) {
				mergeIndex = i;
				break;
			}
		}
		if (mergeIndex >= 0) {
			DeathSiteMemory existing = sites.get(mergeIndex);
			sites.set(mergeIndex, new DeathSiteMemory(existing.position(), levelKey,
					Math.min(existing.firstObservedTick(), earliest),
					Math.max(existing.lastObservedTick(), latest),
					Math.max(count, existing.deathCount())));
		} else {
			if (sites.size() >= maxDeathSitesPerLevel) {
				evictOldestSite(sites);
			}
			sites.add(new DeathSiteMemory(position, levelKey, earliest, latest, count));
		}
	}

	private void pruneDeathSites(List<DeathSiteMemory> sites, long now, int memoryTicks) {
		Iterator<DeathSiteMemory> iterator = sites.iterator();
		while (iterator.hasNext()) {
			if (MobMemory.isExpired(now, iterator.next().lastObservedTick(), memoryTicks)) {
				iterator.remove();
			}
		}
	}

	private void evictOldestSite(List<DeathSiteMemory> sites) {
		int oldestIndex = 0;
		long oldestTick = Long.MAX_VALUE;
		for (int i = 0; i < sites.size(); i++) {
			long tick = sites.get(i).lastObservedTick();
			if (tick < oldestTick) {
				oldestTick = tick;
				oldestIndex = i;
			}
		}
		sites.remove(oldestIndex);
	}

	public List<DeathSiteMemory> deathSitesInRadius(Vec3 center, String levelKey, double radius, long now) {
		Objects.requireNonNull(center, "center");
		requireLevel(levelKey);
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}
		if (!Double.isFinite(radius) || radius < 0.0) {
			throw new IllegalArgumentException("radius must be finite and non-negative");
		}
		List<DeathSiteMemory> sites = deathSitesByLevel.get(levelKey);
		if (sites == null) {
			return List.of();
		}
		pruneDeathSites(sites, now, settings.deathSiteMemoryTicks());
		List<DeathSiteMemory> result = new ArrayList<>();
		double radiusSquared = radius * radius;
		for (int i = 0; i < sites.size(); i++) {
			DeathSiteMemory site = sites.get(i);
			if (site.position().distanceSquared(center) <= radiusSquared) {
				result.add(site);
			}
		}
		return result;
	}

	public List<DeathSiteMemory> deathSitesInRadius(String levelKey, Vec3 center, double radius, long now) {
		return deathSitesInRadius(center, levelKey, radius, now);
	}

	public List<DeathSiteMemory> deathSitesForLevel(String levelKey, long now) {
		requireLevel(levelKey);
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}
		List<DeathSiteMemory> sites = deathSitesByLevel.get(levelKey);
		if (sites == null) {
			return List.of();
		}
		pruneDeathSites(sites, now, settings.deathSiteMemoryTicks());
		return List.copyOf(sites);
	}

	/**
	 * Convenience overload for adapters: records the death only when the profile is a
	 * qualifying wild animal (not tamed pet, monster, villager, golem, boss, or player).
	 */
	public boolean recordDeathIfWildAnimal(Vec3 position, String levelKey, long gameTime,
			dev.zbvirus.smartmobs.core.api.ResolvedProfile profile) {
		Objects.requireNonNull(profile, "profile");
		if (!dev.zbvirus.smartmobs.core.profile.ProtectionPolicy.countsForDeathSite(profile)) {
			return false;
		}
		recordDeath(position, levelKey, gameTime);
		return true;
	}

	@Override
	public void clearLevel(String levelKey) {
		requireLevel(levelKey);
		threatsByLevel.remove(levelKey);
		rawDeathsByLevel.remove(levelKey);
		deathSitesByLevel.remove(levelKey);
	}

	public int threatCount(String levelKey) {
		requireLevel(levelKey);
		Map<UUID, ThreatFact> levelMap = threatsByLevel.get(levelKey);
		return levelMap == null ? 0 : levelMap.size();
	}

	public int rawDeathCount(String levelKey) {
		requireLevel(levelKey);
		Deque<DeathRecord> raw = rawDeathsByLevel.get(levelKey);
		return raw == null ? 0 : raw.size();
	}

	public int deathSiteCount(String levelKey) {
		requireLevel(levelKey);
		List<DeathSiteMemory> sites = deathSitesByLevel.get(levelKey);
		return sites == null ? 0 : sites.size();
	}

	private static void requireLevel(String levelKey) {
		Objects.requireNonNull(levelKey, "levelKey");
		if (levelKey.isBlank()) {
			throw new IllegalArgumentException("levelKey must not be blank");
		}
	}

	private static void validateQuery(long now, int staleAfterTicks) {
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}
		if (staleAfterTicks < 0) {
			throw new IllegalArgumentException("staleAfterTicks must be non-negative");
		}
	}

	private static void validateRadius(double radius) {
		if (!Double.isFinite(radius) || radius < 0.0) {
			throw new IllegalArgumentException("radius must be finite and non-negative");
		}
	}

	private record DeathRecord(Vec3 position, long tick) {
	}
}
