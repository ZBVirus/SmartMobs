package dev.zbvirus.smartmobs.runtime;

import dev.zbvirus.smartmobs.core.api.MobCategory;

/**
 * Pure recipient pre-gate for incoming alerts. Recipients that fail this gate must not have
 * alert memory, board facts, relay hops, or urgency/emergency state written for them.
 */
public final class AlertRecipientPolicy {
	private AlertRecipientPolicy() {
	}

	/** Whether a recipient profile is eligible to participate in smart alert handling. */
	public static boolean recipientAllowed(boolean smartCapable, boolean tamed, boolean boss, boolean neutral) {
		return smartCapable && !tamed && !boss && !neutral;
	}

	/**
	 * Whether the runtime config and rules enable decisions/alerts for the recipient's
	 * category. Peaceful difficulty suppresses hostile monster handling only.
	 */
	public static boolean categoryActive(boolean masterEnabled, boolean animalsEnabled, boolean monstersEnabled,
			MobCategory category, boolean peaceful) {
		if (!masterEnabled || category == null) {
			return false;
		}
		if (category == MobCategory.MONSTER && peaceful) {
			return false;
		}
		return switch (category) {
			case ANIMAL -> animalsEnabled;
			case MONSTER -> monstersEnabled;
			default -> false;
		};
	}
}
