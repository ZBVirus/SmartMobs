package io.github.zbvirus.smartmobs.gametest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.memory.MemoryStore;
import io.github.zbvirus.smartmobs.reinforcements.LeaderManager;

/**
 * Reinforcements and leaders on a real server. Every test sets its own clock: noon of the
 * first day is level 1, midnight is level 2, and noon of day 24 is level 3 for the animal
 * alert. Every test also puts the reinforcement chance at 1 and the leader chance at 0 so
 * the alert is deterministic; leaders are named explicitly. The monsters are spawned
 * without AI so vanilla goals do not set a target behind the mechanic's back.
 */
public class ReinforcementsGameTest {
	private static final String WITH_LEADER = "smartmobs-gametest:reinforcements_with_leader";
	private static final String NO_LEADER = "smartmobs-gametest:reinforcements_no_leader";
	private static final String OTHER_TYPE = "smartmobs-gametest:reinforcements_other_type";
	private static final String LEVEL_ONE = "smartmobs-gametest:reinforcements_level_one";
	private static final String LEADER_LOAD = "smartmobs-gametest:reinforcements_leader_load";
	private static final String ANIMAL = "smartmobs-gametest:reinforcements_animal";
	private static final long NOON_OF_DAY = 6000;
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final long DAY_24_NOON = 24L * MobDifficulty.TICKS_PER_DAY + NOON_OF_DAY;

	private static final BlockPos VICTIM_POS = new BlockPos(3, 0, 3);
	private static final BlockPos SECOND_POS = new BlockPos(5, 0, 3);
	private static final BlockPos LEADER_POS = new BlockPos(3, 0, 5);

	@GameTest(environment = WITH_LEADER, skyAccess = true, maxTicks = 240)
	public void monsterHitByPlayerAlertsSameTypeMonsterWhenLeaderIsNearby(GameTestHelper context) throws IOException {
		setClock(context, MIDNIGHT_OF_DAY);
		String original = overrideConfig(context);
		try {
			Mob leader = spawnNamedLeader(context, EntityTypes.ZOMBIE, LEADER_POS);
			Mob victim = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, VICTIM_POS);
			Mob second = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, SECOND_POS);
			context.assertTrue(LeaderManager.isLeader(leader), "The named zombie should be a leader");
			context.assertTrue(MobDifficulty.level(victim) == 2, "Midnight should be level 2");
			Player player = spawnPlayer(context, victim, 0, -2);

