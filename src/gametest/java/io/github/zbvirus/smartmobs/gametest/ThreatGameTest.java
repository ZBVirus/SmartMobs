package io.github.zbvirus.smartmobs.gametest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.threat.ThreatManager;

/**
 * Threat assessment on a real server. Each test sets its own clock and level, and changes
 * the {@code threat} group through the shared config test lock, because the mechanic is
 * off by default. The monsters are spawned without free will and with the target selector
 * cleared so vanilla goals do not set a target or move them behind the mechanic's back.
 * The players are survival mock players with diamond armour and a diamond sword in their
 * equipment slots, applied by the player's normal tick before the assessment runs.
 */
public class ThreatGameTest extends IsolatedGameTest {
	private static final String LEVEL_TWO = "smartmobs-gametest:threat_level_two";
	private static final String LEVEL_THREE = "smartmobs-gametest:threat_level_three";
	private static final String LEVEL_THREE_OFF = "smartmobs-gametest:threat_level_three_off";
	private static final String LEVEL_THREE_BACKOFF = "smartmobs-gametest:threat_level_three_backoff";
	private static final String LEVEL_THREE_GROUP = "smartmobs-gametest:threat_level_three_group";
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final long MIDNIGHT_OF_DAY_8 = 8 * MobDifficulty.TICKS_PER_DAY + MIDNIGHT_OF_DAY;
	private static final long MIDNIGHT_OF_DAY_24 = 24 * MobDifficulty.TICKS_PER_DAY + MIDNIGHT_OF_DAY;
	private static final BlockPos MOB_POS = new BlockPos(4, 0, 4);

	@GameTest(environment = LEVEL_THREE, skyAccess = true, maxTicks = 1800)
	public void loneZombieHesitatesAgainstAnArmouredPlayerAtLevelThree(GameTestHelper context) {
		withThreatConfig(context, Map.of("enabled", true), done -> {
			setClock(context, MIDNIGHT_OF_DAY_8);
			Mob zombie = spawnMonster(context, EntityTypes.ZOMBIE, MOB_POS);
			context.assertTrue(MobDifficulty.level(zombie) == 3, "Midnight of day 8 should be level 3, not "
					+ MobDifficulty.level(zombie));
			ServerPlayer player = spawnSurvivalPlayer(context, zombie, 2, 0);
			equipArmouredPlayer(player);

			waitFor(context, done, "the player's armour to apply", () -> player.getArmorValue() == 20, 200, () -> {
				zombie.setTarget(player);
				waitFor(context, done, "the zombie to hesitate", () -> ThreatManager.isHesitating(zombie), 200, () -> {
					context.assertTrue(zombie.getTarget() == null, "Starting a hesitation should clear the target");
					context.assertTrue(ThreatManager.activeLevel(zombie) == 3,
							"The hesitation should keep the level it started with");
					double startX = zombie.getX();
					double startZ = zombie.getZ();
					float healthBefore = player.getHealth();
					GameTestWait.holdsFor(context, 20, () -> {
						context.assertTrue(ThreatManager.isHesitating(zombie),
								"The zombie should still hesitate a few ticks later");
						context.assertTrue(zombie.getTarget() == null,
								"The target must stay cleared while hesitating");
						context.assertTrue(Math.hypot(zombie.getX() - startX, zombie.getZ() - startZ) < 0.5,
								"A hesitating zombie should stand its ground");
						context.assertTrue(player.getHealth() == healthBefore,
								"A hesitating zombie should not attack the player");
					}, () -> {
						done.run();
						context.succeed();
					}, done);
				});
			});
		});
	}

