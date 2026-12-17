package io.github.zbvirus.smartmobs.place;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The session-only death memory of the place memory mechanic: a small list of remembered
 * danger spots. Recording a death adds it to the nearest spot of the same entity type in
 * the same dimension when it lies inside that spot's radius and inside its decay time;
 * otherwise it starts a new pending spot. A spot becomes active once it holds the
 * configured number of deaths inside the decay time, and stays active until its newest
 * death decays. The list is capped at {@code maxRememberedSpots} and the oldest spot is
 * evicted first. No Minecraft class is involved; positions, times and levels are passed in
 * by the server code.
 */
public final class PlaceMemory {
	private final List<Entry> entries = new ArrayList<>();
	private long nextId = 1;

	/** A remembered spot as seen by the rules and the server code. */
	public record Spot(long id, String dimension, String typeId, double x, double y, double z, long createdAt,
			long lastDeathTime, int deaths, boolean active, double radius, long decayTicks) {
	}

	private static final class Entry {
		private final long id;
		private final String dimension;
		private final String typeId;
		private final double x;
		private final double y;
		private final double z;
		private final long createdAt;
		private long lastDeathTime;
		private int deaths;
		private boolean active;
		private double radius;
		private long decayTicks;
		private final List<Long> deathTimes = new ArrayList<>();

		private Entry(long id, String dimension, String typeId, double x, double y, double z, long now, double radius,
				long decayTicks) {
			this.id = id;
			this.dimension = dimension;
			this.typeId = typeId;
			this.x = x;
			this.y = y;
			this.z = z;
			this.createdAt = now;
			this.lastDeathTime = now;
			this.deaths = 1;
			this.radius = radius;
			this.decayTicks = decayTicks;
		}

		private boolean expired(long now) {
			return now >= lastDeathTime && now - lastDeathTime >= decayTicks;
		}

		private Spot snapshot() {
			return new Spot(id, dimension, typeId, x, y, z, createdAt, lastDeathTime, deaths, active, radius, decayTicks);
		}

		private double distanceSquared(double px, double pz) {
			double dx = px - x;
			double dz = pz - z;
			return dx * dx + dz * dz;
		}
	}

	/**
	 * Records one death of a mob at a position and time. Deaths below the mechanic's base
	 * level, of a skipped type, or while the mechanic is off are ignored (nothing runs at
	 * pressure level 1). A death within the radius of an existing spot of the same type and
	 * dimension joins it; otherwise a new spot is started. The threshold is checked with the
	 * deaths still inside the decay time at {@code now}, and the oldest spot is evicted when
	 * the cap is exceeded.
	 */
	public void recordDeath(String dimension, String typeId, double x, double y, double z, long now, int level,
			PlaceMemoryTuning tuning) {
		if (!tuning.activeAt(level) || tuning.isSkipped(typeId)) {
			return;
		}
		purge(now);

		double newRadius = tuning.radiusFor(level);
		long newDecay = tuning.decayTicksFor(level);
		Entry nearest = null;
		double nearestDistance = Double.POSITIVE_INFINITY;
		for (Entry entry : entries) {
			if (!entry.dimension.equals(dimension) || !entry.typeId.equals(typeId)) {
				continue;
			}
			double effectiveRadius = Math.max(entry.radius, newRadius);
			double distance = entry.distanceSquared(x, z);
			if (distance <= effectiveRadius * effectiveRadius && distance < nearestDistance) {
				nearestDistance = distance;
				nearest = entry;
			}
		}

		if (nearest == null) {
			Entry created = new Entry(nextId++, dimension, typeId, x, y, z, now, newRadius, newDecay);
			if (tuning.threshold() <= 1) {
				created.active = true;
			} else {
				created.deathTimes.add(now);
			}
			entries.add(created);
		} else {
			nearest.radius = Math.max(nearest.radius, newRadius);
			nearest.decayTicks = Math.max(nearest.decayTicks, newDecay);
			nearest.lastDeathTime = now;
			nearest.deaths++;
			if (!nearest.active) {
				long decayTicks = nearest.decayTicks;
				nearest.deathTimes.removeIf(time -> now >= time && now - time >= decayTicks);
				nearest.deathTimes.add(now);
				if (nearest.deathTimes.size() >= tuning.threshold()) {
					nearest.active = true;
					nearest.deathTimes.clear();
				}
			}
		}

		enforceCap(tuning.maxRememberedSpots());
	}

