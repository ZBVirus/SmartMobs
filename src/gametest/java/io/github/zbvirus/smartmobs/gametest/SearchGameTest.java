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

import io.github.zbvirus.smartmobs.chase.ChaseManager;
import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.memory.MemoryStore;
import io.github.zbvirus.smartmobs.memory.MobMemory;
import io.github.zbvirus.smartmobs.numbers.NumbersManager;
import io.github.zbvirus.smartmobs.retreat.RetreatManager;
import io.github.zbvirus.smartmobs.search.SearchEnd;
import io.github.zbvirus.smartmobs.search.SearchManager;
import io.github.zbvirus.smartmobs.search.SearchPoint;
import io.github.zbvirus.smartmobs.search.SearchState;

/**
 * The last-seen search mechanic on a real server. Each test sets its own clock and pressure
 * level and uses its own test environment. A monster records the player's position on the
 * chase tracker pass, the player moves behind a stone wall and the target is cleared, then
 * the test checks the search, its early end or the level 1 no-op. The search duration is
 * shortened through the config so the tests stay short; every test holds the config lock
 * and restores the file when it finishes.
 */
public class SearchGameTest extends IsolatedGameTest {
	private static final String LEVEL_TWO = "smartmobs-gametest:search_level_two";
	private static final String LEVEL_ONE = "smartmobs-gametest:search_level_one";
	private static final String EARLY_END = "smartmobs-gametest:search_early_end";
	private static final String NO_RETREAT = "smartmobs-gametest:search_no_retreat";
	private static final String BACKOFF = "smartmobs-gametest:search_backoff";
	private static final String GIVE_UP = "smartmobs-gametest:search_give_up";
	private static final long NOON_OF_DAY = 6000;
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final long LEVEL_THREE_MIDNIGHT = 8 * MobDifficulty.TICKS_PER_DAY + MIDNIGHT_OF_DAY;
	private static final BlockPos MOB_POS = new BlockPos(0, 0, 3);
	private static final BlockPos BACKOFF_POS = new BlockPos(3, 0, 3);
	private static final BlockPos WALL_POS = new BlockPos(5, 0, 3);

