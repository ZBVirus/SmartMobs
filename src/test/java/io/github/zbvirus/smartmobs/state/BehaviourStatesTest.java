package io.github.zbvirus.smartmobs.state;

import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

/**
 * The shared behaviour state helper: every query is safe for a missing entity and reports
 * no steering state.
 */
class BehaviourStatesTest {
	@Test
	void noStateIsReportedForAMissingMob() {
		assertFalse(BehaviourStates.busy(null, 0L));
		assertFalse(BehaviourStates.retreatingOrRecovering(null));
		assertFalse(BehaviourStates.searching(null));
		assertFalse(BehaviourStates.patrolling(null));
		assertFalse(BehaviourStates.numbersBackingOff(null));
		assertFalse(BehaviourStates.threatCautious(null));
		assertFalse(BehaviourStates.kiting(null));
		assertFalse(BehaviourStates.underCover(null));
		assertFalse(BehaviourStates.sunSheltering(null));
		assertFalse(BehaviourStates.gatherWaiting(null));
		assertFalse(BehaviourStates.breaching(null));
		assertFalse(BehaviourStates.placeMemoryDetouring(null));
		assertFalse(BehaviourStates.ambushStalking(null));
		assertFalse(BehaviourStates.packCuttingOff(null));
		assertFalse(BehaviourStates.inFormation(null));
		assertFalse(BehaviourStates.flanking(null));
	}
}
