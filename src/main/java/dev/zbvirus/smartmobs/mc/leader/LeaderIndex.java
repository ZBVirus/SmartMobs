package dev.zbvirus.smartmobs.mc.leader;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Vec3;

/**
 * Per-level index of vanilla leaders with a bounded spatial grid for local proximity
 * queries. Updated only on entity load/unload/death, spawn, and the leader's own scheduler
 * pass; never scans the level per tick.
 */
public final class LeaderIndex {
	public static final int CELL_SIZE = 32;
	/** Bounded maximum number of indexed leaders per level. */
	public static final int MAX_LEADERS = 256;

	public record Entry(EntityRef leader, Vec3 position, long updatedTick) {
	}

	private record Cell(int x, int y, int z) {
	}

	private final Map<UUID, Entry> leaders = new LinkedHashMap<>();
	private final Map<Cell, Map<UUID, Entry>> cells = new HashMap<>();
	private long structuralVersion;
	private long positionVersion;

	public boolean put(EntityRef leader, Vec3 position, long gameTime) {
		if (leader == null || position == null) {
			return false;
		}
		Entry previous = leaders.get(leader.id());
		if (previous == null && leaders.size() >= MAX_LEADERS) {
			return false;
		}
		Entry next = new Entry(leader, position, gameTime);
		leaders.put(leader.id(), next);
		if (previous != null) {
			removeFromCell(previous);
		}
		addToCell(next);
		if (previous == null) {
			structuralVersion++;
			positionVersion++;
			return true;
		}
		if (previous.position().distanceSquared(position) > 1.0e-18) {
			positionVersion++;
		}
		return false;
	}

	public boolean remove(EntityRef leader) {
		if (leader != null) {
			return remove(leader.id());
		}
		return false;
	}

	public boolean remove(UUID id) {
		if (id == null) {
			return false;
		}
		Entry removed = leaders.remove(id);
		if (removed != null) {
			removeFromCell(removed);
			structuralVersion++;
			positionVersion++;
			return true;
		}
		return false;
	}

	public boolean updatePosition(EntityRef leader, Vec3 position, long gameTime) {
		if (leader == null || position == null) {
			return false;
		}
		Entry existing = leaders.get(leader.id());
		if (existing == null) {
			return false;
		}
		Entry next = new Entry(existing.leader(), position, gameTime);
		leaders.put(leader.id(), next);
		removeFromCell(existing);
		addToCell(next);
		if (existing.position().distanceSquared(position) > 1.0e-18) {
			positionVersion++;
		}
		return true;
	}

	public Entry entry(EntityRef leader) {
		return leader == null ? null : leaders.get(leader.id());
	}

	public boolean contains(UUID id) {
		return id != null && leaders.containsKey(id);
	}

	/** Returns indexed leaders within {@code radius} of {@code center} using local cells. */
	public List<Entry> near(Vec3 center, double radius) {
		if (center == null || !(radius >= 0.0) || !Double.isFinite(radius) || leaders.isEmpty()) {
			return List.of();
		}
		double radiusSq = radius * radius;
		int minX = cellCoord(center.x() - radius);
		int maxX = cellCoord(center.x() + radius);
		int minY = cellCoord(center.y() - radius);
		int maxY = cellCoord(center.y() + radius);
		int minZ = cellCoord(center.z() - radius);
		int maxZ = cellCoord(center.z() + radius);
		List<Entry> result = new ArrayList<>();
		for (int cx = minX; cx <= maxX; cx++) {
			for (int cy = minY; cy <= maxY; cy++) {
				for (int cz = minZ; cz <= maxZ; cz++) {
					Map<UUID, Entry> bucket = cells.get(new Cell(cx, cy, cz));
					if (bucket == null) {
						continue;
					}
					for (Entry entry : bucket.values()) {
						if (entry.position().distanceSquared(center) <= radiusSq) {
							result.add(entry);
						}
					}
				}
			}
		}
		return result;
	}

	public List<Entry> snapshot() {
		return new ArrayList<>(leaders.values());
	}

	public int size() {
		return leaders.size();
	}

	public long structuralVersion() {
		return structuralVersion;
	}

	/** Monotonic version incremented on add, remove, clear, and actual position change. */
	public long positionVersion() {
		return positionVersion;
	}

	public void clear() {
		leaders.clear();
		cells.clear();
		structuralVersion++;
		positionVersion++;
	}

	private void addToCell(Entry entry) {
		Cell cell = cellOf(entry.position());
		cells.computeIfAbsent(cell, key -> new LinkedHashMap<>()).put(entry.leader().id(), entry);
	}

	private void removeFromCell(Entry entry) {
		Cell cell = cellOf(entry.position());
		Map<UUID, Entry> bucket = cells.get(cell);
		if (bucket == null) {
			return;
		}
		bucket.remove(entry.leader().id());
		if (bucket.isEmpty()) {
			cells.remove(cell);
		}
	}

	private static Cell cellOf(Vec3 position) {
		return new Cell(cellCoord(position.x()), cellCoord(position.y()), cellCoord(position.z()));
	}

	private static int cellCoord(double value) {
		return (int) Math.floorDiv((long) Math.floor(value), CELL_SIZE);
	}
}
