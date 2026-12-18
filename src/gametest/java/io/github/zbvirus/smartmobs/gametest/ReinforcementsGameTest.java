package io.github.zbvirus.smartmobs.gametest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.memory.MemoryStore;
import io.github.zbvirus.smartmobs.reinforcements.LeaderManager;

/**
 * Reinforcements and leaders on a real server. Every test sets its own clock and level and
 * has its own test environment (each environment is a batch and batches share the clock and
 * the config). Every test puts the reinforcement chances at 1 and the leader chance at 0 so
 * the alert is deterministic; leaders are made explicitly with the vanilla
 * {@code leader_zombie_bonus} modifier. The monsters are spawned without AI so vanilla goals
 * do not set a target behind the mechanic's back.
 */
public class ReinforcementsGameTest extends IsolatedGameTest {
	private static final String WITH_LEADER = "smartmobs-gametest:reinforcements_with_leader";
	private static final String NO_LEADER = "smartmobs-gametest:reinforcements_no_leader";
	private static final String LEVEL_ONE = "smartmobs-gametest:reinforcements_level_one";
	private static final String LEADER_LOAD = "smartmobs-gametest:reinforcements_leader_load";
	private static final String ANIMAL = "smartmobs-gametest:reinforcements_animal";
	private static final String DAY_8 = "smartmobs-gametest:reinforcements_day_8";
	private static final String DAY_24 = "smartmobs-gametest:reinforcements_day_24";
	private static final String DAY_24_NO_LEADER = "smartmobs-gametest:reinforcements_day_24_no_leader";
	private static final String DAY_24_PIGLIN = "smartmobs-gametest:reinforcements_day_24_piglin";
	private static final String MONSTER_ALERT = "smartmobs-gametest:reinforcements_monster_alert";
	private static final long NOON_OF_DAY = 6000;
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final long MIDNIGHT_OF_DAY_8 = 8 * MobDifficulty.TICKS_PER_DAY + MIDNIGHT_OF_DAY;
	private static final long MIDNIGHT_OF_DAY_24 = 24 * MobDifficulty.TICKS_PER_DAY + MIDNIGHT_OF_DAY;

	private static final BlockPos VICTIM_POS = new BlockPos(3, 0, 3);
	private static final BlockPos SECOND_POS = new BlockPos(4, 0, 3);
	private static final BlockPos LEADER_POS = new BlockPos(3, 0, 5);

