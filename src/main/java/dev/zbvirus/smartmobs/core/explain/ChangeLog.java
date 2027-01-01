package dev.zbvirus.smartmobs.core.explain;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Bounded, server-thread-confined ring of recent change explanations.
 *
 * <p>Snapshots are returned newest-first. Adding an explanation with the same
 * {@code (tick, domain, cause, after)} key replaces the previous entry instead of
 * duplicating it. Entries are never persisted.
 */
public final class ChangeLog {
	public static final int CAPACITY = 8;

	private final Deque<ChangeExplanation> entries = new ArrayDeque<>(CAPACITY);

	public void add(ChangeExplanation change) {
		Objects.requireNonNull(change, "change");
		entries.removeIf(existing -> sameKey(existing, change));
		entries.addFirst(change);
		while (entries.size() > CAPACITY) {
			entries.removeLast();
		}
	}

	private static boolean sameKey(ChangeExplanation a, ChangeExplanation b) {
		return a.tick() == b.tick()
				&& a.domain() == b.domain()
				&& a.cause() == b.cause()
				&& Objects.equals(a.after(), b.after());
	}

	/** Returns an immutable newest-first snapshot of the retained entries. */
	public List<ChangeExplanation> snapshot() {
		return List.copyOf(new ArrayList<>(entries));
	}

	public Optional<ChangeExplanation> latest() {
		return Optional.ofNullable(entries.peekFirst());
	}

	public int size() {
		return entries.size();
	}

	public boolean isEmpty() {
		return entries.isEmpty();
	}

	public void clear() {
		entries.clear();
	}
}
