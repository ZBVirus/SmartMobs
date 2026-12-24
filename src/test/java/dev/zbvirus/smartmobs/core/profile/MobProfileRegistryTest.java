package dev.zbvirus.smartmobs.core.profile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.Difficulty;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.MobProfile;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import org.junit.jupiter.api.Test;

class MobProfileRegistryTest {
	private final MobProfileRegistry registry = MobProfileRegistry.vanillaDefaults();
	private final UUID owner = UUID.fromString("00000000-0000-0000-0000-0000000000aa");

	@Test
	void knownVanillaProfilesHaveAccurateCapabilities() {
		assertTrue(registry.contains("minecraft:zombie"));
		MobProfile zombie = registry.resolve("minecraft:zombie");
		assertEquals(MobCategory.MONSTER, zombie.category());
		assertTrue(zombie.has(MobCapability.LEADER_CAPABLE));
		assertTrue(zombie.has(MobCapability.OVERWORLD_HOSTILE));
		assertTrue(zombie.has(MobCapability.SHADE_SEEKER));
		assertTrue(zombie.has(MobCapability.PROJECTILE_DODGE));
		assertTrue(zombie.has(MobCapability.GAP_LEAP));
		assertTrue(registry.resolve("minecraft:husk").has(MobCapability.PROJECTILE_DODGE));
		assertTrue(registry.resolve("minecraft:drowned").has(MobCapability.PROJECTILE_DODGE));
		assertTrue(registry.resolve("minecraft:zombie_villager").has(MobCapability.PROJECTILE_DODGE));
		assertTrue(registry.resolve("minecraft:husk").has(MobCapability.LEADER_CAPABLE));
		assertFalse(registry.resolve("minecraft:husk").has(MobCapability.SHADE_SEEKER));
		assertTrue(registry.resolve("minecraft:drowned").has(MobCapability.OVERWORLD_HOSTILE));
		assertTrue(registry.resolve("minecraft:zombie_villager").has(MobCapability.LEADER_CAPABLE));

		assertTrue(registry.resolve("minecraft:skeleton").has(MobCapability.RANGED));
		assertTrue(registry.resolve("minecraft:creeper").has(MobCapability.CREEPER_DEMOLITION));
		assertTrue(registry.resolve("minecraft:spider").has(MobCapability.GAP_LEAP));
		assertTrue(registry.resolve("minecraft:cave_spider").has(MobCapability.GAP_LEAP));
		assertTrue(registry.resolve("minecraft:witch").has(MobCapability.RANGED));
		assertTrue(registry.resolve("minecraft:pillager").has(MobCapability.RANGED));
		assertTrue(registry.resolve("minecraft:vindicator").has(MobCapability.MELEE));
		assertTrue(registry.resolve("minecraft:slime").has(MobCapability.MELEE));
		assertTrue(registry.resolve("minecraft:guardian").has(MobCapability.RANGED));

		assertTrue(registry.resolve("minecraft:villager").has(MobCapability.VILLAGER));
		assertFalse(registry.resolve("minecraft:villager").has(MobCapability.PACK_HUNTER));
		assertTrue(registry.resolve("minecraft:cow").has(MobCapability.SMALL_PREY));
		assertTrue(registry.resolve("minecraft:cow").has(MobCapability.PROTECTS_YOUNG));
		assertTrue(registry.resolve("minecraft:wolf").has(MobCapability.PACK_HUNTER));
		assertTrue(registry.resolve("minecraft:wolf").has(MobCapability.TAMEABLE));
		assertTrue(registry.resolve("minecraft:fox").has(MobCapability.PACK_HUNTER));
		assertTrue(registry.resolve("minecraft:cat").has(MobCapability.PACK_HUNTER));
		assertTrue(registry.resolve("minecraft:ocelot").has(MobCapability.PACK_HUNTER));
		assertTrue(registry.resolve("minecraft:polar_bear").has(MobCapability.PACK_HUNTER));

		assertTrue(registry.resolve("minecraft:wither").has(MobCapability.BOSS));
		assertTrue(registry.resolve("minecraft:ender_dragon").has(MobCapability.BOSS));
		assertTrue(registry.resolve("minecraft:warden").has(MobCapability.BOSS));
		assertTrue(registry.resolve("minecraft:elder_guardian").has(MobCapability.BOSS));
		assertFalse(registry.resolve("minecraft:zombie").has(MobCapability.BOSS));

		// Added Overworld hostiles and capability audit coverage.
		for (String id : java.util.List.of("minecraft:enderman", "minecraft:vex", "minecraft:breeze")) {
			assertTrue(registry.contains(id), id);
			MobProfile hostile = registry.resolve(id);
			assertEquals(MobCategory.MONSTER, hostile.category());
			assertTrue(hostile.has(MobCapability.OVERWORLD_HOSTILE), id);
			assertFalse(hostile.has(MobCapability.LEADER_CAPABLE), id);
			assertFalse(hostile.has(MobCapability.BOSS), id);
			assertFalse(hostile.has(MobCapability.CREEPER_DEMOLITION), id);
		}
		assertTrue(registry.resolve("minecraft:enderman").has(MobCapability.MELEE));
		assertTrue(registry.resolve("minecraft:vex").has(MobCapability.MELEE));
		assertTrue(registry.resolve("minecraft:breeze").has(MobCapability.RANGED));
		assertTrue(registry.resolve("minecraft:guardian").has(MobCapability.OVERWORLD_HOSTILE));
		assertTrue(registry.resolve("minecraft:endermite").has(MobCapability.OVERWORLD_HOSTILE));
		assertFalse(registry.resolve("minecraft:iron_golem").has(MobCapability.PROTECTS_YOUNG));
		for (String boss : java.util.List.of("minecraft:wither", "minecraft:ender_dragon",
				"minecraft:warden", "minecraft:elder_guardian")) {
			assertFalse(registry.resolve(boss).has(MobCapability.PROJECTILE_DODGE), boss);
		}
	}

