package io.github.zbvirus.smartmobs.flee;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * The pure flee rules: which threat counts, whether an animal is skipped, where it runs to,
 * and when a flee starts, continues or stops. No Minecraft class is involved.
 */
public final class FleeRules {
	private FleeRules() {
	}

	/**
	 * Whether an animal is skipped in this pass.
	 *
	 * @param leashed       whether the animal is leashed
	 * @param passenger     whether the animal is riding something
	 * @param vehicle       whether the animal is being ridden
	 * @param inLove        whether the animal is in love
	 * @param vanillaEscape whether a vanilla panic or avoid goal is running
	 */
	public static boolean skipped(boolean leashed, boolean passenger, boolean vehicle, boolean inLove,
			boolean vanillaEscape) {
		return leashed || passenger || vehicle || inLove || vanillaEscape;
	}

	/**
	 * Whether a candidate counts as a threat. It must be visible, must not be the tamed
	 * animal's owner, must be inside the relevant radius, and a player must be sprinting or,
	 * when {@code waryOfArmedPlayers} is on, holding a sword or axe.
	 *
	 * @param continuation true for a flee already running, where the stop distance is the
	 *                     radius instead of the trigger radius
	 */
	public static boolean isThreat(ThreatCandidate candidate, int level, FleeTuning tuning, boolean continuation) {
		if (!candidate.visible() || candidate.owner()) {
			return false;
		}

		double radius;
		switch (candidate.kind()) {
			case PLAYER -> {
				if (!candidate.sprinting() && !(tuning.waryOfArmedPlayers() && candidate.holdingWeapon())) {
					return false;
				}
				radius = continuation ? tuning.fleeStopDistance() : tuning.waryPlayerRadiusFor(level);
			}
			case MONSTER, REMEMBERED_ATTACKER -> radius = continuation ? tuning.fleeStopDistance() : tuning.passiveFleeRadius();
			default -> throw new IllegalStateException("Unknown threat kind: " + candidate.kind());
		}

		return candidate.distanceSq() <= radius * radius;
	}

	/**
	 * The nearest visible threat that counts, if any. Ties prefer the remembered attacker,
	 * then a monster, then a player.
	 */
	public static Optional<ThreatCandidate> chooseThreat(List<ThreatCandidate> candidates, int level, FleeTuning tuning,
			boolean continuation) {
		return candidates.stream()
				.filter(candidate -> isThreat(candidate, level, tuning, continuation))
				.min(Comparator.comparingDouble(ThreatCandidate::distanceSq)
						.thenComparingInt(candidate -> candidate.kind().ordinal()));
	}

	/** A horizontal escape point. */
	public record Destination(double x, double z) {
	}

	/**
	 * The straight-away escape point on the ray from the threat through the animal:
	 * {@code distance} blocks from the threat when the animal is closer than that, otherwise
	 * one block further from the threat than the animal is now. When the animal and the
	 * threat share a horizontal position the direction falls back to +X.
	 */
	public static Destination destination(double animalX, double animalZ, double threatX, double threatZ,
			double distance) {
		return destination(animalX, animalZ, threatX, threatZ, distance, false, null);
	}

	/**
	 * The escape point chosen from the seven candidates around the threat. With
	 * {@code tryToHide} off, or when none is hidden, this is the straight-away point.
	 */
	public static Destination destination(double animalX, double animalZ, double threatX, double threatZ,
			double distance, boolean tryToHide, boolean[] hidden) {
		return destination(animalX, animalZ, threatX, threatZ, distance, tryToHide, hidden, false, null);
	}

	/**
	 * The escape point chosen from the seven candidates around the threat, skipping
	 * dangerous destinations when {@code safePathing} is on.
	 */
	public static Destination destination(double animalX, double animalZ, double threatX, double threatZ,
			double distance, boolean tryToHide, boolean[] hidden, boolean safePathing, boolean[] dangerous) {
		HidePoint.Point point = HidePoint.choose(animalX, animalZ, threatX, threatZ, distance, tryToHide, hidden,
				safePathing, dangerous);
		return new Destination(point.x(), point.z());
	}

	/**
	 * Decides what happens to one animal in one pass, with no hiding facts. A starting flee
	 * uses the straight-away point.
	 */
	public static FleeAction decide(FleeState state, long now, int currentLevel, List<ThreatCandidate> candidates,
			double animalX, double animalZ, FleeTuning tuning) {
		return decide(state, now, currentLevel, candidates, animalX, animalZ, tuning,
				threat -> new boolean[HidePoint.CANDIDATE_COUNT]);
	}

	/**
	 * Decides what happens to one animal in one pass. The escape point is chosen once when
	 * a flee starts, through {@code hiddenAngles} when the hiding option is on; it is kept
	 * until the flee ends, so later passes ask for no visibility result and make no raycasts.
	 *
	 * @param state        the current flee, or null if the animal is not fleeing
	 * @param now          the current game time
	 * @param currentLevel the animal's pressure level, used only when a flee starts
	 * @param candidates   the threats found for the animal
	 * @param animalX      the animal's x position
	 * @param animalZ      the animal's z position
	 * @param tuning       the flee options in use
	 * @param hiddenAngles the visibility result for each candidate angle of a chosen threat
	 */
	public static FleeAction decide(FleeState state, long now, int currentLevel, List<ThreatCandidate> candidates,
			double animalX, double animalZ, FleeTuning tuning, Function<ThreatCandidate, boolean[]> hiddenAngles) {
		return decide(state, now, currentLevel, candidates, animalX, animalZ, tuning, hiddenAngles, false, null);
	}

	/**
	 * Decides what happens to one animal in one pass with both the hiding and the danger
	 * facts. The danger facts are asked for only when the flee starts and safe pathing is
	 * on, and the choice is kept for the rest of the flee.
	 *
	 * @param safePathing    whether dangerous candidate destinations are skipped
	 * @param dangerousAngles the danger result for each candidate angle of a chosen threat
	 */
	public static FleeAction decide(FleeState state, long now, int currentLevel, List<ThreatCandidate> candidates,
			double animalX, double animalZ, FleeTuning tuning, Function<ThreatCandidate, boolean[]> hiddenAngles,
			boolean safePathing, Function<ThreatCandidate, boolean[]> dangerousAngles) {
		if (state == null) {
			if (currentLevel < tuning.baseLevel()) {
				return FleeAction.none();
			}

			Optional<ThreatCandidate> chosen = chooseThreat(candidates, currentLevel, tuning, false);
			if (chosen.isEmpty()) {
				return FleeAction.none();
			}

			ThreatCandidate threat = chosen.get();
			boolean[] hidden = tuning.tryToHide() ? hiddenAngles.apply(threat) : null;
			boolean[] dangerous = safePathing && dangerousAngles != null ? dangerousAngles.apply(threat) : null;
			Destination destination = destination(animalX, animalZ, threat.x(), threat.z(), tuning.fleeDistance(),
					tuning.tryToHide(), hidden, safePathing, dangerous);
			FleeState started = new FleeState(currentLevel, now, now + tuning.minFleeTicks(), destination.x(),
					destination.z());
			return FleeAction.start(started, threat);
		}

		Optional<ThreatCandidate> chosen = chooseThreat(candidates, state.level(), tuning, true);
		if (chosen.isEmpty() && now >= state.minEndTime()) {
			return FleeAction.stop();
		}

		return FleeAction.continueFlee(state, chosen.orElse(null));
	}
}
