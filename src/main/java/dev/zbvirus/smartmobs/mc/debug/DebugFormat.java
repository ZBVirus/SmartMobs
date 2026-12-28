package dev.zbvirus.smartmobs.mc.debug;

import java.util.Locale;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.DebugEvent;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.MobInspection;
import dev.zbvirus.smartmobs.core.api.Vec3;

/**
 * Pure debug message and inspection formatting helpers (no Minecraft classes).
 */
public final class DebugFormat {
	public static final int SHORT_ID_LENGTH = 8;

	private DebugFormat() {
	}

	/** Returns the first eight hex characters of an entity UUID. */
	public static String shortEntityId(UUID id) {
		if (id == null) {
			return "unknown";
		}
		String value = id.toString();
		return value.length() <= SHORT_ID_LENGTH ? value : value.substring(0, SHORT_ID_LENGTH);
	}

	/**
	 * Returns the single canonical short entity tag, for example {@code #a1b2c3d4}.
	 * Debug text, command feedback, selection feedback, and in-world labels all use this
	 * helper so the tag always matches.
	 */
	public static String entityTag(UUID id) {
		return "#" + shortEntityId(id);
	}

	/**
	 * Builds the per-player in-world label text: the canonical {@code #tag} followed by
	 * the mob's display name when available, for example {@code #a1b2c3d4 Zombie}.
	 */
	public static String labelText(UUID id, String mobName) {
		String tag = entityTag(id);
		if (mobName == null || mobName.isBlank()) {
			return tag;
		}
		return tag + " " + mobName.trim();
	}

	/** Formats a position as {@code (x, y, z)} with one decimal place. */
	public static String coordinates(double x, double y, double z) {
		return "(" + formatDecimal(x) + ", " + formatDecimal(y) + ", " + formatDecimal(z) + ")";
	}

	/** Concise selection list entry: {@code #tag Name at (x, y, z)}. */
	public static String targetEntry(UUID id, String mobName, double x, double y, double z) {
		String name = mobName == null || mobName.isBlank() ? "Mob" : mobName.trim();
		return entityTag(id) + " " + name + " at " + coordinates(x, y, z);
	}

	/** Concise debug event format with a short entity id when the event has an entity. */
	public static String event(DebugEvent event) {
		StringBuilder out = new StringBuilder("[SmartMobs] ");
		if (event.entity() != null) {
			out.append(entityTag(event.entity().id())).append(' ');
		}
		out.append(event.category()).append(": ").append(event.message());
		return out.toString();
	}

	/** Clear message shown when an entity has no runtime inspection data. */
	public static String noInspection(String mobName) {
		String name = mobName == null || mobName.isBlank() ? "that entity" : mobName;
		return "[SmartMobs] No inspection data for " + name
				+ " (unknown, tamed, protected, or not tracked).";
	}

	/** Formats a concise multiline inspection report. */
	public static String inspection(String mobName, MobInspection inspection, long currentTick) {
		String name = mobName == null || mobName.isBlank() ? "Mob" : mobName;
		StringBuilder out = new StringBuilder();
		out.append("SmartMobs inspect: ").append(name)
				.append(" (").append(entityTag(inspection.entity().id())).append(')');
		out.append("\nProfile: ").append(inspection.profile().base().id());

		Intent intent = inspection.intent();
		if (intent == null) {
			out.append("\nIntent: none");
		} else {
			out.append("\nIntent: ").append(intent.kind().name())
					.append(" [").append(intent.urgency().name()).append(']')
					.append(" score=").append(formatDecimal(inspection.intentScore()))
					.append(" reason=").append(intent.reason());
			if (intent.target() != null) {
				out.append("\nTarget: ").append(formatRef(intent.target()));
			}
			if (intent.destination() != null) {
				out.append("\nDestination: ").append(formatVec(intent.destination()));
			}
		}

		if (inspection.leader().isPresent() || inspection.organizationTier() > 0) {
			String leader = inspection.leader().isPresent()
					? formatRef(inspection.leader().get())
					: "none";
			out.append("\nLeader: ").append(leader)
					.append(", organization tier ").append(inspection.organizationTier());
		}

		if (inspection.decisionTick() <= 0) {
			out.append("\nLast decision: none");
		} else {
			long age = Math.max(0L, currentTick - inspection.decisionTick());
			out.append("\nLast decision: tick ").append(inspection.decisionTick())
					.append(" (age ").append(age).append(" ticks)");
		}
		out.append("\nSummary: ").append(inspection.summary());
		return out.toString();
	}

	private static String formatRef(EntityRef ref) {
		return entityTag(ref.id()) + " (" + ref.kind().name() + ")";
	}

	private static String formatVec(Vec3 vec) {
		return coordinates(vec.x(), vec.y(), vec.z());
	}

	private static String formatDecimal(double value) {
		return String.format(Locale.ROOT, "%.1f", value);
	}
}
