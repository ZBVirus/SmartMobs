package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

class GapLeapPolicyTest {
	private static class FakeGrid implements GapLeapPolicy.Grid {
		final Set<GapLeapPolicy.Cell> safe = new HashSet<>();
		final Set<GapLeapPolicy.Cell> gap = new HashSet<>();

		@Override
		public boolean safeLanding(GapLeapPolicy.Cell cell) {
			return safe.contains(cell);
		}

		@Override
		public boolean openGapCell(GapLeapPolicy.Cell cell) {
			return gap.contains(cell);
		}
	}

	@Test
	void plansSmallHorizontalGapWithSafeLandingAndOpenGapCells() {
		FakeGrid grid = new FakeGrid();
		grid.gap.add(new GapLeapPolicy.Cell(1, 64, 0));
		grid.safe.add(new GapLeapPolicy.Cell(2, 64, 0));
		Optional<GapLeapPolicy.LeapPlan> plan = GapLeapPolicy.plan(0.5, 64.0, 0.5, 2, 64, 0,
				GapLeapPolicy.DEFAULT_MAX_GAP_BLOCKS, grid);
		assertTrue(plan.isPresent());
		assertEquals(1, plan.get().gapBlocks());
		assertEquals(new GapLeapPolicy.Cell(2, 64, 0), plan.get().landing());
		assertEquals(1.0, plan.get().directionX(), 1.0e-9);
		assertEquals(0.0, plan.get().directionZ(), 1.0e-9);
	}

	@Test
	void twoBlockGapIsAllowedButAdjacentOrOversizedGapsAreRejected() {
		FakeGrid grid = new FakeGrid();
		grid.gap.add(new GapLeapPolicy.Cell(1, 64, 0));
		grid.gap.add(new GapLeapPolicy.Cell(2, 64, 0));
		grid.safe.add(new GapLeapPolicy.Cell(2, 64, 0));
		grid.safe.add(new GapLeapPolicy.Cell(3, 64, 0));
		grid.safe.add(new GapLeapPolicy.Cell(1, 64, 0));
		grid.safe.add(new GapLeapPolicy.Cell(5, 64, 0));
		grid.gap.add(new GapLeapPolicy.Cell(4, 64, 0));

		Optional<GapLeapPolicy.LeapPlan> two = GapLeapPolicy.plan(0.5, 64.0, 0.5, 3, 64, 0, 2, grid);
		assertTrue(two.isPresent());
		assertEquals(2, two.get().gapBlocks());

		// Adjacent path node is normal walking, not a leap.
		assertFalse(GapLeapPolicy.plan(0.5, 64.0, 0.5, 1, 64, 0, 2, grid).isPresent());
		// More than maxGapBlocks intermediate cells is too far.
		assertFalse(GapLeapPolicy.plan(0.5, 64.0, 0.5, 5, 64, 0, 2, grid).isPresent());
		// Vertical step is handled by the separate step-up path, not horizontal leap.
		assertFalse(GapLeapPolicy.plan(0.5, 64.0, 0.5, 2, 65, 0, 2, grid).isPresent());
	}

	@Test
	void rejectsBlockedOrHazardousIntermediateAndUnsafeLanding() {
		FakeGrid grid = new FakeGrid();
		grid.safe.add(new GapLeapPolicy.Cell(2, 64, 0));
		// Missing intermediate gap cell (e.g. solid floor or hazard) rejects the leap.
		assertFalse(GapLeapPolicy.plan(0.5, 64.0, 0.5, 2, 64, 0, 2, grid).isPresent());
		grid.gap.add(new GapLeapPolicy.Cell(1, 64, 0));
		assertTrue(GapLeapPolicy.plan(0.5, 64.0, 0.5, 2, 64, 0, 2, grid).isPresent());
		// Landing without solid safe floor rejects the leap.
		grid.safe.clear();
		assertFalse(GapLeapPolicy.plan(0.5, 64.0, 0.5, 2, 64, 0, 2, grid).isPresent());
		// Degenerate and non-finite inputs.
		assertFalse(GapLeapPolicy.plan(Double.NaN, 64.0, 0.5, 2, 64, 0, 2, grid).isPresent());
		assertFalse(GapLeapPolicy.plan(0.5, 64.0, 0.5, 2, 64, 0, 0, grid).isPresent());
	}

	@Test
	void diagonalLeapChecksSweptCornerCellsForClipping() {
		final class CornerGrid extends FakeGrid {
			final Set<GapLeapPolicy.Cell> blockedCorners = new HashSet<>();

			@Override
			public boolean sweptCellClear(GapLeapPolicy.Cell cell) {
				return !blockedCorners.contains(cell);
			}
		}
		CornerGrid grid = new CornerGrid();
		grid.gap.add(new GapLeapPolicy.Cell(1, 64, 1));
		grid.safe.add(new GapLeapPolicy.Cell(2, 64, 2));
		Optional<GapLeapPolicy.LeapPlan> plan = GapLeapPolicy.plan(0.5, 64.0, 0.5, 2, 64, 2, 2, grid);
		assertTrue(plan.isPresent());
		assertEquals(1, plan.get().gapBlocks());

		// A solid body cell at a diagonally swept corner rejects the leap.
		grid.blockedCorners.add(new GapLeapPolicy.Cell(1, 64, 0));
		assertFalse(GapLeapPolicy.plan(0.5, 64.0, 0.5, 2, 64, 2, 2, grid).isPresent());
		grid.blockedCorners.clear();
		grid.blockedCorners.add(new GapLeapPolicy.Cell(2, 64, 1));
		assertFalse(GapLeapPolicy.plan(0.5, 64.0, 0.5, 2, 64, 2, 2, grid).isPresent());
	}
}
