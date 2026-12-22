package io.github.zbvirus.smartmobs.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.zbvirus.smartmobs.config.ConfigLoader.LoadResult;
import io.github.zbvirus.smartmobs.config.ConfigLoader.Outcome;
import io.github.zbvirus.smartmobs.config.Correction.Reason;

/**
 * Runs the loader against files in a temporary directory. No server and no Minecraft
 * class is involved; the game tests cover the loader running inside a real server.
 */
class ConfigLoaderTest {
	private static final ConfigSchema SCHEMA = ConfigOptions.SCHEMA;

	@TempDir
	Path directory;

	private Path file() {
		return directory.resolve("smartmobs.json");
	}

	private Path write(String json) throws Exception {
		Files.writeString(file(), json, StandardCharsets.UTF_8);
		return file();
	}

	/** Writes the defaults, changed by the given replacements, in the form "group.key" = JSON value. */
	private Path writeDefaultsChanged(String... replacements) throws Exception {
		JsonObject root = defaultsJson();
		for (int i = 0; i < replacements.length; i += 2) {
			String[] path = replacements[i].split("\\.");
			root.getAsJsonObject(path[0]).add(path[1], JsonParser.parseString(replacements[i + 1]));
		}

		return write(root.toString());
	}

	private static JsonObject defaultsJson() {
		return SmartMobsConfig.defaults(SCHEMA).toJson();
	}

	private static void assertDefaults(SmartMobsConfig config) {
		assertEquals(defaultsJson(), config.toJson(), "the config should report the default values");
	}

	@Test
	void writesTheDefaultsWhenTheFileIsMissing() throws Exception {
		Path file = directory.resolve("config").resolve(ConfigLoader.FILE_NAME);

		LoadResult result = ConfigLoader.load(file, SCHEMA);

		assertEquals(Outcome.CREATED, result.outcome());
		assertTrue(result.errors().isEmpty(), () -> "errors: " + result.errors());
		assertDefaults(result.config());
		assertEquals(defaultsJson(), JsonParser.parseString(Files.readString(file)));
		assertTrue(Files.readString(file).endsWith("\n"), "the file should end with a newline");
	}

	@Test
	void roundTripsAValidFileWithoutChangingIt() throws Exception {
		Path file = writeDefaultsChanged(
				"general.tickIntervalTicks", "20",
				"general.worldStageDays", "[1, 2, 3]",
				"revenge.enabled", "false");
		String text = Files.readString(file);

		LoadResult result = ConfigLoader.load(file, SCHEMA);

		assertEquals(Outcome.LOADED, result.outcome());
		assertTrue(result.errors().isEmpty());
		assertEquals(0, result.config().correctionCount());
		assertEquals(20, result.config().get(ConfigOptions.TICK_INTERVAL_TICKS));
		assertEquals(List.of(1, 2, 3), result.config().get(ConfigOptions.WORLD_STAGE_DAYS));
		assertFalse(result.config().get(ConfigOptions.REVENGE_ENABLED));
		assertTrue(result.config().get(ConfigOptions.FLEE_ENABLED));
		assertEquals(1, result.config().get(ConfigOptions.SCHEMA_VERSION_OPTION));
		assertEquals(text, Files.readString(file), "a valid file must not be rewritten");
	}

	@Test
	void missingOptionsUseTheirDefaultsWithoutAWarning() throws Exception {
		write("{\"revenge\": {\"enabled\": false}}");

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertFalse(result.config().get(ConfigOptions.REVENGE_ENABLED));
		assertEquals(10, result.config().get(ConfigOptions.TICK_INTERVAL_TICKS));
	}

	@ParameterizedTest(name = "falls back to the default for {1} in {0}")
	@MethodSource("wrongTypes")
	void wrongTypeFallsBackToTheDefault(String path, String json) throws Exception {
		writeDefaultsChanged(path, json);

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals(path, correction.path());
		assertEquals(Reason.WRONG_TYPE, correction.reason());
		assertDefaults(result.config());
	}

	static Stream<org.junit.jupiter.params.provider.Arguments> wrongTypes() {
		return Stream.of(
				// A boolean written as a string, a number and a list.
				org.junit.jupiter.params.provider.Arguments.of("revenge.enabled", "\"true\""),
				org.junit.jupiter.params.provider.Arguments.of("revenge.enabled", "1"),
				org.junit.jupiter.params.provider.Arguments.of("revenge.enabled", "[]"),
				// An integer written as a string, a fraction, a boolean and null.
				org.junit.jupiter.params.provider.Arguments.of("general.tickIntervalTicks", "\"10\""),
				org.junit.jupiter.params.provider.Arguments.of("general.tickIntervalTicks", "10.5"),
				org.junit.jupiter.params.provider.Arguments.of("general.tickIntervalTicks", "true"),
				org.junit.jupiter.params.provider.Arguments.of("general.tickIntervalTicks", "null"),
				org.junit.jupiter.params.provider.Arguments.of("general.tickIntervalTicks", "NaN"),
				org.junit.jupiter.params.provider.Arguments.of("general.schemaVersion", "1.5")
		);
	}

	@Test
	void aWholeNumberWrittenAsDecimalIsAccepted() throws Exception {
		writeDefaultsChanged("general.tickIntervalTicks", "20.0");

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertEquals(20, result.config().get(ConfigOptions.TICK_INTERVAL_TICKS));
	}

	@ParameterizedTest(name = "clamps levelRefreshTicks {0} to {1}")
	@ValueSource(ints = {19, -100, 1201, 100000})
	void levelRefreshTicksOutsideItsRangeAreClamped(int written) throws Exception {
		writeDefaultsChanged("general.levelRefreshTicks", String.valueOf(written));

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		int expected = written < 20 ? 20 : 1200;
		assertEquals(1, result.config().correctionCount());
		assertEquals("general.levelRefreshTicks", result.config().corrections().getFirst().path());
		assertEquals(Reason.OUT_OF_RANGE, result.config().corrections().getFirst().reason());
		assertEquals(expected, result.config().get(ConfigOptions.LEVEL_REFRESH_TICKS));
	}

	@ParameterizedTest(name = "accepts levelRefreshTicks {0}")
	@ValueSource(ints = {20, 200, 1200})
	void levelRefreshTicksAtTheLimitsIsAccepted(int written) throws Exception {
		writeDefaultsChanged("general.levelRefreshTicks", String.valueOf(written));

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertEquals(written, result.config().get(ConfigOptions.LEVEL_REFRESH_TICKS));
	}

	@ParameterizedTest(name = "uses the default for levelRefreshTicks written as {0}")
	@ValueSource(strings = {"\"200\"", "200.5", "true", "null", "NaN"})
	void levelRefreshTicksOfTheWrongTypeUsesTheDefault(String json) throws Exception {
		writeDefaultsChanged("general.levelRefreshTicks", json);

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		assertEquals(1, result.config().correctionCount());
		assertEquals(Reason.WRONG_TYPE, result.config().corrections().getFirst().reason());
		assertEquals(200, result.config().get(ConfigOptions.LEVEL_REFRESH_TICKS));
	}

	@Test
	void aMissingLevelRefreshTicksUsesItsDefaultWithoutAWarning() throws Exception {
		write("{\"general\": {}}");

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertEquals(200, result.config().get(ConfigOptions.LEVEL_REFRESH_TICKS));
	}

	@ParameterizedTest(name = "clamps {0} to {1}")
	@MethodSource("outOfRange")
	void outOfRangeNumbersAreClamped(int written, int expected, String path, String json) throws Exception {
		writeDefaultsChanged(path, json);

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals(path, correction.path());
		assertEquals(Reason.OUT_OF_RANGE, correction.reason());
		assertEquals(String.valueOf(expected), correction.usedValue());
		assertEquals(expected, result.config().get(ConfigOptions.TICK_INTERVAL_TICKS));
	}

	static Stream<org.junit.jupiter.params.provider.Arguments> outOfRange() {
		return Stream.of(
				org.junit.jupiter.params.provider.Arguments.of(0, 1, "general.tickIntervalTicks", "0"),
				org.junit.jupiter.params.provider.Arguments.of(201, 200, "general.tickIntervalTicks", "201"),
				org.junit.jupiter.params.provider.Arguments.of(-5, 1, "general.tickIntervalTicks", "-5"),
				org.junit.jupiter.params.provider.Arguments.of(1, 200, "general.tickIntervalTicks", "1e30")
		);
	}

