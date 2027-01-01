package dev.zbvirus.smartmobs.mc.command;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
import dev.zbvirus.smartmobs.core.explain.ScoreComparison;
import dev.zbvirus.smartmobs.core.explain.TriggerSource;
import dev.zbvirus.smartmobs.core.target.TargetSelection;
import dev.zbvirus.smartmobs.core.target.TargetSource;

/**
 * Pure player-facing policy and formatting for {@code /smartmobs why}.
 *
 * <p>No Minecraft types are referenced. All output uses human labels, never raw enum names,
 * entity UUIDs, or the words "best"/"strongest" for weighted choices.
 */
public final class WhyPolicy {
	public static final int WHY_THROTTLE_TICKS = 20;
	public static final double WHY_RANGE_BLOCKS = 8.0;
	public static final int RECENT_LIMIT = 5;
	public static final String THROTTLE_MESSAGE = "Wait a moment before asking again";
	public static final String REMEMBERED_TARGET = "remembered target";

	private static final Pattern UUID_PATTERN = Pattern.compile(
			"[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
	private static final Pattern SLASH_PAIR_PATTERN = Pattern.compile("(\\d+)\\s*/\\s*(\\d+)");
	private static final List<TokenPattern> TOKEN_PATTERNS = buildTokenPatterns();

	private record TokenPattern(Pattern pattern, String replacement) {
	}

	private WhyPolicy() {
	}

	@FunctionalInterface
	public interface TargetNameResolver {
		/** Returns the loaded display name for a target, or null/blank when it is not loaded. */
		String resolve(EntityRef target);
	}

	public static boolean withinRange(double distanceSquared) {
		return Double.isFinite(distanceSquared) && distanceSquared >= 0.0
				&& distanceSquared <= WHY_RANGE_BLOCKS * WHY_RANGE_BLOCKS;
	}

	public static boolean throttleAllows(Long lastTick, long now, int cooldownTicks) {
		if (lastTick == null || cooldownTicks <= 0) {
			return true;
		}
		return now < lastTick || now - lastTick >= cooldownTicks;
	}

	public static boolean throttleAllows(Long lastTick, long now) {
		return throttleAllows(lastTick, now, WHY_THROTTLE_TICKS);
	}

	/** Returns at most {@link #RECENT_LIMIT} recent entries newest-first. */
	public static List<ChangeExplanation> recentEntries(MobWhy why) {
		Objects.requireNonNull(why, "why");
		List<ChangeExplanation> all = why.recentChanges();
		int limit = Math.min(RECENT_LIMIT, all.size());
		return List.copyOf(all.subList(0, limit));
	}

	public static String formatWhy(String mobName, MobWhy why) {
		return formatWhy(mobName, why, null);
	}

	public static String format(String mobName, MobWhy why, TargetNameResolver resolver) {
		return formatWhy(mobName, why, resolver);
	}

	public static String formatWhy(String mobName, MobWhy why, TargetNameResolver resolver) {
		return formatWhy(mobName, why, null, resolver);
	}

	public static String formatWhy(String mobName, MobWhy why, GroupWhy groupWhy,
			TargetNameResolver resolver) {
		Objects.requireNonNull(why, "why");
		String name = mobName == null || mobName.isBlank() ? "This mob" : mobName.trim();
		IntentKind kind = why.intent() == null ? IntentKind.IDLE : why.intent().kind();
		String behavior = ExplanationText.label(kind);

		StringBuilder out = new StringBuilder();
		out.append("SmartMobs why: ").append(name).append(" — ").append(behavior);
		out.append("\nWhy: ").append(why.lastChange().map(WhyPolicy::describeChange)
				.orElse("No change recorded yet."));
		out.append("\nNow:");
		out.append("\n  Target: ").append(targetText(why, resolver));
		out.append("\n  Destination: ").append(destinationText(why));
		List<String> holdings = new ArrayList<>();
		for (ChangeExplanation holding : why.holdingReasons()) {
			holdings.add(describeHolding(holding));
		}
		if (holdings.isEmpty()) {
			out.append("\n  Holding: none");
		} else {
			out.append("\n  Holding:");
			for (String holding : holdings) {
				out.append("\n    - ").append(holding);
			}
		}
		appendGroupSection(out, groupWhy, resolver);
		appendPackSection(out, groupWhy, resolver);
		out.append("\nRecently:");
		List<ChangeExplanation> recent = recentEntries(why);
		if (recent.isEmpty()) {
			out.append("\n  No recent changes.");
		} else {
			for (ChangeExplanation change : recent) {
				long age = Math.max(0L, why.tick() - change.tick());
				out.append("\n  - ").append(age).append(age == 1L ? " tick ago: " : " ticks ago: ")
						.append(describeChange(change));
			}
		}
		String comparison = comparisonLine(why);
		if (comparison != null) {
			out.append('\n').append(comparison);
		}
		return out.toString();
	}

	private static String targetText(MobWhy why, TargetNameResolver resolver) {
		Optional<TargetSelection> selection = why.target();
		if (selection.isEmpty()) {
			return "none";
		}
		return resolveTargetName(selection.get().target(), resolver);
	}

	private static String resolveTargetName(EntityRef target, TargetNameResolver resolver) {
		if (target == null) {
			return "none";
		}
		String resolved = resolver == null ? null : resolver.resolve(target);
		if (resolved == null || resolved.isBlank()) {
			return REMEMBERED_TARGET;
		}
		return resolved.trim();
	}

	private static String resolveEntityName(EntityRef entity, TargetNameResolver resolver, String fallback) {
		if (entity == null) {
			return fallback;
		}
		String resolved = resolver == null ? null : resolver.resolve(entity);
		if (resolved == null || resolved.isBlank()) {
			return fallback;
		}
		return resolved.trim();
	}

	private static void appendGroupSection(StringBuilder out, GroupWhy groupWhy,
			TargetNameResolver resolver) {
		if (groupWhy == null) {
			return;
		}
		LeaderWhy leader = groupWhy.leader().orElse(null);
		DirectiveAuthority directive = groupWhy.directive().orElse(null);
		FlankWhy flank = groupWhy.flank().orElse(null);
		if (leader == null && directive == null && flank == null) {
			return;
		}
		out.append("\nGroup:");
		long tick = groupWhy.tick();
		if (leader != null) {
			String leaderName = leader.selfLeader() ? "this mob"
					: resolveEntityName(leader.leader(), resolver, "leader");
			out.append("\n  Leader: ").append(leaderName);
			out.append("\n  Assignment: ").append(ExplanationText.label(leader.reason()));
			out.append("\n  Tier: ").append(leader.tier());
			out.append("\n  Roster: ")
					.append(leader.onCommandRoster() ? "on command roster" : "off command roster");
			if (leader.rosterGraceUntilTick() > tick) {
				long remaining = leader.rosterGraceUntilTick() - tick;
				out.append("\n  Roster grace: ").append(remaining).append(" tick")
						.append(remaining == 1L ? "" : "s").append(" remaining");
			}
		}
		if (directive != null) {
			GroupDirective order = directive.directive();
			out.append("\n  Directive: ").append(ExplanationText.label(order.kind()));
			out.append("\n    Target: ").append(resolveTargetName(order.target(), resolver));
			out.append("\n    Destination: ").append(order.destination() == null ? "none"
					: coordinates(order.destination()));
			out.append("\n    Rationale: ").append(ExplanationText.label(directive.rationale()));
			long remaining = Math.max(0L, directive.leaseExpiresAtTick() - tick);
			out.append("\n    Lease: ").append(remaining).append(" tick")
					.append(remaining == 1L ? "" : "s").append(" remaining");
		}
		if (flank != null) {
			out.append("\n  Flank: slot ").append(flank.slot()).append('/')
					.append(flank.maxSlots()).append(" — ")
					.append(ExplanationText.label(flank.reason()));
		}
	}

	private static void appendPackSection(StringBuilder out, GroupWhy groupWhy,
			TargetNameResolver resolver) {
		if (groupWhy == null) {
			return;
		}
		PackWhy pack = groupWhy.pack().orElse(null);
		if (pack == null) {
			return;
		}
		long tick = groupWhy.tick();
		out.append("\nPack:");
		String alphaName = pack.selfAlpha() ? "this mob"
				: resolveEntityName(pack.alpha(), resolver, "pack alpha");
		out.append("\n  Alpha: ").append(alphaName);
		out.append("\n  Members: ").append(pack.memberCount());
		out.append("\n  Status: ").append(ExplanationText.label(pack.status()));
		out.append("\n  Alpha reason: ").append(ExplanationText.label(pack.alphaReason()));
		PackTargetAuthority target = pack.target().orElse(null);
		if (target == null) {
			out.append("\n  Target: none");
		} else {
			out.append("\n  Target: ").append(resolveTargetName(target.target(), resolver));
			out.append("\n  Target reason: ").append(ExplanationText.label(target.reason()));
			long remaining = Math.max(0L, target.leaseExpiresAtTick() - tick);
			out.append("\n  Lease: ").append(remaining).append(" tick")
					.append(remaining == 1L ? "" : "s").append(" remaining");
		}
	}

	private static String destinationText(MobWhy why) {
		DestinationCommitment commitment = why.destination().orElse(null);
		if (commitment != null) {
			String kind = ExplanationText.label(commitment.kind());
			String base = kind + " destination at " + coordinates(commitment.point());
			return commitment.targetRelative() ? base + ", following its target" : base;
		}
		Intent intent = why.intent();
		if (intent != null && intent.destination() != null) {
			return "destination at " + coordinates(intent.destination());
		}
		return "none";
	}

	public static String describeChange(ChangeExplanation change) {
		Objects.requireNonNull(change, "change");
		return switch (change.domain()) {
			case INTENT -> describeIntentChange(change);
			case TARGET -> describeTargetChange(change);
			case DESTINATION -> describeDestinationChange(change);
			case CREEPER, DODGE, RANGED, DIRECTIVE, GROUP, PACK, RUNTIME -> describeMechanicChange(change);
		};
	}

	private static String describeIntentChange(ChangeExplanation change) {
		IntentKind kind = parseIntentKind(change.after());
		String behavior = kind == null ? "a new behavior" : ExplanationText.label(kind);
		String detail = cleanDetail(change.detail());
		String suffix = detail.isEmpty() ? "" : " because " + detail;
		return switch (change.cause()) {
			case WEIGHTED_CHOICE -> (change.before().isBlank() ? "Started " : "Switched to ") + behavior
					+ " (" + ExplanationText.weightedPickPhrase() + ")" + suffix;
			case INITIAL_CHOICE -> (change.before().isBlank() ? "Started " : "Changed to ") + behavior
					+ (hasWeightedComparison(change)
							? " (" + ExplanationText.weightedPickPhrase() + ")"
							: "")
					+ suffix;
			case STRONGER_OPTION -> "Switched to " + behavior + " because it was a stronger option"
					+ (detail.isEmpty() ? "" : " (" + detail + ")");
			case EMERGENCY_SWITCH -> "Urgently switched to " + behavior + suffix;
			case SUSTAINED_SURVIVAL -> "Stayed in " + behavior + " to survive" + suffix;
			case URGENCY_RELEASED -> "Released the urgent behavior and is now " + behavior + suffix;
			case EMERGENCY_RECONSIDERED -> "Reconsidered an emergency and is now " + behavior + suffix;
			case STALE_PROPOSAL -> "Replaced a stale proposal with " + behavior + suffix;
			case BELOW_MARGIN -> "Stayed in " + behavior + " because no rival cleared the margin";
			case COMMITMENT_HOLD -> "Stayed in " + behavior + " because its commitment is still active";
			case COOLDOWN_HOLD -> "Stayed in " + behavior + " because the transition cooldown is active";
			case PROPOSAL_MISSING -> "Stayed in " + behavior + " because the proposal is temporarily missing";
			default -> "Changed behavior to " + behavior + suffix;
		};
	}

	private static String describeTargetChange(ChangeExplanation change) {
		String detail = cleanDetail(change.detail());
		String suffix = detail.isEmpty() ? "" : " because " + detail;
		return switch (change.cause()) {
			case TARGET_ACQUIRED -> "Started targeting a new target" + suffix;
			case TARGET_SWITCHED -> "Switched targets" + suffix;
			case TARGET_HELD -> "Kept its current target" + suffix;
			case TARGET_LOST -> "Lost its target" + suffix;
			case TARGET_TEMPORARILY_UNAVAILABLE ->
					"Kept its target while it was temporarily unavailable" + suffix;
			default -> ExplanationText.label(change.cause()) + suffix;
		};
	}

	private static String describeDestinationChange(ChangeExplanation change) {
		String detail = cleanDetail(change.detail());
		String suffix = detail.isEmpty() ? "" : " because " + detail;
		return switch (change.cause()) {
			case DESTINATION_COMMITTED -> "Committed to a destination" + suffix;
			case DESTINATION_HELD -> "Kept its destination" + suffix;
			case DESTINATION_CHANGED -> "Changed its destination" + suffix;
			case DESTINATION_REACHED -> "Reached its destination" + suffix;
			case DESTINATION_INVALID -> "Dropped its destination" + suffix;
			default -> ExplanationText.label(change.cause()) + suffix;
		};
	}

	private static String describeMechanicChange(ChangeExplanation change) {
		String detail = cleanDetail(change.detail());
		String suffix = detail.isEmpty() ? "" : " because " + detail;
		return switch (change.cause()) {
			case CREEPER_OBSTACLE_LOCKED -> "Locked onto a creeper obstacle" + suffix;
			case CREEPER_OBSTACLE_LOST -> "Lost the creeper obstacle" + suffix;
			case CREEPER_PRIMING -> "Started priming as a creeper" + suffix;
			case CREEPER_DEFUSED -> "Defused its creeper" + suffix;
			case DODGE_STARTED -> "Started dodging" + suffix;
			case DODGE_SIDE_CHANGED -> "Changed dodge side" + suffix;
			case DODGE_ENDED -> "Ended its dodge" + suffix;
			case RANGED_REPOSITION_STARTED -> "Started repositioning for a ranged attack" + suffix;
			case RANGED_REPOSITION_RELEASED -> "Stopped ranged repositioning" + suffix;
			case DIRECTIVE_TARGET -> "Followed a group directive target" + suffix;
			case RUNTIME_PAUSED -> "Paused by the runtime" + suffix;
			default -> ExplanationText.label(change.cause()) + suffix;
		};
	}

	public static String describeHolding(ChangeExplanation change) {
		Objects.requireNonNull(change, "change");
		String detail = cleanDetail(change.detail());
		if (change.domain() == ChangeDomain.TARGET) {
			if (change.cause() == ChangeCause.TARGET_TEMPORARILY_UNAVAILABLE
					|| detail.contains("unloaded")) {
				return "Keeping this target because it is temporarily unavailable";
			}
			if (detail.contains("attacked recently")) {
				return "Keeping this target because it attacked recently";
			}
			if (detail.contains("switch grace")) {
				return "Keeping this target because the switch grace period has not elapsed";
			}
			if (detail.contains("score margin")) {
				return "Keeping this target because no rival cleared the score margin";
			}
			if (detail.contains("keeping current target")) {
				return "Keeping this target because it is still the current target";
			}
			return detail.isEmpty() ? "Keeping this target" : "Keeping this target because " + detail;
		}
		if (change.cause() == ChangeCause.COMMITMENT_HOLD) {
			int[] pair = parseSlashPair(change.detail());
			if (pair != null && pair[1] >= pair[0]) {
				int remaining = pair[1] - pair[0];
				return "Keeping this because it committed for another " + remaining + " tick"
						+ (remaining == 1 ? "" : "s");
			}
			return "Keeping this because it is still committed to its current behavior";
		}
		if (change.cause() == ChangeCause.COOLDOWN_HOLD) {
			int[] pair = parseSlashPair(change.detail());
			if (pair != null && pair[1] >= pair[0]) {
				int remaining = pair[1] - pair[0];
				return "Keeping this because the transition cooldown still has " + remaining + " tick"
						+ (remaining == 1 ? "" : "s") + " left";
			}
			return "Keeping this because the transition cooldown is still active";
		}
		if (change.cause() == ChangeCause.BELOW_MARGIN) {
			return "Keeping this because no other option cleared the required margin";
		}
		if (change.cause() == ChangeCause.PROPOSAL_MISSING) {
			return "Keeping this because the current proposal is temporarily missing";
		}
		if (change.cause() == ChangeCause.DESTINATION_HELD) {
			if (detail.contains("reached")) {
				return "Keeping this destination because it was reached";
			}
			return "Keeping this destination because it committed to it";
		}
		return describeChange(change);
	}

	private static boolean hasWeightedComparison(ChangeExplanation change) {
		return change != null && change.comparison()
				.map(comparison -> comparison.method() == DecisionMethod.WEIGHTED)
				.orElse(false);
	}

	private static String comparisonLine(MobWhy why) {
		if (why.lastChange().isPresent()
				&& (why.lastChange().get().cause() == ChangeCause.WEIGHTED_CHOICE
						|| hasWeightedComparison(why.lastChange().get()))) {
			return null;
		}
		Optional<TargetSelection> selection = why.target();
		if (selection.isPresent() && isHeldSelection(selection.get())) {
			String line = comparisonSentence(selection.get().requiredScore(), selection.get().rivalScore());
			if (line != null) {
				return line;
			}
		}
		for (ChangeExplanation holding : why.holdingReasons()) {
			Optional<ScoreComparison> comparison = holding.comparison();
			if (comparison.isPresent() && comparison.get().method() != DecisionMethod.WEIGHTED) {
				String line = comparisonSentence(comparison.get().requiredScore(),
						comparison.get().rivalScore());
				if (line != null) {
					return line;
				}
			}
		}
		return null;
	}

	/**
	 * True only when the selection represents a held incumbent target, not a completed
	 * switch (TargetSelector also records rival/required evidence on switches).
	 */
	private static boolean isHeldSelection(TargetSelection selection) {
		if (selection.switched()) {
			return false;
		}
		if (selection.requiredScore() > selection.score()) {
			return true;
		}
		String reason = selection.reason();
		if (reason == null || reason.isBlank()) {
			return false;
		}
		return reason.contains("keeping current target") || reason.contains("score margin")
				|| reason.contains("switch grace") || reason.contains("attacked recently")
				|| reason.contains("unloaded");
	}

	private static String comparisonSentence(double requiredScore, double rivalScore) {
		if (requiredScore <= 0.0 || rivalScore <= 0.0 || rivalScore >= requiredScore) {
			return null;
		}
		return "Switching would need a stronger option (needed " + formatOneDecimal(requiredScore)
				+ "; strongest other was " + formatOneDecimal(rivalScore) + ").";
	}

	private static IntentKind parseIntentKind(String token) {
		if (token == null || token.isBlank()) {
			return null;
		}
		try {
			return IntentKind.valueOf(token.trim());
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private static int[] parseSlashPair(String detail) {
		if (detail == null) {
			return null;
		}
		Matcher matcher = SLASH_PAIR_PATTERN.matcher(detail);
		if (!matcher.find()) {
			return null;
		}
		try {
			return new int[] { Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)) };
		} catch (NumberFormatException e) {
			return null;
		}
	}

	static String cleanDetail(String raw) {
		if (raw == null || raw.isBlank()) {
			return "";
		}
		String text = raw;
		int sourceIndex = text.indexOf(" source=");
		if (sourceIndex >= 0) {
			text = text.substring(0, sourceIndex);
		}
		int rivalIndex = text.indexOf(" rival=");
		if (rivalIndex >= 0) {
			text = text.substring(0, rivalIndex);
		}
		text = UUID_PATTERN.matcher(text).replaceAll("");
		text = humanizeTokens(text);
		return text.replaceAll("\\s+", " ").trim();
	}

	private static String humanizeTokens(String text) {
		String result = text;
		for (TokenPattern token : TOKEN_PATTERNS) {
			result = token.pattern().matcher(result)
					.replaceAll(Matcher.quoteReplacement(token.replacement()));
		}
		return result;
	}

	private static List<TokenPattern> buildTokenPatterns() {
		Map<String, String> labels = new LinkedHashMap<>();
		for (IntentKind kind : IntentKind.values()) {
			labels.put(kind.name(), ExplanationText.label(kind));
		}
		for (DestinationKind kind : DestinationKind.values()) {
			labels.putIfAbsent(kind.name(), ExplanationText.label(kind));
		}
		for (TargetSource source : TargetSource.values()) {
			labels.putIfAbsent(source.name(), ExplanationText.label(source));
		}
		for (TriggerSource source : TriggerSource.values()) {
			labels.putIfAbsent(source.name(), ExplanationText.label(source));
		}
		for (EntityKind kind : EntityKind.values()) {
			labels.putIfAbsent(kind.name(), ExplanationText.label(kind));
		}
		for (ChangeCause cause : ChangeCause.values()) {
			labels.putIfAbsent(cause.name(), ExplanationText.label(cause));
		}
		for (ChangeDomain domain : ChangeDomain.values()) {
			labels.putIfAbsent(domain.name(), ExplanationText.label(domain));
		}
		for (Urgency urgency : Urgency.values()) {
			labels.putIfAbsent(urgency.name(), ExplanationText.label(urgency));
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

	private static String coordinates(Vec3 point) {
		return "(" + formatOneDecimal(point.x()) + ", " + formatOneDecimal(point.y()) + ", "
				+ formatOneDecimal(point.z()) + ")";
	}

	private static String formatOneDecimal(double value) {
		return String.format(Locale.ROOT, "%.1f", value);
	}
}