			context.assertTrue(hit(context, victim, player), "The hit should land");
			context.assertTrue(second.getTarget() == player,
					"A nearby zombie of the same type should target the attacker when a leader is nearby");
		} finally {
			restoreConfig(context, original);
		}
		context.succeed();
	}

	@GameTest(environment = NO_LEADER, skyAccess = true, maxTicks = 240)
	public void monsterHitByPlayerDoesNotAlertWithoutALeader(GameTestHelper context) throws IOException {
		setClock(context, MIDNIGHT_OF_DAY);
		String original = overrideConfig(context);
		try {
			Mob victim = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, VICTIM_POS);
			Mob second = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, SECOND_POS);
			context.assertTrue(MobDifficulty.level(victim) == 2, "Midnight should be level 2");
			Player player = spawnPlayer(context, victim, 0, -2);

			context.assertTrue(hit(context, victim, player), "The hit should land");
			context.assertTrue(second.getTarget() == null, "Without a leader the second zombie must not be alerted");
			context.assertTrue(MemoryStore.memory(second).attacker(context.getLevel().getGameTime(), 45L * 20L) == null,
					"Without a leader the second zombie must not remember the attacker either");
		} finally {
			restoreConfig(context, original);
		}
		context.succeed();
	}

	@GameTest(environment = OTHER_TYPE, skyAccess = true, maxTicks = 240)
	public void monsterOfAnotherTypeIsNotAlerted(GameTestHelper context) throws IOException {
		setClock(context, MIDNIGHT_OF_DAY);
		String original = overrideConfig(context);
		try {
			spawnNamedLeader(context, EntityTypes.ZOMBIE, LEADER_POS);
			Mob victim = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, VICTIM_POS);
			Mob skeleton = context.spawnWithNoFreeWill(EntityTypes.SKELETON, SECOND_POS);
			context.assertTrue(MobDifficulty.level(victim) == 2, "Midnight should be level 2");
			Player player = spawnPlayer(context, victim, 0, -2);

			context.assertTrue(hit(context, victim, player), "The hit should land");
			context.assertTrue(skeleton.getTarget() == null, "A mob of another type must not be alerted");
			context.assertTrue(MemoryStore.memory(skeleton).attacker(context.getLevel().getGameTime(), 45L * 20L) == null,
					"A mob of another type must not remember the attacker");
		} finally {
			restoreConfig(context, original);
		}
		context.succeed();
	}

	@GameTest(environment = LEVEL_ONE, skyAccess = true, maxTicks = 240)
	public void nothingIsAlertedAtLevelOne(GameTestHelper context) throws IOException {
		setClock(context, NOON_OF_DAY);
		String original = overrideConfig(context);
		try {
			spawnNamedLeader(context, EntityTypes.ZOMBIE, LEADER_POS);
			Mob victim = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, VICTIM_POS);
			Mob second = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, SECOND_POS);
			context.assertTrue(MobDifficulty.level(victim) == 1, "Noon of the first day should be level 1");
			Player player = spawnPlayer(context, victim, 0, -2);

			context.assertTrue(hit(context, victim, player), "The hit should land");
			context.assertTrue(second.getTarget() == null, "At level 1 nothing is alerted, even with a leader");
			context.assertTrue(MemoryStore.memory(second).attacker(context.getLevel().getGameTime(), 45L * 20L) == null,
					"At level 1 nothing is remembered either");
		} finally {
			restoreConfig(context, original);
		}
		context.succeed();
	}

	@GameTest(environment = LEADER_LOAD, skyAccess = true, maxTicks = 240)
	public void namedLeaderLoadedIntoTheWorldCountsAsALeader(GameTestHelper context) throws IOException {
		setClock(context, MIDNIGHT_OF_DAY);
		String original = overrideConfig(context);
		try {
			Mob leader = spawnNamedLeader(context, EntityTypes.ZOMBIE, LEADER_POS);
			Mob victim = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, VICTIM_POS);
			Mob second = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, SECOND_POS);

			context.assertTrue(leader.isAlive(), "The named leader should be alive in the world");
			context.assertTrue(LeaderManager.isLeader(leader),
					"A loaded named mob with its own display name should be a leader");
			context.assertTrue(MemoryStore.memory(leader).leader(), "The leader flag should be recorded in its memory");
			context.assertTrue(!leader.isPersistenceRequired(),
					"A leader is given only a name, so it despawns like the others of its kind");

			Player player = spawnPlayer(context, victim, 0, -2);
			context.assertTrue(hit(context, victim, player), "The hit should land");
			context.assertTrue(second.getTarget() == player, "The named leader should enable the alert");
		} finally {
			restoreConfig(context, original);
		}
		context.succeed();
	}

	@GameTest(environment = ANIMAL, skyAccess = true, maxTicks = 240)
	public void animalHitByPlayerAlertsNearbyAnimalThatRemembersAndFlees(GameTestHelper context) throws IOException {
		setClock(context, DAY_24_NOON);
		String original = overrideConfig(context);
		Mob second;
		double startZ;
		try {
			Mob first = context.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(4, 0, 4));
			second = context.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(4, 0, 6));
			context.assertTrue(MobDifficulty.level(first) == 3, "Noon of day 24 should be level 3");
			Player player = spawnPlayer(context, first, 0, -2);

			context.assertTrue(hit(context, first, player), "The hit should land");
			UUID attacker = MemoryStore.memory(second).attacker(context.getLevel().getGameTime(), 200);
			context.assertTrue(player.getUUID().equals(attacker),
					"The nearby cow of the same type should remember the player who hit its herd-mate");
			startZ = second.getZ();
		} finally {
			restoreConfig(context, original);
		}

		waitFor(context, "the alerted cow to flee from the player", () -> second.getZ() > startZ + 1.0, 140,
				() -> context.succeed());
	}

	/** Sets the chances for a deterministic alert and returns the original config text. */
	private static String overrideConfig(GameTestHelper context) throws IOException {
		Path file = ConfigLoader.configPath(FabricLoader.getInstance().getConfigDir());
		String original = Files.readString(file, StandardCharsets.UTF_8);
		JsonObject root = JsonParser.parseString(original).getAsJsonObject();
		JsonObject reinforcements = root.getAsJsonObject("reinforcements");
		reinforcements.addProperty("reinforcementChance", 1.0);
		reinforcements.addProperty("reinforcementChanceHigh", 1.0);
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

	private static <E extends Mob> E spawnNamedLeader(GameTestHelper context, EntityType<E> type, BlockPos pos) {
		ServerLevel level = context.getLevel();
		E mob = type.create(level, EntitySpawnReason.COMMAND);
		context.assertTrue(mob != null, "The leader should be created");
		Vec3 absolute = context.absoluteVec(Vec3.atBottomCenterOf(pos));
		mob.snapTo(absolute.x, absolute.y, absolute.z, 0.0F, 0.0F);
		mob.setNoAi(true);
		mob.setCustomName(Component.literal(mob.getType().getDescription().getString()));
		context.assertTrue(level.addFreshEntity(mob), "The named leader should be added to the world");
		return mob;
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
