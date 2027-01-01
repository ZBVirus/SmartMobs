package dev.zbvirus.smartmobs.mc.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.zbvirus.smartmobs.mc.entity.SpawnReasonAccess;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * Records whether a mob was spawned by a spawner so farm/spawner-spawned vanilla goals and
 * vanilla spawner behavior can be left untouched by Smart Mobs. Purely observational; no
 * vanilla attribute or spawn behavior is changed.
 */
@Mixin(Mob.class)
public abstract class MobSpawnReasonMixin implements SpawnReasonAccess {
	private static final String SPAWNER_SPAWNED_KEY = "SmartMobsSpawnerSpawned";

	@Unique
	private boolean smartmobs$spawnerSpawned;

	@Inject(method = "finalizeSpawn", at = @At("HEAD"))
	private void smartmobs$captureSpawnReason(ServerLevelAccessor level, DifficultyInstance difficulty,
			EntitySpawnReason reason, SpawnGroupData data, CallbackInfoReturnable<SpawnGroupData> cir) {
		if (EntitySpawnReason.isSpawner(reason)) {
			this.smartmobs$spawnerSpawned = true;
		}
	}

	@Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
	private void smartmobs$saveSpawnerSpawned(ValueOutput output, CallbackInfo ci) {
		if (this.smartmobs$spawnerSpawned) {
			output.putBoolean(SPAWNER_SPAWNED_KEY, true);
		}
	}

	@Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
	private void smartmobs$readSpawnerSpawned(ValueInput input, CallbackInfo ci) {
		this.smartmobs$spawnerSpawned = input.getBooleanOr(SPAWNER_SPAWNED_KEY, false);
	}

	@Override
	public boolean smartmobs$isSpawnerSpawned() {
		return this.smartmobs$spawnerSpawned;
	}
}
