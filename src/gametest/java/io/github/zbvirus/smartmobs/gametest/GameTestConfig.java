package io.github.zbvirus.smartmobs.gametest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The one place the game tests set the decision chances for a deterministic run.
 *
 * <p>Existing game tests assume that a mechanic starts on its first opportunity, so the
 * game-test server starts from the schema defaults with every new decision chance set to
 * 1.0. Only the chance options added with the shared decision rolls are changed here;
 * ambush and dodge keep their own chance options, which their tests set explicitly.
 */
final class GameTestConfig {
	/** Group and key of every decision chance option, all set to 1.0 for the game-test run. */
	private static final Map<String, List<String>> DECISION_CHANCES = Map.ofEntries(
			Map.entry("flee", List.of("hideChance")),
			Map.entry("retreat", List.of("retreatChance")),
			Map.entry("recover", List.of("startChance")),
			Map.entry("search", List.of("startChance")),
			Map.entry("patrol", List.of("startChance")),
			Map.entry("numbers", List.of("backOffChance", "gatherChance")),
			Map.entry("threat", List.of("hesitateChance", "backOffChance")),
			Map.entry("kiting", List.of("startChance")),
			Map.entry("coverApproach", List.of("startChance")),
			Map.entry("flank", List.of("startChance")),
			Map.entry("battleLines", List.of("startChance")),
			Map.entry("packHunt", List.of("cutOffChance")),
			Map.entry("sunShelter", List.of("startChance")),
			Map.entry("villageShelter", List.of("startChance")),
			Map.entry("placeMemory", List.of("detourChance")),
			Map.entry("breach", List.of("orderChance")),
			Map.entry("giveUp", List.of("giveUpChance")));

	private GameTestConfig() {
	}

	/** The defaults with every decision chance set to 1.0 and no random extra leaders. */
	static JsonObject baseConfig() {
		JsonObject root = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson();
		for (Map.Entry<String, List<String>> group : DECISION_CHANCES.entrySet()) {
			JsonObject object = root.getAsJsonObject(group.getKey());
			for (String key : group.getValue()) {
				object.addProperty(key, 1.0);
			}
		}
		// Older-world tests spawn zombies in the day 8 and day 24 worlds. The mod's extra
		// leader roll would otherwise turn some of them into leaders at random, and a leader
		// clears any player target it is given, making unrelated tests flaky.
		root.getAsJsonObject("reinforcements").addProperty("leaderChance", 0.0);
		return root;
	}

	/** Writes the deterministic game-test config before the server loads the file. */
	static void writeBaseConfig() {
		Path file = ConfigLoader.configPath(FabricLoader.getInstance().getConfigDir());
		try {
			Files.createDirectories(file.toAbsolutePath().getParent());
			Files.writeString(file, baseConfig().toString(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new IllegalStateException("Could not write the game-test config to " + file, e);
		}
	}

	/** The config file path the game-test server reads. */
	static Path file() {
		return ConfigLoader.configPath(FabricLoader.getInstance().getConfigDir());
	}

	/**
	 * Changes options in the current game-test config file and reloads it without restoring
	 * them. A test that calls this still owns the config lock and should use its normal done
	 * callback to restore the original file.
	 */
	static void apply(GameTestHelper context, Map<String, Map<String, Object>> groups) {
		Path file = file();
		try {
			JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
			writeGroups(root, groups);
			Files.writeString(file, root.toString(), StandardCharsets.UTF_8);
			reload(context);
		} catch (IOException e) {
			throw new IllegalStateException("Could not update the game-test config " + file, e);
		}
	}

	/** Writes nested group options into a config JSON object. */
	static void writeGroups(JsonObject root, Map<String, Map<String, Object>> groups) {
		for (Map.Entry<String, Map<String, Object>> group : groups.entrySet()) {
			JsonObject object = root.getAsJsonObject(group.getKey());
			if (object == null) {
				object = new JsonObject();
				root.add(group.getKey(), object);
			}
			for (Map.Entry<String, Object> entry : group.getValue().entrySet()) {
				Object value = entry.getValue();
				if (value instanceof Boolean bool) {
					object.addProperty(entry.getKey(), bool);
				} else if (value instanceof Number number) {
					object.addProperty(entry.getKey(), number);
				} else {
					object.add(entry.getKey(), JsonParser.parseString(value.toString()));
				}
			}
		}
	}

	/** Runs the console reload command and checks it reported no corrections. */
	static void reload(GameTestHelper context) {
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

	/** A fresh copy of a map, useful for tests that build group options inline. */
	static Map<String, Map<String, Object>> groups() {
		return new LinkedHashMap<>();
	}
}
