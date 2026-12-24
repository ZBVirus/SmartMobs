package dev.zbvirus.smartmobs.mc.entity;

import java.util.Set;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.MobProfile;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.profile.MobProfileRegistry;
import dev.zbvirus.smartmobs.core.profile.ProfileResolver;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;

/**
 * Translates live Minecraft entities into immutable contract types using the S2 vanilla
 * profile registry. Unknown entities resolve to the zero-capability fallback, so they never
 * receive smart goals.
 */
public final class EntityAdapter {
	public static final String PLAYER_PROFILE_ID = "minecraft:player";
	private static final String IRON_GOLEM_ID = "minecraft:iron_golem";
	private static final UUID UNKNOWN_OWNER = new UUID(0L, 0L);

	private static final ProfileResolver RESOLVER = ProfileResolver.vanillaDefaults();
	private static final MobProfile PLAYER_PROFILE = new MobProfile(
			PLAYER_PROFILE_ID, MobCategory.MONSTER, Set.of(), 0.0, 20.0);

	private EntityAdapter() {
	}

	public static ProfileResolver resolver() {
		return RESOLVER;
	}

	public static String levelKey(ServerLevel level) {
		return level.dimension().identifier().toString();
	}

	public static String typeId(Entity entity) {
		if (entity instanceof Player) {
			return PLAYER_PROFILE_ID;
		}
		return EntityType.getKey(entity.getType()).toString();
	}

	public static boolean isKnownProfile(Entity entity) {
		if (entity instanceof Player || entity instanceof Projectile) {
			return true;
		}
		return MobProfileRegistry.vanillaDefaults().contains(typeId(entity));
	}

	public static boolean isPlayer(Entity entity) {
		return entity instanceof Player;
	}

	public static boolean isProjectile(Entity entity) {
		return entity instanceof Projectile;
	}

	public static boolean isWorthTracking(Entity entity) {
		return entity instanceof LivingEntity || entity instanceof Projectile;
	}

	public static EntityKind kindOf(Entity entity) {
		if (entity instanceof Player) {
			return EntityKind.PLAYER;
		}
		if (entity instanceof Projectile) {
			return EntityKind.PROJECTILE;
		}
		String id = typeId(entity);
		if (!MobProfileRegistry.vanillaDefaults().contains(id)) {
			return EntityKind.OTHER;
		}
		ResolvedProfile profile = profileOf(entity);
		if (profile.has(MobCapability.BOSS)) {
			return EntityKind.BOSS;
		}
		if (profile.tamed()) {
			return EntityKind.TAMED_PET;
		}
		if (profile.has(MobCapability.VILLAGER) || id.equals("minecraft:villager")
				|| id.equals("minecraft:wandering_trader") || entity instanceof AbstractVillager) {
			return EntityKind.VILLAGER;
		}
		if (IRON_GOLEM_ID.equals(id) || entity instanceof IronGolem) {
			return EntityKind.GOLEM;
		}
		if (profile.base().category() == MobCategory.MONSTER) {
			return EntityKind.HOSTILE_MOB;
		}
		if (profile.base().category() == MobCategory.ANIMAL) {
			return EntityKind.PASSIVE_MOB;
		}
		return EntityKind.OTHER;
	}

	public static EntityRef refOf(Entity entity) {
		return new EntityRef(entity.getUUID(), kindOf(entity));
	}

	public static ResolvedProfile profileOf(Entity entity) {
		if (entity instanceof Player) {
			boolean alive = entity.isAlive() && !entity.isRemoved();
			return new ResolvedProfile(PLAYER_PROFILE, false, null, false, false, false,
					entity.isOnFire(), alive);
		}
		String id = typeId(entity);
		MobProfile base = RESOLVER.profile(id);
		boolean tamed = false;
		UUID ownerId = null;

		if (entity instanceof TamableAnimal tamable) {
			if (tamable.isTame()) {
				tamed = true;
				EntityReference<LivingEntity> ownerRef = tamable.getOwnerReference();
				ownerId = ownerRef != null && ownerRef.getUUID() != null
						? ownerRef.getUUID() : UNKNOWN_OWNER;
			}
		} else if (entity instanceof OwnableEntity ownable) {
			EntityReference<LivingEntity> ownerRef = ownable.getOwnerReference();
			if (ownerRef != null) {
				tamed = true;
				ownerId = ownerRef.getUUID() != null ? ownerRef.getUUID() : UNKNOWN_OWNER;
			}
		}

		boolean baby = entity instanceof LivingEntity living && living.isBaby();
		boolean neutral = false;
		boolean conditional = false;
		if (entity instanceof NeutralMob neutralMob) {
			conditional = true;
			boolean angry;
			try {
				angry = neutralMob.isAngry();
			} catch (RuntimeException ignored) {
				angry = false;
			}
			neutral = !angry;
		}
		boolean burning = entity.isOnFire();
		boolean alive = entity.isAlive() && !entity.isRemoved();
		return ProtectionPolicy.resolve(base, tamed, ownerId, baby, neutral, conditional, burning, alive);
	}

	public static double healthFraction(LivingEntity entity) {
		float max = entity.getMaxHealth();
		if (!(max > 0.0f) || !Float.isFinite(max)) {
			return 0.0;
		}
		double frac = entity.getHealth() / (double) max;
		if (!Double.isFinite(frac) || frac < 0.0) {
			return 0.0;
		}
		return Math.min(1.0, frac);
	}

	public static EntityObservation observationOf(LivingEntity entity) {
		if (entity == null) {
			return null;
		}
		return new EntityObservation(refOf(entity), toVec3(entity), profileOf(entity), healthFraction(entity));
	}

	public static Vec3 toVec3(Entity entity) {
		return new Vec3(entity.getX(), entity.getY(), entity.getZ());
	}

	public static Vec3 toVec3(net.minecraft.world.phys.Vec3 vec) {
		return new Vec3(vec.x, vec.y, vec.z);
	}

	public static Vec3 toVec3(double x, double y, double z) {
		return new Vec3(x, y, z);
	}

	public static boolean isSmartCapable(ResolvedProfile profile) {
		if (profile == null || !profile.alive() || profile.tamed()) {
			return false;
		}
		if (profile.has(MobCapability.BOSS)) {
			return false;
		}
		return !profile.base().capabilities().isEmpty();
	}

	public static boolean isSmartCapable(Entity entity) {
		if (!(entity instanceof Mob)) {
			return false;
		}
		return isSmartCapable(profileOf(entity));
	}

	public static boolean isVillager(Entity entity, ResolvedProfile profile) {
		return profile.has(MobCapability.VILLAGER) || entity instanceof AbstractVillager;
	}

	public static boolean isIronGolem(Entity entity) {
		return entity instanceof IronGolem || IRON_GOLEM_ID.equals(typeId(entity));
	}

	public static boolean isNeutral(ResolvedProfile profile) {
		return profile.neutral();
	}

	public static boolean isBoss(ResolvedProfile profile) {
		return profile.has(MobCapability.BOSS);
	}
}
