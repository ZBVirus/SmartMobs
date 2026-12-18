package io.github.zbvirus.smartmobs.gametest;

import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.WeatherData;

/**
 * Prepares the config file before the game-test server starts, so every existing game test
 * sees the decision chances at 1.0 and starts its mechanics on the first opportunity.
 */
public final class GameTestEntrypoint implements DedicatedServerModInitializer {
	@Override
	public void onInitializeServer() {
		GameTestConfig.writeBaseConfig();
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			for (ServerLevel level : server.getAllLevels()) {
				WeatherData weather = level.getWeatherData();
				weather.setClearWeatherTime(1_000_000);
				weather.setRainTime(1_000_000);
				weather.setThunderTime(1_000_000);
				weather.setRaining(false);
				weather.setThundering(false);
			}
		});
	}
}
