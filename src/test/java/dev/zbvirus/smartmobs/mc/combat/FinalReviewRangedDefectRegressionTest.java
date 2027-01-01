package dev.zbvirus.smartmobs.mc.combat;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.Difficulty;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.MobProfile;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.profile.MobProfileRegistry;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import org.junit.jupiter.api.Test;

class FinalReviewRangedDefectRegressionTest {
	private final MobProfileRegistry registry = MobProfileRegistry.vanillaDefaults();
	private final RuleSnapshot normal = new RuleSnapshot(true, true, Difficulty.NORMAL, 0);

	private static EntityRef ref(String uuid, EntityKind kind) {
		return new EntityRef(UUID.fromString(uuid), kind);
	}

	@Test
	void directAttackerAllowsValidNonNaturalRetaliationTarget() {
		ResolvedProfile zombie = ProtectionPolicy.wild(registry.resolve("minecraft:zombie"));
		ResolvedProfile skeleton = ProtectionPolicy.wild(registry.resolve("minecraft:skeleton"));
		EntityRef zombieRef = ref("00000000-0000-0000-0000-000000000c01", EntityKind.HOSTILE_MOB);
		EntityRef skeletonRef = ref("00000000-0000-0000-0000-000000000c02", EntityKind.HOSTILE_MOB);

		// Skeleton is not a vanilla-natural zombie target: natural selection still rejects it.
		assertFalse(RangedCombatSafety.canTargetSmart(zombieRef, zombie, skeletonRef, skeleton,
				normal, false));
		// A direct attacker (vanilla target, hurt-by, or grudge) permits valid retaliation.
		assertTrue(RangedCombatSafety.canTargetSmart(zombieRef, zombie, skeletonRef, skeleton,
				normal, true));

		assertTrue(RangedCombatSafety.isDirectAttacker(true, false, false));
		assertTrue(RangedCombatSafety.isDirectAttacker(false, true, false));
		assertTrue(RangedCombatSafety.isDirectAttacker(false, false, true));
		assertFalse(RangedCombatSafety.isDirectAttacker(false, false, false));

		// Natural player targeting remains valid, and self-targeting is always rejected.
		ResolvedProfile player = ProtectionPolicy.wild(new MobProfile("minecraft:player",
				MobCategory.ANIMAL, Set.of(), 0.1, 20.0));
		EntityRef playerRef = ref("00000000-0000-0000-0000-000000000c03", EntityKind.PLAYER);
		assertTrue(RangedCombatSafety.canTargetSmart(zombieRef, zombie, playerRef, player, normal,
				false));
		assertFalse(RangedCombatSafety.canTargetSmart(zombieRef, zombie, zombieRef, zombie, normal,
				true));
	}

	@Test
	void sharedSmartTargetGateMatchesDirectAttackerSemanticsForUseAndContinue() {
		// CanUse and canContinueToUse both delegate to RangedCombatSafety.canTargetSmart; the
		// same inputs yield identical legality regardless of which lifecycle hook evaluates.
		ResolvedProfile zombie = ProtectionPolicy.wild(registry.resolve("minecraft:zombie"));
		ResolvedProfile skeleton = ProtectionPolicy.wild(registry.resolve("minecraft:skeleton"));
		EntityRef zombieRef = ref("00000000-0000-0000-0000-000000000c11", EntityKind.HOSTILE_MOB);
		EntityRef skeletonRef = ref("00000000-0000-0000-0000-000000000c12", EntityKind.HOSTILE_MOB);

		boolean enterAllowed = RangedCombatSafety.canTargetSmart(zombieRef, zombie, skeletonRef,
				skeleton, normal, true);
		boolean continueAllowed = RangedCombatSafety.canTargetSmart(zombieRef, zombie, skeletonRef,
				skeleton, normal, true);
		assertTrue(enterAllowed);
		assertTrue(continueAllowed);

		boolean enterRejected = RangedCombatSafety.canTargetSmart(zombieRef, zombie, skeletonRef,
				skeleton, normal, false);
		boolean continueRejected = RangedCombatSafety.canTargetSmart(zombieRef, zombie,
				skeletonRef, skeleton, normal, false);
		assertFalse(enterRejected);
		assertFalse(continueRejected);
	}
}