	@GameTest(environment = LEVEL_THREE_OFF, skyAccess = true, maxTicks = 1800)
	public void withTheMechanicOffTheZombieKeepsItsTarget(GameTestHelper context) {
		withThreatConfig(context, Map.of("enabled", false), done -> {
			setClock(context, MIDNIGHT_OF_DAY_8);
			Mob zombie = spawnMonster(context, EntityTypes.ZOMBIE, MOB_POS);
			context.assertTrue(MobDifficulty.level(zombie) == 3, "Midnight of day 8 should be level 3");
			ServerPlayer player = spawnSurvivalPlayer(context, zombie, 2, 0);
			equipArmouredPlayer(player);

			waitFor(context, done, "the player's armour to apply", () -> player.getArmorValue() == 20, 200, () -> {
				zombie.setTarget(player);
				GameTestWait.holdsFor(context, 100, () -> {
					context.assertFalse(ThreatManager.isHesitating(zombie),
							"With the mechanic off the zombie must not hesitate");
					context.assertFalse(ThreatManager.isBackingOff(zombie),
							"With the mechanic off the zombie must not back off");
					context.assertTrue(zombie.getTarget() == player,
							"With the mechanic off the zombie should keep its target");
				}, () -> {
					done.run();
					context.succeed();
				}, done);
			});
		});
	}

