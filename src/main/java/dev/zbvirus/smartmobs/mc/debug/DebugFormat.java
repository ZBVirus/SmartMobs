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
	 * Returns the tag supplied by {@code provider}, falling back to the canonical UUID
	 * tag when the provider is absent or returns blank.
	 */
	public static String tag(UUID id, DebugTagProvider provider) {
		if (provider == null) {
			return entityTag(id);
		}
		String value = provider.tag(id);
		if (value == null || value.isBlank()) {
			return entityTag(id);
		}
		return value.trim();
	}

	/**
	 * Builds the per-player in-world label text: the canonical {@code #tag} followed by
	 * the mob's display name when available, for example {@code #a1b2c3d4 Zombie}.
	 * A names-mode provider yields {@code Mira Hollow — Zombie}.
	 */
	public static String labelText(UUID id, String mobName) {
		return labelText(id, mobName, null);
	}

	/** Tag-provider-aware label formatting. */
	public static String labelText(UUID id, String mobName, DebugTagProvider provider) {
		String tag = tag(id, provider);
		if (mobName == null || mobName.isBlank()) {
			return tag;
		}
		return tag + separator(provider) + mobName.trim();
	}

	private static String separator(DebugTagProvider provider) {
		return provider != null && provider.usesNameStyle() ? " — " : " ";
	}

	/** Formats a position as {@code (x, y, z)} with one decimal place. */
	public static String coordinates(double x, double y, double z) {
		return "(" + formatDecimal(x) + ", " + formatDecimal(y) + ", " + formatDecimal(z) + ")";
	}

	/** Concise selection list entry: {@code #tag Name at (x, y, z)}. */
	public static String targetEntry(UUID id, String mobName, double x, double y, double z) {
		return targetEntry(id, mobName, x, y, z, null);
	}

	/** Tag-provider-aware selection list entry. */
	public static String targetEntry(UUID id, String mobName, double x, double y, double z,
			DebugTagProvider provider) {
		String name = mobName == null || mobName.isBlank() ? "Mob" : mobName.trim();
		return tag(id, provider) + separator(provider) + name + " at " + coordinates(x, y, z);
	}

	/** Concise debug event format with a short entity id when the event has an entity. */
	public static String event(DebugEvent event) {
		return event(event, null);
	}

	/** Tag-provider-aware debug event format. */
	public static String event(DebugEvent event, DebugTagProvider provider) {
		StringBuilder out = new StringBuilder("[SmartMobs] ");
		if (event.entity() != null) {
			out.append(tag(event.entity().id(), provider)).append(' ');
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
		return inspection(mobName, inspection, currentTick, null);
	}

	/** Tag-provider-aware inspection report. */
	public static String inspection(String mobName, MobInspection inspection, long currentTick,
			DebugTagProvider provider) {
		String name = mobName == null || mobName.isBlank() ? "Mob" : mobName;
		StringBuilder out = new StringBuilder();
		out.append("SmartMobs inspect: ").append(name)
				.append(" (").append(tag(inspection.entity().id(), provider)).append(')');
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
				out.append("\nTarget: ").append(formatRef(intent.target(), provider));
			}
			if (intent.destination() != null) {
				out.append("\nDestination: ").append(formatVec(intent.destination()));
			}
		}

		if (inspection.leader().isPresent() || inspection.organizationTier() > 0) {
			String leader = inspection.leader().isPresent()
					? formatRef(inspection.leader().get(), provider)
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

	private static String formatRef(EntityRef ref, DebugTagProvider provider) {
		return tag(ref.id(), provider) + " (" + ref.kind().name() + ")";
	}

	private static String formatVec(Vec3 vec) {
		return coordinates(vec.x(), vec.y(), vec.z());
	}

	private static String formatDecimal(double value) {
		return String.format(Locale.ROOT, "%.1f", value);
	}
}
