package dev.zbvirus.smartmobs.mc.leader;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.LeaderDetector;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * Server-side vanilla leader detection based solely on the presence of the
 * {@code minecraft:leader_zombie_bonus} attribute modifier on {@code MAX_HEALTH} or
 * {@code SPAWN_REINFORCEMENTS_CHANCE}. No flag, NBT, or stat changes are introduced.
 */
public final class McLeaderDetector implements LeaderDetector {
	public static final Identifier LEADER_ZOMBIE_BONUS_ID =
			Identifier.parse("minecraft:leader_zombie_bonus");

	private final Function<UUID, Entity> entityResolver;

	public McLeaderDetector(Function<UUID, Entity> entityResolver) {
		this.entityResolver = Objects.requireNonNull(entityResolver, "entityResolver");
	}

	@Override
	public boolean isLeader(EntityRef entity, ResolvedProfile profile) {
		if (entity == null || profile == null) {
			return false;
		}
		Entity live = entityResolver.apply(entity.id());
		if (!(live instanceof LivingEntity living) || !living.isAlive() || living.isRemoved()) {
			return false;
		}
		return hasLeaderModifier(living);
	}

	@Override
	public boolean isBoss(ResolvedProfile profile) {
		return profile != null && profile.has(MobCapability.BOSS);
	}

	@Override
	public boolean isOverworldHostile(ResolvedProfile profile) {
		if (profile == null || !profile.alive() || profile.has(MobCapability.BOSS)) {
			return false;
		}
		return profile.base().category() == MobCategory.MONSTER
				&& profile.has(MobCapability.OVERWORLD_HOSTILE);
	}

	/** Checks the vanilla leader modifier server-side without modifying anything. */
	public static boolean hasLeaderModifier(LivingEntity living) {
		if (living == null) {
			return false;
		}
		AttributeInstance maxHealth = living.getAttribute(Attributes.MAX_HEALTH);
		if (maxHealth != null && maxHealth.hasModifier(LEADER_ZOMBIE_BONUS_ID)) {
			return true;
		}
		AttributeInstance reinforcements = living.getAttribute(Attributes.SPAWN_REINFORCEMENTS_CHANCE);
		return reinforcements != null && reinforcements.hasModifier(LEADER_ZOMBIE_BONUS_ID);
	}

	/** Detects the modifier directly on an entity instance (used by spawn need scans). */
	public static boolean hasLeaderModifier(Entity entity) {
		return entity instanceof LivingEntity living && living.isAlive() && hasLeaderModifier(living);
	}
}
