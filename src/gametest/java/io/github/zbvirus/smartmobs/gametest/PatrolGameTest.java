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
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.memory.MemoryStore;
import io.github.zbvirus.smartmobs.memory.MobMemory;
import io.github.zbvirus.smartmobs.patrol.PatrolEnd;
import io.github.zbvirus.smartmobs.patrol.PatrolManager;
import io.github.zbvirus.smartmobs.patrol.PatrolState;
import io.github.zbvirus.smartmobs.search.SearchEnd;
import io.github.zbvirus.smartmobs.search.SearchManager;
import io.github.zbvirus.smartmobs.search.SearchPoint;
import io.github.zbvirus.smartmobs.search.SearchState;

/**
 * The patrolling-the-last-seen-area mechanic on a real server. Each test sets its own clock
 * and pressure level and uses its own test environment. A monster records the player's
 * position, the player moves behind a solid stone wall and the target is cleared, so the
 * search ends cleanly and the patrol can start. The search and patrol durations and the
 * patrol radius are shortened through the config so the tests stay short and fit the small
 * test structure; every test holds the config lock and restores the file when it finishes.
 */
public class PatrolGameTest extends IsolatedGameTest {
	private static final String LEVEL_TWO = "smartmobs-gametest:patrol_level_two";
	private static final String LEVEL_THREE = "smartmobs-gametest:patrol_level_three";
	private static final String PLAYER_VIEW = "smartmobs-gametest:patrol_player_view";
	private static final String NEW_HIT = "smartmobs-gametest:patrol_new_hit";
	private static final long NOON_OF_DAY = 6000;
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final long LEVEL_THREE_MIDNIGHT = 8 * MobDifficulty.TICKS_PER_DAY + MIDNIGHT_OF_DAY;
	private static final BlockPos MOB_POS = new BlockPos(0, 0, 3);
	private static final BlockPos WALL_POS = new BlockPos(5, 0, 3);
	private static final int WALL_MIN_Z = 0;
	private static final int WALL_MAX_Z = 6;

