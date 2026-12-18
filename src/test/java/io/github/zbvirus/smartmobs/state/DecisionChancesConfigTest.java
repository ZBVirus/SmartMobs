package io.github.zbvirus.smartmobs.state;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.config.ConfigLoader.LoadResult;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.ConfigOption;
import io.github.zbvirus.smartmobs.config.Correction;
import io.github.zbvirus.smartmobs.config.Correction.Reason;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The shared decision options and every new decision chance option: their defaults, the
 * 0.0 to 1.0 decimal validation, clamping and wrong-type fallback.
 */
class DecisionChancesConfigTest {
	@TempDir
	Path directory;

	/** Every new decision chance option and its documented default. */
	private static Map<ConfigOption.Decimal, Double> chances() {
		Map<ConfigOption.Decimal, Double> chances = new LinkedHashMap<>();
		chances.put(ConfigOptions.FLEE_HIDE_CHANCE, 0.85);
		chances.put(ConfigOptions.RETREAT_CHANCE, 0.85);
		chances.put(ConfigOptions.RECOVER_START_CHANCE, 0.8);
		chances.put(ConfigOptions.SEARCH_START_CHANCE, 0.85);
		chances.put(ConfigOptions.PATROL_START_CHANCE, 0.8);
		chances.put(ConfigOptions.NUMBERS_BACK_OFF_CHANCE, 0.75);
		chances.put(ConfigOptions.NUMBERS_GATHER_CHANCE, 0.7);
		chances.put(ConfigOptions.THREAT_HESITATE_CHANCE, 0.6);
		chances.put(ConfigOptions.THREAT_BACK_OFF_CHANCE, 0.75);
		chances.put(ConfigOptions.KITING_START_CHANCE, 0.85);
		chances.put(ConfigOptions.COVER_START_CHANCE, 0.8);
		chances.put(ConfigOptions.FLANK_START_CHANCE, 0.85);
		chances.put(ConfigOptions.BATTLE_LINES_START_CHANCE, 0.85);
		chances.put(ConfigOptions.PACK_HUNT_CUT_OFF_CHANCE, 0.8);
		chances.put(ConfigOptions.SUN_SHELTER_START_CHANCE, 0.9);
		chances.put(ConfigOptions.VILLAGE_SHELTER_START_CHANCE, 0.9);
		chances.put(ConfigOptions.PLACE_MEMORY_DETOUR_CHANCE, 0.9);
		chances.put(ConfigOptions.BREACH_ORDER_CHANCE, 0.9);
		chances.put(ConfigOptions.GIVE_UP_CHANCE, 0.9);
		return chances;
	}

	private Path file() {
		return directory.resolve("smartmobs.json");
	}

	private Path writeDefaultsChanged(String path, double value) throws Exception {
		JsonObject root = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson();
		String[] parts = path.split("\\.");
		root.getAsJsonObject(parts[0]).addProperty(parts[1], value);
		Files.writeString(file(), root.toString(), StandardCharsets.UTF_8);
		return file();
	}

	private Path writeDefaultsRaw(String path, String jsonValue) throws Exception {
		JsonObject root = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson();
		String[] parts = path.split("\\.");
		root.getAsJsonObject(parts[0]).add(parts[1], JsonParser.parseString(jsonValue));
		Files.writeString(file(), root.toString(), StandardCharsets.UTF_8);
		return file();
	}

