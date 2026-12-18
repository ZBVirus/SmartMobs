package io.github.zbvirus.smartmobs.gametest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The config on a real server: the file in the run directory, the values the mod holds
 * after the server started, and the reload command through the server's command source.
 */
public class ConfigGameTest extends IsolatedGameTest {
	private static final String SMOKE = "smartmobs-gametest:smoke";
	@GameTest(environment = SMOKE, maxTicks = 1800)
	public void configFileHoldsTheDefaults(GameTestHelper context) {
		ConfigTestLock.acquire(context, () -> {
			try {
				Path file = ConfigLoader.configPath(FabricLoader.getInstance().getConfigDir());

				context.assertTrue(Files.isRegularFile(file), "The config file " + file + " was not created at server start");
				var written = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
				var defaults = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson();
				context.assertTrue(written.equals(defaults),
						"The config file does not hold the defaults. Written: " + written + " Expected: " + defaults);
				context.succeed();
			} catch (Exception e) {
				throw new RuntimeException(e);
			} finally {
				ConfigTestLock.release();
			}
		});
	}

	@GameTest(environment = SMOKE, maxTicks = 1800)
	public void loadedConfigReportsTheDefaults(GameTestHelper context) {
		ConfigTestLock.acquire(context, () -> {
			try {
				SmartMobsConfig config = ConfigManager.config();

				context.assertTrue(config.toJson().equals(SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson()),
						"The loaded config does not report the defaults: " + config.toJson());
				context.assertTrue(config.get(ConfigOptions.TICK_INTERVAL_TICKS) == 10, "tickIntervalTicks is not 10");
				context.assertTrue(config.get(ConfigOptions.WORLD_STAGE_DAYS).equals(List.of(8, 24, 48)), "worldStageDays is not [8, 24, 48]");
				context.assertTrue(config.get(ConfigOptions.REVENGE_ENABLED), "revenge.enabled is not true");
				context.succeed();
			} finally {
				ConfigTestLock.release();
			}
		});
	}

	@GameTest(environment = SMOKE, maxTicks = 1800)
	public void reloadCommandRunsOnTheServer(GameTestHelper context) {
		ConfigTestLock.acquire(context, () -> reloadAndCheck(context));
	}

	private static void reloadAndCheck(GameTestHelper context) {
		try {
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

		context.assertTrue(feedbackContains(feedback, "Smart Mobs config reloaded: 0 corrections"),
				"The reload command did not report zero corrections. Feedback: " + feedback);
		context.assertTrue(ConfigManager.config().correctionCount() == 0, "The reloaded config has corrections");
		context.succeed();
		} finally {
			ConfigTestLock.release();
		}
	}

	private static boolean feedbackContains(List<String> feedback, String expected) {
		return feedback.stream().anyMatch(message -> message.equals(expected));
	}
}
