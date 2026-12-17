package io.github.zbvirus.smartmobs.flee;

/**
 * What the flee rules decide for one animal in one pass.
 *
 * @param kind   none, start, continue or stop
 * @param state  the state to keep while starting or continuing, null otherwise
 * @param threat the threat chosen, or null when none was chosen
 */
public record FleeAction(Kind kind, FleeState state, ThreatCandidate threat) {
	public enum Kind {
		NONE,
		START,
		CONTINUE,
		STOP
	}

	static FleeAction none() {
		return new FleeAction(Kind.NONE, null, null);
	}

	static FleeAction start(FleeState state, ThreatCandidate threat) {
		return new FleeAction(Kind.START, state, threat);
	}

	static FleeAction continueFlee(FleeState state, ThreatCandidate threat) {
		return new FleeAction(Kind.CONTINUE, state, threat);
	}

	static FleeAction stop() {
		return new FleeAction(Kind.STOP, null, null);
	}
}
