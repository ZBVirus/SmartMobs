package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import org.junit.jupiter.api.Test;

class TargetOwnershipPolicyTest {
	private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
	private static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");
	private static final EntityRef TARGET_A = new EntityRef(A, EntityKind.PLAYER);

	@Test
	void onlyClearsOwnedMatchingTargetsWhenIntentNoLongerRetainsThem() {
		assertFalse(TargetOwnershipPolicy.shouldClear(false, false, TARGET_A, A));
		assertFalse(TargetOwnershipPolicy.shouldClear(true, true, TARGET_A, A));
		assertFalse(TargetOwnershipPolicy.shouldClear(true, false, TARGET_A, null));
		assertTrue(TargetOwnershipPolicy.shouldClear(true, false, TARGET_A, A));
		// Vanilla changed the target to an unrelated entity: never clobber it.
		assertFalse(TargetOwnershipPolicy.shouldClear(true, false, TARGET_A, B));
		assertTrue(TargetOwnershipPolicy.shouldClear(true, false, null, B));
	}

	@Test
	void matchesOwnedRequiresExactReferenceId() {
		assertTrue(TargetOwnershipPolicy.matchesOwned(TARGET_A, A));
		assertFalse(TargetOwnershipPolicy.matchesOwned(TARGET_A, B));
		assertFalse(TargetOwnershipPolicy.matchesOwned(null, A));
		assertFalse(TargetOwnershipPolicy.matchesOwned(TARGET_A, null));
	}
}