	/** Removes every spot whose newest death has decayed at {@code now}. */
	public void purge(long now) {
		entries.removeIf(entry -> entry.expired(now));
	}

	/** Removes every remembered spot. Called when the server stops; nothing survives it. */
	public void clear() {
		entries.clear();
		nextId = 1;
	}

	/**
	 * The nearest active spot of the given entity type and dimension whose centre is closer
	 * than {@code radius} blocks to the point, or empty if there is none.
	 */
	public Optional<Spot> activeSpotNear(String dimension, String typeId, double x, double z, long now, double radius) {
		purge(now);
		Entry best = null;
		double bestDistance = Double.POSITIVE_INFINITY;
		double radiusSquared = radius * radius;
		for (Entry entry : entries) {
			if (!entry.active || !entry.dimension.equals(dimension) || !entry.typeId.equals(typeId)) {
				continue;
			}
			double distance = entry.distanceSquared(x, z);
			if (distance >= radiusSquared) {
				continue;
			}
			if (distance < bestDistance || distance == bestDistance && best != null && entry.id < best.id) {
				bestDistance = distance;
				best = entry;
			}
		}
		return Optional.ofNullable(best).map(Entry::snapshot);
	}

	/**
	 * The entity types that have an active spot in the dimension whose centre is closer than
	 * {@code radius} blocks to the point. Used to filter the monsters queried around a player
	 * without a map lookup per monster.
	 */
	public Set<String> activeTypesNear(String dimension, double x, double z, long now, double radius) {
		purge(now);
		Set<String> types = new LinkedHashSet<>();
		double radiusSquared = radius * radius;
		for (Entry entry : entries) {
			if (!entry.active || !entry.dimension.equals(dimension)) {
				continue;
			}
			if (entry.distanceSquared(x, z) < radiusSquared) {
				types.add(entry.typeId);
			}
		}
		return types;
	}

	/**
	 * The active spot of the given type and dimension whose centre is closer than
	 * {@code radius} blocks to the horizontal line segment from the start to the end, or
	 * empty. The spot nearest the segment (then nearest the segment's start) is returned.
	 */
	public Optional<Spot> activeSpotOnSegment(String dimension, String typeId, double startX, double startZ,
			double endX, double endZ, long now, double radius) {
		purge(now);
		Entry best = null;
		double bestSegmentDistance = Double.POSITIVE_INFINITY;
		double bestStartDistance = Double.POSITIVE_INFINITY;
		double radiusSquared = radius * radius;
		for (Entry entry : entries) {
			if (!entry.active || !entry.dimension.equals(dimension) || !entry.typeId.equals(typeId)) {
				continue;
			}
			double segmentDistance = PlaceMemoryRules.distanceSquaredToSegment(entry.x, entry.z, startX, startZ, endX,
					endZ);
			if (segmentDistance >= radiusSquared) {
				continue;
			}
			double startDistance = entry.distanceSquared(startX, startZ);
			if (segmentDistance < bestSegmentDistance || segmentDistance == bestSegmentDistance
					&& (startDistance < bestStartDistance || startDistance == bestStartDistance && best != null
							&& entry.id < best.id)) {
				bestSegmentDistance = segmentDistance;
				bestStartDistance = startDistance;
				best = entry;
			}
		}
		return Optional.ofNullable(best).map(Entry::snapshot);
	}

	/** The active spot with this id, or empty when it has decayed or been evicted. */
	public Optional<Spot> activeSpot(long id, long now) {
		purge(now);
		for (Entry entry : entries) {
			if (entry.id == id && entry.active) {
				return Optional.of(entry.snapshot());
			}
		}
		return Optional.empty();
	}

	/** How many spots are remembered now, active or pending. */
	public int size() {
		return entries.size();
	}

	/** How many active spots there are at {@code now}. */
	public int activeSpotCount(long now) {
		purge(now);
		int count = 0;
		for (Entry entry : entries) {
			if (entry.active) {
				count++;
			}
		}
		return count;
	}

	private void enforceCap(int maxSpots) {
		while (entries.size() > maxSpots) {
			Entry oldest = entries.getFirst();
			for (Entry entry : entries) {
				if (entry.createdAt < oldest.createdAt
						|| entry.createdAt == oldest.createdAt && entry.id < oldest.id) {
					oldest = entry;
				}
			}
			entries.remove(oldest);
		}
	}
}
