package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DecisionBudgetTest {
	@Test
	void normalBudgetIsHardCappedPerTickAndResets() {
		DecisionBudget budget = new DecisionBudget();
		budget.beginTick(3, 2);
		assertTrue(budget.tryConsumeNormal());
		assertTrue(budget.tryConsumeNormal());
		assertTrue(budget.tryConsumeNormal());
		assertFalse(budget.tryConsumeNormal());
		assertEquals(3, budget.normalUsed());
		assertEquals(0, budget.normalRemaining());
		budget.beginTick(3, 2);
		assertTrue(budget.tryConsumeNormal());
		assertEquals(1, budget.normalUsed());
	}

	@Test
	void emergencyLaneIsSeparateAndCapped() {
		DecisionBudget budget = new DecisionBudget();
		budget.beginTick(64, 16);
		for (int i = 0; i < 16; i++) {
			assertTrue(budget.tryConsumeEmergency());
		}
		assertFalse(budget.tryConsumeEmergency());
		assertEquals(0, budget.emergencyRemaining());
		assertEquals(0, budget.normalUsed());
		assertTrue(budget.tryConsumeNormal());
		assertEquals(1, budget.normalUsed());
	}

	@Test
	void carryOverMath() {
		assertEquals(0, DecisionBudget.carryOverCount(10, 64));
		assertEquals(6, DecisionBudget.carryOverCount(70, 64));
		assertEquals(64, DecisionBudget.admittedCount(70, 0, 64));
		assertEquals(64, DecisionBudget.admittedCount(50, 30, 64));
		assertEquals(40, DecisionBudget.admittedCount(10, 30, 64));
	}

	@Test
	void rejectsNegativeCapacity() {
		DecisionBudget budget = new DecisionBudget();
		assertThrows(IllegalArgumentException.class, () -> budget.beginTick(-1, 0));
		assertThrows(IllegalArgumentException.class, () -> budget.beginTick(0, -1));
		assertThrows(IllegalArgumentException.class, () -> DecisionBudget.carryOverCount(-1, 0));
	}
}
