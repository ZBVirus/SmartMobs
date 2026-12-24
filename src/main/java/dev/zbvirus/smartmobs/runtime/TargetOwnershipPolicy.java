package dev.zbvirus.smartmobs.runtime;

import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.EntityRef;

/**
 * Pure rules for tracking whether Smart Mobs set a mob's vanilla target and when that
 * mod-owned target may be cleared again. A target Smart Mobs did not set must never be
 * cleared.
 */
public final class TargetOwnershipPolicy {
	private TargetOwnershipPolicy() {
	}

	/** Whether a mod-owned vanilla target should be cleared for the current final intent. */
	public static boolean shouldClear(boolean owned, boolean retainedByIntent, EntityRef ownedTarget,
			UUID currentVanillaTargetId) {
		if (!owned || retainedByIntent || currentVanillaTargetId == null) {
			return false;
		}
		if (ownedTarget == null) {
			return true;
		}
		return ownedTarget.id().equals(currentVanillaTargetId);
	}

	/** Whether the vanilla target currently points at the exact owned reference. */
	public static boolean matchesOwned(EntityRef ownedTarget, UUID currentVanillaTargetId) {
		if (ownedTarget == null || currentVanillaTargetId == null) {
			return false;
		}
		return ownedTarget.id().equals(currentVanillaTargetId);
	}
}
