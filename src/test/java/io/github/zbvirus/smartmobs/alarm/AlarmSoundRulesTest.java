package io.github.zbvirus.smartmobs.alarm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The pure alarm sound rules: the shared cooldown gate, the volume mapping including 0, the
 * master switch, which mob speaks for a herd alarm start, a chain pass and a leader alert,
 * and tuning validation. No Minecraft class is involved.
 */
class AlarmSoundRulesTest {
	private static final AlarmSoundTuning TUNING = new AlarmSoundTuning(true, 1.0, 40);

	@Test
	void theCooldownGateSkipsWithinTheCooldownAndPlaysAtItsEnd() {
		long nextAllowed = AlarmSoundRules.nextAllowedTime(100, 40);

		assertEquals(140, nextAllowed);
		assertTrue(AlarmSoundRules.shouldPlay(TUNING, 100, 100), "the gate is open at its allowed time");
		assertFalse(AlarmSoundRules.shouldPlay(TUNING, 139, nextAllowed), "one tick before the cooldown ends");
		assertTrue(AlarmSoundRules.shouldPlay(TUNING, 140, nextAllowed), "the cooldown ends at the stored time");
		assertTrue(AlarmSoundRules.shouldPlay(TUNING, 141, nextAllowed));
	}

	@Test
	void theMasterSwitchOffStopsEveryAlarmSound() {
		AlarmSoundTuning off = new AlarmSoundTuning(false, 1.0, 40);

		assertFalse(AlarmSoundRules.shouldPlay(off, 100, 0));
	}

	@Test
	void volumeIsMappedDirectlyAndZeroTurnsTheSoundOff() {
		assertEquals(0.0f, AlarmSoundRules.volume(new AlarmSoundTuning(true, 0.0, 40)));
		assertEquals(0.5f, AlarmSoundRules.volume(new AlarmSoundTuning(true, 0.5, 40)));
		assertEquals(1.0f, AlarmSoundRules.volume(TUNING));
		assertEquals(2.5f, AlarmSoundRules.volume(new AlarmSoundTuning(true, 2.5, 40)));
		assertEquals(4.0f, AlarmSoundRules.volume(new AlarmSoundTuning(true, 4.0, 40)));
		assertFalse(AlarmSoundRules.shouldPlay(new AlarmSoundTuning(true, 0.0, 40), 100, 0),
				"a volume of 0 effectively turns the sound off");
	}

	@Test
	void theLeaderAlertAndTheHerdAlarmShareOneCooldown() {
		long nextAllowed = 0;

		assertTrue(AlarmSoundRules.shouldPlay(TUNING, 100, nextAllowed), "the leader alert plays first");
		nextAllowed = AlarmSoundRules.nextAllowedTime(100, TUNING.cooldownTicks());
		assertFalse(AlarmSoundRules.shouldPlay(TUNING, 120, nextAllowed),
				"a herd alarm within the shared cooldown is skipped");
		assertTrue(AlarmSoundRules.shouldPlay(TUNING, 140, nextAllowed),
				"a herd alarm after the shared cooldown plays");
	}

	@Test
	void theSourceSpeaksOnlyWhenTheHerdAlarmStartsAndIsEnabled() {
		assertTrue(AlarmSoundRules.sourceSpeaks(true, true));
		assertFalse(AlarmSoundRules.sourceSpeaks(false, true), "herd alarm off: no sound");
		assertFalse(AlarmSoundRules.sourceSpeaks(true, false), "not an alarm start: no sound");
	}

	@Test
	void theLeaderSpeaksOnlyWhenAMonsterIsAlertedAndALeaderIsPresent() {
		assertTrue(AlarmSoundRules.leaderSpeaks(true, true));
		assertFalse(AlarmSoundRules.leaderSpeaks(false, true), "no monster was alerted");
		assertFalse(AlarmSoundRules.leaderSpeaks(true, false), "no leader to speak");
	}

	@Test
	void theChainSpeakerIsTheNewlyAlarmedAnimalNearestToTheThreat() {
		assertEquals(1, AlarmSoundRules.nearestToThreat(new double[] {9.0, 2.0, 4.0}));
		assertEquals(0, AlarmSoundRules.nearestToThreat(new double[] {2.0, 2.0, 4.0}), "ties keep the earlier one");
		assertEquals(-1, AlarmSoundRules.nearestToThreat(new double[0]), "a pass that alarmed nobody has no speaker");
	}

	@Test
	void tuningValidationRejectsVolumeAndCooldownOutsideTheirRange() {
		assertThrows(IllegalArgumentException.class, () -> new AlarmSoundTuning(true, -0.1, 40));
		assertThrows(IllegalArgumentException.class, () -> new AlarmSoundTuning(true, 4.1, 40));
		assertThrows(IllegalArgumentException.class, () -> new AlarmSoundTuning(true, Double.NaN, 40));
		assertThrows(IllegalArgumentException.class, () -> new AlarmSoundTuning(true, 1.0, 0));
		assertThrows(IllegalArgumentException.class, () -> new AlarmSoundTuning(true, 1.0, 401));
	}

	@ParameterizedTest(name = "accepts volume {0} and cooldown {1} at a limit")
	@ValueSource(strings = {"0.0|1", "4.0|400", "1.0|40"})
	void tuningAcceptsTheRangeLimits(String spec) {
		String[] parts = spec.split("\\|");
		AlarmSoundTuning tuning = new AlarmSoundTuning(true, Double.parseDouble(parts[0]), Integer.parseInt(parts[1]));

		assertTrue(tuning.enabled());
		assertEquals(Double.parseDouble(parts[0]), tuning.volume());
		assertEquals(Integer.parseInt(parts[1]), tuning.cooldownTicks());
	}
}
