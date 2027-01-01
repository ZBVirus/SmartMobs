package dev.zbvirus.smartmobs.mc.debug;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.zbvirus.smartmobs.core.api.DebugEvent;
import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.DirectiveAuthority;
import dev.zbvirus.smartmobs.core.api.DirectiveKind;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.FlankWhy;
import dev.zbvirus.smartmobs.core.api.GroupDirective;
import dev.zbvirus.smartmobs.core.api.GroupWhy;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.LeaderWhy;
import dev.zbvirus.smartmobs.core.api.MobInspection;
import dev.zbvirus.smartmobs.core.api.MobWhy;
import dev.zbvirus.smartmobs.core.api.PackTargetAuthority;
import dev.zbvirus.smartmobs.core.api.PackWhy;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.decision.DestinationCommitment;
import dev.zbvirus.smartmobs.core.explain.ChangeCause;
import dev.zbvirus.smartmobs.core.explain.ChangeDomain;
import dev.zbvirus.smartmobs.core.explain.ChangeExplanation;
import dev.zbvirus.smartmobs.core.explain.DecisionMethod;
import dev.zbvirus.smartmobs.core.explain.DirectiveChangeKind;
import dev.zbvirus.smartmobs.core.explain.DirectiveRationale;
import dev.zbvirus.smartmobs.core.explain.ExplanationText;
import dev.zbvirus.smartmobs.core.explain.FlankReason;
import dev.zbvirus.smartmobs.core.explain.LeaderAssignmentReason;
import dev.zbvirus.smartmobs.core.explain.PackAlphaReason;
import dev.zbvirus.smartmobs.core.explain.PackStatusReason;
import dev.zbvirus.smartmobs.core.explain.PackTargetReason;
import dev.zbvirus.smartmobs.core.explain.TriggerSource;
import dev.zbvirus.smartmobs.core.target.TargetSelection;
import dev.zbvirus.smartmobs.core.target.TargetSource;

/**
 * Pure debug message and inspection formatting helpers (no Minecraft classes).
 */