	@GameTest(environment = LEADER_LOAD, skyAccess = true, maxTicks = 1800)
	public void leaderIsAZombieWithTheLeaderBonusModifierAndANameIsNot(GameTestHelper context) throws IOException {
		withOverrideConfig(context, done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob leader = spawnLeader(context, LEADER_POS);
			Mob named = spawnNamedZombie(context, SECOND_POS);

			context.assertTrue(LeaderManager.isLeader(leader),
					"A zombie with the leader_zombie_bonus modifier should be a leader");
			context.assertFalse(LeaderManager.isLeader(named),
					"A zombie whose custom name is Zombie should not be a leader");
			done.run();
			context.succeed();
		});
	}

	@GameTest(environment = NO_LEADER, skyAccess = true, maxTicks = 1800)
	public void skeletonHitWithoutALeaderAlertsUpToTheNoLeaderCap(GameTestHelper context) throws IOException {
		withOverrideConfig(context, done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob victim = context.spawnWithNoFreeWill(EntityTypes.SKELETON, VICTIM_POS);
			List<Mob> skeletons = new ArrayList<>();
			skeletons.add(victim);
			skeletons.add(context.spawnWithNoFreeWill(EntityTypes.SKELETON, SECOND_POS));
			skeletons.add(context.spawnWithNoFreeWill(EntityTypes.SKELETON, new BlockPos(5, 0, 3)));
			skeletons.add(context.spawnWithNoFreeWill(EntityTypes.SKELETON, new BlockPos(3, 0, 4)));
			context.assertTrue(MobDifficulty.level(victim) == 2, "Midnight should be level 2");
			Player player = spawnPlayer(context, victim, 0, -2);

			context.assertTrue(hit(context, victim, player), "The hit should land");
			int alerted = countTargeting(skeletons, victim, player);
			context.assertTrue(alerted == 2, "Without a leader the no-leader cap of 2 skeletons should be alerted, not " + alerted);
			done.run();
			context.succeed();
		});
	}

	@GameTest(environment = WITH_LEADER, skyAccess = true, maxTicks = 1800)
	public void skeletonHitWithALeaderAlertsUpToTheWithLeaderCap(GameTestHelper context) throws IOException {
		withOverrideConfig(context, done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			spawnLeader(context, new BlockPos(6, 0, 3));
			Mob victim = context.spawnWithNoFreeWill(EntityTypes.SKELETON, VICTIM_POS);
			List<Mob> skeletons = new ArrayList<>();
			skeletons.add(victim);
			int[][] offsets = {{1, 0}, {2, 0}, {0, 1}, {1, 1}, {2, 1}, {0, 2}, {1, 2}, {2, 2}};
			for (int[] offset : offsets) {
				BlockPos pos = new BlockPos(3 + offset[0], 0, 3 + offset[1]);
				skeletons.add(context.spawnWithNoFreeWill(EntityTypes.SKELETON, pos));
			}
			context.assertTrue(MobDifficulty.level(victim) == 2, "Midnight should be level 2");
			Player player = spawnPlayer(context, victim, 0, -2);

			context.assertTrue(hit(context, victim, player), "The hit should land");
			int alerted = countTargeting(skeletons, victim, player);
			context.assertTrue(alerted == 6, "With a leader zombie nearby the cap of 6 skeletons should be alerted, not "
					+ alerted);
			done.run();
			context.succeed();
		});
	}

	@GameTest(environment = DAY_24, skyAccess = true, maxTicks = 1800)
	public void mixedGroupWithALeaderAtStageThreeAlertsAnotherType(GameTestHelper context) throws IOException {
		withOverrideConfig(context, done -> {
			setClock(context, MIDNIGHT_OF_DAY_24);
			spawnLeader(context, LEADER_POS);
			Mob victim = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, VICTIM_POS);
			Mob skeleton = context.spawnWithNoFreeWill(EntityTypes.SKELETON, SECOND_POS);
			context.assertTrue(MobDifficulty.worldStage(context.getLevel()) == 3, "Day 24 should be world stage 3");
			Player player = spawnPlayer(context, victim, 0, -2);

			context.assertTrue(hit(context, victim, player), "The hit should land");
			context.assertTrue(skeleton.getTarget() == player,
					"At stage 3 with a leader, a zombie hit by the player should alert a nearby skeleton");
			done.run();
			context.succeed();
		});
	}

	@GameTest(environment = MONSTER_ALERT, skyAccess = true, maxTicks = 1800)
	public void monsterHitNearALeaderAtStageThreeAlertsTheZombieNotTheCows(GameTestHelper context) throws IOException {
		withOverrideConfig(context, done -> {
			setClock(context, MIDNIGHT_OF_DAY_24);
			spawnLeader(context, LEADER_POS);
			Mob victim = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, VICTIM_POS);
			Mob responder = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, SECOND_POS);
			List<Mob> cows = new ArrayList<>();
			int[][] offsets = {{1, -1}, {1, 1}, {1, 2}, {2, -1}, {2, 1}, {2, 2}};
			for (int[] offset : offsets) {
				cows.add(context.spawnWithNoFreeWill(EntityTypes.COW,
						new BlockPos(3 + offset[0], 0, 3 + offset[1])));
			}
			context.assertTrue(MobDifficulty.worldStage(context.getLevel()) == 3, "Day 24 should be world stage 3");
			Player player = spawnPlayer(context, victim, 0, -2);

			context.assertTrue(hit(context, victim, player), "The hit should land");
			context.assertTrue(responder.getTarget() == player,
					"The same-type zombie should be alerted by the hit near the leader");
			long now = context.getLevel().getServer().overworld().getGameTime();
			for (Mob cow : cows) {
				context.assertTrue(cow.getTarget() == null,
						"A monster alert must not give a nearby cow the player as a target");
				context.assertTrue(MemoryStore.memory(cow).attacker(now, 45L * 20L) == null,
						"A monster alert must not alert or remember the attacker on a nearby cow");
			}
			done.run();
			context.succeed();
		});
	}

	@GameTest(environment = DAY_8, skyAccess = true, maxTicks = 1800)
	public void mixedGroupBeforeStageThreeDoesNotAlertAnotherType(GameTestHelper context) throws IOException {
		withOverrideConfig(context, done -> {
			setClock(context, MIDNIGHT_OF_DAY_8);
			spawnLeader(context, LEADER_POS);
			Mob victim = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, VICTIM_POS);
			Mob skeleton = context.spawnWithNoFreeWill(EntityTypes.SKELETON, SECOND_POS);
			context.assertTrue(MobDifficulty.worldStage(context.getLevel()) == 2, "Day 8 should be world stage 2");
			Player player = spawnPlayer(context, victim, 0, -2);

			context.assertTrue(hit(context, victim, player), "The hit should land");
			context.assertTrue(skeleton.getTarget() == null,
					"Before stage 3 a leader must not alert a skeleton for a hit zombie");
			context.assertTrue(MemoryStore.memory(skeleton).attacker(context.getLevel().getGameTime(), 45L * 20L) == null,
					"Before stage 3 a skeleton must not remember the attacker");
			done.run();
			context.succeed();
		});
	}

	@GameTest(environment = DAY_24_NO_LEADER, skyAccess = true, maxTicks = 1800)
	public void mixedGroupWithoutALeaderAtStageThreeDoesNotAlertAnotherType(GameTestHelper context) throws IOException {
		withOverrideConfig(context, done -> {
			setClock(context, MIDNIGHT_OF_DAY_24);
			Mob victim = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, VICTIM_POS);
			Mob skeleton = context.spawnWithNoFreeWill(EntityTypes.SKELETON, SECOND_POS);
			context.assertTrue(MobDifficulty.worldStage(context.getLevel()) == 3, "Day 24 should be world stage 3");
			Player player = spawnPlayer(context, victim, 0, -2);

			context.assertTrue(hit(context, victim, player), "The hit should land");
			context.assertTrue(skeleton.getTarget() == null,
					"Without a leader at stage 3 a zombie hit must not alert a skeleton");
			context.assertTrue(MemoryStore.memory(skeleton).attacker(context.getLevel().getGameTime(), 45L * 20L) == null,
					"Without a leader at stage 3 a skeleton must not remember the attacker");
			done.run();
			context.succeed();
		});
	}

	@GameTest(environment = DAY_24_PIGLIN, skyAccess = true, maxTicks = 1800)
	public void zombifiedPiglinIsNeverAlerted(GameTestHelper context) throws IOException {
		withOverrideConfig(context, done -> {
			setClock(context, MIDNIGHT_OF_DAY_24);
			spawnLeader(context, LEADER_POS);
			Mob victim = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, VICTIM_POS);
			Mob piglin = context.spawnWithNoFreeWill(EntityTypes.ZOMBIFIED_PIGLIN, SECOND_POS);
			Player player = spawnPlayer(context, victim, 0, -2);

			context.assertTrue(hit(context, victim, player), "The hit should land");
			context.assertTrue(piglin.getTarget() == null, "A zombified piglin must never be alerted");
			context.assertTrue(MemoryStore.memory(piglin).attacker(context.getLevel().getGameTime(), 45L * 20L) == null,
					"A zombified piglin must not remember the attacker");
			done.run();
			context.succeed();
		});
	}

	@GameTest(environment = LEVEL_ONE, skyAccess = true, maxTicks = 1800)
	public void nothingIsAlertedAtLevelOne(GameTestHelper context) throws IOException {
		withOverrideConfig(context, done -> {
			setClock(context, NOON_OF_DAY);
			spawnLeader(context, LEADER_POS);
			Mob victim = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, VICTIM_POS);
			Mob second = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, SECOND_POS);
			context.assertTrue(MobDifficulty.level(victim) == 1, "Noon of the first day should be level 1");
			Player player = spawnPlayer(context, victim, 0, -2);

			context.assertTrue(hit(context, victim, player), "The hit should land");
			context.assertTrue(second.getTarget() == null, "At level 1 no monster is alerted, even with a leader");
			context.assertTrue(MemoryStore.memory(second).attacker(context.getLevel().getGameTime(), 45L * 20L) == null,
					"At level 1 no monster is remembered either");
			done.run();
			context.succeed();
		});
	}

	@GameTest(environment = ANIMAL, skyAccess = true, maxTicks = 1800)
	public void animalHitByPlayerAlertsNearbyAnimalThatRemembersAndFlees(GameTestHelper context) {
		withOverrideConfig(context, done -> {
			setClock(context, NOON_OF_DAY);
			Mob first = context.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(4, 0, 4));
			Mob second = context.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(4, 0, 6));
			context.assertTrue(MobDifficulty.level(first) == 1, "Noon of the first day should be level 1");
			Player player = spawnPlayer(context, first, 0, -2);

			context.assertTrue(hit(context, first, player), "The hit should land");
			UUID attacker = MemoryStore.memory(second).attacker(context.getLevel().getGameTime(), 200);
			context.assertTrue(player.getUUID().equals(attacker),
					"The nearby cow of the same type should remember the player who hit its herd-mate");
			double startZ = second.getZ();
			done.run();

			waitFor(context, "the alerted cow to flee from the player", () -> second.getZ() > startZ + 1.0, 200,
					() -> context.succeed());
		});
	}

	private static int countTargeting(List<Mob> mobs, Mob victim, Player player) {
		int count = 0;
		for (Mob mob : mobs) {
			if (mob != victim && mob.getTarget() == player) {
				count++;
			}
		}
		return count;
	}

	private interface Scenario {
		void run(Runnable done) throws Exception;
	}

	private static void withOverrideConfig(GameTestHelper context, Scenario scenario) {
		ConfigTestLock.acquire(context, () -> {
			String[] originalRef = new String[1];
			AtomicBoolean restored = new AtomicBoolean();
			Runnable done = () -> {
				if (restored.compareAndSet(false, true)) {
					try {
						restoreConfig(context, originalRef[0]);
					} finally {
						ConfigTestLock.release();
					}
				}
			};
			try {
				originalRef[0] = overrideConfig(context);
				scenario.run(done);
			} catch (Throwable e) {
				try {
					if (originalRef[0] != null && !restored.get()) {
						restoreConfig(context, originalRef[0]);
					}
				} catch (RuntimeException ignored) {
				} finally {
					ConfigTestLock.release();
				}
				if (e instanceof RuntimeException runtime) {
					throw runtime;
				}
				if (e instanceof Error error) {
					throw error;
				}
				throw new RuntimeException(e);
			}
		});
	}

	/** Sets the chances for a deterministic alert and returns the original config text. */
	private static String overrideConfig(GameTestHelper context) throws IOException {
		Path file = ConfigLoader.configPath(FabricLoader.getInstance().getConfigDir());
		String original = Files.readString(file, StandardCharsets.UTF_8);
		JsonObject root = JsonParser.parseString(original).getAsJsonObject();
		JsonObject reinforcements = root.getAsJsonObject("reinforcements");
		reinforcements.addProperty("reinforcementChance", 1.0);
		reinforcements.addProperty("reinforcementChanceHigh", 1.0);
		reinforcements.addProperty("reinforcementChanceNoLeader", 1.0);
		reinforcements.addProperty("leaderChance", 0.0);
		Files.writeString(file, root.toString(), StandardCharsets.UTF_8);
		reloadConfig(context);
		return original;
	}

	private static void restoreConfig(GameTestHelper context, String original) {
		try {
			Path file = ConfigLoader.configPath(FabricLoader.getInstance().getConfigDir());
			Files.writeString(file, original, StandardCharsets.UTF_8);
			reloadConfig(context);
		} catch (IOException e) {
			throw new IllegalStateException("The config file could not be restored", e);
		}
	}

	private static void reloadConfig(GameTestHelper context) {
		MinecraftServer server = context.getLevel().getServer();
		List<String> feedback = new ArrayList<>();
		CommandSourceStack source = server.createCommandSourceStack().withSource(new CommandSource() {
			@Override
			public void sendSystemMessage(Component message) {
				feedback.add(message.getString());
			}

			@Override
			public boolean acceptsSuccess() {
				return true;
			}

			@Override
			public boolean acceptsFailure() {
				return true;
			}

			@Override
			public boolean shouldInformAdmins() {
				return false;
			}
		});

		server.getCommands().performPrefixedCommand(source, "smartmobs reload");
		context.assertTrue(feedback.stream().anyMatch(message -> message.equals("Smart Mobs config reloaded: 0 corrections")),
				"The reload did not read a valid file. Feedback: " + feedback);
	}

	private static Mob spawnLeader(GameTestHelper context, BlockPos pos) {
		ServerLevel level = context.getLevel();
		Zombie leader = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.COMMAND);
		context.assertTrue(leader != null, "The leader should be created");
		leader.getAttribute(Attributes.SPAWN_REINFORCEMENTS_CHANCE)
				.addOrReplacePermanentModifier(new AttributeModifier(LeaderManager.LEADER_ZOMBIE_BONUS_ID, 0.75,
						AttributeModifier.Operation.ADD_VALUE));
		Vec3 absolute = context.absoluteVec(Vec3.atBottomCenterOf(pos));
		leader.snapTo(absolute.x, absolute.y, absolute.z, 0.0F, 0.0F);
		leader.setNoAi(true);
		context.assertTrue(level.addFreshEntity(leader), "The leader should be added to the world");
		return leader;
	}

	private static Mob spawnNamedZombie(GameTestHelper context, BlockPos pos) {
		ServerLevel level = context.getLevel();
		Zombie zombie = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.COMMAND);
		context.assertTrue(zombie != null, "The named zombie should be created");
		Vec3 absolute = context.absoluteVec(Vec3.atBottomCenterOf(pos));
		zombie.snapTo(absolute.x, absolute.y, absolute.z, 0.0F, 0.0F);
		zombie.setNoAi(true);
		zombie.setCustomName(Component.literal(zombie.getType().getDescription().getString()));
		zombie.setCustomNameVisible(true);
		context.assertTrue(level.addFreshEntity(zombie), "The named zombie should be added to the world");
		return zombie;
	}

	private static boolean hit(GameTestHelper context, Mob mob, Player player) {
		return mob.hurtServer(context.getLevel(), context.getLevel().damageSources().playerAttack(player), 1.0F);
	}

	private static Player spawnPlayer(GameTestHelper context, Mob near, double dx, double dz) {
		ServerLevel level = context.getLevel();
		MinecraftServer server = level.getServer();
		GameProfile profile = new GameProfile(UUID.randomUUID(), "reinforcements-test-player");
		ClientInformation information = ClientInformation.createDefault();
		ServerPlayer player = new TestPlayer(server, level, profile, information, GameType.SURVIVAL);
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		server.getPlayerList().placeNewPlayer(connection, player, CommonListenerCookie.createInitial(profile, false));
		GameType.SURVIVAL.updatePlayerAbilities(player.getAbilities());
		player.onUpdateAbilities();
		player.teleportTo(near.getX() + dx, near.getY(), near.getZ() + dz);
		return player;
	}

	private static final class TestPlayer extends ServerPlayer {
		private final GameType mode;

		TestPlayer(MinecraftServer server, ServerLevel level, GameProfile profile, ClientInformation information,
				GameType mode) {
			super(server, level, profile, information);
			this.mode = mode;
		}

		@Override
		public GameType gameMode() {
			return mode;
		}

		@Override
		public boolean isClientAuthoritative() {
			return false;
		}
	}

	private static void setClock(GameTestHelper context, long clockTicks) {
		ServerLevel level = context.getLevel();
		level.getServer().clockManager().setTotalTicks(level.registryAccess().getOrThrow(WorldClocks.OVERWORLD), clockTicks);
		level.environmentAttributes().invalidateTickCache();
		level.updateSkyBrightness();
		context.assertTrue(level.getOverworldClockTime() == clockTicks, "The clock should be at " + clockTicks + ", not "
				+ level.getOverworldClockTime());
	}

	private static void waitFor(GameTestHelper context, String what, Supplier<Boolean> condition, int maxTicks, Runnable then) {
		context.runAfterDelay(1, () -> {
			if (condition.get()) {
				then.run();
			} else if (maxTicks <= 1) {
				context.assertTrue(false, "The game did not settle in time: waited for " + what);
			} else {
				waitFor(context, what, condition, maxTicks - 1, then);
			}
		});
	}
}
