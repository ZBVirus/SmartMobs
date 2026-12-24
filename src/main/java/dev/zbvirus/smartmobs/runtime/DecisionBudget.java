package dev.zbvirus.smartmobs.runtime;

/**
 * Pure per-tick decision budget with a separate capped emergency lane.
 *
 * <p>Normal capacity and emergency capacity are reset each tick. When {@link #tryConsumeNormal()}
 * or {@link #tryConsumeEmergency()} returns false the caller leaves the corresponding work
 * queued, which is the carry-over mechanism. {@link #carryOverCount(int, int)} exposes the
 * arithmetic for tests.
 */
public final class DecisionBudget {
	private int normalCapacity;
	private int emergencyCapacity;
	private int normalUsed;
	private int emergencyUsed;

	public void beginTick(int normalCapacity, int emergencyCapacity) {
		if (normalCapacity < 0 || emergencyCapacity < 0) {
			throw new IllegalArgumentException("budgets must be non-negative");
		}
		this.normalCapacity = normalCapacity;
		this.emergencyCapacity = emergencyCapacity;
		this.normalUsed = 0;
		this.emergencyUsed = 0;
	}

	public boolean tryConsumeNormal() {
		if (normalUsed >= normalCapacity) {
			return false;
		}
		normalUsed++;
		return true;
	}

	public boolean tryConsumeEmergency() {
		if (emergencyUsed >= emergencyCapacity) {
			return false;
		}
		emergencyUsed++;
		return true;
	}

	public int normalCapacity() {
		return normalCapacity;
	}

	public int emergencyCapacity() {
		return emergencyCapacity;
	}

	public int normalUsed() {
		return normalUsed;
	}

	public int emergencyUsed() {
		return emergencyUsed;
	}

	public int normalRemaining() {
		return Math.max(0, normalCapacity - normalUsed);
	}

	public int emergencyRemaining() {
		return Math.max(0, emergencyCapacity - emergencyUsed);
	}

	/** Number of due decisions that must carry over to the next tick. */
	public static int carryOverCount(int dueCount, int capacity) {
		if (dueCount < 0 || capacity < 0) {
			throw new IllegalArgumentException("values must be non-negative");
		}
		return Math.max(0, dueCount - capacity);
	}

	/** Number of decisions admitted this tick from a due list using a hard capacity. */
	public static int admittedCount(int dueCount, int carriedOver, int capacity) {
		if (dueCount < 0 || carriedOver < 0 || capacity < 0) {
			throw new IllegalArgumentException("values must be non-negative");
		}
		long total = (long) dueCount + (long) carriedOver;
		return (int) Math.min(total, (long) capacity);
	}
}
