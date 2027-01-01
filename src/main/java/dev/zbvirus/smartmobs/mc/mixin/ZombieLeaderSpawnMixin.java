package dev.zbvirus.smartmobs.mc.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.zbvirus.smartmobs.mc.leader.LeaderSpawnBoost;
import dev.zbvirus.smartmobs.runtime.LeaderRollAdjuster;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.monster.zombie.Zombie;

/**
 * Computes a unique per-entity roll scale before vanilla {@code Zombie.handleAttributes} runs,
 * scales only the leader roll {@code random.nextFloat()} call, and leaves every other vanilla
 * attribute, health, reinforcement, door-breaking, and gamerule behavior untouched.
 */
@Mixin(Zombie.class)
public abstract class ZombieLeaderSpawnMixin {
	@Unique
	private double smartmobs$leaderRollScale = 1.0;

	@Inject(method = "handleAttributes(FLnet/minecraft/world/entity/EntitySpawnReason;)V", at = @At("HEAD"))
	private void smartmobs$beforeHandleAttributes(float difficultySpecialMultiplier,
			EntitySpawnReason spawnReason, CallbackInfo ci) {
		Zombie self = (Zombie) (Object) this;
		if (self.level() instanceof ServerLevel level) {
			this.smartmobs$leaderRollScale = LeaderSpawnBoost.computeScale(self, level, spawnReason,
					difficultySpecialMultiplier);
		} else {
			this.smartmobs$leaderRollScale = 1.0;
		}
	}

	@Redirect(method = "handleAttributes(FLnet/minecraft/world/entity/EntitySpawnReason;)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/util/RandomSource;nextFloat()F"))
	private float smartmobs$redirectLeaderRoll(RandomSource random) {
		float raw = random.nextFloat();
		return LeaderRollAdjuster.adjustRoll(raw, this.smartmobs$leaderRollScale);
	}

	@Inject(method = "handleAttributes(FLnet/minecraft/world/entity/EntitySpawnReason;)V", at = @At("RETURN"))
	private void smartmobs$afterHandleAttributes(float difficultySpecialMultiplier,
			EntitySpawnReason spawnReason, CallbackInfo ci) {
		if (!LeaderRollAdjuster.isBoosting(this.smartmobs$leaderRollScale)) {
			return;
		}
		Zombie self = (Zombie) (Object) this;
		if (self.level() instanceof ServerLevel level) {
			LeaderSpawnBoost.afterAttributes(self, level, spawnReason);
		}
	}
}