	@Test
	void unknownKeysAndGroupsAreIgnoredWithAWarning() throws Exception {
		write("{\"general\": {}, \"revenge\": {\"enabled\": true, \"notAnOption\": 32}, \"oldMechanic\": {\"enabled\": true}}");

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		List<Correction> corrections = result.config().corrections();
		assertEquals(2, corrections.size());
		assertEquals(new Correction("revenge.notAnOption", "32", "", Reason.UNKNOWN_KEY, ""), corrections.get(0));
		assertEquals(Correction.unknownGroup("oldMechanic", "{\"enabled\":true}"), corrections.get(1));
		assertDefaults(result.config());
	}

	@Test
	void aGroupThatIsNotAnObjectUsesTheDefaultsOfItsOptions() throws Exception {
		write("{\"revenge\": true}");

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		Correction correction = result.config().corrections().getFirst();
		assertEquals(Reason.GROUP_NOT_OBJECT, correction.reason());
		assertEquals("revenge", correction.path());
		assertEquals("Config group 'revenge' has the value true, but must be an object. The defaults of its options"
				+ " are used instead.", correction.message());
		assertTrue(result.config().get(ConfigOptions.REVENGE_ENABLED));
	}

	@ParameterizedTest(name = "uses the default list for {0}")
	@MethodSource("invalidStageDays")
	void worldStageDaysThatBreakTheRuleUseTheDefault(String json) throws Exception {
		writeDefaultsChanged("general.worldStageDays", json);

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals("general.worldStageDays", correction.path());
		assertEquals(Reason.INVALID, correction.reason());
		assertEquals(List.of(8, 24, 48), result.config().get(ConfigOptions.WORLD_STAGE_DAYS));
	}

	static Stream<String> invalidStageDays() {
		return Stream.of(
				"[24, 8, 48]",          // not increasing
				"[8, 8, 48]",           // equal entries
				"[48, 24, 8]",          // decreasing
				"[8, 24]",              // too short
				"[8, 24, 48, 96]",      // too long
				"[]",                   // empty
				"[-1, 8, 24]",          // below the minimum
				"[8, 24, 100001]",      // above the maximum
				"[8, 24.5, 48]",        // not whole numbers
				"[8, \"24\", 48]",      // wrong type
				"24",                   // not a list
				"null"
		);
	}

	@Test
	void worldStageDaysAtTheLimitsAreAccepted() throws Exception {
		writeDefaultsChanged("general.worldStageDays", "[0, 1, 100000]");

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertEquals(List.of(0, 1, 100000), result.config().get(ConfigOptions.WORLD_STAGE_DAYS));
	}

	@Test
	void invalidJsonIsMovedToABackupAndReplacedWithTheDefaults() throws Exception {
		Path file = write("{ \"general\": { \"tickIntervalTicks\": ");

		LoadResult result = ConfigLoader.load(file, SCHEMA);

		assertEquals(Outcome.REPLACED, result.outcome());
		assertEquals(1, result.errors().size());
		assertTrue(result.errors().getFirst().contains("not valid JSON"), result.errors().getFirst());
		Path backup = directory.resolve("smartmobs.json.bak");
		assertEquals(result.backup(), backup);
		assertEquals("{ \"general\": { \"tickIntervalTicks\": ", Files.readString(backup));
		assertEquals(defaultsJson(), JsonParser.parseString(Files.readString(file())));
		assertDefaults(result.config());
	}

	@ParameterizedTest(name = "replaces a file that holds {0}")
	@MethodSource("notAnObject")
	void aFileThatIsNotAnObjectIsReplaced(String json) throws Exception {
		write(json);

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		assertEquals(Outcome.REPLACED, result.outcome());
		assertNotNull(result.backup());
		assertTrue(Files.exists(directory.resolve("smartmobs.json.bak")));
		assertDefaults(result.config());
	}

	static Stream<String> notAnObject() {
		return Stream.of("", "   ", "[]", "\"text\"", "42", "null", "// comment\n{}");
	}

	@Test
	void anExistingBackupIsNotOverwritten() throws Exception {
		Path first = directory.resolve("smartmobs.json.bak");
		Path second = directory.resolve("smartmobs.json.bak.1");
		Files.writeString(first, "older backup");

		ConfigLoader.load(write("broken"), SCHEMA);
		assertEquals("broken", Files.readString(second));
		assertEquals("older backup", Files.readString(first));

		ConfigLoader.load(write("broken again"), SCHEMA);
		assertEquals("broken again", Files.readString(directory.resolve("smartmobs.json.bak.2")));
		assertEquals("broken", Files.readString(second));
	}

	@Test
	void aNewerSchemaVersionIsReplacedWithAWarning() throws Exception {
		writeDefaultsChanged("general.schemaVersion", "2", "general.tickIntervalTicks", "77");

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		assertEquals(Outcome.REPLACED, result.outcome());
		assertTrue(result.errors().isEmpty());
		assertEquals(directory.resolve("smartmobs.json.bak"), result.backup());
		assertEquals(defaultsJson(), JsonParser.parseString(Files.readString(file())));
		assertEquals(1, result.config().correctionCount());

		Correction correction = result.config().corrections().getFirst();
		assertEquals(Reason.NEWER_SCHEMA, correction.reason());
		assertEquals("general.schemaVersion", correction.path());
		assertEquals("2", correction.badValue());
		assertEquals("1", correction.usedValue());
	}

	@Test
	void aSchemaVersionOutsideTheRangeIsClamped() throws Exception {
		writeDefaultsChanged("general.schemaVersion", "0");

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		assertEquals(Outcome.LOADED, result.outcome());
		assertEquals(1, result.config().get(ConfigOptions.SCHEMA_VERSION_OPTION));
		assertEquals(Reason.OUT_OF_RANGE, result.config().corrections().getFirst().reason());
	}

	@Test
	void loadingAgainInTheSameProcessSeesTheChangedFile() throws Exception {
		Path file = writeDefaultsChanged("general.tickIntervalTicks", "20");
		assertEquals(20, ConfigLoader.load(file, SCHEMA).config().get(ConfigOptions.TICK_INTERVAL_TICKS));

		writeDefaultsChanged("general.tickIntervalTicks", "30", "revenge.enabled", "false");
		SmartMobsConfig reloaded = ConfigLoader.load(file, SCHEMA).config();

		assertEquals(30, reloaded.get(ConfigOptions.TICK_INTERVAL_TICKS));
		assertFalse(reloaded.get(ConfigOptions.REVENGE_ENABLED));
	}

	@Test
	void everyCorrectionNamesTheKeyTheBadValueAndTheValueUsed() throws Exception {
		write("{\"general\": {\"tickIntervalTicks\": 1000, \"worldStageDays\": [1]},"
				+ " \"revenge\": {\"enabled\": \"yes\", \"unknown\": 1}, \"other\": {}}");
		SmartMobsConfig config = ConfigLoader.load(file(), SCHEMA).config();

		assertEquals(5, config.correctionCount());
		for (Correction correction : config.corrections()) {
			String message = correction.message();
			assertTrue(message.contains(correction.path()), message);
			assertTrue(message.contains(correction.badValue()), message);
			if (!correction.usedValue().isEmpty()) {
				assertTrue(message.contains(correction.usedValue()), message);
			}
		}

		assertEquals("Config option 'general.tickIntervalTicks' has the value 1000, which is outside the allowed range "
				+ "(a whole number from 1 to 200). Using 200 instead.", config.corrections().getFirst().message());
		assertEquals("Config option 'general.worldStageDays' has the value [1], which is not a list of 3 whole numbers"
				+ " from 0 to 100000, each greater than the one before. Using [8, 24, 48] (the default) instead.",
				config.corrections().get(1).message());
		assertEquals("Config option 'revenge.enabled' has the value \"yes\", but must be true or false. Using true"
				+ " (the default) instead.", config.corrections().get(2).message());
	}