	@Test
	void everyChanceHasItsDocumentedDefault() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(ConfigOptions.SCHEMA);
		for (Map.Entry<ConfigOption.Decimal, Double> entry : chances().entrySet()) {
			assertEquals(entry.getValue(), defaults.get(entry.getKey()), entry.getKey().path());
		}
	}

	@Test
	void theSharedDecisionOptionsHaveTheirDefaultsAndRanges() throws Exception {
		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);
		SmartMobsConfig config = result.config();
		assertEquals(0, result.config().correctionCount());
		assertEquals(60, config.get(ConfigOptions.DECISION_RETRY_TICKS));
		assertEquals(4096, config.get(ConfigOptions.MAX_DECISION_MEMORY));

		Path lowRetry = writeDefaultsChanged("general.decisionRetryTicks", 9);
		LoadResult low = ConfigLoader.load(lowRetry, ConfigOptions.SCHEMA);
		assertEquals(1, low.config().correctionCount());
		assertEquals(Reason.OUT_OF_RANGE, low.config().corrections().getFirst().reason());
		assertEquals(10, low.config().get(ConfigOptions.DECISION_RETRY_TICKS));

		Path highRetry = writeDefaultsChanged("general.decisionRetryTicks", 401);
		LoadResult high = ConfigLoader.load(highRetry, ConfigOptions.SCHEMA);
		assertEquals(400, high.config().get(ConfigOptions.DECISION_RETRY_TICKS));

		Path lowMemory = writeDefaultsChanged("general.maxDecisionMemory", 0);
		LoadResult memoryLow = ConfigLoader.load(lowMemory, ConfigOptions.SCHEMA);
		assertEquals(1, memoryLow.config().get(ConfigOptions.MAX_DECISION_MEMORY));

		Path highMemory = writeDefaultsChanged("general.maxDecisionMemory", 65537);
		LoadResult memoryHigh = ConfigLoader.load(highMemory, ConfigOptions.SCHEMA);
		assertEquals(65536, memoryHigh.config().get(ConfigOptions.MAX_DECISION_MEMORY));
	}

	@Test
	void everyChanceAcceptsBothLimitsAndRejectsNumbersOutsideThem() throws Exception {
		for (Map.Entry<ConfigOption.Decimal, Double> entry : chances().entrySet()) {
			ConfigOption.Decimal option = entry.getKey();
			String path = option.path();

			LoadResult atOne = ConfigLoader.load(writeDefaultsChanged(path, 1.0), ConfigOptions.SCHEMA);
			assertEquals(0, atOne.config().correctionCount(), path + " should accept 1.0");
			assertEquals(1.0, atOne.config().get(option), path);

			LoadResult atZero = ConfigLoader.load(writeDefaultsChanged(path, 0.0), ConfigOptions.SCHEMA);
			assertEquals(0, atZero.config().correctionCount(), path + " should accept 0.0");
			assertEquals(0.0, atZero.config().get(option), path);

			LoadResult above = ConfigLoader.load(writeDefaultsChanged(path, 1.5), ConfigOptions.SCHEMA);
			assertEquals(1, above.config().correctionCount(), path + " should warn above 1.0");
			Correction aboveCorrection = above.config().corrections().getFirst();
			assertEquals(path, aboveCorrection.path());
			assertEquals(Reason.OUT_OF_RANGE, aboveCorrection.reason());
			assertEquals(1.0, above.config().get(option), path);

			LoadResult below = ConfigLoader.load(writeDefaultsChanged(path, -0.5), ConfigOptions.SCHEMA);
			assertEquals(1, below.config().correctionCount(), path + " should warn below 0.0");
			assertEquals(Reason.OUT_OF_RANGE, below.config().corrections().getFirst().reason());
			assertEquals(0.0, below.config().get(option), path);
		}
	}

	@Test
	void everyChanceFallsBackToItsDefaultForAValueOfTheWrongType() throws Exception {
		for (Map.Entry<ConfigOption.Decimal, Double> entry : chances().entrySet()) {
			ConfigOption.Decimal option = entry.getKey();
			LoadResult result = ConfigLoader.load(writeDefaultsRaw(option.path(), "\"not a number\""),
					ConfigOptions.SCHEMA);
			assertEquals(1, result.config().correctionCount(), option.path());
			Correction correction = result.config().corrections().getFirst();
			assertEquals(option.path(), correction.path());
			assertEquals(Reason.WRONG_TYPE, correction.reason());
			assertEquals(entry.getValue(), result.config().get(option), option.path());
		}
	}

	@Test
	void aFileWithEveryChancePresentLoadsWithoutCorrections() throws Exception {
		JsonObject root = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson();
		for (ConfigOption.Decimal option : chances().keySet()) {
			root.getAsJsonObject(option.group()).addProperty(option.key(), 0.5);
		}
		Files.writeString(file(), root.toString(), StandardCharsets.UTF_8);

		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);

		assertEquals(0, result.config().correctionCount());
		for (ConfigOption.Decimal option : chances().keySet()) {
			assertEquals(0.5, result.config().get(option), option.path());
		}
		assertTrue(result.config().toJson().getAsJsonObject("general").has("decisionRetryTicks"));
	}
}
