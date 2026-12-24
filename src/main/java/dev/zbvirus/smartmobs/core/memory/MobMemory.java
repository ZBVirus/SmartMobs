package dev.zbvirus.smartmobs.core.memory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.DeathSiteMemory;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.MemoryView;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.ThreatFact;

/**
 * Per-entity expiring memory of attacker grudges, last-known positions, and optional
 * death-site references. All maps are bounded and expired lazily on access/record.
 */
public final class MobMemory {
	public static final int DEFAULT_MAX_TRACKED_TARGETS = 32;
	public static final int DEFAULT_MAX_DEATH_SITES = 64;

	private final int maxTrackedTargets;
	private final int maxDeathSites;
	private final Map<UUID, ThreatFact> attackerGrudges = new HashMap<>();
	private final Map<UUID, ThreatFact> lastKnownPositions = new HashMap<>();
	private final List<DeathSiteMemory> deathSites = new ArrayList<>();

	public MobMemory() {
		this(DEFAULT_MAX_TRACKED_TARGETS, DEFAULT_MAX_DEATH_SITES);
	}

	public MobMemory(int maxTrackedTargets) {
		this(maxTrackedTargets, DEFAULT_MAX_DEATH_SITES);
	}

	public MobMemory(int maxTrackedTargets, int maxDeathSites) {
		if (maxTrackedTargets < 1 || maxDeathSites < 1) {
			throw new IllegalArgumentException("bounds must be at least 1");
		}
		this.maxTrackedTargets = maxTrackedTargets;
		this.maxDeathSites = maxDeathSites;
	}

	public void recordAttacker(ThreatFact fact) {
		record(attackerGrudges, fact);
	}

	public void recordLastKnown(ThreatFact fact) {
		record(lastKnownPositions, fact);
	}

	public void recordDeathSite(DeathSiteMemory site) {
		Objects.requireNonNull(site, "site");
		DeathSiteMemory existing = null;
		Iterator<DeathSiteMemory> iterator = deathSites.iterator();
		while (iterator.hasNext()) {
			DeathSiteMemory candidate = iterator.next();
			if (candidate.levelKey().equals(site.levelKey())
					&& candidate.position().distanceSquared(site.position()) <= 1.0e-9) {
				existing = candidate;
				iterator.remove();
				break;
			}
		}
		if (existing != null) {
			site = new DeathSiteMemory(existing.position(), site.levelKey(),
					Math.min(existing.firstObservedTick(), site.firstObservedTick()),
					Math.max(existing.lastObservedTick(), site.lastObservedTick()),
					Math.max(existing.deathCount(), site.deathCount()));
		}
		deathSites.add(site);
		if (deathSites.size() > maxDeathSites) {
			evictOldestDeathSite();
		}
	}

	private void record(Map<UUID, ThreatFact> map, ThreatFact fact) {
		Objects.requireNonNull(fact, "fact");
		UUID key = fact.target().id();
		ThreatFact existing = map.get(key);
		if (existing == null || ThreatFact.PRECEDENCE.compare(fact, existing) < 0) {
			map.put(key, fact);
			if (map.size() > maxTrackedTargets) {
				evictOldest(map);
			}
		}
	}

	private void evictOldest(Map<UUID, ThreatFact> map) {
		UUID oldestKey = null;
		ThreatFact oldest = null;
		for (Map.Entry<UUID, ThreatFact> entry : map.entrySet()) {
			if (oldest == null || entry.getValue().observedAtTick() < oldest.observedAtTick()) {
				oldest = entry.getValue();
				oldestKey = entry.getKey();
			}
		}
		if (oldestKey != null) {
			map.remove(oldestKey);
		}
	}

	private void evictOldestDeathSite() {
		int oldestIndex = 0;
		long oldestTick = Long.MAX_VALUE;
		for (int i = 0; i < deathSites.size(); i++) {
			long tick = deathSites.get(i).lastObservedTick();
			if (tick < oldestTick) {
				oldestTick = tick;
				oldestIndex = i;
			}
		}
		deathSites.remove(oldestIndex);
	}

	public Optional<ThreatFact> attackerOf(EntityRef target, long now, SmartMobsConfig config) {
		Objects.requireNonNull(target, "target");
		Objects.requireNonNull(config, "config");
		ThreatFact fact = attackerGrudges.get(target.id());
		if (fact == null || isExpired(now, fact.observedAtTick(), config.memoryAttackerGrudgeTicks())) {
			return Optional.empty();
		}
		return Optional.of(fact);
	}