	@Test
	void readsEveryOptionTypeOfASchema() throws Exception {
		ConfigOption.Decimal chance = new ConfigOption.Decimal("test", "chance", 0.75, 0.0, 1.0);
		ConfigOption.IntList levels = new ConfigOption.IntList("test", "levels", List.of(2, 3), 1, 4, 2, true);
		ConfigOption.StringList ids = new ConfigOption.StringList("test", "ids", List.of("minecraft:zombie"));
		ConfigSchema schema = ConfigSchema.builder()
				.group("test")
				.add(new ConfigOption.Bool("test", "on", true), chance, levels, ids)
				.build();
		Path file = directory.resolve("test.json");
		Files.writeString(file, "{\"test\": {\"on\": false, \"chance\": 1.5, \"levels\": [4, 4], \"ids\": [\"minecraft:creeper\"]}}");

		SmartMobsConfig config = ConfigLoader.load(file, schema).config();

		assertFalse(config.get(new ConfigOption.Bool("test", "on", true)));
		assertEquals(1.0, config.get(chance), "clamped to the maximum");
		assertEquals(List.of(2, 3), config.get(levels), "equal entries are not increasing, so the default is used");
		assertEquals(List.of("minecraft:creeper"), config.get(ids));
		assertEquals(2, config.correctionCount());

		Files.writeString(file, "{\"test\": {\"chance\": 0.1, \"levels\": [3, 4], \"ids\": [\"modid:custom/mob\"]}}");
		SmartMobsConfig valid = ConfigLoader.load(file, schema).config();
		assertEquals(0.1, valid.get(chance));
		assertEquals(List.of(3, 4), valid.get(levels));
		assertEquals(List.of("modid:custom/mob"), valid.get(ids));
		assertTrue(valid.get(new ConfigOption.Bool("test", "on", true)));
	}

	@Test
	void theWrittenFileIsIndentedAndListsStayOnOneLine() throws Exception {
		ConfigLoader.load(file(), SCHEMA);

		String text = Files.readString(file());
		assertEquals("""
				{
				  "general": {
				    "schemaVersion": 1,
				    "tickIntervalTicks": 10,
				    "worldStageDays": [8, 24, 48],
				    "worldAgeStepDays": 24,
				    "levelRefreshTicks": 200,
				    "decisionRetryTicks": 60,
				    "maxDecisionMemory": 4096
				  },
				  "revenge": {
				    "enabled": true,
				    "grudgeMemorySeconds": 45,
				    "revengeRadius": 32,
				    "grudgeMemorySecondsHigh": 90,
				    "revengeRadiusHigh": 48,
				    "grudgeMemorySecondsMax": 180,
				    "revengeRadiusMax": 64,
				    "revengeLevels": [2, 3],
				    "skippedTypes": ["minecraft:wither", "minecraft:warden", "minecraft:zombified_piglin"]
				  },
				  "reinforcements": {
				    "enabled": true,
				    "reinforcementRadius": 16,
				    "reinforcementChance": 0.75,
				    "maxReinforcements": 6,
				    "reinforcementsLevels": [2, 3],
				    "reinforcementChanceHigh": 0.9,
				    "maxReinforcementsHigh": 8,
				    "reinforcementChanceMax": 1.0,
				    "maxReinforcementsMax": 12,
				    "reinforcementChanceNoLeader": 0.5,
				    "maxReinforcementsNoLeader": 2,
				    "leaderChance": 0.05,
				    "leaderChanceMax": 0.3,
				    "mixedGroupsFromStage": 3,
				    "leaderAlertCooldownTicks": 100
				  },
				  "retreat": {
				    "enabled": true,
				    "retreatChance": 0.85,
				    "tryToHide": true,
				    "retreatHealthFraction": 0.35,
				    "retreatDurationTicks": 50,
				    "retreatCooldownTicks": 220,
				    "retreatCooldownTicksHigh": 140,
				    "retreatLevels": [3, 4],
				    "retreatDistance": 14,
				    "retreatSpeed": 1.3,
				    "retreatGiveUpDistance": 28,
				    "skippedTypes": ["minecraft:wither", "minecraft:warden"]
				  },
				  "recover": {
				    "enabled": true,
				    "startChance": 0.8,
				    "recoverHealthFraction": 0.6,
				    "recoverMaxTicks": 200,
				    "recoverSafeDistance": 16,
				    "recoverSpeed": 1.0,
				    "recoverLevels": [4]
				  },
				  "flee": {
				    "enabled": true,
				    "tryToHide": true,
				    "hideChance": 0.85,
				    "passiveFleeRadius": 10,
				    "waryPlayerRadius": 7,
				    "waryPlayerRadiusHigh": 10,
				    "fleeDistance": 10,
				    "fleeSpeed": 1.25,
				    "minFleeTicks": 30,
				    "fleeStopDistance": 15,
				    "fleeMemoryTicks": 200,
				    "waryOfArmedPlayers": true,
				    "fleeCheckTicks": 20,
				    "fleeLevels": [1, 3],
				    "maxAffectedAnimals": 16
				  },
				  "herdAlarm": {
				    "enabled": true,
				    "herdAlarmRadius": 12,
				    "herdAlarmHopDistance": 12,
				    "herdAlarmMax": 8,
				    "herdAlarmCooldownTicks": 100,
				    "herdAlarmLevels": [2]
				  },
				  "giveUp": {
				    "enabled": true,
				    "giveUpChance": 0.9,
				    "giveUpSeconds": 30,
				    "giveUpDistance": 48,
				    "giveUpSecondsHigh": 60,
				    "giveUpDistanceHigh": 96,
				    "giveUpSecondsMax": 120,
				    "giveUpDistanceMax": 192,
				    "giveUpLevels": [3, 4],
				    "giveUpCooldownTicks": 100,
				    "giveUpCheckTicks": 20,
				    "giveUpTrackingRadius": 64,
				    "maxTrackedMobs": 32
				  },
				  "alarmSounds": {
				    "enabled": true,
				    "alarmSoundVolume": 1.0,
				    "alarmSoundCooldownTicks": 40
				  },
				  "search": {
				    "enabled": true,
				    "startChance": 0.85,
				    "searchMemorySeconds": 30,
				    "searchDurationTicks": 100,
				    "searchDurationTicksHigh": 200,
				    "searchRadius": 8,
				    "searchRadiusHigh": 12,
				    "searchSpeed": 1.0,
				    "searchLevels": [2, 4],
				    "searchRequiresLineOfSight": true,
				    "searchAttackPosition": true
				  },
				  "patrol": {
				    "enabled": true,
				    "startChance": 0.8,
				    "patrolRadius": 8,
				    "patrolRadiusHigh": 12,
				    "patrolPoints": 3,
				    "patrolDurationTicks": 200,
				    "patrolDurationTicksHigh": 400,
				    "patrolSpeed": 1.0,
				    "patrolWaypointPauseTicks": 20,
				    "patrolCooldownTicks": 200,
				    "patrolLevels": [3, 4]
				  },
				  "numbers": {
				    "enabled": true,
				    "backOffChance": 0.75,
				    "gatherChance": 0.7,
				    "numbersRadius": 12,
				    "numbersAdvantage": 2,
				    "numbersAdvantageHigh": 1,
				    "numbersLevels": [2, 3],
				    "numbersBackoffTicks": 60,
				    "numbersBackoffDistance": 10,
				    "numbersBackoffSpeed": 1.1,
				    "numbersCooldownTicks": 100,
				    "numbersCheckTicks": 20,
				    "maxAffectedMobs": 16,
				    "numbersGatherEnabled": true,
				    "numbersGatherLevels": [2, 4],
				    "numbersGatherRadius": 12,
				    "numbersGatherGroupSize": 3,
				    "numbersGatherGroupSizeHigh": 4,
				    "numbersGatherLeaderBonus": 2,
				    "numbersGatherWaitTicks": 80,
				    "numbersGatherWaitTicksHigh": 120,
				    "numbersHoldDistance": 6
				  },
				  "placeMemory": {
				    "enabled": true,
				    "detourChance": 0.9,
				    "placeMemoryRadius": 8,
				    "placeMemoryRadiusHigh": 12,
				    "placeMemoryDecaySeconds": 300,
				    "placeMemoryDecaySecondsHigh": 600,
				    "placeMemoryThreshold": 3,
				    "placeMemoryCheckTicks": 20,
				    "placeMemoryCheckRadius": 16,
				    "placeMemorySpeed": 1.0,
				    "placeMemoryDetourTicks": 100,
				    "placeMemoryLevels": [2, 4],
				    "maxRememberedSpots": 256,
				    "maxAffectedMonsters": 16
				  },
				  "villageShelter": {
				    "enabled": true,
				    "startChance": 0.9,
				    "golemSearchRadius": 24,
				    "golemSearchRadiusHigh": 32,
				    "villagerShelterDuration": 200,
				    "villagerShelterCooldownTicks": 100,
				    "villagerRunSpeed": 1.2,
				    "villageShelterLevels": [2, 3],
				    "villageShelterCheckTicks": 20,
				    "maxAffectedVillagers": 16
				  },
				  "battleLines": {
				    "enabled": true,
				    "startChance": 0.85,
				    "leaderRadius": 16,
				    "leaderRadiusHigh": 24,
				    "rangedStandoffDistance": 8,
				    "rangedStandoffDistanceHigh": 12,
				    "maxLineAllies": 4,
				    "meleeCohesionEnabled": true,
				    "cohesionRadius": 6,
				    "battleLinesRadius": 24,
				    "battleLinesSpeed": 1.1,
				    "battleLinesLevels": [2, 3],
				    "battleLinesCheckTicks": 20,
				    "maxAffectedMonsters": 16
				  },
				  "sunShelter": {
				    "enabled": true,
				    "startChance": 0.9,
				    "sunShelterRadius": 8,
				    "sunShelterRadiusHigh": 12,
				    "sunShelterSearchTicks": 40,
				    "sunShelterSpeed": 1.1,
				    "sunShelterLevels": [2, 3],
				    "sunShelterCooldownTicks": 60,
				    "maxAffectedSunMobs": 16
				  },
				  "safePathing": {
				    "enabled": true,
				    "safePathMaxDrop": 3
				  },
				  "threat": {
				    "enabled": false,
				    "hesitateChance": 0.6,
				    "backOffChance": 0.75,
				    "threatArmourWeight": 0.5,
				    "threatAllyWeight": 0.5,
				    "threatBackOffMargin": 1.0,
				    "threatHesitationTicks": 40,
				    "threatBackOffTicks": 60,
				    "threatBackOffDistance": 10,
				    "threatCooldownTicks": 100,
				    "threatAllyRadius": 12,
				    "threatAssessRadius": 12,
				    "threatAssessRadiusHigh": 16,
				    "threatLevels": [3, 4],
				    "threatCheckTicks": 20,
				    "maxAssessedMonsters": 16
				  },
				  "kiting": {
				    "enabled": false,
				    "startChance": 0.85,
				    "rangedMinDistance": 4,
				    "rangedMaxDistance": 12,
				    "rangedMaxDistanceHigh": 16,
				    "rangedKiteSpeed": 1.1,
				    "kitingLevels": [2, 3],
				    "kitingCheckTicks": 20,
				    "maxAffectedArchers": 16
				  },
				  "ambush": {
				    "enabled": false,
				    "ambushMinDistance": 6,
				    "ambushMaxDistance": 16,
				    "ambushChance": 0.25,
				    "ambushChanceHigh": 0.5,
				    "ambushWaitTicks": 100,
				    "ambushCooldownTicks": 200,
				    "ambushRepositionRadius": 6,
				    "ambushRepositionRadiusHigh": 8,
				    "ambushSpeed": 1.0,
				    "ambushLevels": [3, 4],
				    "ambushCheckTicks": 20,
				    "maxAffectedCreepers": 8
				  },
				  "coverApproach": {
				    "enabled": false,
				    "startChance": 0.8,
				    "coverSearchRadius": 8,
				    "coverSearchRadiusHigh": 12,
				    "coverMinDistance": 4,
				    "coverMaxDetour": 12,
				    "coverSpeed": 1.1,
				    "coverLevels": [2, 4],
				    "coverCheckTicks": 20,
				    "coverQueryRadius": 24,
				    "coverStallTicks": 40,
				    "coverCooldownTicks": 100,
				    "maxAffectedMonsters": 16
				  },
				  "flank": {
				    "enabled": true,
				    "startChance": 0.85,
				    "flankLeaderRadius": 16,
				    "flankLeaderRadiusHigh": 24,
				    "flankRadius": 12,
				    "flankAngleSpread": 180.0,
				    "maxFlankers": 6,
				    "maxFlankersHigh": 8,
				    "flankSpeed": 1.1,
				    "flankLevels": [2, 3],
				    "flankCheckTicks": 20,
				    "flankQueryRadius": 24,
				    "maxAffectedMonsters": 16
				  },
				  "packHunt": {
				    "enabled": true,
				    "cutOffChance": 0.8,
				    "packHuntRadius": 16,
				    "packHuntRadiusHigh": 20,
				    "packHuntMax": 4,
				    "packHuntMaxHigh": 6,
				    "packHuntPreyTypes": ["minecraft:sheep", "minecraft:rabbit", "minecraft:chicken"],
				    "packHuntSpeed": 1.1,
				    "packHuntInterceptDistance": 4,
				    "packHuntLevels": [2, 3],
				    "packHuntCheckTicks": 20,
				    "packHuntQueryRadius": 24,
				    "maxAffectedHunters": 16
				  },
				  "dodge": {
				    "enabled": false,
				    "dodgeChance": 0.35,
				    "dodgeChanceHigh": 0.5,
				    "dodgeRadius": 3,
				    "dodgeRadiusHigh": 4,
				    "dodgeDistance": 2.5,
				    "dodgeSpeed": 1.3,
				    "dodgeLookaheadTicks": 5,
				    "dodgeCooldownTicks": 40,
				    "dodgeLevels": [2, 3],
				    "dodgeCheckTicks": 5,
				    "dodgeQueryRadius": 16,
				    "maxProjectiles": 32,
				    "maxDodgingMobs": 8
				  },
				  "breach": {
				    "enabled": true,
				    "orderChance": 0.9,
				    "breachLeaderRadius": 16,
				    "breachLeaderRadiusHigh": 24,
				    "breachMinGroup": 3,
				    "breachGroupRadius": 8,
				    "breachRadius": 6,
				    "breachRadiusHigh": 8,
				    "breachMaxBlastResistance": 3.0,
				    "breachMaxBlastResistanceHigh": 6.0,
				    "breachSpeed": 1.1,
				    "breachLevels": [2, 3],
				    "breachCheckTicks": 20,
				    "breachQueryRadius": 24,
				    "maxAffectedCreepers": 8,
				    "breachLastSeenSeconds": 30
				  },
				  "leader": {
				    "enabled": true,
				    "leaderKeepDistance": 10,
				    "leaderFollowBand": 4,
				    "leaderSpeed": 1.0,
				    "leaderCheckTicks": 20,
				    "leaderQueryRadius": 32,
				    "maxAffectedLeaders": 8
				  },
				  "debug": {
				    "enabled": false,
				    "toChat": true,
				    "toServerLog": true,
				    "chatRadius": 32,
				    "chatCooldownTicks": 20,
				    "mechanics": []
				  }
				}
				""", text);
		JsonElement parsed = JsonParser.parseString(text);
		assertTrue(parsed.getAsJsonObject().get("general").getAsJsonObject().get("tickIntervalTicks") instanceof JsonPrimitive);
		assertTrue(parsed.getAsJsonObject().get("general").getAsJsonObject().get("worldStageDays") instanceof JsonArray);
	}

