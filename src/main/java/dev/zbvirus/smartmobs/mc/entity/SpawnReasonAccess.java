package dev.zbvirus.smartmobs.mc.entity;

/** Duck interface implemented by the Mob spawn-reason mixin. */
public interface SpawnReasonAccess {
	/** Whether this mob was created by a spawner block/trial spawner spawn reason. */
	boolean smartmobs$isSpawnerSpawned();
}