	public Optional<ThreatFact> lastKnownOf(EntityRef target, long now, SmartMobsConfig config) {
		Objects.requireNonNull(target, "target");
		Objects.requireNonNull(config, "config");
		ThreatFact fact = lastKnownPositions.get(target.id());
		if (fact == null || isExpired(now, fact.observedAtTick(), config.memoryLastKnownTicks())) {
			return Optional.empty();
		}
		return Optional.of(fact);
	}

	public Optional<ThreatFact> latestAttacker(long now, SmartMobsConfig config) {
		Objects.requireNonNull(config, "config");
		ThreatFact best = null;
		for (ThreatFact fact : attackerGrudges.values()) {
			if (isExpired(now, fact.observedAtTick(), config.memoryAttackerGrudgeTicks())) {
				continue;
			}
			if (best == null || ThreatFact.PRECEDENCE.compare(fact, best) < 0) {
				best = fact;
			}
		}
		return Optional.ofNullable(best);
	}

	public MemoryView view(long now, SmartMobsConfig config) {
		return view(now, config, List.of());
	}

	public MemoryView view(long now, SmartMobsConfig config, List<DeathSiteMemory> externalDeathSites) {
		Objects.requireNonNull(config, "config");
		Objects.requireNonNull(externalDeathSites, "externalDeathSites");
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}

		List<ThreatFact> grudges = unexpiredFacts(attackerGrudges, now, config.memoryAttackerGrudgeTicks());
		List<ThreatFact> known = unexpiredFacts(lastKnownPositions, now, config.memoryLastKnownTicks());

		List<DeathSiteMemory> sites = new ArrayList<>(deathSites.size() + externalDeathSites.size());
		Iterator<DeathSiteMemory> ownIterator = deathSites.iterator();
		while (ownIterator.hasNext()) {
			DeathSiteMemory site = ownIterator.next();
			if (isExpired(now, site.lastObservedTick(), config.memoryDeathSiteMemoryTicks())) {
				ownIterator.remove();
			} else {
				sites.add(site);
			}
		}
		for (int i = 0; i < externalDeathSites.size(); i++) {
			DeathSiteMemory site = externalDeathSites.get(i);
			if (site != null && !isExpired(now, site.lastObservedTick(), config.memoryDeathSiteMemoryTicks())) {
				sites.add(site);
			}
		}
		return new MemoryView(grudges, known, sites, now);
	}

	private List<ThreatFact> unexpiredFacts(Map<UUID, ThreatFact> map, long now, int ttl) {
		List<ThreatFact> result = new ArrayList<>(map.size());
		Iterator<Map.Entry<UUID, ThreatFact>> iterator = map.entrySet().iterator();
		while (iterator.hasNext()) {
			ThreatFact fact = iterator.next().getValue();
			if (isExpired(now, fact.observedAtTick(), ttl)) {
				iterator.remove();
			} else {
				result.add(fact);
			}
		}
		result.sort(ThreatFact.PRECEDENCE);
		return result;
	}

	public void prune(long now, SmartMobsConfig config) {
		Objects.requireNonNull(config, "config");
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}
		pruneMap(attackerGrudges, now, config.memoryAttackerGrudgeTicks());
		pruneMap(lastKnownPositions, now, config.memoryLastKnownTicks());
		Iterator<DeathSiteMemory> iterator = deathSites.iterator();
		while (iterator.hasNext()) {
			if (isExpired(now, iterator.next().lastObservedTick(), config.memoryDeathSiteMemoryTicks())) {
				iterator.remove();
			}
		}
	}

	private void pruneMap(Map<UUID, ThreatFact> map, long now, int ttl) {
		Iterator<Map.Entry<UUID, ThreatFact>> iterator = map.entrySet().iterator();
		while (iterator.hasNext()) {
			if (isExpired(now, iterator.next().getValue().observedAtTick(), ttl)) {
				iterator.remove();
			}
		}
	}

	/**
	 * Removes attacker-grudge and last-known facts for one target UUID. Used when a death
	 * tombstone is evicted so the evicted dead target cannot re-enter memory from stale facts.
	 */
	public boolean removeTarget(UUID targetId) {
		if (targetId == null) {
			return false;
		}
		boolean removed = attackerGrudges.remove(targetId) != null;
		removed |= lastKnownPositions.remove(targetId) != null;
		return removed;
	}

	public void clear() {
		attackerGrudges.clear();
		lastKnownPositions.clear();
		deathSites.clear();
	}

	public int attackerCount() {
		return attackerGrudges.size();
	}

	public int lastKnownCount() {
		return lastKnownPositions.size();
	}

	public int deathSiteCount() {
		return deathSites.size();
	}

	static boolean isExpired(long now, long observedAtTick, int ttl) {
		return now >= observedAtTick && now - observedAtTick > ttl;
	}
}