	@Test
	void theRealSchemaStartsWithTheDocumentedDefaults() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(SCHEMA);

		assertEquals(1, ConfigOptions.SCHEMA_VERSION);
		assertEquals(List.of("general", "revenge", "reinforcements", "retreat", "recover", "flee", "herdAlarm",
				"giveUp", "alarmSounds", "search", "patrol", "numbers", "placeMemory", "villageShelter", "battleLines",
				"sunShelter", "safePathing", "threat", "kiting", "ambush", "coverApproach", "flank", "packHunt", "dodge",
				"breach", "leader", "debug"),
				SCHEMA.groups());
		assertEquals(10, defaults.get(ConfigOptions.TICK_INTERVAL_TICKS));
		assertEquals(List.of(8, 24, 48), defaults.get(ConfigOptions.WORLD_STAGE_DAYS));
		assertEquals(24, defaults.get(ConfigOptions.WORLD_AGE_STEP_DAYS));
		assertEquals(1, ConfigOptions.WORLD_AGE_STEP_DAYS.min());
		assertEquals(1000, ConfigOptions.WORLD_AGE_STEP_DAYS.max());
		assertTrue(defaults.get(ConfigOptions.REVENGE_ENABLED));
		assertTrue(defaults.get(ConfigOptions.REINFORCEMENTS_ENABLED));
		assertTrue(defaults.get(ConfigOptions.RETREAT_ENABLED));
		assertTrue(defaults.get(ConfigOptions.RETREAT_TRY_TO_HIDE));
		assertTrue(defaults.get(ConfigOptions.FLEE_ENABLED));
		assertTrue(defaults.get(ConfigOptions.FLEE_TRY_TO_HIDE));
		assertTrue(defaults.get(ConfigOptions.SAFE_PATHING_ENABLED));
		assertEquals(3, defaults.get(ConfigOptions.SAFE_PATH_MAX_DROP));
		assertEquals(1, ConfigOptions.SCHEMA_VERSION_OPTION.min());
		assertEquals(200, ConfigOptions.TICK_INTERVAL_TICKS.max());
		assertEquals(200, defaults.get(ConfigOptions.LEVEL_REFRESH_TICKS));
		assertEquals(20, ConfigOptions.LEVEL_REFRESH_TICKS.min());
		assertEquals(1200, ConfigOptions.LEVEL_REFRESH_TICKS.max());
		assertEquals("general", ConfigOptions.LEVEL_REFRESH_TICKS.group());
		assertEquals("levelRefreshTicks", ConfigOptions.LEVEL_REFRESH_TICKS.key());
	}

	@Test
	void theReinforcementsOptionsHaveTheDocumentedDefaultsAndRanges() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(SCHEMA);

		assertTrue(defaults.get(ConfigOptions.REINFORCEMENTS_ENABLED));
		assertEquals(16, defaults.get(ConfigOptions.REINFORCEMENT_RADIUS));
		assertEquals(0.75, defaults.get(ConfigOptions.REINFORCEMENT_CHANCE));
		assertEquals(6, defaults.get(ConfigOptions.MAX_REINFORCEMENTS));
		assertEquals(List.of(2, 3), defaults.get(ConfigOptions.REINFORCEMENTS_LEVELS));
		assertEquals(0.9, defaults.get(ConfigOptions.REINFORCEMENT_CHANCE_HIGH));
		assertEquals(8, defaults.get(ConfigOptions.MAX_REINFORCEMENTS_HIGH));
		assertEquals(1.0, defaults.get(ConfigOptions.REINFORCEMENT_CHANCE_MAX));
		assertEquals(12, defaults.get(ConfigOptions.MAX_REINFORCEMENTS_MAX));
		assertEquals(0.5, defaults.get(ConfigOptions.REINFORCEMENT_CHANCE_NO_LEADER));
		assertEquals(2, defaults.get(ConfigOptions.MAX_REINFORCEMENTS_NO_LEADER));
		assertEquals(0.05, defaults.get(ConfigOptions.LEADER_CHANCE));
		assertEquals(0.30, defaults.get(ConfigOptions.LEADER_CHANCE_MAX));
		assertEquals(3, defaults.get(ConfigOptions.MIXED_GROUPS_FROM_STAGE));
		assertEquals(1, ConfigOptions.MIXED_GROUPS_FROM_STAGE.min());
		assertEquals(4, ConfigOptions.MIXED_GROUPS_FROM_STAGE.max());
		assertEquals(100, defaults.get(ConfigOptions.LEADER_ALERT_COOLDOWN_TICKS));
		assertEquals(1, ConfigOptions.LEADER_ALERT_COOLDOWN_TICKS.min());
		assertEquals(1200, ConfigOptions.LEADER_ALERT_COOLDOWN_TICKS.max());

		assertEquals("reinforcements", ConfigOptions.REINFORCEMENT_RADIUS.group());
		assertEquals("reinforcementRadius", ConfigOptions.REINFORCEMENT_RADIUS.key());
		assertEquals(1, ConfigOptions.REINFORCEMENT_RADIUS.min());
		assertEquals(64, ConfigOptions.REINFORCEMENT_RADIUS.max());
		assertEquals("reinforcementChance", ConfigOptions.REINFORCEMENT_CHANCE.key());
		assertEquals("maxReinforcements", ConfigOptions.MAX_REINFORCEMENTS.key());
		assertEquals("reinforcementsLevels", ConfigOptions.REINFORCEMENTS_LEVELS.key());
		assertEquals("reinforcementChanceHigh", ConfigOptions.REINFORCEMENT_CHANCE_HIGH.key());
		assertEquals("maxReinforcementsHigh", ConfigOptions.MAX_REINFORCEMENTS_HIGH.key());
		assertEquals("leaderChance", ConfigOptions.LEADER_CHANCE.key());
		assertEquals("leaderChanceMax", ConfigOptions.LEADER_CHANCE_MAX.key());
		assertEquals("reinforcementChanceNoLeader", ConfigOptions.REINFORCEMENT_CHANCE_NO_LEADER.key());
		assertEquals("maxReinforcementsNoLeader", ConfigOptions.MAX_REINFORCEMENTS_NO_LEADER.key());
		assertEquals("mixedGroupsFromStage", ConfigOptions.MIXED_GROUPS_FROM_STAGE.key());
		assertEquals("reinforcementChanceMax", ConfigOptions.REINFORCEMENT_CHANCE_MAX.key());
		assertEquals("maxReinforcementsMax", ConfigOptions.MAX_REINFORCEMENTS_MAX.key());
	}

	@Test
	void reinforcementOptionsThatAreOutOfRangeOrBreakTheirRuleAreCorrected() throws Exception {
		writeDefaultsChanged(
				"reinforcements.enabled", "false",
				"reinforcements.reinforcementRadius", "65",
				"reinforcements.reinforcementChance", "1.5",
				"reinforcements.maxReinforcements", "0",
				"reinforcements.reinforcementsLevels", "[3, 3]",
				"reinforcements.reinforcementChanceHigh", "-0.1",
				"reinforcements.maxReinforcementsHigh", "129",
				"reinforcements.leaderChance", "2.0",
				"reinforcements.leaderChanceMax", "2.0",
				"reinforcements.reinforcementChanceMax", "1.5",
				"reinforcements.maxReinforcementsMax", "200",
				"reinforcements.reinforcementChanceNoLeader", "-0.1",
				"reinforcements.maxReinforcementsNoLeader", "0",
				"reinforcements.mixedGroupsFromStage", "5");

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		SmartMobsConfig config = result.config();
		assertEquals(13, config.correctionCount());
		assertFalse(config.get(ConfigOptions.REINFORCEMENTS_ENABLED));
		assertEquals(64, config.get(ConfigOptions.REINFORCEMENT_RADIUS), "clamped to the maximum");
		assertEquals(1.0, config.get(ConfigOptions.REINFORCEMENT_CHANCE), "clamped to the maximum");
		assertEquals(1, config.get(ConfigOptions.MAX_REINFORCEMENTS), "clamped to the minimum");
		assertEquals(List.of(2, 3), config.get(ConfigOptions.REINFORCEMENTS_LEVELS), "equal entries use the default");
		assertEquals(0.0, config.get(ConfigOptions.REINFORCEMENT_CHANCE_HIGH), "clamped to the minimum");
		assertEquals(128, config.get(ConfigOptions.MAX_REINFORCEMENTS_HIGH), "clamped to the maximum");
		assertEquals(1.0, config.get(ConfigOptions.LEADER_CHANCE), "clamped to the maximum");
		assertEquals(1.0, config.get(ConfigOptions.LEADER_CHANCE_MAX), "clamped to the maximum");
		assertEquals(1.0, config.get(ConfigOptions.REINFORCEMENT_CHANCE_MAX), "clamped to the maximum");
		assertEquals(128, config.get(ConfigOptions.MAX_REINFORCEMENTS_MAX), "clamped to the maximum");
		assertEquals(0.0, config.get(ConfigOptions.REINFORCEMENT_CHANCE_NO_LEADER), "clamped to the minimum");
		assertEquals(1, config.get(ConfigOptions.MAX_REINFORCEMENTS_NO_LEADER), "clamped to the minimum");
		assertEquals(4, config.get(ConfigOptions.MIXED_GROUPS_FROM_STAGE), "clamped to the maximum");
	}

	@Test
	void validReinforcementOptionsAreRead() throws Exception {
		writeDefaultsChanged(
				"reinforcements.enabled", "false",
				"reinforcements.reinforcementRadius", "20",
				"reinforcements.reinforcementChance", "0.5",
				"reinforcements.maxReinforcements", "4",
				"reinforcements.reinforcementsLevels", "[3, 4]",
				"reinforcements.reinforcementChanceHigh", "0.8",
				"reinforcements.maxReinforcementsHigh", "10",
				"reinforcements.leaderChance", "0.10",
				"reinforcements.leaderChanceMax", "0.40",
				"reinforcements.reinforcementChanceMax", "0.95",
				"reinforcements.maxReinforcementsMax", "16",
				"reinforcements.reinforcementChanceNoLeader", "0.4",
				"reinforcements.maxReinforcementsNoLeader", "3",
				"reinforcements.mixedGroupsFromStage", "2");

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		assertEquals(0, result.config().correctionCount());
		SmartMobsConfig config = result.config();
		assertFalse(config.get(ConfigOptions.REINFORCEMENTS_ENABLED));
		assertEquals(20, config.get(ConfigOptions.REINFORCEMENT_RADIUS));
		assertEquals(0.5, config.get(ConfigOptions.REINFORCEMENT_CHANCE));
		assertEquals(4, config.get(ConfigOptions.MAX_REINFORCEMENTS));
		assertEquals(List.of(3, 4), config.get(ConfigOptions.REINFORCEMENTS_LEVELS));
		assertEquals(0.8, config.get(ConfigOptions.REINFORCEMENT_CHANCE_HIGH));
		assertEquals(10, config.get(ConfigOptions.MAX_REINFORCEMENTS_HIGH));
		assertEquals(0.10, config.get(ConfigOptions.LEADER_CHANCE));
		assertEquals(0.40, config.get(ConfigOptions.LEADER_CHANCE_MAX));
		assertEquals(0.95, config.get(ConfigOptions.REINFORCEMENT_CHANCE_MAX));
		assertEquals(16, config.get(ConfigOptions.MAX_REINFORCEMENTS_MAX));
		assertEquals(0.4, config.get(ConfigOptions.REINFORCEMENT_CHANCE_NO_LEADER));
		assertEquals(3, config.get(ConfigOptions.MAX_REINFORCEMENTS_NO_LEADER));
		assertEquals(2, config.get(ConfigOptions.MIXED_GROUPS_FROM_STAGE));
	}

	@Test
	void theFleeOptionsHaveTheDocumentedDefaultsAndRanges() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(SCHEMA);

		assertTrue(defaults.get(ConfigOptions.FLEE_TRY_TO_HIDE));
		assertEquals("tryToHide", ConfigOptions.FLEE_TRY_TO_HIDE.key());
		assertEquals(10, defaults.get(ConfigOptions.PASSIVE_FLEE_RADIUS));
		assertEquals(7, defaults.get(ConfigOptions.WARY_PLAYER_RADIUS));
		assertEquals(10, defaults.get(ConfigOptions.WARY_PLAYER_RADIUS_HIGH));
		assertEquals(10, defaults.get(ConfigOptions.FLEE_DISTANCE));
		assertEquals(1.25, defaults.get(ConfigOptions.FLEE_SPEED));
		assertEquals(30, defaults.get(ConfigOptions.FLEE_MIN_TICKS));
		assertEquals(15, defaults.get(ConfigOptions.FLEE_STOP_DISTANCE));
		assertEquals(200, defaults.get(ConfigOptions.FLEE_MEMORY_TICKS));
		assertTrue(defaults.get(ConfigOptions.WARY_OF_ARMED_PLAYERS));
		assertEquals(20, defaults.get(ConfigOptions.FLEE_CHECK_TICKS));
		assertEquals(List.of(1, 3), defaults.get(ConfigOptions.FLEE_LEVELS));
		assertEquals(16, defaults.get(ConfigOptions.MAX_AFFECTED_ANIMALS));

		assertEquals("flee", ConfigOptions.PASSIVE_FLEE_RADIUS.group());
		assertEquals(2, ConfigOptions.FLEE_CHECK_TICKS.min());
		assertEquals(200, ConfigOptions.FLEE_CHECK_TICKS.max());
		assertEquals("fleeCheckTicks", ConfigOptions.FLEE_CHECK_TICKS.key());
		assertEquals("waryPlayerRadiusHigh", ConfigOptions.WARY_PLAYER_RADIUS_HIGH.key());
		assertEquals("fleeLevels", ConfigOptions.FLEE_LEVELS.key());
	}

	@Test
	void theRevengeOptionsHaveTheDocumentedDefaultsAndRanges() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(SCHEMA);

		assertTrue(defaults.get(ConfigOptions.REVENGE_ENABLED));
		assertEquals(45, defaults.get(ConfigOptions.REVENGE_GRUDGE_MEMORY_SECONDS));
		assertEquals(32, defaults.get(ConfigOptions.REVENGE_RADIUS));
		assertEquals(90, defaults.get(ConfigOptions.REVENGE_GRUDGE_MEMORY_SECONDS_HIGH));
		assertEquals(48, defaults.get(ConfigOptions.REVENGE_RADIUS_HIGH));
		assertEquals(180, defaults.get(ConfigOptions.REVENGE_GRUDGE_MEMORY_SECONDS_MAX));
		assertEquals(64, defaults.get(ConfigOptions.REVENGE_RADIUS_MAX));
		assertEquals(List.of(2, 3), defaults.get(ConfigOptions.REVENGE_LEVELS));
		assertEquals(List.of("minecraft:wither", "minecraft:warden", "minecraft:zombified_piglin"),
				defaults.get(ConfigOptions.REVENGE_SKIPPED_TYPES));

		assertEquals("revenge", ConfigOptions.REVENGE_GRUDGE_MEMORY_SECONDS.group());
		assertEquals("grudgeMemorySeconds", ConfigOptions.REVENGE_GRUDGE_MEMORY_SECONDS.key());
		assertEquals(1, ConfigOptions.REVENGE_GRUDGE_MEMORY_SECONDS.min());
		assertEquals(300, ConfigOptions.REVENGE_GRUDGE_MEMORY_SECONDS.max());
		assertEquals("revengeRadius", ConfigOptions.REVENGE_RADIUS.key());
		assertEquals(1, ConfigOptions.REVENGE_RADIUS.min());
		assertEquals(64, ConfigOptions.REVENGE_RADIUS.max());
		assertEquals("grudgeMemorySecondsHigh", ConfigOptions.REVENGE_GRUDGE_MEMORY_SECONDS_HIGH.key());
		assertEquals("revengeRadiusHigh", ConfigOptions.REVENGE_RADIUS_HIGH.key());
		assertEquals("grudgeMemorySecondsMax", ConfigOptions.REVENGE_GRUDGE_MEMORY_SECONDS_MAX.key());
		assertEquals("revengeRadiusMax", ConfigOptions.REVENGE_RADIUS_MAX.key());
		assertEquals("revengeLevels", ConfigOptions.REVENGE_LEVELS.key());
		assertEquals("skippedTypes", ConfigOptions.REVENGE_SKIPPED_TYPES.key());
	}

	@Test
	void revengeOptionsThatAreOutOfRangeOrBreakTheirRuleAreCorrected() throws Exception {
		writeDefaultsChanged(
				"revenge.enabled", "false",
				"revenge.grudgeMemorySeconds", "0",
				"revenge.revengeRadius", "65",
				"revenge.grudgeMemorySecondsHigh", "301",
				"revenge.revengeRadiusHigh", "0",
				"revenge.grudgeMemorySecondsMax", "301",
				"revenge.revengeRadiusMax", "0",
				"revenge.revengeLevels", "[3, 3]");

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		SmartMobsConfig config = result.config();
		assertEquals(7, config.correctionCount());
		assertFalse(config.get(ConfigOptions.REVENGE_ENABLED));
		assertEquals(1, config.get(ConfigOptions.REVENGE_GRUDGE_MEMORY_SECONDS), "clamped to the minimum");
		assertEquals(64, config.get(ConfigOptions.REVENGE_RADIUS), "clamped to the maximum");
		assertEquals(300, config.get(ConfigOptions.REVENGE_GRUDGE_MEMORY_SECONDS_HIGH), "clamped to the maximum");
		assertEquals(1, config.get(ConfigOptions.REVENGE_RADIUS_HIGH), "clamped to the minimum");
		assertEquals(300, config.get(ConfigOptions.REVENGE_GRUDGE_MEMORY_SECONDS_MAX), "clamped to the maximum");
		assertEquals(1, config.get(ConfigOptions.REVENGE_RADIUS_MAX), "clamped to the minimum");
		assertEquals(List.of(2, 3), config.get(ConfigOptions.REVENGE_LEVELS), "equal entries use the default");
	}

	@Test
	void validRevengeOptionsAreRead() throws Exception {
		writeDefaultsChanged(
				"revenge.enabled", "false",
				"revenge.grudgeMemorySeconds", "30",
				"revenge.revengeRadius", "20",
				"revenge.grudgeMemorySecondsHigh", "120",
				"revenge.revengeRadiusHigh", "40",
				"revenge.grudgeMemorySecondsMax", "200",
				"revenge.revengeRadiusMax", "60",
				"revenge.revengeLevels", "[3, 4]",
				"revenge.skippedTypes", "[\"minecraft:zombie\", \"mymod:boss/zombie\"]");

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		assertEquals(0, result.config().correctionCount());
		SmartMobsConfig config = result.config();
		assertFalse(config.get(ConfigOptions.REVENGE_ENABLED));
		assertEquals(30, config.get(ConfigOptions.REVENGE_GRUDGE_MEMORY_SECONDS));
		assertEquals(20, config.get(ConfigOptions.REVENGE_RADIUS));
		assertEquals(120, config.get(ConfigOptions.REVENGE_GRUDGE_MEMORY_SECONDS_HIGH));
		assertEquals(40, config.get(ConfigOptions.REVENGE_RADIUS_HIGH));
		assertEquals(200, config.get(ConfigOptions.REVENGE_GRUDGE_MEMORY_SECONDS_MAX));
		assertEquals(60, config.get(ConfigOptions.REVENGE_RADIUS_MAX));
		assertEquals(List.of(3, 4), config.get(ConfigOptions.REVENGE_LEVELS));
		assertEquals(List.of("minecraft:zombie", "mymod:boss/zombie"), config.get(ConfigOptions.REVENGE_SKIPPED_TYPES));
	}

	@ParameterizedTest(name = "falls back to the default skippedTypes for {0}")
	@ValueSource(strings = {
			"\"minecraft:zombie\"",
			"1",
			"null",
			"{}",
			"[1]",
			"[true]",
			"[null]",
			"[\"minecraft:zombie\", 2]",
			"[\"Zombie\"]",
			"[\"zombie\"]",
			"[\"minecraft:\"]",
			"[\":zombie\"]",
			"[\"minecraft:zombie\", \"no colon\"]",
			"[\"minecraft:zombie\", \"minecraft:bad space\"]"
	})
	void skippedTypesOfTheWrongTypeOrWithANonIdentifierEntryUseTheDefault(String json) throws Exception {
		writeDefaultsChanged("revenge.skippedTypes", json);

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals("revenge.skippedTypes", correction.path());
		assertEquals(Reason.INVALID, correction.reason());
		assertEquals(List.of("minecraft:wither", "minecraft:warden", "minecraft:zombified_piglin"),
				result.config().get(ConfigOptions.REVENGE_SKIPPED_TYPES));
	}

	@Test
	void anEmptySkippedTypesListIsAccepted() throws Exception {
		writeDefaultsChanged("revenge.skippedTypes", "[]");

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertEquals(List.of(), result.config().get(ConfigOptions.REVENGE_SKIPPED_TYPES));
	}

	@Test
	void retreatSkippedTypesOfTheWrongTypeOrWithANonIdentifierEntryUseTheDefault() throws Exception {
		writeDefaultsChanged("retreat.skippedTypes", "[\"Zombie\"]");

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals("retreat.skippedTypes", correction.path());
		assertEquals(Reason.INVALID, correction.reason());
		assertEquals(List.of("minecraft:wither", "minecraft:warden"),
				result.config().get(ConfigOptions.RETREAT_SKIPPED_TYPES));
	}

	@Test
	void anEmptyRetreatSkippedTypesListIsAccepted() throws Exception {
		writeDefaultsChanged("retreat.skippedTypes", "[]");

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertEquals(List.of(), result.config().get(ConfigOptions.RETREAT_SKIPPED_TYPES));
	}

	@Test
	void aStringListOptionRejectsAnInvalidDefault() {
		assertThrows(IllegalArgumentException.class,
				() -> new ConfigOption.StringList("test", "ids", List.of("not an id")));
	}

	@Test
	void theHerdAlarmOptionsHaveTheDocumentedDefaultsAndRanges() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(SCHEMA);

		assertTrue(defaults.get(ConfigOptions.HERD_ALARM_ENABLED));
		assertEquals(12, defaults.get(ConfigOptions.HERD_ALARM_RADIUS));
		assertEquals(12, defaults.get(ConfigOptions.HERD_ALARM_HOP_DISTANCE));
		assertEquals(8, defaults.get(ConfigOptions.HERD_ALARM_MAX));
		assertEquals(100, defaults.get(ConfigOptions.HERD_ALARM_COOLDOWN_TICKS));
		assertEquals(List.of(2), defaults.get(ConfigOptions.HERD_ALARM_LEVELS));

		assertEquals("herdAlarm", ConfigOptions.HERD_ALARM_ENABLED.group());
		assertEquals("herdAlarmRadius", ConfigOptions.HERD_ALARM_RADIUS.key());
		assertEquals(1, ConfigOptions.HERD_ALARM_RADIUS.min());
		assertEquals(64, ConfigOptions.HERD_ALARM_RADIUS.max());
		assertEquals("herdAlarmHopDistance", ConfigOptions.HERD_ALARM_HOP_DISTANCE.key());
		assertEquals(1, ConfigOptions.HERD_ALARM_HOP_DISTANCE.min());
		assertEquals(64, ConfigOptions.HERD_ALARM_HOP_DISTANCE.max());
		assertEquals("herdAlarmMax", ConfigOptions.HERD_ALARM_MAX.key());
		assertEquals(1, ConfigOptions.HERD_ALARM_MAX.min());
		assertEquals(128, ConfigOptions.HERD_ALARM_MAX.max());
		assertEquals("herdAlarmCooldownTicks", ConfigOptions.HERD_ALARM_COOLDOWN_TICKS.key());
		assertEquals(1, ConfigOptions.HERD_ALARM_COOLDOWN_TICKS.min());
		assertEquals(1200, ConfigOptions.HERD_ALARM_COOLDOWN_TICKS.max());
		assertEquals("herdAlarmLevels", ConfigOptions.HERD_ALARM_LEVELS.key());
		assertEquals(1, ConfigOptions.HERD_ALARM_LEVELS.min());
		assertEquals(4, ConfigOptions.HERD_ALARM_LEVELS.max());
		assertEquals(1, ConfigOptions.HERD_ALARM_LEVELS.size());
	}

	@Test
	void herdAlarmOptionsThatAreOutOfRangeAreCorrectedAndValidOnesRead() throws Exception {
		writeDefaultsChanged(
				"herdAlarm.enabled", "false",
				"herdAlarm.herdAlarmRadius", "99",
				"herdAlarm.herdAlarmHopDistance", "99",
				"herdAlarm.herdAlarmMax", "0",
				"herdAlarm.herdAlarmCooldownTicks", "5000",
				"herdAlarm.herdAlarmLevels", "[1, 2]");

		LoadResult corrected = ConfigLoader.load(file(), SCHEMA);

		assertEquals(5, corrected.config().correctionCount());
		assertFalse(corrected.config().get(ConfigOptions.HERD_ALARM_ENABLED));
		assertEquals(64, corrected.config().get(ConfigOptions.HERD_ALARM_RADIUS), "clamped to the maximum");
		assertEquals(64, corrected.config().get(ConfigOptions.HERD_ALARM_HOP_DISTANCE), "clamped to the maximum");
		assertEquals(1, corrected.config().get(ConfigOptions.HERD_ALARM_MAX), "clamped to the minimum");
		assertEquals(1200, corrected.config().get(ConfigOptions.HERD_ALARM_COOLDOWN_TICKS), "clamped to the maximum");
		assertEquals(List.of(2), corrected.config().get(ConfigOptions.HERD_ALARM_LEVELS), "wrong length uses the default");
	}

	@Test
	void fleeOptionsThatAreOutOfRangeOrBreakTheirRuleAreCorrected() throws Exception {
		writeDefaultsChanged(
				"flee.fleeCheckTicks", "1",
				"flee.fleeSpeed", "9.0",
				"flee.fleeLevels", "[4, 4]",
				"flee.minFleeTicks", "0");

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		SmartMobsConfig config = result.config();
		assertEquals(4, config.correctionCount());
		assertEquals(2, config.get(ConfigOptions.FLEE_CHECK_TICKS), "clamped to the minimum");
		assertEquals(3.0, config.get(ConfigOptions.FLEE_SPEED), "clamped to the maximum");
		assertEquals(List.of(1, 3), config.get(ConfigOptions.FLEE_LEVELS), "equal entries use the default");
		assertEquals(1, config.get(ConfigOptions.FLEE_MIN_TICKS), "clamped to the minimum");
	}

	@Test
	void validFleeOptionsAreRead() throws Exception {
		writeDefaultsChanged(
				"flee.enabled", "false",
				"flee.passiveFleeRadius", "12",
				"flee.waryPlayerRadius", "5",
				"flee.waryPlayerRadiusHigh", "9",
				"flee.fleeDistance", "8",
				"flee.fleeSpeed", "1.1",
				"flee.minFleeTicks", "40",
				"flee.fleeStopDistance", "18",
				"flee.fleeMemoryTicks", "120",
				"flee.waryOfArmedPlayers", "false",
				"flee.fleeCheckTicks", "40",
				"flee.fleeLevels", "[3, 4]",
				"flee.maxAffectedAnimals", "8");

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		assertEquals(0, result.config().correctionCount());
		SmartMobsConfig config = result.config();
		assertFalse(config.get(ConfigOptions.FLEE_ENABLED));
		assertEquals(12, config.get(ConfigOptions.PASSIVE_FLEE_RADIUS));
		assertEquals(5, config.get(ConfigOptions.WARY_PLAYER_RADIUS));
		assertEquals(9, config.get(ConfigOptions.WARY_PLAYER_RADIUS_HIGH));
		assertEquals(8, config.get(ConfigOptions.FLEE_DISTANCE));
		assertEquals(1.1, config.get(ConfigOptions.FLEE_SPEED));
		assertEquals(40, config.get(ConfigOptions.FLEE_MIN_TICKS));
		assertEquals(18, config.get(ConfigOptions.FLEE_STOP_DISTANCE));
		assertEquals(120, config.get(ConfigOptions.FLEE_MEMORY_TICKS));
		assertFalse(config.get(ConfigOptions.WARY_OF_ARMED_PLAYERS));
		assertEquals(40, config.get(ConfigOptions.FLEE_CHECK_TICKS));
		assertEquals(List.of(3, 4), config.get(ConfigOptions.FLEE_LEVELS));
		assertEquals(8, config.get(ConfigOptions.MAX_AFFECTED_ANIMALS));
	}

	@Test
	void theRetreatOptionsHaveTheDocumentedDefaultsAndRanges() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(SCHEMA);

		assertTrue(defaults.get(ConfigOptions.RETREAT_ENABLED));
		assertTrue(defaults.get(ConfigOptions.RETREAT_TRY_TO_HIDE));
		assertEquals("tryToHide", ConfigOptions.RETREAT_TRY_TO_HIDE.key());
		assertEquals(0.35, defaults.get(ConfigOptions.RETREAT_HEALTH_FRACTION));
		assertEquals(50, defaults.get(ConfigOptions.RETREAT_DURATION_TICKS));
		assertEquals(220, defaults.get(ConfigOptions.RETREAT_COOLDOWN_TICKS));
		assertEquals(140, defaults.get(ConfigOptions.RETREAT_COOLDOWN_TICKS_HIGH));
		assertEquals(List.of(3, 4), defaults.get(ConfigOptions.RETREAT_LEVELS));
		assertEquals(14, defaults.get(ConfigOptions.RETREAT_DISTANCE));
		assertEquals(1.3, defaults.get(ConfigOptions.RETREAT_SPEED));
		assertEquals(28, defaults.get(ConfigOptions.RETREAT_GIVE_UP_DISTANCE));
		assertEquals(List.of("minecraft:wither", "minecraft:warden"), defaults.get(ConfigOptions.RETREAT_SKIPPED_TYPES));

		assertEquals("retreat", ConfigOptions.RETREAT_HEALTH_FRACTION.group());
		assertEquals("skippedTypes", ConfigOptions.RETREAT_SKIPPED_TYPES.key());
		assertEquals("retreatHealthFraction", ConfigOptions.RETREAT_HEALTH_FRACTION.key());
		assertEquals(0.05, ConfigOptions.RETREAT_HEALTH_FRACTION.min());
		assertEquals(1.0, ConfigOptions.RETREAT_HEALTH_FRACTION.max());
		assertEquals(1, ConfigOptions.RETREAT_DURATION_TICKS.min());
		assertEquals(1200, ConfigOptions.RETREAT_DURATION_TICKS.max());
		assertEquals(1, ConfigOptions.RETREAT_COOLDOWN_TICKS.min());
		assertEquals(1200, ConfigOptions.RETREAT_COOLDOWN_TICKS.max());
		assertEquals("retreatCooldownTicksHigh", ConfigOptions.RETREAT_COOLDOWN_TICKS_HIGH.key());
		assertEquals("retreatLevels", ConfigOptions.RETREAT_LEVELS.key());
		assertEquals(1, ConfigOptions.RETREAT_DISTANCE.min());
		assertEquals(64, ConfigOptions.RETREAT_DISTANCE.max());
		assertEquals(0.5, ConfigOptions.RETREAT_SPEED.min());
		assertEquals(3.0, ConfigOptions.RETREAT_SPEED.max());
		assertEquals(1, ConfigOptions.RETREAT_GIVE_UP_DISTANCE.min());
		assertEquals(64, ConfigOptions.RETREAT_GIVE_UP_DISTANCE.max());
	}

	@Test
	void retreatOptionsThatAreOutOfRangeOrBreakTheirRuleAreCorrected() throws Exception {
		writeDefaultsChanged(
				"retreat.retreatHealthFraction", "1.5",
				"retreat.retreatDurationTicks", "0",
				"retreat.retreatCooldownTicks", "5000",
				"retreat.retreatCooldownTicksHigh", "0",
				"retreat.retreatLevels", "[4, 4]",
				"retreat.retreatDistance", "0",
				"retreat.retreatSpeed", "0.1",
				"retreat.retreatGiveUpDistance", "999");

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		SmartMobsConfig config = result.config();
		assertEquals(8, config.correctionCount());
		assertEquals(1.0, config.get(ConfigOptions.RETREAT_HEALTH_FRACTION), "clamped to the maximum");
		assertEquals(1, config.get(ConfigOptions.RETREAT_DURATION_TICKS), "clamped to the minimum");
		assertEquals(1200, config.get(ConfigOptions.RETREAT_COOLDOWN_TICKS), "clamped to the maximum");
		assertEquals(1, config.get(ConfigOptions.RETREAT_COOLDOWN_TICKS_HIGH), "clamped to the minimum");
		assertEquals(List.of(3, 4), config.get(ConfigOptions.RETREAT_LEVELS), "equal entries use the default");
		assertEquals(1, config.get(ConfigOptions.RETREAT_DISTANCE), "clamped to the minimum");
		assertEquals(0.5, config.get(ConfigOptions.RETREAT_SPEED), "clamped to the minimum");
		assertEquals(64, config.get(ConfigOptions.RETREAT_GIVE_UP_DISTANCE), "clamped to the maximum");
	}

	@Test
	void validRetreatOptionsAreRead() throws Exception {
		writeDefaultsChanged(
				"retreat.enabled", "false",
				"retreat.retreatHealthFraction", "0.5",
				"retreat.retreatDurationTicks", "80",
				"retreat.retreatCooldownTicks", "200",
				"retreat.retreatCooldownTicksHigh", "100",
				"retreat.retreatLevels", "[2, 4]",
				"retreat.retreatDistance", "10",
				"retreat.retreatSpeed", "1.5",
				"retreat.retreatGiveUpDistance", "32",
				"retreat.skippedTypes", "[\"minecraft:zombie\", \"mymod:boss/zombie\"]");

		LoadResult result = ConfigLoader.load(file(), SCHEMA);

		assertEquals(0, result.config().correctionCount());
		SmartMobsConfig config = result.config();
		assertFalse(config.get(ConfigOptions.RETREAT_ENABLED));
		assertEquals(0.5, config.get(ConfigOptions.RETREAT_HEALTH_FRACTION));
		assertEquals(80, config.get(ConfigOptions.RETREAT_DURATION_TICKS));
		assertEquals(200, config.get(ConfigOptions.RETREAT_COOLDOWN_TICKS));
		assertEquals(100, config.get(ConfigOptions.RETREAT_COOLDOWN_TICKS_HIGH));
		assertEquals(List.of(2, 4), config.get(ConfigOptions.RETREAT_LEVELS));
		assertEquals(10, config.get(ConfigOptions.RETREAT_DISTANCE));
		assertEquals(1.5, config.get(ConfigOptions.RETREAT_SPEED));
		assertEquals(32, config.get(ConfigOptions.RETREAT_GIVE_UP_DISTANCE));
		assertEquals(List.of("minecraft:zombie", "mymod:boss/zombie"), config.get(ConfigOptions.RETREAT_SKIPPED_TYPES));
	}
}
