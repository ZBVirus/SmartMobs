package io.github.zbvirus.smartmobs.debug;

import java.util.List;
import java.util.Locale;

/**
 * Pure formatting, filter and throttle rules for the optional debug output. No Minecraft
 * class is involved, so every rule is unit-tested directly.
 */
public final class DebugRules {
	private DebugRules() {
	}

	/**
	 * Whether a decision with this mechanic key passes the {@code debug.mechanics} filter.
	 * An empty list means every mechanic; otherwise entries are matched case-insensitively
	 * after trimming.
	 */
	public static boolean mechanicAllowed(List<String> mechanics, String mechanic) {
		if (mechanic == null) {
			return false;
		}
		if (mechanics == null || mechanics.isEmpty()) {
			return true;
		}
		for (String entry : mechanics) {
			if (entry != null && entry.trim().equalsIgnoreCase(mechanic)) {
				return true;
			}
		}
		return false;
	}

	/** Whether the shared chat cooldown is over at {@code now}. */
	public static boolean chatCooldownReady(long now, long nextAllowedTime) {
		return now >= nextAllowedTime;
	}

	/** The next game time a chat line may be sent after one at {@code now}. */
	public static long nextChatAllowed(long now, int cooldownTicks) {
		return now + Math.max(0, cooldownTicks);
	}

	/** Whether a point at the given squared distance from the mob is inside the chat radius. */
	public static boolean withinChatRadius(double distanceSquared, int chatRadius) {
		return distanceSquared <= (double) chatRadius * chatRadius;
	}

	/** The one-line body: {@code Zombie (x, y, z): detail}. */
	public static String line(String mobName, int x, int y, int z, String detail) {
		return mobName + " (" + x + ", " + y + ", " + z + "): " + detail;
	}

	/**
	 * The detail of a decision roll: {@code search roll 0.42/0.85 -> pass (no retry)} or
	 * {@code search roll 0.00/0.85 -> fail (retry 60t)}.
	 */
	public static String rollDetail(String mechanic, double rolled, double chance, boolean passed, boolean retrySet,
			int retryTicks) {
		String outcome = passed ? "pass" : "fail";
		String retry = retrySet ? "retry " + retryTicks + "t" : "no retry";
		return mechanic + " roll " + format(rolled) + "/" + format(chance) + " -> " + outcome + " (" + retry + ")";
	}

	private static String format(double value) {
		return String.format(Locale.ROOT, "%.2f", value);
	}
}
