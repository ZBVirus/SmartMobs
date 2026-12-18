package io.github.zbvirus.smartmobs.breach;

import java.util.Objects;
import java.util.Optional;

/**
 * The pure mobbing-breaching rules: when a creeper may start breaching, how the target
 * position is chosen, which block may be breached, the approach/fuse/stop order state
 * machine and the per-level checks. No Minecraft class is involved; positions, block facts,
 * line-of-sight results and group counts are passed in by the server code.
 */
public final class BreachRules {
	/** How close to the obstacle the creeper starts its own fuse, in blocks. */
	public static final double IGNITE_DISTANCE = 2.0;
	/** The eye height used for a remembered player position, in blocks. */
	public static final double PLAYER_EYE_HEIGHT = 1.62;
	private static final long TICKS_PER_SECOND = 20L;

	private BreachRules() {
	}

	/** One position in the world. */
	public record Point(double x, double y, double z) {
	}

	/** The facts of the first collidable block between the creeper and the target. */
	public record BlockFacts(double blastResistance, boolean air, boolean liquid, boolean bedrock, boolean barrier,
			boolean blockEntity, boolean creeperStanding, boolean underTarget) {
	}

	/** Which part of the breaching order a creeper is in. */
	public enum OrderPhase {
		/** Moving through its own navigation toward the obstacle. */
		APPROACH,
		/** The vanilla fuse has been started; waiting for the explosion. */
		FUSE
	}

	/** What the next pass should do for one breaching order. */
	public enum OrderStep {
		/** Keep moving toward the obstacle. */
		APPROACH,
		/** Start the creeper's own fuse now. */
		IGNITE,
		/** The fuse is running; leave the creeper alone. */
		WAIT_FUSE,
		/** Stop steering the creeper and let vanilla behaviour continue. */
		STOP
	}

	/**
	 * The target position for breaching: the player's current position when at least one
	 * monster targeting the player can see them, otherwise the most recent remembered
	 * last-seen position when it is still fresh within {@code lastSeenSeconds}. When there
	 * is neither a visible player nor a fresh last-seen position there is no target and no
	 * breaching.
	 */
	public static Optional<Point> chooseTarget(boolean playerVisible, Point current, boolean hasLastSeen,
			Point lastSeen, long lastSeenTime, long now, int lastSeenSeconds) {
		if (playerVisible) {
			return Optional.of(Objects.requireNonNull(current, "current"));
		}
		if (!hasLastSeen || lastSeen == null) {
			return Optional.empty();
		}
		if (lastSeenSeconds < 1 || lastSeenSeconds > 300) {
			throw new IllegalArgumentException("The last-seen time must be from 1 to 300 seconds: " + lastSeenSeconds);
		}
		if (lastSeenTime < 0 || now < 0) {
			throw new IllegalArgumentException("Times must not be negative: " + lastSeenTime + ", " + now);
		}
		long lifetime = (long) lastSeenSeconds * TICKS_PER_SECOND;
		if (now >= lastSeenTime && now - lastSeenTime >= lifetime) {
			return Optional.empty();
		}
		return Optional.of(lastSeen);
	}

	/**
	 * Whether the block may be breached by a creeper at the given pressure level: it must
	 * not be air, a liquid, bedrock, a barrier, a block entity, the block the creeper is
	 * standing in or the block directly under the target, and its blast resistance must be
	 * at or below the limit for the level.
	 */
	public static boolean blockBreakable(BreachTuning tuning, int level, BlockFacts facts) {
		Objects.requireNonNull(tuning, "tuning");
		Objects.requireNonNull(facts, "facts");
		if (facts.air() || facts.liquid() || facts.bedrock() || facts.barrier() || facts.blockEntity()
				|| facts.creeperStanding() || facts.underTarget()) {
			return false;
		}
		return facts.blastResistance() <= tuning.maxBlastResistanceFor(level);
	}

	/**
	 * Whether a creeper may start a breaching order now. It needs the mechanic active at the
	 * pressure level, the server's {@code mobGriefing} game rule on (otherwise the creeper
	 * would ignite and open nothing), a non-skipped type, no other breaching order on it, a
	 * living leader near it, at least {@code minGroup} monsters (counting the creeper)
	 * sharing its target nearby, a player target, a resolved target position, a breakable
	 * first blocking block and no other behaviour steering it.
	 */
	public static boolean canStart(BreachTuning tuning, int level, String entityTypeId, boolean alreadyBreaching,
			boolean leaderNearby, int groupSize, boolean hasTarget, boolean targetResolved,
			boolean obstacleEligible, boolean otherSteering, boolean mobGriefing) {
		if (!tuning.activeAt(level) || tuning.isSkipped(entityTypeId) || alreadyBreaching) {
			return false;
		}
		if (!mobGriefing || !leaderNearby || groupSize < tuning.minGroup()) {
			return false;
		}
		if (!hasTarget || !targetResolved || !obstacleEligible || otherSteering) {
			return false;
		}
		return true;
	}

	/**
	 * The next step of one breaching order. In the approach phase the order continues only
	 * while the mechanic is on, the creeper is alive and in the level, {@code mobGriefing}
	 * is on, all order conditions still hold and the obstacle is still breakable; it starts
	 * the fuse once within {@link #IGNITE_DISTANCE} of the obstacle. Once the fuse has
	 * started it is never stopped by conditions changing: only the creeper dying or leaving,
	 * or the mechanic being switched off, ends the mod's bookkeeping.
	 */
	public static OrderStep nextStep(OrderPhase phase, boolean mechanicEnabled, boolean alive, boolean inLevel,
			boolean mobGriefing, boolean conditionsHold, boolean obstacleEligible, double distanceToObstacle) {
		Objects.requireNonNull(phase, "phase");
		if (!mechanicEnabled || !alive || !inLevel) {
			return OrderStep.STOP;
		}
		if (phase == OrderPhase.FUSE) {
			return OrderStep.WAIT_FUSE;
		}
		if (!mobGriefing || !conditionsHold || !obstacleEligible) {
			return OrderStep.STOP;
		}
		if (distanceToObstacle <= IGNITE_DISTANCE) {
			return OrderStep.IGNITE;
		}
		return OrderStep.APPROACH;
	}
}
