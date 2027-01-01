package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class HeadroomPolicyTest {
	@Test
	void headroomBlocksRoundUpMobHeight() {
		assertEquals(1, HeadroomPolicy.requiredBlocks(0.0));
		assertEquals(1, HeadroomPolicy.requiredBlocks(Double.NaN));
		assertEquals(1, HeadroomPolicy.requiredBlocks(0.9));
		assertEquals(2, HeadroomPolicy.requiredBlocks(1.8));
		assertEquals(2, HeadroomPolicy.requiredBlocks(2.0));
		assertEquals(3, HeadroomPolicy.requiredBlocks(2.04));
		assertEquals(3, HeadroomPolicy.requiredBlocks(2.9));
	}
}
