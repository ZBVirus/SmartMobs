package dev.zbvirus.smartmobs.core.explain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

class ChangeLogTest {
	private static ChangeExplanation change(long tick, ChangeCause cause, String after) {
		return new ChangeExplanation(tick, ChangeDomain.INTENT, cause, TriggerSource.DECISION_ENGINE,
				"before", after, "detail " + tick, Optional.empty());
	}

	@Test
	void logIsNewestFirstAndBoundedToCapacity() {
		ChangeLog log = new ChangeLog();
		for (int i = 1; i <= 12; i++) {
			log.add(change(i, ChangeCause.INITIAL_CHOICE, "after-" + i));
		}
		assertEquals(ChangeLog.CAPACITY, log.size());
		List<ChangeExplanation> snapshot = log.snapshot();
		assertEquals(8, snapshot.size());
		assertEquals(12, snapshot.get(0).tick());
		assertEquals(5, snapshot.get(7).tick());
		assertEquals(12, log.latest().orElseThrow().tick());
	}

	@Test
	void duplicateKeyIsDeduplicated() {
		ChangeLog log = new ChangeLog();
		ChangeExplanation first = change(10, ChangeCause.WEIGHTED_CHOICE, "ENGAGE");
		ChangeExplanation duplicate = new ChangeExplanation(10, ChangeDomain.INTENT, ChangeCause.WEIGHTED_CHOICE,
				TriggerSource.DECISION_ENGINE, "other before", "ENGAGE", "updated detail", Optional.empty());
		log.add(first);
		log.add(change(11, ChangeCause.INITIAL_CHOICE, "INVESTIGATE"));
		log.add(duplicate);
		List<ChangeExplanation> snapshot = log.snapshot();
		assertEquals(2, snapshot.size());
		assertEquals(10, snapshot.get(0).tick());
		assertEquals("updated detail", snapshot.get(0).detail());
		assertTrue(snapshot.get(1).tick() == 11);
	}

	@Test
	void snapshotIsImmutable() {
		ChangeLog log = new ChangeLog();
		log.add(change(1, ChangeCause.PROPOSAL_MISSING, "ENGAGE"));
		List<ChangeExplanation> snapshot = log.snapshot();
		org.junit.jupiter.api.Assertions.assertThrows(UnsupportedOperationException.class,
				() -> snapshot.add(change(2, ChangeCause.STALE_PROPOSAL, "IDLE")));
	}
}