	@Test
	void unknownIdsResolveToZeroCapabilityFallback() {
		assertFalse(registry.contains("smartmobs:unknown"));
		assertTrue(registry.find("smartmobs:unknown").isEmpty());
		MobProfile fallback = registry.resolve("smartmobs:unknown");
		assertEquals("smartmobs:unknown", fallback.id());
		assertTrue(fallback.capabilities().isEmpty());
		assertFalse(fallback.has(MobCapability.MELEE));
		assertEquals(0.0, fallback.moveSpeed());
		assertTrue(fallback.maxHealth() > 0.0);
		assertThrows(IllegalArgumentException.class, () -> registry.resolve(""));
		assertThrows(IllegalArgumentException.class,
				() -> new MobProfileRegistry(java.util.Map.of("wrong", registry.resolve("minecraft:zombie"))));
	}

	@Test
	void protectionPolicyInterpretsDynamicFlags() {
		MobProfile cow = registry.resolve("minecraft:cow");
		ResolvedProfile wild = ProtectionPolicy.wild(cow);
		assertTrue(wild.wild());
		assertTrue(wild.alive());
		assertFalse(ProtectionPolicy.isTamedPet(wild));
		assertTrue(ProtectionPolicy.isWildAnimal(wild));
		assertTrue(ProtectionPolicy.countsForDeathSite(wild));

		ResolvedProfile tamed = ProtectionPolicy.tame(cow, owner);
		assertTrue(tamed.tamed());
		assertTrue(tamed.wild() == false);
		assertTrue(ProtectionPolicy.isTamedPet(tamed));
		assertFalse(ProtectionPolicy.countsForDeathSite(tamed));
		assertFalse(ProtectionPolicy.isWildAnimal(tamed));
		assertFalse(ProtectionPolicy.countsForDeathSite(ProtectionPolicy.wild(registry.resolve("minecraft:zombie"))));
		assertFalse(ProtectionPolicy.countsForDeathSite(ProtectionPolicy.wild(registry.resolve("minecraft:villager"))));
		assertFalse(ProtectionPolicy.countsForDeathSite(ProtectionPolicy.wild(registry.resolve("minecraft:iron_golem"))));

		ResolvedProfile baby = ProtectionPolicy.baby(cow);
		assertTrue(baby.baby());
		ResolvedProfile neutral = ProtectionPolicy.neutral(cow);
		assertTrue(neutral.neutral());
		assertTrue(neutral.conditionalHostility());
		assertTrue(ProtectionPolicy.isNeutralOrConditional(neutral));
		ResolvedProfile burning = ProtectionPolicy.resolve(cow, false, null, false, false, false, true, true);
		assertTrue(ProtectionPolicy.isBurning(burning));
		ResolvedProfile dead = ProtectionPolicy.resolve(cow, false, null, false, false, false, false, false);
		assertFalse(ProtectionPolicy.isActive(dead));
		assertThrows(IllegalArgumentException.class, () -> ProtectionPolicy.resolve(cow, true, null, false,
				false, false, false, true));
	}

