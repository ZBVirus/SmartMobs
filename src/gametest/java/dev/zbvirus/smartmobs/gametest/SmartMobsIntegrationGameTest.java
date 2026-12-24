package dev.zbvirus.smartmobs.gametest;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuntimeStats;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.pack.PackAlphaPolicy;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import dev.zbvirus.smartmobs.mc.entity.EntityAdapter;
import dev.zbvirus.smartmobs.mc.entity.SpawnReasonAccess;
import dev.zbvirus.smartmobs.mc.goals.VanillaGoalGuard;
import dev.zbvirus.smartmobs.mc.leader.McLeaderDetector;
import dev.zbvirus.smartmobs.runtime.LevelRuntime;
import dev.zbvirus.smartmobs.runtime.MobBrain;
import dev.zbvirus.smartmobs.runtime.SmartMobsRuntime;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;

/**
 * Deterministic integration GameTests for the Smart Mobs runtime wiring.
 */
public final class SmartMobsIntegrationGameTest {
	private static final int ARENA_FLOOR_Y = 0;
	private static final int ARENA_MOB_Y = 1;

	private static void prepareArena(GameTestHelper helper, boolean roof) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(x, ARENA_FLOOR_Y, z, Blocks.STONE);
				if (roof) {
					helper.setBlock(x, 4, z, Blocks.STONE);
				}
			}
		}
	}

	private static LevelRuntime requireLevelRuntime(GameTestHelper helper) {
		SmartMobsRuntime runtime = SmartMobsRuntime.get();
		helper.assertTrue(runtime.isActive(), "SmartMobs runtime must be active on the GameTest server");
		LevelRuntime levelRuntime = runtime.levelRuntimeIfPresent(helper.getLevel());
		helper.assertTrue(levelRuntime != null, "LevelRuntime must exist for the GameTest level");
		return levelRuntime;
	}

	@GameTest(maxTicks = 200)
	public void vanillaLeaderZombieIsDetectedAndAttributesPreserved(GameTestHelper helper) {
		prepareArena(helper, true);
		Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(3, ARENA_MOB_Y, 3));
		zombie.setNoAi(true);
		zombie.setPermanentlyInvulnerable(true);

		AttributeInstance maxHealth = zombie.getAttribute(Attributes.MAX_HEALTH);
		AttributeInstance reinforcements = zombie.getAttribute(Attributes.SPAWN_REINFORCEMENTS_CHANCE);
		helper.assertFalse(maxHealth == null || reinforcements == null,
				"Zombie must expose MAX_HEALTH and SPAWN_REINFORCEMENTS_CHANCE attributes");
		maxHealth.addOrReplacePermanentModifier(new AttributeModifier(
				McLeaderDetector.LEADER_ZOMBIE_BONUS_ID, 1.5, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		reinforcements.addOrReplacePermanentModifier(new AttributeModifier(
				McLeaderDetector.LEADER_ZOMBIE_BONUS_ID, 0.6, AttributeModifier.Operation.ADD_VALUE));
		zombie.setHealth(zombie.getMaxHealth());
		zombie.setCanBreakDoors(true);

		float expectedMaxHealth = zombie.getMaxHealth();
		float expectedHealth = zombie.getHealth();
		boolean expectedDoorBreaking = zombie.canBreakDoors();
		double expectedHealthBonus = maxHealth.getModifier(McLeaderDetector.LEADER_ZOMBIE_BONUS_ID) == null
				? Double.NaN : maxHealth.getModifier(McLeaderDetector.LEADER_ZOMBIE_BONUS_ID).amount();
		ResolvedProfile profile = EntityAdapter.profileOf(zombie);
		EntityRef ref = EntityAdapter.refOf(zombie);
		helper.assertTrue(McLeaderDetector.hasLeaderModifier(zombie),
				"Vanilla leader_zombie_bonus modifier must be detected");

		helper.startSequence()
				.thenWaitUntil(() -> {
					LevelRuntime lr = requireLevelRuntime(helper);
					MobBrain brain = lr.brain(zombie.getUUID());
					helper.assertTrue(brain != null && brain.lastDecisionTick() > 0,
							"Zombie should be tracked and make a runtime decision");
				})
				.thenExecute(() -> {
					LevelRuntime lr = requireLevelRuntime(helper);
					helper.assertTrue(lr.leaderSystem().detector().isLeader(ref, profile),
							"Runtime leader detector must recognize the vanilla leader modifier");
					AttributeInstance mh = zombie.getAttribute(Attributes.MAX_HEALTH);
					AttributeInstance rf = zombie.getAttribute(Attributes.SPAWN_REINFORCEMENTS_CHANCE);
					helper.assertTrue(mh != null && mh.hasModifier(McLeaderDetector.LEADER_ZOMBIE_BONUS_ID),
							"Mod must not strip the vanilla leader health modifier");
					helper.assertTrue(rf != null && rf.hasModifier(McLeaderDetector.LEADER_ZOMBIE_BONUS_ID),
							"Mod must not strip the vanilla leader reinforcement modifier");
					helper.assertTrue(mh.getModifier(McLeaderDetector.LEADER_ZOMBIE_BONUS_ID) != null
							&& mh.getModifier(McLeaderDetector.LEADER_ZOMBIE_BONUS_ID).amount() == expectedHealthBonus,
							"Mod must not alter the vanilla leader modifier amount");
					helper.assertTrue(Math.abs(zombie.getMaxHealth() - expectedMaxHealth) < 1.0e-4f,
							"Mod must not modify vanilla leader max health");
					helper.assertTrue(Math.abs(zombie.getHealth() - expectedHealth) < 1.0e-4f,
							"Mod must not modify vanilla leader health");
					helper.assertTrue(zombie.canBreakDoors() == expectedDoorBreaking,
							"Mod must not modify vanilla leader door-breaking behavior");
				})
				.thenSucceed();
	}

	@GameTest(maxTicks = 200)
	public void runtimeTracksAndCleansUpSmartMobs(GameTestHelper helper) {
		prepareArena(helper, true);
		LevelRuntime lr = requireLevelRuntime(helper);
		int baselineTracked = lr.trackedEntities();

		Zombie zombieA = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, ARENA_MOB_Y, 1));
		Zombie zombieB = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(3, ARENA_MOB_Y, 1));
		Zombie zombieC = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(5, ARENA_MOB_Y, 1));
		Zombie zombieD = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, ARENA_MOB_Y, 3));
		for (Zombie zombie : new Zombie[] {zombieA, zombieB, zombieC, zombieD}) {
			zombie.setNoAi(true);
		}

		int[] trackedAfterSpawn = new int[1];
		helper.startSequence()
				.thenWaitUntil(() -> {
					LevelRuntime current = requireLevelRuntime(helper);
					for (Zombie zombie : new Zombie[] {zombieA, zombieB, zombieC, zombieD}) {
						helper.assertTrue(current.brain(zombie.getUUID()) != null,
								"Spawned smart zombie must have a brain");
					}
				})
				.thenExecute(() -> {
					LevelRuntime current = requireLevelRuntime(helper);
					trackedAfterSpawn[0] = current.trackedEntities();
					helper.assertTrue(trackedAfterSpawn[0] >= baselineTracked + 4,
							"Runtime must track the spawned smart mobs");
					helper.assertTrue(trackedAfterSpawn[0] <= 4096,
							"Tracked brains must stay within the runtime cap");
					RuntimeStats stats = SmartMobsRuntime.get().stats();
					helper.assertTrue(stats.trackedEntities() >= 4,
							"Runtime stats must report tracked entities");
					helper.assertTrue(stats.pendingDecisions() <= stats.trackedEntities(),
							"Pending work must never exceed tracked brains");
					helper.assertTrue(stats.cachedPaths() <= stats.trackedEntities(),
							"Cached paths must be bounded by tracked brains");
					helper.kill(zombieA);
					helper.kill(zombieB);
					helper.discard(zombieC);
					helper.discard(zombieD);
				})
				.thenWaitUntil(() -> {
					LevelRuntime current = requireLevelRuntime(helper);
					for (Zombie zombie : new Zombie[] {zombieA, zombieB, zombieC, zombieD}) {
						helper.assertTrue(current.brain(zombie.getUUID()) == null,
								"Removed or killed mob brain must be cleaned up");
						EntityRef ref = EntityAdapter.refOf(zombie);
						helper.assertTrue(SmartMobsRuntime.get().inspect(ref).isEmpty(),
								"Inspection must not retain removed mobs");
					}
				})
				.thenExecute(() -> {
					LevelRuntime current = requireLevelRuntime(helper);
					helper.assertTrue(current.trackedEntities() < trackedAfterSpawn[0],
							"Runtime tracked count must decrease after cleanup");
					helper.assertTrue(SmartMobsRuntime.get().stats().trackedEntities() <= trackedAfterSpawn[0],
							"Runtime stats must reflect cleanup");
				})
				.thenSucceed();
	}

	@SuppressWarnings("removal")
	@GameTest(maxTicks = 200)
	public void tamedPetProfileAndProtections(GameTestHelper helper) {
		prepareArena(helper, true);
		Wolf wolf = helper.spawn(EntityTypes.WOLF, new BlockPos(3, ARENA_MOB_Y, 3));
		wolf.setNoAi(true);
		ServerPlayer owner = helper.makeMockServerPlayerInLevel();
		wolf.setTame(true, true);
		wolf.setOwner(owner);

		ResolvedProfile profile = EntityAdapter.profileOf(wolf);
		EntityRef wolfRef = EntityAdapter.refOf(wolf);
		EntityRef ownerRef = EntityAdapter.refOf(owner);
		ResolvedProfile ownerProfile = EntityAdapter.profileOf(owner);
		helper.assertTrue(profile.tamed(), "Tamed wolf must resolve as tamed");
		helper.assertTrue(owner.getUUID().equals(profile.ownerId()),
				"Tamed wolf must resolve its owner UUID");
		helper.assertFalse(EntityAdapter.isSmartCapable(profile),
				"Tamed pets must not be smart-capable");
		helper.assertFalse(ProtectionPolicy.isWildAnimal(profile),
				"Tamed pets must be excluded from wild animal rules");
		helper.assertFalse(PackAlphaPolicy.isWildPackHunter(profile),
				"Tamed pets must be excluded from wild pack rules");
		helper.assertTrue(ProtectionPolicy.isOwner(profile, ownerRef),
				"Owner reference must resolve via ProtectionPolicy");
		helper.assertFalse(ProtectionPolicy.fearBehaviorsAllowed(profile, requireLevelRuntime(helper).rules()),
				"Tamed pets must not run fear behaviors");
		helper.assertFalse(ProtectionPolicy.canTarget(wolfRef, profile, ownerRef, ownerProfile,
				requireLevelRuntime(helper).rules()),
				"Tamed pets must never target their owner");

		helper.startSequence()
				.thenWaitUntil(() -> {
					LevelRuntime lr = requireLevelRuntime(helper);
					helper.assertTrue(lr.brain(wolf.getUUID()) == null,
							"Tamed pet brain must be removed once the runtime observes it");
					helper.assertTrue(SmartMobsRuntime.get().inspect(wolfRef).isEmpty(),
							"Tamed pet must not remain inspected as a smart mob");
				})
				.thenSucceed();
	}

	@GameTest(maxTicks = 120)
	public void spawnerSpawnedMobYieldsSmartGoalGuard(GameTestHelper helper) {
		prepareArena(helper, true);
		Zombie spawnerZombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(3, ARENA_MOB_Y, 3),
				EntitySpawnReason.SPAWNER);
		spawnerZombie.setNoAi(true);
		helper.assertTrue(spawnerZombie instanceof SpawnReasonAccess access
				&& access.smartmobs$isSpawnerSpawned(),
				"Spawner-spawned mobs must be identified via the spawn-reason mixin");
		helper.assertTrue(VanillaGoalGuard.computeProtected(spawnerZombie,
				EntityAdapter.profileOf(spawnerZombie)),
				"Spawner-spawned mobs must yield SmartMobGoal and RangedPositionGoal");
		helper.succeed();
	}

	@GameTest(maxTicks = 120)
	public void spawnerMarkerPersistsAcrossSaveLoad(GameTestHelper helper) {
		prepareArena(helper, true);
		Zombie spawnerZombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(2, ARENA_MOB_Y, 2),
				EntitySpawnReason.SPAWNER);
		spawnerZombie.setNoAi(true);
		Zombie loadedZombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(5, ARENA_MOB_Y, 2),
				EntitySpawnReason.NATURAL);
		loadedZombie.setNoAi(true);
		helper.assertTrue(spawnerZombie instanceof SpawnReasonAccess sourceAccess
				&& sourceAccess.smartmobs$isSpawnerSpawned(), "Spawner marker must be set initially");
		helper.assertTrue(loadedZombie instanceof SpawnReasonAccess targetAccess
				&& !targetAccess.smartmobs$isSpawnerSpawned(),
				"Non-spawner mob must not carry the spawner marker");

		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING,
				helper.getLevel().registryAccess());
		spawnerZombie.saveWithoutId(output);
		CompoundTag tag = output.buildResult();
		ValueInput input = TagValueInput.create(ProblemReporter.DISCARDING,
				helper.getLevel().registryAccess(), tag);
		loadedZombie.load(input);
		helper.assertTrue(loadedZombie instanceof SpawnReasonAccess loadedAccess
				&& loadedAccess.smartmobs$isSpawnerSpawned(),
				"Spawner marker must survive entity NBT save/load");
		helper.assertTrue(VanillaGoalGuard.computeProtected(loadedZombie,
				EntityAdapter.profileOf(loadedZombie)),
				"Reloaded spawner-spawned mob must still yield smart behavior");
		helper.succeed();
	}

	@GameTest(maxTicks = 120)
	public void runtimeRulesTrackMobGriefingLive(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		LevelRuntime lr = requireLevelRuntime(helper);
		boolean original = Boolean.TRUE.equals(level.getGameRules().get(GameRules.MOB_GRIEFING));
		level.getGameRules().set(GameRules.MOB_GRIEFING, false, level.getServer());
		helper.startSequence()
				.thenWaitUntil(() -> helper.assertFalse(lr.rules().mobGriefing(),
						"Runtime rules must observe mobGriefing=false"))
				.thenExecute(() -> level.getGameRules().set(GameRules.MOB_GRIEFING, true, level.getServer()))
				.thenWaitUntil(() -> helper.assertTrue(lr.rules().mobGriefing(),
						"Runtime rules must observe mobGriefing=true"))
				.thenExecute(() -> level.getGameRules().set(GameRules.MOB_GRIEFING, original, level.getServer()))
				.thenSucceed();
	}

	@GameTest(maxTicks = 120)
	public void tombstoneClearsWhenUuidResolvesToLiveSameLevelEntity(GameTestHelper helper) {
		prepareArena(helper, true);
		Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(3, ARENA_MOB_Y, 3));
		zombie.setNoAi(true);
		LevelRuntime lr = requireLevelRuntime(helper);
		EntityRef ref = EntityAdapter.refOf(zombie);
		helper.startSequence()
				.thenWaitUntil(() -> helper.assertTrue(lr.findEntity(zombie.getUUID()) == zombie,
						"Live spawned zombie must be resolvable by the runtime"))
				.thenExecute(() -> {
					long now = lr.gameTime();
					lr.leaderSystem().markDead(ref, now);
					helper.assertFalse(lr.leaderSystem().isRecentlyDead(ref.id(), now),
							"A live same-level entity reusing the UUID must clear the tombstone");
				})
				.thenSucceed();
	}
}