	@GameTest(environment = LEVEL_THREE, skyAccess = true, padding = 16, maxTicks = 500)
	public void monsterPatrolsWaypointsAroundTheLastSeenPositionAndStopsAfterTheDuration(GameTestHelper context) {
		withPatrolConfig(context, Map.of(
				"search", Map.of("searchDurationTicks", 20, "searchDurationTicksHigh", 20),
				"patrol", Map.of("patrolRadius", 2, "patrolRadiusHigh", 3, "patrolPoints", 3,
						"patrolDurationTicks", 100, "patrolDurationTicksHigh", 120, "patrolSpeed", 1.2,
						"patrolWaypointPauseTicks", 5, "patrolCooldownTicks", 0)), done -> {
			setClock(context, LEVEL_THREE_MIDNIGHT);
			Mob zombie = spawnMonster(context, EntityTypes.ZOMBIE);
			context.assertTrue(MobDifficulty.level(zombie) == 3, "Midnight of day 8 should be level 3");
			Player player = spawnPlayer(context, zombie, 3, 0);
			zombie.setTarget(player);

			waitForLastSeen(context, done, zombie, player, () -> {
				buildWall(context, WALL_POS, Blocks.STONE);
				hidePlayerBehindWall(context, player, context.absolutePos(WALL_POS));
				context.assertFalse(zombie.hasLineOfSight(player), "The wall should hide the player");
				zombie.setTarget(null);

				waitFor(context, done, "the search to start", () -> SearchManager.isSearching(zombie), 40, () -> {
					SearchState search = SearchManager.searchState(zombie);
					context.assertTrue(search != null, "A searching mob must have a search state");
					SearchPoint lastSeen = search.lastSeen();

					waitFor(context, done, "the patrol to start after the search ends",
							() -> PatrolManager.isPatrolling(zombie), 80, () -> {
								PatrolState patrol = PatrolManager.patrolState(zombie);
								context.assertTrue(patrol != null, "A patrolling mob must have a patrol state");
								context.assertTrue(patrol.level() == 3, "The patrol keeps the level the search ran at");
								context.assertTrue(patrol.lastSeen().equals(lastSeen),
										"The patrol reuses the last-seen position of the search");
								context.assertTrue(patrol.endTime() == patrol.startTime() + 100,
										"The shortened patrol duration applies");
								context.assertTrue(patrol.waypoints().size() == 3,
										"The configured patrol point count applies");
								for (SearchPoint waypoint : patrol.waypoints()) {
									double distance = Math.hypot(waypoint.x() - lastSeen.x(), waypoint.z() - lastSeen.z());
									context.assertTrue(distance >= 2.0 - 0.75 && distance <= 2.0 + 0.75,
											"A waypoint should lie about the patrol radius from the last-seen position: "
													+ waypoint + " at " + distance);
								}
								long endTime = patrol.endTime();
								double startX = zombie.getX();
								double startZ = zombie.getZ();

								waitFor(context, done, "the monster to walk toward a patrol waypoint",
										() -> !PatrolManager.isPatrolling(zombie)
												|| Math.hypot(zombie.getX() - startX, zombie.getZ() - startZ) > 1.0, 80, () -> {
													context.assertTrue(PatrolManager.isPatrolling(zombie),
															"The patrol should still be running while the monster walks");
													context.assertTrue(zombie.getTarget() == null,
															"The patrol must never set a target");
													waitFor(context, done, "the patrol to end after its duration",
															() -> !PatrolManager.isPatrolling(zombie), 140, () -> {
																long now = context.getLevel().getServer().overworld().getGameTime();
																context.assertTrue(now >= endTime,
																		"The patrol must last until its duration: " + now + " < "
																				+ endTime);
																context.assertTrue(PatrolManager.lastEnd(zombie)
																		== PatrolEnd.FINISHED, "A full patrol ends by its duration, not "
																				+ PatrolManager.lastEnd(zombie));
																double moved = Math.hypot(zombie.getX() - startX,
																		zombie.getZ() - startZ);
																context.assertTrue(moved > 1.0,
																		"The monster should walk around the last-seen area. Moved "
																				+ moved);
																context.assertTrue(zombie.getTarget() == null,
																		"The patrol must leave the target clear");
																double stopX = zombie.getX();
																double stopZ = zombie.getZ();
																runLater(context, done, () -> {
																	context.assertFalse(PatrolManager.isPatrolling(zombie),
																			"The patrol must not restart without a new search");
																	context.assertTrue(Math.hypot(zombie.getX() - stopX,
																			zombie.getZ() - stopZ) < 0.5,
																			"The monster should stop after the patrol ends");
																});
															});
												});
							});
				});
			});
		});
	}