	@Test
	void hostileLeaderAndTargetGatesRespectPeacefulBossAndOwner() {
		RuleSnapshot normal = new RuleSnapshot(true, true, Difficulty.NORMAL, 10);
		RuleSnapshot peaceful = new RuleSnapshot(true, true, Difficulty.PEACEFUL, 10);
		ResolvedProfile zombie = ProtectionPolicy.wild(registry.resolve("minecraft:zombie"));
		ResolvedProfile tamedZombie = ProtectionPolicy.tame(registry.resolve("minecraft:zombie"), owner);
		ResolvedProfile neutralZombie = ProtectionPolicy.neutral(registry.resolve("minecraft:zombie"));
		ResolvedProfile boss = ProtectionPolicy.wild(registry.resolve("minecraft:wither"));

		assertTrue(ProtectionPolicy.hostileBehaviorsAllowed(zombie, normal));
		assertFalse(ProtectionPolicy.hostileBehaviorsAllowed(zombie, peaceful));
		assertFalse(ProtectionPolicy.hostileBehaviorsAllowed(tamedZombie, normal));
		assertFalse(ProtectionPolicy.hostileBehaviorsAllowed(neutralZombie, normal));
		assertFalse(ProtectionPolicy.hostileBehaviorsAllowed(boss, normal));

		assertTrue(ProtectionPolicy.leaderBehaviorsAllowed(zombie, normal));
		assertFalse(ProtectionPolicy.leaderBehaviorsAllowed(zombie, peaceful));
		assertFalse(ProtectionPolicy.leaderBehaviorsAllowed(boss, normal));
		assertFalse(ProtectionPolicy.leaderBehaviorsAllowed(neutralZombie, normal));
		assertFalse(ProtectionPolicy.leaderBehaviorsAllowed(
				ProtectionPolicy.wild(registry.resolve("minecraft:skeleton")), normal));

		EntityRef self = new EntityRef(UUID.randomUUID(), EntityKind.HOSTILE_MOB);
		EntityRef ownerRef = new EntityRef(owner, EntityKind.PLAYER);
		EntityRef targetRef = new EntityRef(UUID.randomUUID(), EntityKind.PLAYER);
		ResolvedProfile player = ProtectionPolicy.wild(new MobProfile("minecraft:player", MobCategory.ANIMAL,
				java.util.Set.of(), 0.1, 20.0));
		assertTrue(ProtectionPolicy.canTarget(self, tamedZombie, targetRef, player, normal));
		assertFalse(ProtectionPolicy.canTarget(self, tamedZombie, ownerRef, player, normal));
		assertTrue(ProtectionPolicy.wouldFleeOwner(tamedZombie, ownerRef));
		assertFalse(ProtectionPolicy.canTarget(self, zombie, targetRef, player, peaceful));
		assertFalse(ProtectionPolicy.canTarget(self, boss, targetRef, player, normal));
		EntityRef deadTarget = new EntityRef(UUID.randomUUID(), EntityKind.PLAYER);
		ResolvedProfile deadPlayer = ProtectionPolicy.resolve(player.base(), false, null, false, false, false,
				false, false);
		assertFalse(ProtectionPolicy.canTarget(self, zombie, deadTarget, deadPlayer, normal));
		ResolvedProfile wildCow = ProtectionPolicy.wild(registry.resolve("minecraft:cow"));
		ResolvedProfile tamedCow = ProtectionPolicy.tame(registry.resolve("minecraft:cow"), owner);
		assertFalse(ProtectionPolicy.canTarget(self, wildCow, targetRef, tamedCow, normal));

		// Farm safety: monsters naturally target only players, villagers, and iron golems.
		ResolvedProfile cowTarget = ProtectionPolicy.wild(registry.resolve("minecraft:cow"));
		ResolvedProfile skeletonTarget = ProtectionPolicy.wild(registry.resolve("minecraft:skeleton"));
		ResolvedProfile unknownTarget = ProtectionPolicy.wild(registry.resolve("unknown:mob"));
		ResolvedProfile villagerTarget = ProtectionPolicy.wild(registry.resolve("minecraft:villager"));
		ResolvedProfile golemTarget = ProtectionPolicy.wild(registry.resolve("minecraft:iron_golem"));
		assertFalse(ProtectionPolicy.canTarget(self, zombie, targetRef, cowTarget, normal));
		assertFalse(ProtectionPolicy.canTarget(self, zombie, targetRef, skeletonTarget, normal));
		assertFalse(ProtectionPolicy.canTarget(self, zombie, targetRef, unknownTarget, normal));
		assertFalse(ProtectionPolicy.canTarget(self, zombie, targetRef, unknownTarget, normal, true));
		assertTrue(ProtectionPolicy.canTarget(self, zombie, targetRef, villagerTarget, normal));
		assertTrue(ProtectionPolicy.canTarget(self, zombie, targetRef, golemTarget, normal));
		assertTrue(ProtectionPolicy.canTarget(self, zombie, targetRef, skeletonTarget, normal, true));
		assertFalse(ProtectionPolicy.canTarget(self, neutralZombie, targetRef, player, normal));
		assertTrue(ProtectionPolicy.canTarget(self, neutralZombie, targetRef, player, normal, true));
		assertTrue(ProtectionPolicy.isUnknownFallback(unknownTarget));
		assertFalse(ProtectionPolicy.isUnknownFallback(player));
		assertTrue(ProtectionPolicy.canProtectYoung(ProtectionPolicy.wild(registry.resolve("minecraft:cow"))));
		assertFalse(ProtectionPolicy.canProtectYoung(ProtectionPolicy.wild(registry.resolve("minecraft:iron_golem"))));
	}

	@Test
	void profileResolverBuildsConvenienceProfiles() {
		ProfileResolver resolver = ProfileResolver.vanillaDefaults();
		assertEquals("minecraft:zombie", resolver.profile("minecraft:zombie").id());
		assertEquals(MobCategory.ANIMAL, resolver.profile("unknown:mob").category());
		assertFalse(resolver.wild("unknown:mob").has(MobCapability.MELEE));
		assertTrue(resolver.baby("minecraft:cow").baby());
		assertTrue(resolver.neutral("minecraft:spider").neutral());
		assertTrue(resolver.tame("minecraft:wolf", owner).tamed());
		assertEquals(owner, resolver.tame("minecraft:wolf", owner).ownerId());
		assertEquals("minecraft:wolf", resolver.registry().resolve("minecraft:wolf").id());
	}
}
