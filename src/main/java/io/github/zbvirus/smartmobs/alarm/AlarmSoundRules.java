package io.github.zbvirus.smartmobs.alarm;

/**
 * The pure alarm sound rules: the master switch, the shared cooldown gate, the volume
 * mapping, which mob speaks on a herd alarm start or a chain pass, and which mob speaks on
 * a monster alert. No Minecraft class is involved.
 */
public final class AlarmSoundRules {
	private AlarmSoundRules() {
	}

	/**
	 * Whether an alarm sound may play now. The master switch must be on, the volume must be
	 * above 0 (a volume of 0 turns the sound off), and the shared per-server cooldown must
	 * have ended. The cooldown belongs to every alarm sound together, leader alert and herd
	 * alarm alike.
	 */
	public static boolean shouldPlay(AlarmSoundTuning tuning, long now, long nextAllowedTime) {
		return tuning.enabled() && tuning.volume() > 0.0 && now >= nextAllowedTime;
	}

	/** The volume passed to the vanilla sound call for this tuning, from 0 to 4. */
	public static float volume(AlarmSoundTuning tuning) {
		return (float) tuning.volume();
	}

	/** The earliest game time at which the next alarm sound may play after one at {@code now}. */
	public static long nextAllowedTime(long now, int cooldownTicks) {
		return now + cooldownTicks;
	}

	/** Whether the animal that saw the threat plays the first-ring herd alarm sound. */
	public static boolean sourceSpeaks(boolean herdAlarmEnabled, boolean startsAlarm) {
		return herdAlarmEnabled && startsAlarm;
	}

	/** Whether a leader plays its own ambient sound for an alert. */
	public static boolean leaderSpeaks(boolean monsterAlerted, boolean leaderPresent) {
		return monsterAlerted && leaderPresent;
	}

	/**
	 * The index of the animal nearest to the threat among the animals newly alarmed in one
	 * chain pass, or -1 when the pass alarmed nobody. Ties keep the earlier index.
	 */
	public static int nearestToThreat(double[] distancesSq) {
		if (distancesSq.length == 0) {
			return -1;
		}
		int nearest = 0;
		for (int i = 1; i < distancesSq.length; i++) {
			if (distancesSq[i] < distancesSq[nearest]) {
				nearest = i;
			}
		}
		return nearest;
	}
}
