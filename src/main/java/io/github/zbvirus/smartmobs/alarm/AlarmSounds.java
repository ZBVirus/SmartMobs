package io.github.zbvirus.smartmobs.alarm;

import java.util.concurrent.atomic.AtomicBoolean;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Mob;

import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.debug.ModDebug;

/**
 * Plays the alarm sound on the server. The mob's own vanilla ambient sound is played from
 * the mob's position at the configured volume and its normal voice pitch; no sound file is
 * added. One shared per-server cooldown gates every alarm sound, whether it comes from a
 * herd alarm start, a chain pass or a leader alert. There are no queries and no per-tick
 * work: a call only happens at the trigger point.
 */
public final class AlarmSounds {
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();
	private static final Binding BINDING = new Binding();

	private AlarmSounds() {
	}

	/** Registers the server stop hook. Called once from the server entrypoint. */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			ServerLifecycleEvents.SERVER_STOPPED.register(BINDING::drop);
		}
	}

	/** Plays the mob's own vanilla ambient sound if the master switch and shared cooldown allow it. */
	public static void play(Mob mob, long now) {
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return;
		}
		AlarmSoundTuning tuning = AlarmSoundTuning.from(ConfigManager.config());
		ServerState state = BINDING.state(server);
		if (!AlarmSoundRules.shouldPlay(tuning, now, state.nextAllowedTime)) {
			return;
		}

		SoundEvent sound = mob.getAmbientSound();
		if (sound == null) {
			return;
		}

		mob.playSound(sound, AlarmSoundRules.volume(tuning), mob.getVoicePitch());
		state.nextAllowedTime = AlarmSoundRules.nextAllowedTime(now, tuning.cooldownTicks());
		ModDebug.decision(mob, "alarm", "alarm sound played", now);
	}

	private static final class ServerState {
		private long nextAllowedTime;
	}

	private static final class Binding {
		private MinecraftServer server;
		private ServerState state = new ServerState();

		ServerState state(MinecraftServer server) {
			if (server != this.server) {
				this.server = server;
				this.state = new ServerState();
			}
			return state;
		}

		void drop(MinecraftServer server) {
			if (server == this.server) {
				this.server = null;
				this.state = new ServerState();
			}
		}
	}
}
