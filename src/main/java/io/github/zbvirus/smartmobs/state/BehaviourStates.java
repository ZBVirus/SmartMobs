package io.github.zbvirus.smartmobs.state;

import net.minecraft.world.entity.LivingEntity;

import io.github.zbvirus.smartmobs.ambush.AmbushManager;
import io.github.zbvirus.smartmobs.breach.BreachManager;
import io.github.zbvirus.smartmobs.cover.CoverManager;
import io.github.zbvirus.smartmobs.flank.FlankManager;
import io.github.zbvirus.smartmobs.formation.BattleLinesManager;
import io.github.zbvirus.smartmobs.kiting.KitingManager;
import io.github.zbvirus.smartmobs.numbers.NumbersManager;
import io.github.zbvirus.smartmobs.pack.PackHuntManager;
import io.github.zbvirus.smartmobs.patrol.PatrolManager;
import io.github.zbvirus.smartmobs.place.PlaceMemoryManager;
import io.github.zbvirus.smartmobs.retreat.RetreatManager;
import io.github.zbvirus.smartmobs.search.SearchManager;
import io.github.zbvirus.smartmobs.sun.SunShelterManager;
import io.github.zbvirus.smartmobs.threat.ThreatManager;

/**
 * Answers whether a mob is currently being steered by another behaviour. Every method
 * delegates to the public query the owning manager already exposes, so no behaviour state
 * is duplicated here. The helper is the shared vocabulary for steering guards; the search
 * start guard uses {@link #busy(LivingEntity, long)} first, while the other managers still
 * keep their own lists until their later migration.
 */
public final class BehaviourStates {
	private BehaviourStates() {
	}

	/** Retreating or recovering after a retreat. */
	public static boolean retreatingOrRecovering(LivingEntity mob) {
		return RetreatManager.isRetreating(mob) || RetreatManager.isRecovering(mob);
	}

	/** Searching the last-seen position. */
	public static boolean searching(LivingEntity mob) {
		return SearchManager.isSearching(mob);
	}

	/** Patrolling around the last-seen area. */
	public static boolean patrolling(LivingEntity mob) {
		return PatrolManager.isPatrolling(mob);
	}

	/** Backing off from a group of players under strength in numbers. */
	public static boolean numbersBackingOff(LivingEntity mob) {
		return NumbersManager.isBackingOff(mob);
	}

	/** Hesitating or backing off from a stronger opponent under threat assessment. */
	public static boolean threatCautious(LivingEntity mob) {
		return ThreatManager.isHesitating(mob) || ThreatManager.isBackingOff(mob);
	}

	/** Keeping distance from its target. */
	public static boolean kiting(LivingEntity mob) {
		return KitingManager.isKiting(mob);
	}

	/** Advancing under cover. */
	public static boolean underCover(LivingEntity mob) {
		return CoverManager.isCoverSteering(mob);
	}

	/** Sheltering from sunlight. */
	public static boolean sunSheltering(LivingEntity mob) {
		return SunShelterManager.isSheltering(mob);
	}

	/** Waiting for its allies to gather before attacking. */
	public static boolean gatherWaiting(LivingEntity mob) {
		return NumbersManager.isWaiting(mob);
	}

	/** Moving to breach an obstacle or waiting on the fuse. */
	public static boolean breaching(LivingEntity mob) {
		return BreachManager.isBreaching(mob);
	}

	/** Detouring around a remembered danger spot. */
	public static boolean placeMemoryDetouring(LivingEntity mob) {
		return PlaceMemoryManager.isDetouring(mob);
	}

	/** Stalking its target under hide and ambush. */
	public static boolean ambushStalking(LivingEntity mob) {
		return AmbushManager.isStalking(mob);
	}

	/** Cutting off prey under pack hunting. */
	public static boolean packCuttingOff(LivingEntity mob) {
		return PackHuntManager.isCuttingOff(mob);
	}

	/** Steered by a front-and-back-line formation. */
	public static boolean inFormation(LivingEntity mob) {
		return BattleLinesManager.isInFormation(mob);
	}

	/** Steered by flanking and encircling. */
	public static boolean flanking(LivingEntity mob) {
		return FlankManager.isFlanking(mob);
	}

	/**
	 * Whether another behaviour steers the mob right now: retreating or recovering,
	 * searching, patrolling, numbers backoff, threat hesitation or backoff, kiting, cover,
	 * sun shelter, gather waiting, breaching, place-memory detour, ambush stalk, pack
	 * cut-off, formation or flanking. A giving-up cooldown is not steering and is checked
	 * separately by the callers that need it.
	 */
	public static boolean busy(LivingEntity mob, long now) {
		if (mob == null) {
			return false;
		}
		return retreatingOrRecovering(mob) || searching(mob) || patrolling(mob) || numbersBackingOff(mob)
				|| threatCautious(mob) || kiting(mob) || underCover(mob) || sunSheltering(mob)
				|| gatherWaiting(mob) || breaching(mob) || placeMemoryDetouring(mob)
				|| ambushStalking(mob) || packCuttingOff(mob) || inFormation(mob) || flanking(mob);
	}
}