	@GameTest(environment = LEVEL_TWO, skyAccess = true, padding = 16, maxTicks = 1800)
	public void monsterThatLostItsTargetWalksToTheLastSeenPositionAndStopsAfterTheDuration(GameTestHelper context) {
		withSearchConfig(context, Map.of("searchDurationTicks", 60, "searchDurationTicksHigh", 120), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob zombie = spawnMonster(context, EntityTypes.ZOMBIE);
			context.assertTrue(MobDifficulty.level(zombie) == 2, "Midnight of the first day should be level 2");
			Player player = spawnPlayer(context, zombie, 3, 0);
			zombie.setTarget(player);

			waitForLastSeen(context, done, zombie, player, () -> {
				BlockPos wall = context.absolutePos(WALL_POS);
				buildWall(context, WALL_POS, Blocks.STONE);
				hidePlayerBehindWall(context, player, wall);
				context.assertFalse(zombie.hasLineOfSight(player), "The wall should hide the player");
				zombie.setTarget(null);
				double startX = zombie.getX();
				double startZ = zombie.getZ();

				waitFor(context, done, "the search to start", () -> SearchManager.isSearching(zombie), 200, () -> {
					SearchState search = SearchManager.searchState(zombie);
					context.assertTrue(search != null, "A searching mob must have a search state");
					context.assertTrue(search.level() == 2, "The search keeps the level taken at its start");
					long endTime = search.endTime();
					context.assertTrue(endTime == search.startTime() + 60, "The shortened duration applies");

					waitFor(context, done, "the search to end after its duration",
							() -> !SearchManager.isSearching(zombie), 200, () -> {
								context.assertTrue(context.getLevel().getServer().overworld().getGameTime() >= endTime,
										"The search must last its full duration");
								context.assertTrue(SearchManager.lastEnd(zombie) == SearchEnd.FINISHED_NOT_FOUND,
										"A full search ends with the clean not-found state");
								double moved = Math.hypot(zombie.getX() - startX, zombie.getZ() - startZ);
								SearchPoint lastSeen = search.lastSeen();
								context.assertTrue(moved > 1.0,
										"The monster should walk toward the last-seen position. Moved " + moved + " from ("
												+ startX + ", " + startZ + ") to (" + zombie.getX() + ", " + zombie.getZ()
												+ "), last seen " + lastSeen + ", move target " + search.moveTarget());
								context.assertTrue(zombie.getTarget() == null, "The search must never set a target");
								done.run();
								context.succeed();
							});
				});
			});
		});
	}

	@GameTest(environment = LEVEL_ONE, skyAccess = true, padding = 16, maxTicks = 1800)
	public void levelOneMonsterDoesNotSearch(GameTestHelper context) {
		withSearchConfig(context, Map.of("searchDurationTicks", 60, "searchDurationTicksHigh", 120), done -> {
			setClock(context, NOON_OF_DAY);
			Mob spider = spawnMonster(context, EntityTypes.SPIDER);
			context.assertTrue(MobDifficulty.level(spider) == 1, "Noon of the first day should be level 1");
			Player player = spawnPlayer(context, spider, 3, 0);
			spider.setTarget(player);

			waitForLastSeen(context, done, spider, player, () -> {
				double startX = spider.getX();
				spider.setTarget(null);
				GameTestWait.holdsFor(context, 80, () -> {
					context.assertFalse(SearchManager.isSearching(spider), "At level 1 a monster must not search");
					context.assertTrue(SearchManager.lastEnd(spider) == null,
							"At level 1 no search should have started or ended");
					context.assertTrue(spider.getX() < startX + 0.5,
							"At level 1 the monster must not move to search. Moved from x=" + startX + " to x="
									+ spider.getX());
				}, () -> {
					done.run();
					context.succeed();
				}, done);
			});
		});
	}

	@GameTest(environment = EARLY_END, skyAccess = true, padding = 16, maxTicks = 1800)
	public void searchEndsEarlyWhenThePlayerStepsBackIntoView(GameTestHelper context) {
		withSearchConfig(context, Map.of("searchDurationTicks", 60, "searchDurationTicksHigh", 120), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob zombie = spawnMonster(context, EntityTypes.ZOMBIE);
			context.assertTrue(MobDifficulty.level(zombie) == 2, "Midnight of the first day should be level 2");
			Player player = spawnPlayer(context, zombie, 3, 0);
			zombie.setTarget(player);

			waitForLastSeen(context, done, zombie, player, () -> {
				BlockPos wall = context.absolutePos(WALL_POS);
				buildWall(context, WALL_POS, Blocks.STONE);
				hidePlayerBehindWall(context, player, wall);
				context.assertFalse(zombie.hasLineOfSight(player), "The wall should hide the player");
				zombie.setTarget(null);

				waitFor(context, done, "the search to start", () -> SearchManager.isSearching(zombie), 200, () -> {
					SearchState search = SearchManager.searchState(zombie);
					long endTime = search.endTime();
					removeWall(context, WALL_POS);
					player.teleportTo(zombie.getX() + 3, zombie.getY(), zombie.getZ());
					context.assertTrue(zombie.hasLineOfSight(player), "The player should be visible again");

					waitFor(context, done, "the search to end early when the player is seen again",
							() -> !SearchManager.isSearching(zombie), 200, () -> {
								context.assertTrue(context.getLevel().getServer().overworld().getGameTime() < endTime,
										"The search should end before its duration when the target is seen");
								context.assertTrue(SearchManager.lastEnd(zombie) == SearchEnd.FOUND_TARGET,
									"The search ends because the target was seen again");
								context.assertTrue(zombie.getTarget() == null,
										"The search must not set the target itself");
								done.run();
								context.succeed();
							});
				});
			});
		});
	}

	@GameTest(environment = NO_RETREAT, skyAccess = true, padding = 16, maxTicks = 1800)
	public void searchingMonsterDoesNotChaseThroughTheWallOrStartARetreatAndAbandonsTheSearchOnRetreat(
			GameTestHelper context) {
		withSearchConfig(context, Map.of("searchDurationTicks", 80, "searchDurationTicksHigh", 120), done -> {
			setClock(context, LEVEL_THREE_MIDNIGHT);
			Mob zombie = spawnMonster(context, EntityTypes.ZOMBIE);
			context.assertTrue(MobDifficulty.level(zombie) == 3, "Midnight of day 8 should be level 3");
			zombie.setHealth(6.0F);
			Player player = spawnPlayer(context, zombie, 3, 0);
			zombie.setTarget(player);

			waitForLastSeen(context, done, zombie, player, () -> {
				BlockPos wall = context.absolutePos(WALL_POS);
				buildWall(context, WALL_POS, Blocks.STONE);
				hidePlayerBehindWall(context, player, wall);
				context.assertFalse(zombie.hasLineOfSight(player), "The wall should hide the player");
				zombie.setTarget(null);

				waitFor(context, done, "the search to start", () -> SearchManager.isSearching(zombie), 200, () -> {
					GameTestWait.holdsFor(context, 30, () -> {
						context.assertTrue(SearchManager.isSearching(zombie), "The search should still be running");
						context.assertTrue(zombie.getTarget() == null,
								"The searching monster must not set a target through the wall");
						context.assertFalse(RetreatManager.isRetreating(zombie),
								"A searching monster must not start a retreat on its own");
						context.assertTrue(zombie.getX() < wall.getX(),
								"The searching monster must not walk through the wall. At x=" + zombie.getX());
					}, () -> {
						context.assertTrue(zombie.hurtServer(context.getLevel(),
								context.getLevel().damageSources().playerAttack(player), 1.0F),
								"The hit should land");
						context.assertTrue(RetreatManager.isRetreating(zombie),
								"A wounded level 3 monster hit while searching should start a retreat");
						waitFor(context, done, "the retreat to abandon the search",
								() -> !SearchManager.isSearching(zombie), 200, () -> {
									context.assertTrue(SearchManager.lastEnd(zombie) == SearchEnd.RETREATED,
											"The retreat abandons the search");
									context.assertTrue(RetreatManager.isRetreating(zombie),
											"The retreat should keep running after the search is abandoned");
									done.run();
									context.succeed();
								});
					}, done);
				});
			});
		});
	}


	@GameTest(environment = BACKOFF, skyAccess = true, padding = 16, maxTicks = 1800)
	public void monsterThatBacksOffWithNoFreshLastSeenDoesNotWalkBackTowardThePlayer(GameTestHelper context) {
		withConfig(context, Map.of(
				"numbers", Map.of("numbersBackoffDistance", 4),
				"search", Map.of("searchDurationTicks", 60, "searchDurationTicksHigh", 120)), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob zombie = spawnMonster(context, EntityTypes.ZOMBIE, BACKOFF_POS);
			context.assertTrue(MobDifficulty.level(zombie) == 2, "Midnight of the first day should be level 2");
			Player player = spawnPlayer(context, zombie, 0, -2);
			zombie.setTarget(player);

			waitForLastSeen(context, done, zombie, player, () -> {
				MobMemory memory = MemoryStore.memory(zombie);
				memory.forgetLastSeen();
				zombie.setTarget(null);
				context.assertTrue(memory.lastSeenPosition(
						context.getLevel().getServer().overworld().getGameTime(), 30L * 20L) == null,
						"The last-seen position should be forgotten before the backoff");
				Player second = spawnPlayer(context, zombie, 1, -2);
				Player third = spawnPlayer(context, zombie, -1, -2);
				Runnable cleanup = () -> {
					MinecraftServer server = context.getLevel().getServer();
					for (Player spawned : List.of(player, second, third)) {
						if (spawned instanceof ServerPlayer serverPlayer) {
							server.getPlayerList().remove(serverPlayer);
						}
					}
				};

				waitFor(context, done, "the monster to back off from the three players",
						() -> NumbersManager.isBackingOff(zombie), 200, () -> {
							waitFor(context, done, "the backoff to end",
									() -> !NumbersManager.isBackingOff(zombie), 200, () -> {
										double distanceAtEnd = Math.hypot(zombie.getX() - player.getX(),
												zombie.getZ() - player.getZ());
										GameTestWait.holdsFor(context, 100, () -> {
											context.assertFalse(SearchManager.isSearching(zombie),
													"A monster that backed off with no fresh last-seen position must not search");
											context.assertTrue(SearchManager.lastEnd(zombie) == null,
													"No search should have started after the backoff");
											double later = Math.hypot(zombie.getX() - player.getX(),
													zombie.getZ() - player.getZ());
											context.assertTrue(later >= distanceAtEnd - 0.5,
													"The monster must not walk back toward the player. Distance went from "
															+ distanceAtEnd + " to " + later);
										}, () -> {
											cleanup.run();
											done.run();
											context.succeed();
										}, () -> {
											cleanup.run();
											done.run();
										});
									});
						});
			});
		});
	}

	@GameTest(environment = GIVE_UP, skyAccess = true, padding = 16, maxTicks = 1800)
	public void monsterThatGivesUpSearchesAfterTheCooldownWithFreshMemory(GameTestHelper context) {
		withConfig(context, Map.of(
				"giveUp", Map.of("giveUpSeconds", 1, "giveUpCheckTicks", 2, "giveUpCooldownTicks", 100),
				"search", Map.of("searchDurationTicks", 60, "searchDurationTicksHigh", 120)), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob zombie = spawnMonster(context, EntityTypes.ZOMBIE);
			context.assertTrue(MobDifficulty.level(zombie) == 2, "Midnight of the first day should be level 2");
			Player player = spawnPlayer(context, zombie, 3, 0);
			zombie.setTarget(player);

			waitForLastSeen(context, done, zombie, player, () -> {
				waitFor(context, done, "the monster to give up and enter its cooldown", () -> {
					long now = context.getLevel().getServer().overworld().getGameTime();
					return zombie.getTarget() == null && ChaseManager.isGivingUp(zombie, now);
				}, 200, () -> {
					long giveUpUntil = ChaseManager.giveUpUntil(zombie);
					waitFor(context, done, "the giving-up cooldown to end", () -> {
						long now = context.getLevel().getServer().overworld().getGameTime();
						return now >= giveUpUntil + 5;
					}, 300, () -> waitFor(context, done,
							"the search to start after the cooldown with the fresh last-seen memory",
							() -> SearchManager.isSearching(zombie), 100, () -> {
								MobMemory memory = MemoryStore.memory(zombie);
								long now = context.getLevel().getServer().overworld().getGameTime();
								context.assertTrue(memory.lastSeenPosition(now, 30L * 20L) != null,
										"The last-seen position should still be fresh after the cooldown");
								done.run();
								context.succeed();
							}));
				});
			});
		});
	}

	@GameTest(environment = "smartmobs-gametest:search_chance_zero", skyAccess = true, padding = 16, maxTicks = 420)
	public void searchStartChanceZeroNeverStartsAndRetryRollsAgainAfterTheWindow(GameTestHelper context) {
		withConfig(context, Map.of(
				"general", Map.of("decisionRetryTicks", 10),
				"search", Map.of("startChance", 0.0, "searchDurationTicks", 30, "searchDurationTicksHigh", 60)),
				done -> {
					setClock(context, MIDNIGHT_OF_DAY);
					Mob zombie = spawnMonster(context, EntityTypes.ZOMBIE);
					context.assertTrue(MobDifficulty.level(zombie) == 2, "Midnight of the first day should be level 2");
					Player player = spawnPlayer(context, zombie, 3, 0);
					zombie.setTarget(player);
					Runnable finish = () -> {
						zombie.discard();
						if (player instanceof ServerPlayer serverPlayer) {
							context.getLevel().getServer().getPlayerList().remove(serverPlayer);
						}
						done.run();
					};

					waitForLastSeen(context, finish, zombie, player, () -> {
						BlockPos wall = context.absolutePos(WALL_POS);
						buildWall(context, WALL_POS, Blocks.STONE);
						hidePlayerBehindWall(context, player, wall);
						context.assertFalse(zombie.hasLineOfSight(player), "The wall should hide the player");
						zombie.setTarget(null);

						// Several retry windows pass with the chance at zero and no search ever starts.
						context.runAfterDelay(40, () -> {
							try {
								context.assertFalse(SearchManager.isSearching(zombie),
										"With search.startChance 0 a monster must not start searching");
								context.assertTrue(SearchManager.lastEnd(zombie) == null,
										"With search.startChance 0 no search should have started or ended");

								// Restoring the chance to 1.0 lets the next roll after the retry window pass.
								GameTestConfig.apply(context, Map.of("search", Map.of("startChance", 1.0)));
								waitFor(context, finish,
										"the search to start once the chance is restored and the retry window passes",
										() -> SearchManager.isSearching(zombie), 60, () -> {
											SearchState search = SearchManager.searchState(zombie);
											context.assertTrue(search != null,
													"A searching mob must have a search state after the retry");
											finish.run();
											context.succeed();
										});
							} catch (Throwable t) {
								finish.run();
								if (t instanceof RuntimeException runtime) {
									throw runtime;
								}
								if (t instanceof Error error) {
									throw error;
								}
								throw new RuntimeException(t);
							}
						});
					});
				});
	}

	private static Mob spawnMonster(GameTestHelper context, EntityType<? extends Mob> type) {
		return spawnMonster(context, type, MOB_POS);
	}

	private static Mob spawnMonster(GameTestHelper context, EntityType<? extends Mob> type, BlockPos pos) {
		Mob mob = context.spawnWithNoFreeWill(type, pos);
		// The no-free-will spawn removes the migration goals but not the target selector;
		// clear it too so vanilla does not set a target behind the search.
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
		}, 200, then);
	}

	private static void buildWall(GameTestHelper context, BlockPos base, net.minecraft.world.level.block.Block block) {
		for (int y = 0; y <= 2; y++) {
			context.setBlock(new BlockPos(base.getX(), base.getY() + y, base.getZ()), block);
		}
	}

	private static void removeWall(GameTestHelper context, BlockPos base) {
		for (int y = 0; y <= 2; y++) {
			context.setBlock(new BlockPos(base.getX(), base.getY() + y, base.getZ()), Blocks.AIR);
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
		GameProfile profile = new GameProfile(UUID.randomUUID(), "search-test-player");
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

	private static void withSearchConfig(GameTestHelper context, Map<String, Object> options, Scenario scenario) {
		withConfig(context, Map.of("search", options), scenario);
	}

	private static void withConfig(GameTestHelper context, Map<String, Map<String, Object>> groups, Scenario scenario) {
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
				for (Map.Entry<String, Map<String, Object>> group : groups.entrySet()) {
					JsonObject object = root.getAsJsonObject(group.getKey());
					for (Map.Entry<String, Object> entry : group.getValue().entrySet()) {
						if (entry.getValue() instanceof Boolean bool) {
							object.addProperty(entry.getKey(), bool);
						} else {
							object.addProperty(entry.getKey(), (Number) entry.getValue());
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
