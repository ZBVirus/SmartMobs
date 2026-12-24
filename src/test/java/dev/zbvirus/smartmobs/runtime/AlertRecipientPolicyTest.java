package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.zbvirus.smartmobs.core.api.MobCategory;
import org.junit.jupiter.api.Test;

class AlertRecipientPolicyTest {
	@Test
	void neutralProtectedAndBossRecipientsAreRejectedBeforeSideEffects() {
		assertTrue(AlertRecipientPolicy.recipientAllowed(true, false, false, false));
		assertFalse(AlertRecipientPolicy.recipientAllowed(false, false, false, false));
		assertFalse(AlertRecipientPolicy.recipientAllowed(true, true, false, false));
		assertFalse(AlertRecipientPolicy.recipientAllowed(true, false, true, false));
		assertFalse(AlertRecipientPolicy.recipientAllowed(true, false, false, true));
	}

	@Test
	void disabledCategoriesAndPeacefulMonstersAreInactive() {
		assertTrue(AlertRecipientPolicy.categoryActive(true, true, true, MobCategory.ANIMAL, false));
		assertTrue(AlertRecipientPolicy.categoryActive(true, true, true, MobCategory.MONSTER, false));
		assertFalse(AlertRecipientPolicy.categoryActive(false, true, true, MobCategory.ANIMAL, false));
		assertFalse(AlertRecipientPolicy.categoryActive(true, false, true, MobCategory.ANIMAL, false));
		assertFalse(AlertRecipientPolicy.categoryActive(true, true, false, MobCategory.MONSTER, false));
		assertFalse(AlertRecipientPolicy.categoryActive(true, true, true, MobCategory.MONSTER, true));
		assertTrue(AlertRecipientPolicy.categoryActive(true, true, true, MobCategory.ANIMAL, true));
	}
}
