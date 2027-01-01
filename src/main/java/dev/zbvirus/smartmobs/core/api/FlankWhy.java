package dev.zbvirus.smartmobs.core.api;

import java.util.Objects;

import dev.zbvirus.smartmobs.core.explain.FlankReason;

/**
 * Immutable flank-slot explanation for one roster member.
 *
 * @param slot flank slot number in {@code [0, maxSlots]}; 0 when none
 * @param maxSlots maximum flank slots granted by the leader's tier
 * @param reason why the member holds or does not hold a slot
 * @param sinceTick game time when the slot state began
 * @param graceUntilTick game time when roster unseen grace expires, or 0 when none
 */
public record FlankWhy(int slot, int maxSlots, FlankReason reason, long sinceTick, long graceUntilTick) {
	public FlankWhy {
		Objects.requireNonNull(reason, "reason");
		if (maxSlots < 0) {
			throw new IllegalArgumentException("maxSlots must be non-negative");
		}
		if (slot < 0 || slot > maxSlots) {
			throw new IllegalArgumentException("slot must be in [0, maxSlots]");
		}
		if (sinceTick < 0) {
			throw new IllegalArgumentException("sinceTick must be non-negative");
		}
		if (graceUntilTick < 0) {
			throw new IllegalArgumentException("graceUntilTick must be non-negative");
		}
	}

	/** Source-compatible constructor with no roster unseen grace active. */
	public FlankWhy(int slot, int maxSlots, FlankReason reason, long sinceTick) {
		this(slot, maxSlots, reason, sinceTick, 0L);
	}
}
