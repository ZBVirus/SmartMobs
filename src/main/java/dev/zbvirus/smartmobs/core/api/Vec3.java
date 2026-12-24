package dev.zbvirus.smartmobs.core.api;

/** Immutable finite 3D position or vector. */
public record Vec3(double x, double y, double z) {
	public Vec3 {
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
			throw new IllegalArgumentException("Vec3 components must be finite");
		}
	}

	public Vec3 add(Vec3 other) {
		return new Vec3(x + other.x, y + other.y, z + other.z);
	}

	public Vec3 subtract(Vec3 other) {
		return new Vec3(x - other.x, y - other.y, z - other.z);
	}

	public double distanceSquared(Vec3 other) {
		double dx = x - other.x;
		double dy = y - other.y;
		double dz = z - other.z;
		return dx * dx + dy * dy + dz * dz;
	}

	public double distance(Vec3 other) {
		return Math.sqrt(distanceSquared(other));
	}

	public double horizontalDistanceSquared(Vec3 other) {
		double dx = x - other.x;
		double dz = z - other.z;
		return dx * dx + dz * dz;
	}
}
