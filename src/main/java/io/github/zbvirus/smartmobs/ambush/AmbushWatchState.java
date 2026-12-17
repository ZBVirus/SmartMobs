package io.github.zbvirus.smartmobs.ambush;

/**
 * The pure watch state machine of one ambush episode. While the player watches the stalker,
 * the stalker holds still (or repositions once to hidden cover per watch episode) and
 * accumulates watched time; once the accumulated watched time reaches
 * {@code ambushWaitTicks} the episode times out. No Minecraft class is involved.
 */
public final class AmbushWatchState {
	/** What the stalker should do on this pass. */
	public enum Mode {
		/** The player is not watching: approach the player from behind or cover. */
		APPROACH,
		/** The player is watching and the one reposition attempt of this watch episode was made. */
		HOLD_STILL,
		/** The player just started watching or returned: try the one reposition of this watch episode. */
		REPOSITION,
		/** The stalker waited out its full watched time: the episode ends. */
		WAIT_EXPIRED
	}

	/**
	 * The result of one pass.
	 *
	 * @param mode            what the server should do now
	 * @param newWatchEpisode true on the first watched pass of a contiguous watched period
	 * @param watchedTicks    total watched ticks accumulated in this ambush episode
	 */
	public record Step(Mode mode, boolean newWatchEpisode, int watchedTicks) {
	}

	private boolean watching;
	private boolean repositionAttempted;
	private int watchedTicks;

	/**
	 * Applies one pass with the given watched fact and elapsed time since the last pass.
	 * Watched time accumulates over the whole ambush episode, across unwatched gaps, so the
	 * wait limit bounds how long an ambush can stall in total. The reposition attempt resets
	 * when the player looks away, so each watch episode can hide once more.
	 */
	public Step update(boolean watched, int elapsedTicks, AmbushTuning tuning) {
		if (elapsedTicks < 0) {
			throw new IllegalArgumentException("The elapsed ticks must not be negative: " + elapsedTicks);
		}
		if (!watched) {
			watching = false;
			repositionAttempted = false;
			return new Step(Mode.APPROACH, false, watchedTicks);
		}
		boolean newEpisode = !watching;
		if (newEpisode) {
			watching = true;
			repositionAttempted = false;
		}
		watchedTicks += elapsedTicks;
		if (watchedTicks >= tuning.waitTicks()) {
			return new Step(Mode.WAIT_EXPIRED, newEpisode, watchedTicks);
		}
		if (!repositionAttempted) {
			repositionAttempted = true;
			return new Step(Mode.REPOSITION, newEpisode, watchedTicks);
		}
		return new Step(Mode.HOLD_STILL, newEpisode, watchedTicks);
	}

	/** Whether the player was watching on the last pass. */
	public boolean isWatching() {
		return watching;
	}

	/** Total watched time accumulated in this ambush episode, in ticks. */
	public int watchedTicks() {
		return watchedTicks;
	}
}
