package io.github.zbvirus.smartmobs.cover;

import java.lang.reflect.Method;

import net.minecraft.world.entity.LivingEntity;

/**
 * Optional links to mechanics that live in separate packages and may or may not be present
 * in a given build: place memory (remembered danger spots a waypoint must avoid) and threat
 * assessment (a hesitating monster is not steered). Both are resolved once by class name
 * and reflection; when the class or method is absent the check simply returns false, so the
 * cover package compiles and runs without those packages.
 */
final class CoverBridges {
	private static final String PLACE_MANAGER = "io.github.zbvirus.smartmobs.place.PlaceMemoryManager";
	private static final String THREAT_MANAGER = "io.github.zbvirus.smartmobs.threat.ThreatManager";

	private static final Method PLACE_ENABLED;
	private static final Method PLACE_BLOCKED;
	private static final Method THREAT_HESITATING;

	static {
		PLACE_ENABLED = findStatic(PLACE_MANAGER, "isEnabled");
		PLACE_BLOCKED = findStatic(PLACE_MANAGER, "isBlockedFor", LivingEntity.class, int.class, double.class,
				double.class, long.class);
		THREAT_HESITATING = findStatic(THREAT_MANAGER, "isHesitating", LivingEntity.class);
	}

	private CoverBridges() {
	}

	/**
	 * Whether the point is inside an active remembered danger spot of the monster's type when
	 * the place memory package is present and switched on. Any reflection failure is treated
	 * as not blocked.
	 */
	static boolean inRememberedDangerSpot(LivingEntity mob, int level, double x, double z, long now) {
		if (PLACE_ENABLED == null || PLACE_BLOCKED == null) {
			return false;
		}
		try {
			Object enabled = PLACE_ENABLED.invoke(null);
			if (!(enabled instanceof Boolean running) || !running) {
				return false;
			}
			Object blocked = PLACE_BLOCKED.invoke(null, mob, level, x, z, now);
			return blocked instanceof Boolean value && value;
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			return false;
		}
	}

	/** Whether the monster is hesitating under threat assessment when that package is present. */
	static boolean isHesitating(LivingEntity mob) {
		if (THREAT_HESITATING == null) {
			return false;
		}
		try {
			Object hesitating = THREAT_HESITATING.invoke(null, mob);
			return hesitating instanceof Boolean value && value;
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			return false;
		}
	}

	private static Method findStatic(String className, String methodName, Class<?>... parameters) {
		try {
			Class<?> type = Class.forName(className, false, CoverBridges.class.getClassLoader());
			Method method = type.getMethod(methodName, parameters);
			if (method.getReturnType() != boolean.class && method.getReturnType() != Boolean.class) {
				return null;
			}
			return method;
		} catch (ClassNotFoundException | NoSuchMethodException | RuntimeException | LinkageError e) {
			return null;
		}
	}
}