public final class DebugFormat {
	public static final int SHORT_ID_LENGTH = 8;
	private static final Pattern UUID_PATTERN = Pattern.compile(
			"[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
	private static final List<TokenPattern> EVENT_TOKEN_PATTERNS = buildEventTokenPatterns();

	private record TokenPattern(Pattern pattern, String replacement) {
	}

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

	/** Tag-provider-aware debug event format with compact sorted, sanitized event data. */
	public static String event(DebugEvent event, DebugTagProvider provider) {
		StringBuilder out = new StringBuilder("[SmartMobs] ");
		if (event.entity() != null) {
			out.append(tag(event.entity().id(), provider)).append(' ');
		}
		out.append(event.category()).append(": ").append(sanitizeEventText(event.message(), provider));
		if (!event.data().isEmpty()) {
			out.append(" [");
			boolean first = true;
			for (Map.Entry<String, String> entry : new TreeMap<>(event.data()).entrySet()) {
				if (!first) {
					out.append(", ");
				}
				out.append(entry.getKey()).append('=')
						.append(sanitizeEventValue(entry.getValue(), provider));
				first = false;
			}
			out.append(']');
		}
		return out.toString();
	}

	private static String sanitizeEventValue(String value, DebugTagProvider provider) {
		if (value == null || value.isEmpty()) {
			return "";
		}
		String trimmed = value.trim();
		if (UUID_PATTERN.matcher(trimmed).matches()) {
			try {
				return tag(UUID.fromString(trimmed), provider);
			} catch (IllegalArgumentException e) {
				return trimmed;
			}
		}
		return sanitizeEventText(value, provider);
	}

	private static String sanitizeEventText(String text, DebugTagProvider provider) {
		if (text == null || text.isEmpty()) {
			return "";
		}
		return humanizeEventTokens(maskUuids(text, provider));
	}

	private static String humanizeEventTokens(String text) {
		String result = text;
		for (TokenPattern token : EVENT_TOKEN_PATTERNS) {
			result = token.pattern().matcher(result)
					.replaceAll(Matcher.quoteReplacement(token.replacement()));
		}
		return result;
	}

	private static List<TokenPattern> buildEventTokenPatterns() {
		Map<String, String> labels = new LinkedHashMap<>();
		for (ChangeCause cause : ChangeCause.values()) {
			labels.putIfAbsent(cause.name(), ExplanationText.label(cause));
		}
		for (ChangeDomain domain : ChangeDomain.values()) {
			labels.putIfAbsent(domain.name(), ExplanationText.label(domain));
		}
		for (TriggerSource source : TriggerSource.values()) {
			labels.putIfAbsent(source.name(), ExplanationText.label(source));
		}
		for (TargetSource source : TargetSource.values()) {
			labels.putIfAbsent(source.name(), ExplanationText.label(source));
		}
		for (DecisionMethod method : DecisionMethod.values()) {
			labels.putIfAbsent(method.name(), ExplanationText.label(method));
		}
		for (IntentKind kind : IntentKind.values()) {
			labels.putIfAbsent(kind.name(), ExplanationText.label(kind));
		}
		for (Urgency urgency : Urgency.values()) {
			labels.putIfAbsent(urgency.name(), ExplanationText.label(urgency));
		}
		for (DestinationKind kind : DestinationKind.values()) {
			labels.putIfAbsent(kind.name(), ExplanationText.label(kind));
		}
		for (EntityKind kind : EntityKind.values()) {
			labels.putIfAbsent(kind.name(), ExplanationText.label(kind));
		}
		for (DirectiveKind kind : DirectiveKind.values()) {
			labels.putIfAbsent(kind.name(), ExplanationText.label(kind));
		}
		for (DirectiveRationale rationale : DirectiveRationale.values()) {
			labels.putIfAbsent(rationale.name(), ExplanationText.label(rationale));
		}
		for (DirectiveChangeKind kind : DirectiveChangeKind.values()) {
			labels.putIfAbsent(kind.name(), ExplanationText.label(kind));
		}
		for (LeaderAssignmentReason reason : LeaderAssignmentReason.values()) {
			labels.putIfAbsent(reason.name(), ExplanationText.label(reason));
		}
		for (FlankReason reason : FlankReason.values()) {
			labels.putIfAbsent(reason.name(), ExplanationText.label(reason));
		}
		for (PackAlphaReason reason : PackAlphaReason.values()) {
			labels.putIfAbsent(reason.name(), ExplanationText.label(reason));
		}
		for (PackStatusReason reason : PackStatusReason.values()) {
			labels.putIfAbsent(reason.name(), ExplanationText.label(reason));
		}
		for (PackTargetReason reason : PackTargetReason.values()) {
			labels.putIfAbsent(reason.name(), ExplanationText.label(reason));
		}
		List<Map.Entry<String, String>> entries = new ArrayList<>(labels.entrySet());
		entries.sort((a, b) -> Integer.compare(b.getKey().length(), a.getKey().length()));
		List<TokenPattern> patterns = new ArrayList<>();
		for (Map.Entry<String, String> entry : entries) {
			String key = entry.getKey();
			String regex = key.indexOf('_') >= 0
					? "(?i)\\b" + Pattern.quote(key) + "\\b"
					: "\\b" + Pattern.quote(key) + "\\b";
			patterns.add(new TokenPattern(Pattern.compile(regex), entry.getValue()));
		}
		return List.copyOf(patterns);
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
					.append(" [").append(ExplanationText.label(intent.urgency())).append(']')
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

	/** Inspection report extended with explanation details from {@link MobWhy}. */
	public static String inspection(String mobName, MobInspection inspection, long currentTick,
			DebugTagProvider provider, MobWhy why) {
		return inspection(mobName, inspection, currentTick, provider, why, null);
	}

	/** Inspection report extended with mob and group/pack explanation snapshots. */
	public static String inspection(String mobName, MobInspection inspection, long currentTick,
			DebugTagProvider provider, MobWhy why, GroupWhy groupWhy) {
		String base = inspection(mobName, inspection, currentTick, provider);
		if (why != null) {
			base = base + whyDetails(why, provider);
		}
		if (groupWhy != null) {
			base = base + groupDetails(groupWhy, provider);
		}
		return base;
	}

	/** Convenience overload placing the why snapshot before the tick. */
	public static String inspection(String mobName, MobInspection inspection, MobWhy why, long currentTick) {
		return inspection(mobName, inspection, currentTick, null, why);
	}

	/** Convenience overload including group/pack explanation before the tick. */
	public static String inspection(String mobName, MobInspection inspection, MobWhy why, GroupWhy groupWhy,
			long currentTick) {
		return inspection(mobName, inspection, currentTick, null, why, groupWhy);
	}

	/** Tag-provider-aware debug why report. */
	public static String why(String mobName, MobWhy why, DebugTagProvider provider) {
		if (why == null) {
			return "[SmartMobs] No why data available.";
		}
		String name = mobName == null || mobName.isBlank() ? "Mob" : mobName;
		StringBuilder out = new StringBuilder();
		out.append("SmartMobs debug why: ").append(name)
				.append(" (").append(tag(why.entity().id(), provider)).append(')');
		out.append(whyDetails(why, provider));
		return out.toString();
	}

	public static String why(String mobName, MobWhy why) {
		return why(mobName, why, null);
	}

	public static String whyDetail(String mobName, MobWhy why, DebugTagProvider provider) {
		return why(mobName, why, provider);
	}

	private static String whyDetails(MobWhy why, DebugTagProvider provider) {
		StringBuilder out = new StringBuilder();
		out.append("\nWhy details:");
		out.append("\nCurrent target: ").append(currentTargetDebug(why, provider));
		out.append("\nLast change: ")
				.append(why.lastChange().map(change -> debugChange(change, why.tick(), provider))
						.orElse("none"));
		out.append("\nHolding reasons:").append(debugChanges(why.holdingReasons(), why.tick(), provider));
		out.append("\nRecent history:").append(debugChanges(why.recentChanges(), why.tick(), provider));
		out.append("\nDestination: ").append(destinationDebug(why, provider));
		return out.toString();
	}

	private static String groupDetails(GroupWhy groupWhy, DebugTagProvider provider) {
		LeaderWhy leader = groupWhy.leader().orElse(null);
		DirectiveAuthority directive = groupWhy.directive().orElse(null);
		FlankWhy flank = groupWhy.flank().orElse(null);
		PackWhy pack = groupWhy.pack().orElse(null);
		if (leader == null && directive == null && flank == null && pack == null) {
			return "";
		}
		StringBuilder out = new StringBuilder();
		out.append("\nGroup details:");
		if (leader != null) {
			out.append("\nLeader: ").append(formatLabelRef(leader.leader(), provider))
					.append(" self=").append(leader.selfLeader())
					.append(" tier=").append(leader.tier())
					.append(" roster=").append(leader.onCommandRoster())
					.append(" reason=").append(ExplanationText.label(leader.reason()))
					.append(" since=").append(leader.sinceTick())
					.append(" assignmentGraceUntil=").append(leader.graceUntilTick())
					.append(" rosterGraceUntil=").append(leader.rosterGraceUntilTick());
		}
		if (directive != null) {
			GroupDirective order = directive.directive();
			out.append("\nDirective: ").append(ExplanationText.label(order.kind()))
					.append(" epoch=").append(directive.epoch())
					.append(" adopted=").append(directive.adoptedAtTick())
					.append(" renewed=").append(directive.lastRenewedAtTick())
					.append(" lease=").append(directive.leaseExpiresAtTick())
					.append(" rationale=").append(ExplanationText.label(directive.rationale()))
					.append(" appliesToSelf=").append(directive.appliesToSelf())
					.append(" target=").append(order.target() == null ? "none"
							: formatLabelRef(order.target(), provider))
					.append(" destination=").append(order.destination() == null ? "none"
							: formatVec(order.destination()));
		}
		if (flank != null) {
			out.append("\nFlank: slot=").append(flank.slot()).append('/').append(flank.maxSlots())
					.append(" since=").append(flank.sinceTick())
					.append(" graceUntil=").append(flank.graceUntilTick())
					.append(" reason=").append(ExplanationText.label(flank.reason()));
		}
		if (pack != null) {
			out.append("\nPack: alpha=").append(formatLabelRef(pack.alpha(), provider))
					.append(" selfAlpha=").append(pack.selfAlpha())
					.append(" members=").append(pack.memberCount())
					.append(" formed=").append(pack.formedAtTick())
					.append(" status=").append(ExplanationText.label(pack.status()))
					.append(" alphaReason=").append(ExplanationText.label(pack.alphaReason()))
					.append(" alphaSince=").append(pack.alphaSinceTick());
			PackTargetAuthority target = pack.target().orElse(null);
			if (target == null) {
				out.append(" target=none");
			} else {
				out.append(" target=").append(formatLabelRef(target.target(), provider))
						.append(" targetPosition=").append(formatVec(target.lastKnownPosition()))
						.append(" targetReason=").append(ExplanationText.label(target.reason()))
						.append(" targetSince=").append(target.sinceTick())
						.append(" targetLease=").append(target.leaseExpiresAtTick());
			}
		}
		return out.toString();
	}

	private static String formatLabelRef(EntityRef ref, DebugTagProvider provider) {
		if (ref == null) {
			return "unknown";
		}
		return tag(ref.id(), provider) + " (" + ExplanationText.label(ref.kind()) + ")";
	}

	private static String currentTargetDebug(MobWhy why, DebugTagProvider provider) {
		Optional<TargetSelection> selection = why.target();
		if (selection.isEmpty()) {
			return "none";
		}
		TargetSelection target = selection.get();
		StringBuilder out = new StringBuilder();
		out.append(formatRef(target.target(), provider));
		out.append(" reason=").append(target.reason());
		out.append(" score=").append(formatScore(target.score()));
		out.append(" source=").append(target.source().name());
		if (target.rival().isPresent()) {
			out.append(" rival=").append(formatRef(target.rival().get(), provider));
		}
		out.append(" rivalScore=").append(formatScore(target.rivalScore()));
		out.append(" required=").append(formatScore(target.requiredScore()));
		out.append(" switched=").append(target.switched());
		return out.toString();
	}

	private static String destinationDebug(MobWhy why, DebugTagProvider provider) {
		Optional<DestinationCommitment> optional = why.destination();
		if (optional.isEmpty()) {
			return "none";
		}
		DestinationCommitment destination = optional.get();
		StringBuilder out = new StringBuilder();
		out.append(formatVec(destination.point()));
		out.append(" kind=").append(destination.kind().name());
		out.append(" rev=").append(destination.revision());
		out.append(" committedTick=").append(destination.committedTick());
		out.append(" anchor=").append(destination.target() == null ? "none"
				: formatRef(destination.target(), provider));
		out.append(" targetRelative=").append(destination.targetRelative());
		if (destination.targetRelative()) {
			out.append(" offset=").append(formatVec(destination.targetOffset()));
		}
		if (destination.candidateKind() != null) {
			out.append(" candidate=").append(destination.candidateKind().name());
		}
		return out.toString();
	}

	private static String debugChanges(List<ChangeExplanation> changes, long currentTick,
			DebugTagProvider provider) {
		if (changes.isEmpty()) {
			return " none";
		}
		StringBuilder out = new StringBuilder();
		for (ChangeExplanation change : changes) {
			out.append("\n  - ").append(debugChange(change, currentTick, provider));
		}
		return out.toString();
	}

	private static String debugChange(ChangeExplanation change, long currentTick,
			DebugTagProvider provider) {
		long age = Math.max(0L, currentTick - change.tick());
		StringBuilder out = new StringBuilder();
		out.append(age).append("t: ");
		out.append(maskUuids(ExplanationText.describe(change), provider));
		if (!change.before().isEmpty() || !change.after().isEmpty()) {
			out.append(" (").append(maskUuids(change.before(), provider)).append(" -> ")
					.append(maskUuids(change.after(), provider)).append(')');
		}
		return out.toString();
	}

	private static String maskUuids(String text, DebugTagProvider provider) {
		if (text == null || text.isEmpty()) {
			return "";
		}
		Matcher matcher = UUID_PATTERN.matcher(text);
		StringBuilder out = new StringBuilder();
		int last = 0;
		while (matcher.find()) {
			out.append(text, last, matcher.start());
			try {
				out.append(tag(UUID.fromString(matcher.group()), provider));
			} catch (IllegalArgumentException e) {
				out.append(matcher.group());
			}
			last = matcher.end();
		}
		out.append(text, last, text.length());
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

	private static String formatScore(double value) {
		return String.format(Locale.ROOT, "%.2f", value);
	}
}