	@GameTest(environment = LEVEL_TWO, skyAccess = true, padding = 16, maxTicks = 360)
	public void levelTwoSearchEndsWithoutStartingAPatrol(GameTestHelper context) {
		withPatrolConfig(context, Map.of(
				"search", Map.of("searchDurationTicks", 20, "searchDurationTicksHigh", 20),
				"patrol", Map.of("patrolRadius", 2, "patrolPoints", 3, "patrolDurationTicks", 100,
						"patrolCooldownTicks", 0)), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob zombie = spawnMonster(context, EntityTypes.ZOMBIE);
			context.assertTrue(MobDifficulty.level(zombie) == 2, "Midnight of the first day should be level 2");
			Player player = spawnPlayer(context, zombie, 3, 0);
			zombie.setTarget(player);

			waitForLastSeen(context, done, zombie, player, () -> {
				buildWall(context, WALL_POS, Blocks.STONE);
				hidePlayerBehindWall(context, player, context.absolutePos(WALL_POS));
				context.assertFalse(zombie.hasLineOfSight(player), "The wall should hide the player");
				zombie.setTarget(null);

				waitFor(context, done, "the search to start", () -> SearchManager.isSearching(zombie), 40, () -> {
					waitFor(context, done, "the level 2 search to end cleanly",
							() -> !SearchManager.isSearching(zombie)
									&& SearchManager.lastEnd(zombie) == SearchEnd.FINISHED_NOT_FOUND, 80, () -> {
								runLater(context, done, () -> {
									context.assertFalse(PatrolManager.isPatrolling(zombie),
											"At level 2 a search must not start a patrol");
									context.assertTrue(PatrolManager.patrolState(zombie) == null,
											"A level 2 monster must have no patrol state");
									context.assertTrue(PatrolManager.lastEnd(zombie) == null,
											"At level 2 no patrol should have started or ended");
								});
							});
				});
			});
		});
	}

	@GameTest(environment = PLAYER_VIEW, skyAccess = true, padding = 16, maxTicks = 500)
	public void patrollingMonsterAbandonsThePatrolWhenThePlayerStepsIntoView(GameTestHelper context) {
		withPatrolConfig(context, Map.of(
				"search", Map.of("searchDurationTicks", 20, "searchDurationTicksHigh", 20),
				"patrol", Map.of("patrolRadius", 2, "patrolPoints", 3, "patrolDurationTicks", 160,
						"patrolDurationTicksHigh", 200, "patrolCooldownTicks", 0)), done -> {
			setClock(context, LEVEL_THREE_MIDNIGHT);
			Mob zombie = spawnMonster(context, EntityTypes.ZOMBIE);
			context.assertTrue(MobDifficulty.level(zombie) == 3, "Midnight of day 8 should be level 3");
			Player player = spawnPlayer(context, zombie, 3, 0);
			zombie.setTarget(player);

			waitForLastSeen(context, done, zombie, player, () -> {
				buildWall(context, WALL_POS, Blocks.STONE);
				hidePlayerBehindWall(context, player, context.absolutePos(WALL_POS));
				context.assertFalse(zombie.hasLineOfSight(player), "The wall should hide the player");
				zombie.setTarget(null);

				waitFor(context, done, "the search to start", () -> SearchManager.isSearching(zombie), 40, () -> {
					waitFor(context, done, "the patrol to start after the search ends",
							() -> PatrolManager.isPatrolling(zombie), 80, () -> {
								PatrolState patrol = PatrolManager.patrolState(zombie);
								long endTime = patrol.endTime();
								removeWall(context, WALL_POS);
								player.setPos(zombie.getX() + 2.0, zombie.getY(), zombie.getZ());
								player.setDeltaMovement(0, 0, 0);
								context.assertTrue(zombie.hasLineOfSight(player), "The player should now be in view");

								waitFor(context, done, "the patrol to end early when the player is seen",
										() -> !PatrolManager.isPatrolling(zombie), 40, () -> {
											long now = context.getLevel().getServer().overworld().getGameTime();
											context.assertTrue(now < endTime,
													"The patrol should end before its duration when the target is seen");
											context.assertTrue(PatrolManager.lastEnd(zombie) == PatrolEnd.FOUND_TARGET,
													"The patrol ends because the lost target was seen again, not "
															+ PatrolManager.lastEnd(zombie));
											context.assertTrue(zombie.getTarget() == null,
													"The patrol must not set the target itself");
											done.run();
											context.succeed();
										});
							});
				});
			});
		});
	}

	@GameTest(environment = NEW_HIT, skyAccess = true, padding = 16, maxTicks = 500)
	public void aNewHitDuringAPatrolTargetsTheAttackerAtOnce(GameTestHelper context) {
		withPatrolConfig(context, Map.of(
				"search", Map.of("searchDurationTicks", 20, "searchDurationTicksHigh", 20),
				"patrol", Map.of("patrolRadius", 2, "patrolPoints", 3, "patrolDurationTicks", 160,
						"patrolDurationTicksHigh", 200, "patrolCooldownTicks", 0)), done -> {
			setClock(context, LEVEL_THREE_MIDNIGHT);
			Mob zombie = spawnMonster(context, EntityTypes.ZOMBIE);
			context.assertTrue(MobDifficulty.level(zombie) == 3, "Midnight of day 8 should be level 3");
			Player player = spawnPlayer(context, zombie, 3, 0);
			zombie.setTarget(player);

			waitForLastSeen(context, done, zombie, player, () -> {
				buildWall(context, WALL_POS, Blocks.STONE);
				hidePlayerBehindWall(context, player, context.absolutePos(WALL_POS));
				context.assertFalse(zombie.hasLineOfSight(player), "The wall should hide the player");
				zombie.setTarget(null);

				waitFor(context, done, "the search to start", () -> SearchManager.isSearching(zombie), 40, () -> {
					waitFor(context, done, "the patrol to start after the search ends",
							() -> PatrolManager.isPatrolling(zombie), 80, () -> {
								context.assertTrue(zombie.getTarget() == null, "The patrolling mob should have no target");
								removeWall(context, WALL_POS);
								player.setPos(zombie.getX() + 2.0, zombie.getY(), zombie.getZ());
								player.setDeltaMovement(0, 0, 0);
								context.assertTrue(zombie.hasLineOfSight(player), "The player should now be in view");
								context.assertTrue(zombie.hurtServer(context.getLevel(),
										context.getLevel().damageSources().playerAttack(player), 1.0F),
										"The hit should land");
								context.assertTrue(zombie.getTarget() == player,
										"A new hit during a patrol should target the attacker at once");

								waitFor(context, done, "the patrol to end on the new hit",
										() -> !PatrolManager.isPatrolling(zombie), 40, () -> {
											context.assertTrue(PatrolManager.lastEnd(zombie) == PatrolEnd.NEW_TARGET,
													"The patrol ends on the new target, not "
															+ PatrolManager.lastEnd(zombie));
											context.assertTrue(zombie.getTarget() == player,
													"The new target should stay set");
											done.run();
											context.succeed();
										});
							});
				});
			});
		});
	}

	private static Mob spawnMonster(GameTestHelper context, EntityType<? extends Mob> type) {
		Mob mob = context.spawnWithNoFreeWill(type, MOB_POS);
		// The no-free-will spawn removes the migration goals but not the target selector;
		// clear it too so vanilla does not set a target behind the patrol.
		try {
			var field = Mob.class.getDeclaredField("targetSelector");
			field.setAccessible(true);
			((net.minecraft.world.entity.ai.goal.GoalSelector) field.get(mob)).removeAllGoals(goal -> true);
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
		return mob;
	}

	private static void waitForLastSeen(GameTestHelper context, Runnable done, Mob mob, Player player, Runnable then) {
		waitFor(context, done, "the chase tracker to record the last-seen position", () -> {
			MobMemory memory = MemoryStore.memory(mob);
			long now = context.getLevel().getServer().overworld().getGameTime();
			return memory.lastSeenPosition(now, 30L * 20L) != null
					&& memory.lastSeenTarget() != null && memory.lastSeenTarget().equals(player.getUUID());
		}, 80, then);
	}

	private static void buildWall(GameTestHelper context, BlockPos base, net.minecraft.world.level.block.Block block) {
		for (int z = WALL_MIN_Z; z <= WALL_MAX_Z; z++) {
			for (int y = 0; y <= 3; y++) {
				context.setBlock(new BlockPos(base.getX(), base.getY() + y, z), block);
			}
		}
	}

	private static void removeWall(GameTestHelper context, BlockPos base) {
		for (int z = WALL_MIN_Z; z <= WALL_MAX_Z; z++) {
			for (int y = 0; y <= 3; y++) {
				context.setBlock(new BlockPos(base.getX(), base.getY() + y, z), Blocks.AIR);
			}
		}
	}

	private static void hidePlayerBehindWall(GameTestHelper context, Player player, BlockPos wall) {
		player.setNoGravity(true);
		player.setPos(wall.getX() + 1.5, player.getY(), wall.getZ() + 0.5);
		player.setDeltaMovement(0, 0, 0);
	}

	private static Player spawnPlayer(GameTestHelper context, Mob near, double dx, double dz) {
		ServerLevel level = context.getLevel();
		MinecraftServer server = level.getServer();
		GameProfile profile = new GameProfile(UUID.randomUUID(), "patrol-test-player");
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

	private interface Scenario {
		void run(Runnable done) throws Exception;
	}

	private static void withPatrolConfig(GameTestHelper context, Map<String, Map<String, Object>> groups,
			Scenario scenario) {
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
				for (Map.Entry<String, Map<String, Object>> groupEntry : groups.entrySet()) {
					JsonObject group = root.getAsJsonObject(groupEntry.getKey());
					for (Map.Entry<String, Object> entry : groupEntry.getValue().entrySet()) {
						if (entry.getValue() instanceof Boolean bool) {
							group.addProperty(entry.getKey(), bool);
						} else {
							group.addProperty(entry.getKey(), (Number) entry.getValue());
						}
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

	private static void runLater(GameTestHelper context, Runnable done, Runnable action) {
		context.runAfterDelay(20, () -> {
			try {
				action.run();
				context.succeed();
			} catch (Throwable t) {
				if (t instanceof RuntimeException runtime) {
					throw runtime;
				}
				if (t instanceof Error error) {
					throw error;
				}
				throw new RuntimeException(t);
			} finally {
				done.run();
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
