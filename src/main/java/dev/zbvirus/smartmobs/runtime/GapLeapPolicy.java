package dev.zbvirus.smartmobs.runtime;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Pure horizontal gap-leap geometry for path-following mobs with the GAP_LEAP capability.
 *
 * <p>Only small same-level gaps are accepted. The landing cell must be safely standable and
 * every intermediate cell must be open air with a missing (or hazardous) floor. World access
 * is abstracted behind {@link Grid} so the policy is deterministic and unit testable.
 */
public final class GapLeapPolicy {
	public static final int DEFAULT_MAX_GAP_BLOCKS = 2;

	public record Cell(int x, int y, int z) {
		public Cell offset(int dx, int dy, int dz) {
			return new Cell(x + dx, y + dy, z + dz);
		}
	}

	/** A validated leap over a horizontal gap to a safe landing cell. */
	public record LeapPlan(Cell landing, int gapBlocks, List<Cell> gapCells, double directionX,
			double directionZ) {
		public LeapPlan {
			Objects.requireNonNull(landing, "landing");
			if (gapBlocks < 1) {
				throw new IllegalArgumentException("gapBlocks must be at least 1");
			}
			gapCells = List.copyOf(Objects.requireNonNull(gapCells, "gapCells"));
			if (!Double.isFinite(directionX) || !Double.isFinite(directionZ)) {
				throw new IllegalArgumentException("direction must be finite");
			}
			double length = Math.sqrt(directionX * directionX + directionZ * directionZ);
			if (length < 1.0e-6) {
				throw new IllegalArgumentException("direction must be non-zero");
			}
		}
	}

	/** Minimal world probe needed for leap validation. */
	public interface Grid {
		/** Solid safe standing surface at the cell feet position, with headroom and no hazards. */
		boolean safeLanding(Cell cell);

		/** Open air at feet/head level with no floor or hazard below (a true gap cell). */
		boolean openGapCell(Cell cell);

		/**
		 * Collision-free body clearance for cells swept diagonally at a grid corner (floor is
		 * intentionally ignored). Defaults to the strict gap check for simple grids.
		 */
		default boolean sweptCellClear(Cell cell) {
			return openGapCell(cell);
		}
	}

	private GapLeapPolicy() {
	}

	/**
	 * Plans a same-level horizontal leap from the mob's current feet position to a path
	 * node cell. Returns empty for adjacent cells, non-horizontal/oversized gaps, unsafe
	 * landings, or blocked/hazardous intermediate cells.
	 */
	public static Optional<LeapPlan> plan(double fromX, double fromY, double fromZ, int targetX, int targetY,
			int targetZ, int maxGapBlocks, Grid grid) {
		Objects.requireNonNull(grid, "grid");
		if (maxGapBlocks < 1 || !Double.isFinite(fromX) || !Double.isFinite(fromY) || !Double.isFinite(fromZ)) {
			return Optional.empty();
		}
		Cell start = new Cell((int) Math.floor(fromX), (int) Math.floor(fromY), (int) Math.floor(fromZ));
		Cell landing = new Cell(targetX, targetY, targetZ);
		if (start.equals(landing) || landing.y() != start.y()) {
			return Optional.empty();
		}
		int dx = landing.x() - start.x();
		int dz = landing.z() - start.z();
		int chebyshev = Math.max(Math.abs(dx), Math.abs(dz));
		if (chebyshev < 2 || chebyshev > maxGapBlocks + 1) {
			return Optional.empty();
		}
		if ((long) dx * dx + (long) dz * dz > (long) (maxGapBlocks + 1) * (maxGapBlocks + 1)) {
			return Optional.empty();
		}
		List<Cell> intermediates = lineCells(start, landing);
		if (intermediates.isEmpty() || intermediates.size() > maxGapBlocks) {
			return Optional.empty();
		}
		for (Cell cell : intermediates) {
			if (!grid.openGapCell(cell)) {
				return Optional.empty();
			}
		}
		if (dx != 0 && dz != 0) {
			// Diagonal leaps must not clip solid corners between intermediate cells; check
			// the side cells touched while crossing each diagonal grid corner.
			for (Cell cell : sweptCornerCells(start, landing, intermediates)) {
				if (!grid.sweptCellClear(cell)) {
					return Optional.empty();
				}
			}
		}
		if (!grid.safeLanding(landing)) {
			return Optional.empty();
		}
		double dirX = dx;
		double dirZ = dz;
		double length = Math.sqrt(dirX * dirX + dirZ * dirZ);
		dirX /= length;
		dirZ /= length;
		return Optional.of(new LeapPlan(landing, intermediates.size(), intermediates, dirX, dirZ));
	}

	/**
	 * Side cells clipped at diagonal corner crossings between consecutive path cells. These
	 * exclude the start, landing, and strict line intermediates themselves.
	 */
	public static List<Cell> sweptCornerCells(Cell start, Cell landing, List<Cell> intermediates) {
		Objects.requireNonNull(start, "start");
		Objects.requireNonNull(landing, "landing");
		Objects.requireNonNull(intermediates, "intermediates");
		List<Cell> path = new ArrayList<>(intermediates.size() + 2);
		path.add(start);
		path.addAll(intermediates);
		path.add(landing);
		java.util.LinkedHashSet<Cell> corners = new java.util.LinkedHashSet<>();
		for (int i = 1; i < path.size(); i++) {
			Cell prev = path.get(i - 1);
			Cell curr = path.get(i);
			if (prev.x() == curr.x() || prev.z() == curr.z()) {
				continue;
			}
			addCorner(corners, prev, curr, new Cell(prev.x(), start.y(), curr.z()), start, landing,
					intermediates);
			addCorner(corners, prev, curr, new Cell(curr.x(), start.y(), prev.z()), start, landing,
					intermediates);
		}
		return List.copyOf(corners);
	}

	private static void addCorner(java.util.Set<Cell> corners, Cell prev, Cell curr, Cell candidate,
			Cell start, Cell landing, List<Cell> intermediates) {
		if (candidate.equals(prev) || candidate.equals(curr) || candidate.equals(start)
				|| candidate.equals(landing) || intermediates.contains(candidate)) {
			return;
		}
		corners.add(candidate);
	}

	/** Integer Bresenham line cells strictly between start and end (excluding both). */
	public static List<Cell> lineCells(Cell start, Cell end) {
		Objects.requireNonNull(start, "start");
		Objects.requireNonNull(end, "end");
		int x = start.x();
		int z = start.z();
		int dx = Math.abs(end.x() - x);
		int dz = Math.abs(end.z() - z);
		int sx = x < end.x() ? 1 : -1;
		int sz = z < end.z() ? 1 : -1;
		int err = dx - dz;
		List<Cell> cells = new ArrayList<>();
		int y = start.y();
		if (x == end.x() && z == end.z()) {
			return cells;
		}
		// Guard against degenerate inputs (coordinates are bounded by plan()).
		int limit = dx + dz + 2;
		while (limit-- > 0 && (x != end.x() || z != end.z())) {
			int e2 = 2 * err;
			if (e2 > -dz) {
				err -= dz;
				x += sx;
			}
			if (e2 < dx) {
				err += dx;
				z += sz;
			}
			if (x != end.x() || z != end.z()) {
				cells.add(new Cell(x, y, z));
			}
		}
		return List.copyOf(cells);
	}
}