	@GameTest(environment = LEVEL_TWO, skyAccess = true, maxTicks = 1800)
	public void levelTwoZombieDoesNotHesitate(GameTestHelper context) {
		withThreatConfig(context, Map.of("enabled", true), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob zombie = spawnMonster(context, EntityTypes.ZOMBIE, MOB_POS);
			context.assertTrue(MobDifficulty.level(zombie) == 2, "Midnight of the first day should be level 2, not "
					+ MobDifficulty.level(zombie));
			ServerPlayer player = spawnSurvivalPlayer(context, zombie, 2, 0);
			equipArmouredPlayer(player);

			waitFor(context, done, "the player's armour to apply", () -> player.getArmorValue() == 20, 200, () -> {
				zombie.setTarget(player);
				GameTestWait.holdsFor(context, 100, () -> {
					context.assertFalse(ThreatManager.isHesitating(zombie),
							"At level 2 the zombie must not hesitate");
					context.assertFalse(ThreatManager.isBackingOff(zombie), "At level 2 the zombie must not back off");
					context.assertTrue(zombie.getTarget() == player, "At level 2 the zombie should keep its target");
				}, () -> {
					done.run();
					context.succeed();
				}, done);
			});
		});
	}

	@GameTest(environment = LEVEL_THREE_BACKOFF, skyAccess = true, maxTicks = 1800)
	public void loneZombieFacingAnArmouredPlayerBacksOff(GameTestHelper context) {
		withThreatConfig(context, Map.of("enabled", true, "threatBackOffMargin", 0.4, "threatBackOffDistance", 4),
				done -> {
					setClock(context, MIDNIGHT_OF_DAY_8);
					Mob zombie = spawnMonster(context, EntityTypes.ZOMBIE, MOB_POS);
					context.assertTrue(MobDifficulty.level(zombie) == 3, "Midnight of day 8 should be level 3");
					ServerPlayer player = spawnSurvivalPlayer(context, zombie, 2, 0);
					equipArmouredPlayer(player);
					double startX = zombie.getX();

					waitFor(context, done, "the player's armour to apply", () -> player.getArmorValue() == 20, 200, () -> {
						zombie.setTarget(player);
						waitFor(context, done, "the zombie to back off", () -> ThreatManager.isBackingOff(zombie), 200,
								() -> {
									context.assertTrue(zombie.getTarget() == null,
											"Starting a backoff should clear the target");
									context.assertTrue(ThreatManager.activeLevel(zombie) == 3,
											"The backoff should keep the level it started with");
									waitFor(context, done, "the zombie to move away from the player",
											() -> zombie.getX() < startX - 0.8, 200, () -> {
												context.assertTrue(zombie.getX() < startX - 0.8,
														"The lone zombie should move away from the player. Moved from x="
																+ startX + " to x=" + zombie.getX());
												done.run();
												context.succeed();
											});
								});
					});
				});
	}

	@GameTest(environment = LEVEL_THREE_GROUP, skyAccess = true, maxTicks = 1800)
	public void groupOfAlliesDoesNotHesitate(GameTestHelper context) {
		withThreatConfig(context, Map.of("enabled", true), done -> {
			setClock(context, MIDNIGHT_OF_DAY_8);
			Mob first = spawnMonster(context, EntityTypes.ZOMBIE, new BlockPos(4, 0, 4));
			Mob second = spawnMonster(context, EntityTypes.ZOMBIE, new BlockPos(4, 0, 2));
			Mob third = spawnMonster(context, EntityTypes.ZOMBIE, new BlockPos(5, 0, 3));
			context.assertTrue(MobDifficulty.level(first) == 3, "Midnight of day 8 should be level 3");
			ServerPlayer player = spawnSurvivalPlayer(context, first, 2, 0);
			equipArmouredPlayer(player);

			waitFor(context, done, "the player's armour to apply", () -> player.getArmorValue() == 20, 200, () -> {
				first.setTarget(player);
				second.setTarget(player);
				third.setTarget(player);
				GameTestWait.holdsFor(context, 80, () -> {
					context.assertFalse(ThreatManager.isHesitating(first),
							"The zombies are allies and should not hesitate");
					context.assertFalse(ThreatManager.isHesitating(second),
							"The zombies are allies and should not hesitate");
					context.assertFalse(ThreatManager.isHesitating(third),
							"The zombies are allies and should not hesitate");
					context.assertFalse(ThreatManager.isBackingOff(first),
							"The zombies are allies and should not back off");
					context.assertFalse(ThreatManager.isBackingOff(second),
							"The zombies are allies and should not back off");
					context.assertFalse(ThreatManager.isBackingOff(third),
							"The zombies are allies and should not back off");
					context.assertTrue(first.getTarget() == player, "The first zombie should keep its target");
					context.assertTrue(second.getTarget() == player, "The second zombie should keep its target");
					context.assertTrue(third.getTarget() == player, "The third zombie should keep its target");
				}, () -> {
					done.run();
					context.succeed();
				}, done);
			});
		});
	}

	@GameTest(environment = "smartmobs-gametest:threat_chance_zero", skyAccess = true, maxTicks = 300)
	public void hesitateChanceZeroMakesTheMonsterAttackInstead(GameTestHelper context) {
		withThreatConfig(context, Map.of("enabled", true, "hesitateChance", 0.0, "backOffChance", 0.0), done -> {
			setClock(context, MIDNIGHT_OF_DAY_8);
			Mob zombie = context.spawn(EntityTypes.ZOMBIE, MOB_POS);
			context.assertTrue(MobDifficulty.level(zombie) == 3, "Midnight of day 8 should be level 3, not "
					+ MobDifficulty.level(zombie));
			ServerPlayer player = spawnSurvivalPlayer(context, zombie, 2, 0);
			equipArmouredPlayer(player);
			Runnable finish = () -> {
				zombie.discard();
				context.getLevel().getServer().getPlayerList().remove(player);
				done.run();
			};

			waitFor(context, finish, "the player's armour to apply", () -> player.getArmorValue() == 20, 20, () -> {
				zombie.setTarget(player);
				waitFor(context, finish, "the zombie to attack instead of hesitating",
						() -> player.getHealth() < player.getMaxHealth(), 140, () -> {
							context.assertFalse(ThreatManager.isHesitating(zombie),
									"With threat.hesitateChance 0 the zombie must not hesitate");
							context.assertFalse(ThreatManager.isBackingOff(zombie),
									"With threat.backOffChance 0 the zombie must not back off");
							context.assertTrue(zombie.getTarget() == player,
									"With threat.hesitateChance 0 the zombie should keep its target and attack");
							finish.run();
							context.succeed();
						});
			});
		});
	}

	private static Mob spawnMonster(GameTestHelper context, EntityType<? extends Mob> type, BlockPos pos) {
		Mob mob = context.spawnWithNoFreeWill(type, pos);
		// The no-free-will spawn removes the migration goals but not the target selector;
		// clear it too so vanilla does not set a target behind the mechanic.
		try {
			var field = Mob.class.getDeclaredField("targetSelector");
			field.setAccessible(true);
			((net.minecraft.world.entity.ai.goal.GoalSelector) field.get(mob)).removeAllGoals(goal -> true);
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
		return mob;
	}

	private static ServerPlayer spawnSurvivalPlayer(GameTestHelper context, Mob near, double dx, double dz) {
		ServerLevel level = context.getLevel();
		MinecraftServer server = level.getServer();
		GameProfile profile = new GameProfile(UUID.randomUUID(), "threat-test-player");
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

	private static void equipArmouredPlayer(ServerPlayer player) {
		player.getInventory().setItem(39, new ItemStack(Items.DIAMOND_HELMET));
		player.getInventory().setItem(38, new ItemStack(Items.DIAMOND_CHESTPLATE));
		player.getInventory().setItem(37, new ItemStack(Items.DIAMOND_LEGGINGS));
		player.getInventory().setItem(36, new ItemStack(Items.DIAMOND_BOOTS));
		player.getInventory().setItem(0, new ItemStack(Items.DIAMOND_SWORD));
		player.getInventory().setSelectedSlot(0);
		// Let the player's own tick apply the armour modifiers from its inventory; the
		// headless game test's mock connection does not tick the player body on its own.
		player.doTick();
	}

	private interface Scenario {
		void run(Runnable done) throws Exception;
	}

	private static void withThreatConfig(GameTestHelper context, Map<String, Object> options, Scenario scenario) {
		ConfigTestLock.acquire(context, () -> {
			Path file = ConfigLoader.configPath(FabricLoader.getInstance().getConfigDir());
			String original = null;
			String[] originalRef = new String[1];
			AtomicBoolean restored = new AtomicBoolean();
			Runnable done = () -> {
				if (restored.compareAndSet(false, true)) {
					try {
						restoreConfig(context, file, originalRef[0]);
					} finally {
						ConfigTestLock.release();
					}
				}
			};
			try {
				original = Files.readString(file, StandardCharsets.UTF_8);
				originalRef[0] = original;
				JsonObject root = JsonParser.parseString(original).getAsJsonObject();
				JsonObject threat = root.getAsJsonObject("threat");
				if (threat == null) {
					threat = new JsonObject();
					root.add("threat", threat);
				}
				for (Map.Entry<String, Object> entry : options.entrySet()) {
					if (entry.getValue() instanceof Boolean bool) {
						threat.addProperty(entry.getKey(), bool);
					} else {
						threat.addProperty(entry.getKey(), (Number) entry.getValue());
					}
				}
				Files.writeString(file, root.toString(), StandardCharsets.UTF_8);
				reloadConfig(context);
				scenario.run(done);
			} catch (Throwable e) {
				try {
					if (original != null && !restored.get()) {
						restoreConfigQuietly(file, original);
					}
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

	private static void restoreConfigQuietly(Path file, String original) {
		try {
			Files.writeString(file, original, StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new IllegalStateException("The config file could not be restored", e);
		}
	}

	private static void restoreConfig(GameTestHelper context, Path file, String original) {
		try {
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

	private static void setClock(GameTestHelper context, long clockTicks) {
		ServerLevel level = context.getLevel();
		level.getServer().clockManager().setTotalTicks(level.registryAccess().getOrThrow(WorldClocks.OVERWORLD), clockTicks);
		level.environmentAttributes().invalidateTickCache();
		level.updateSkyBrightness();
		context.assertTrue(level.getOverworldClockTime() == clockTicks, "The clock should be at " + clockTicks + ", not "
				+ level.getOverworldClockTime());
	}

	private static void waitFor(GameTestHelper context, Runnable done, String what, Supplier<Boolean> condition,
			int maxTicks, Runnable then) {
		waitFor(context, done, what, condition, maxTicks, then, () -> {
			done.run();
			context.assertTrue(false, "The game did not settle in time: waited for " + what);
		});
	}

	private static void waitFor(GameTestHelper context, Runnable done, String what, Supplier<Boolean> condition,
			int maxTicks, Runnable then, Runnable onGiveUp) {
		context.runAfterDelay(1, () -> {
			try {
				if (condition.get()) {
					then.run();
				} else if (maxTicks <= 1) {
					onGiveUp.run();
				} else {
					waitFor(context, done, what, condition, maxTicks - 1, then, onGiveUp);
				}
			} catch (Throwable t) {
				done.run();
				if (t instanceof RuntimeException runtime) {
					throw runtime;
				}
				if (t instanceof Error error) {
					throw error;
				}
				throw new RuntimeException(t);
			}
		});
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
}
