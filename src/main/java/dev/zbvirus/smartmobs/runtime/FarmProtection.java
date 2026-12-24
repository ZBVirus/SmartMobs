package dev.zbvirus.smartmobs.runtime;

/**
 * Pure vanilla-state gates that keep farms, pets, breeding, and trading untouched.
 *
 * <p>When any protected condition is present the smart goal yields its control flags so
 * vanilla goals resume normally.
 */
public final class FarmProtection {
	private FarmProtection() {
	}

	public record MobState(
			boolean inLove,
			boolean tamed,
			boolean sitting,
			boolean orderedToSit,
			boolean leashed,
			boolean passenger,
			boolean sleeping,
			boolean trading,
			boolean noAi) {
		public static MobState none() {
			return new MobState(false, false, false, false, false, false, false, false, false);
		}
	}

	public static boolean isProtectedVanillaState(MobState state) {
		if (state == null) {
			return false;
		}
		return state.inLove()
				|| state.tamed()
				|| state.sitting()
				|| state.orderedToSit()
				|| state.leashed()
				|| state.passenger()
				|| state.sleeping()
				|| state.trading()
				|| state.noAi();
	}

	public static boolean canRunSmartGoal(MobState state) {
		return !isProtectedVanillaState(state);
	}

	/**
	 * Extended gate including active raid state, spawner-spawned protection, and protected
	 * running/startable vanilla goals.
	 */
	public static boolean isProtectedVanillaState(MobState state, boolean raidActive,
			boolean spawnerSpawned, boolean protectedVanillaGoal) {
		return isProtectedVanillaState(state) || raidActive || spawnerSpawned || protectedVanillaGoal;
	}

	public static boolean canRunSmartGoal(MobState state, boolean raidActive, boolean spawnerSpawned,
			boolean protectedVanillaGoal) {
		return !isProtectedVanillaState(state, raidActive, spawnerSpawned, protectedVanillaGoal);
	}

	/**
	 * Whether a vanilla {@link net.minecraft.world.entity.ai.goal.Goal} simple class name is
	 * one Smart Mobs must yield to so farm, pet, breeding, trading, and raid goals resume.
	 */
	public static boolean isProtectedGoalClass(String simpleName) {
		if (simpleName == null || simpleName.isBlank()) {
			return false;
		}
		return switch (simpleName) {
			case "BreedGoal", "TemptGoal", "ForNonPathfinders", "FollowParentGoal", "FollowOwnerGoal",
					"SitWhenOrderedToGoal", "TradeWithPlayerGoal", "PathfindToRaidGoal",
					"MoveThroughVillageGoal", "StrollThroughVillageGoal", "MoveBackToVillageGoal",
					"GolemRandomStrollInVillageGoal", "OfferFlowerGoal" -> true;
			default -> simpleName.contains("TemptGoal") || simpleName.contains("RaidGoal");
		};
	}

	/**
	 * Whether a villager brain behavior simple class name is protected work/trade/raid work.
	 */
	public static boolean isProtectedVillagerBehavior(String simpleName) {
		if (simpleName == null || simpleName.isBlank()) {
			return false;
		}
		return switch (simpleName) {
			case "HarvestFarmland", "TradeWithPlayer", "ShowTradesToPlayer", "WorkAtComposter",
					"WorkAtPoi", "TradeWithVillager", "CelebrateVillagersSurvivedRaid",
					"YieldJobSite", "AcquirePoi", "GoToPotentialJobSite", "ResetRaidStatus",
					"SetRaidStatus" -> true;
			default -> simpleName.contains("Raid") || simpleName.contains("Trade");
		};
	}
}
