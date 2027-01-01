package dev.zbvirus.smartmobs.core.profile;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.MobProfile;

/**
 * Immutable registry of explicit vanilla species profiles.
 *
 * <p>Unknown entity ids resolve to a safe zero-capability fallback profile so untouched
 * vanilla mobs receive no Smart Mobs behaviors.
 */
public final class MobProfileRegistry {
	private final Map<String, MobProfile> profiles;

	public MobProfileRegistry(Map<String, MobProfile> profiles) {
		Objects.requireNonNull(profiles, "profiles");
		Map<String, MobProfile> copy = new java.util.HashMap<>(profiles.size());
		for (Map.Entry<String, MobProfile> entry : profiles.entrySet()) {
			String key = Objects.requireNonNull(entry.getKey(), "profile key");
			MobProfile value = Objects.requireNonNull(entry.getValue(), "profile value");
			if (!key.equals(value.id())) {
				throw new IllegalArgumentException("profile key " + key + " does not match id " + value.id());
			}
			copy.put(key, value);
		}
		this.profiles = Map.copyOf(copy);
	}

	/** Returns the built-in vanilla profile registry. */
	public static MobProfileRegistry vanillaDefaults() {
		return VanillaProfiles.INSTANCE;
	}

	public Optional<MobProfile> find(String id) {
		return Optional.ofNullable(profiles.get(Objects.requireNonNull(id, "id")));
	}

	public boolean contains(String id) {
		return profiles.containsKey(Objects.requireNonNull(id, "id"));
	}

	/** Returns the explicit profile or a safe zero-capability fallback for unknown ids. */
	public MobProfile resolve(String id) {
		Objects.requireNonNull(id, "id");
		if (id.isBlank()) {
			throw new IllegalArgumentException("id must not be blank");
		}
		MobProfile profile = profiles.get(id);
		return profile != null ? profile : fallback(id);
	}

	public Map<String, MobProfile> profiles() {
		return profiles;
	}

	/** Alias for {@link #resolve(String)}. */
	public MobProfile profile(String id) {
		return resolve(id);
	}

	/** Safe fallback with no capabilities, zero speed, and minimal health. */
	public static MobProfile fallback(String id) {
		return new MobProfile(id, MobCategory.ANIMAL, Set.of(), 0.0, 1.0);
	}

	public static Builder builder() {
		return new Builder();
	}

	public static final class Builder {
		private final Map<String, MobProfile> entries = new java.util.HashMap<>();

		public Builder register(MobProfile profile) {
			Objects.requireNonNull(profile, "profile");
			entries.put(profile.id(), profile);
			return this;
		}

		public Builder register(String id, MobCategory category, double moveSpeed, double maxHealth,
				MobCapability... capabilities) {
			return register(new MobProfile(id, category, Set.of(capabilities), moveSpeed, maxHealth));
		}

		public MobProfileRegistry build() {
			return new MobProfileRegistry(entries);
		}
	}

	private static final class VanillaProfiles {
		private static final MobProfileRegistry INSTANCE = buildDefaults();

		private static MobProfileRegistry buildDefaults() {
			Builder b = new Builder();

			// Zombie family: Overworld undead hostiles, vanilla leader-capable.
			b.register("minecraft:zombie", MobCategory.MONSTER, 0.23, 20.0,
					MobCapability.MELEE, MobCapability.HIDE, MobCapability.RETREAT,
					MobCapability.COVER_APPROACH, MobCapability.SHADE_SEEKER,
					MobCapability.PROJECTILE_DODGE, MobCapability.GAP_LEAP,
					MobCapability.LEADER_CAPABLE, MobCapability.OVERWORLD_HOSTILE);
			b.register("minecraft:husk", MobCategory.MONSTER, 0.23, 20.0,
					MobCapability.MELEE, MobCapability.HIDE, MobCapability.RETREAT,
					MobCapability.COVER_APPROACH, MobCapability.PROJECTILE_DODGE, MobCapability.GAP_LEAP,
					MobCapability.LEADER_CAPABLE, MobCapability.OVERWORLD_HOSTILE);
			b.register("minecraft:drowned", MobCategory.MONSTER, 0.23, 20.0,
					MobCapability.MELEE, MobCapability.HIDE, MobCapability.RETREAT,
					MobCapability.COVER_APPROACH, MobCapability.PROJECTILE_DODGE, MobCapability.GAP_LEAP,
					MobCapability.LEADER_CAPABLE, MobCapability.OVERWORLD_HOSTILE);
			b.register("minecraft:zombie_villager", MobCategory.MONSTER, 0.23, 20.0,
					MobCapability.MELEE, MobCapability.HIDE, MobCapability.RETREAT,
					MobCapability.COVER_APPROACH, MobCapability.SHADE_SEEKER,
					MobCapability.PROJECTILE_DODGE, MobCapability.GAP_LEAP,
					MobCapability.LEADER_CAPABLE, MobCapability.OVERWORLD_HOSTILE);

			// Other Overworld hostiles.
			b.register("minecraft:skeleton", MobCategory.MONSTER, 0.25, 20.0,
					MobCapability.RANGED, MobCapability.HIDE, MobCapability.RETREAT,
					MobCapability.COVER_APPROACH, MobCapability.PROJECTILE_DODGE,
					MobCapability.SHADE_SEEKER, MobCapability.OVERWORLD_HOSTILE);
			b.register("minecraft:stray", MobCategory.MONSTER, 0.25, 20.0,
					MobCapability.RANGED, MobCapability.HIDE, MobCapability.RETREAT,
					MobCapability.COVER_APPROACH, MobCapability.PROJECTILE_DODGE,
					MobCapability.OVERWORLD_HOSTILE);
			b.register("minecraft:bogged", MobCategory.MONSTER, 0.25, 16.0,
					MobCapability.RANGED, MobCapability.HIDE, MobCapability.RETREAT,
					MobCapability.COVER_APPROACH, MobCapability.PROJECTILE_DODGE,
					MobCapability.OVERWORLD_HOSTILE);
			b.register("minecraft:creeper", MobCategory.MONSTER, 0.25, 20.0,
					MobCapability.CREEPER_DEMOLITION, MobCapability.HIDE, MobCapability.RETREAT,
					MobCapability.COVER_APPROACH, MobCapability.PROJECTILE_DODGE,
					MobCapability.OVERWORLD_HOSTILE);
			b.register("minecraft:spider", MobCategory.MONSTER, 0.30, 16.0,
					MobCapability.MELEE, MobCapability.GAP_LEAP, MobCapability.HIDE,
					MobCapability.RETREAT, MobCapability.COVER_APPROACH,
					MobCapability.PROJECTILE_DODGE, MobCapability.OVERWORLD_HOSTILE);
			b.register("minecraft:cave_spider", MobCategory.MONSTER, 0.30, 12.0,
					MobCapability.MELEE, MobCapability.GAP_LEAP, MobCapability.HIDE,
					MobCapability.RETREAT, MobCapability.COVER_APPROACH,
					MobCapability.PROJECTILE_DODGE, MobCapability.OVERWORLD_HOSTILE);
			b.register("minecraft:witch", MobCategory.MONSTER, 0.25, 26.0,
					MobCapability.RANGED, MobCapability.HIDE, MobCapability.RETREAT,
					MobCapability.COVER_APPROACH, MobCapability.PROJECTILE_DODGE,
					MobCapability.OVERWORLD_HOSTILE);
			b.register("minecraft:pillager", MobCategory.MONSTER, 0.35, 24.0,
					MobCapability.RANGED, MobCapability.HIDE, MobCapability.RETREAT,
					MobCapability.COVER_APPROACH, MobCapability.PROJECTILE_DODGE,
					MobCapability.OVERWORLD_HOSTILE);
			b.register("minecraft:vindicator", MobCategory.MONSTER, 0.35, 24.0,
					MobCapability.MELEE, MobCapability.HIDE, MobCapability.RETREAT,
					MobCapability.COVER_APPROACH, MobCapability.PROJECTILE_DODGE,
					MobCapability.OVERWORLD_HOSTILE);
			b.register("minecraft:evoker", MobCategory.MONSTER, 0.50, 24.0,
					MobCapability.RANGED, MobCapability.HIDE, MobCapability.RETREAT,
					MobCapability.COVER_APPROACH, MobCapability.PROJECTILE_DODGE,
					MobCapability.OVERWORLD_HOSTILE);
			b.register("minecraft:illusioner", MobCategory.MONSTER, 0.50, 32.0,
					MobCapability.RANGED, MobCapability.HIDE, MobCapability.RETREAT,
					MobCapability.COVER_APPROACH, MobCapability.PROJECTILE_DODGE,
					MobCapability.OVERWORLD_HOSTILE);
			b.register("minecraft:ravager", MobCategory.MONSTER, 0.30, 100.0,
					MobCapability.MELEE, MobCapability.HIDE, MobCapability.RETREAT,
					MobCapability.COVER_APPROACH, MobCapability.PROJECTILE_DODGE,
					MobCapability.OVERWORLD_HOSTILE);
			b.register("minecraft:slime", MobCategory.MONSTER, 0.20, 16.0,
					MobCapability.MELEE, MobCapability.GAP_LEAP, MobCapability.HIDE,
					MobCapability.RETREAT, MobCapability.COVER_APPROACH,
					MobCapability.OVERWORLD_HOSTILE);
			b.register("minecraft:magma_cube", MobCategory.MONSTER, 0.20, 16.0,
					MobCapability.MELEE, MobCapability.GAP_LEAP, MobCapability.HIDE,
					MobCapability.RETREAT, MobCapability.COVER_APPROACH);
			b.register("minecraft:silverfish", MobCategory.MONSTER, 0.25, 8.0,
					MobCapability.MELEE, MobCapability.GAP_LEAP, MobCapability.HIDE,
					MobCapability.RETREAT, MobCapability.COVER_APPROACH,
					MobCapability.PROJECTILE_DODGE, MobCapability.OVERWORLD_HOSTILE);
			b.register("minecraft:endermite", MobCategory.MONSTER, 0.25, 8.0,
					MobCapability.MELEE, MobCapability.HIDE, MobCapability.RETREAT,
					MobCapability.COVER_APPROACH, MobCapability.PROJECTILE_DODGE,
					MobCapability.OVERWORLD_HOSTILE);
			b.register("minecraft:phantom", MobCategory.MONSTER, 0.40, 20.0,
					MobCapability.MELEE, MobCapability.SHADE_SEEKER, MobCapability.RETREAT,
					MobCapability.PROJECTILE_DODGE, MobCapability.OVERWORLD_HOSTILE);
			b.register("minecraft:ghast", MobCategory.MONSTER, 0.20, 10.0,
					MobCapability.RANGED, MobCapability.HIDE, MobCapability.RETREAT);
			b.register("minecraft:blaze", MobCategory.MONSTER, 0.23, 20.0,
					MobCapability.RANGED, MobCapability.HIDE, MobCapability.RETREAT,
					MobCapability.COVER_APPROACH, MobCapability.PROJECTILE_DODGE);
			b.register("minecraft:wither_skeleton", MobCategory.MONSTER, 0.25, 20.0,
					MobCapability.MELEE, MobCapability.HIDE, MobCapability.RETREAT,
					MobCapability.COVER_APPROACH, MobCapability.PROJECTILE_DODGE);
			b.register("minecraft:guardian", MobCategory.MONSTER, 0.40, 30.0,
					MobCapability.RANGED, MobCapability.HIDE, MobCapability.RETREAT,
					MobCapability.OVERWORLD_HOSTILE);
			b.register("minecraft:enderman", MobCategory.MONSTER, 0.30, 40.0,
					MobCapability.MELEE, MobCapability.GAP_LEAP, MobCapability.HIDE,
					MobCapability.RETREAT, MobCapability.COVER_APPROACH,
					MobCapability.PROJECTILE_DODGE, MobCapability.OVERWORLD_HOSTILE);
			b.register("minecraft:vex", MobCategory.MONSTER, 0.50, 14.0,
					MobCapability.MELEE, MobCapability.GAP_LEAP, MobCapability.HIDE,
					MobCapability.RETREAT, MobCapability.COVER_APPROACH,
					MobCapability.PROJECTILE_DODGE, MobCapability.OVERWORLD_HOSTILE);
			b.register("minecraft:breeze", MobCategory.MONSTER, 0.30, 30.0,
					MobCapability.RANGED, MobCapability.GAP_LEAP, MobCapability.HIDE,
					MobCapability.RETREAT, MobCapability.COVER_APPROACH,
					MobCapability.PROJECTILE_DODGE, MobCapability.OVERWORLD_HOSTILE);

			// Bosses are explicitly flagged so Smart Mobs leaves them to vanilla behavior.
			b.register("minecraft:elder_guardian", MobCategory.MONSTER, 0.30, 80.0,
					MobCapability.BOSS, MobCapability.RANGED);
			b.register("minecraft:wither", MobCategory.MONSTER, 0.60, 300.0,
					MobCapability.BOSS, MobCapability.RANGED);
			b.register("minecraft:ender_dragon", MobCategory.MONSTER, 0.60, 200.0,
					MobCapability.BOSS, MobCapability.RANGED, MobCapability.MELEE);
			b.register("minecraft:warden", MobCategory.MONSTER, 0.30, 500.0,
					MobCapability.BOSS, MobCapability.MELEE);

			// Wild farm/prey animals.
			b.register("minecraft:cow", MobCategory.ANIMAL, 0.20, 10.0,
					MobCapability.SMALL_PREY, MobCapability.FLEE, MobCapability.HIDE,
					MobCapability.PROTECTS_YOUNG);
			b.register("minecraft:mooshroom", MobCategory.ANIMAL, 0.20, 10.0,
					MobCapability.SMALL_PREY, MobCapability.FLEE, MobCapability.HIDE,
					MobCapability.PROTECTS_YOUNG);
			b.register("minecraft:pig", MobCategory.ANIMAL, 0.25, 10.0,
					MobCapability.SMALL_PREY, MobCapability.FLEE, MobCapability.HIDE,
					MobCapability.PROTECTS_YOUNG);
			b.register("minecraft:sheep", MobCategory.ANIMAL, 0.23, 8.0,
					MobCapability.SMALL_PREY, MobCapability.FLEE, MobCapability.HIDE,
					MobCapability.PROTECTS_YOUNG);
			b.register("minecraft:chicken", MobCategory.ANIMAL, 0.25, 4.0,
					MobCapability.SMALL_PREY, MobCapability.FLEE, MobCapability.HIDE,
					MobCapability.PROTECTS_YOUNG);
			b.register("minecraft:rabbit", MobCategory.ANIMAL, 0.30, 3.0,
					MobCapability.SMALL_PREY, MobCapability.FLEE, MobCapability.HIDE,
					MobCapability.GAP_LEAP);
			b.register("minecraft:horse", MobCategory.ANIMAL, 0.35, 15.0,
					MobCapability.FLEE, MobCapability.HIDE, MobCapability.PROTECTS_YOUNG,
					MobCapability.TAMEABLE, MobCapability.GAP_LEAP);
			b.register("minecraft:donkey", MobCategory.ANIMAL, 0.30, 15.0,
					MobCapability.FLEE, MobCapability.HIDE, MobCapability.PROTECTS_YOUNG,
					MobCapability.TAMEABLE, MobCapability.GAP_LEAP);
			b.register("minecraft:mule", MobCategory.ANIMAL, 0.30, 15.0,
					MobCapability.FLEE, MobCapability.HIDE, MobCapability.TAMEABLE,
					MobCapability.GAP_LEAP);
			b.register("minecraft:llama", MobCategory.ANIMAL, 0.30, 15.0,
					MobCapability.FLEE, MobCapability.HIDE, MobCapability.PROTECTS_YOUNG,
					MobCapability.TAMEABLE, MobCapability.RANGED);
			b.register("minecraft:goat", MobCategory.ANIMAL, 0.30, 10.0,
					MobCapability.FLEE, MobCapability.HIDE, MobCapability.PROTECTS_YOUNG,
					MobCapability.GAP_LEAP, MobCapability.MELEE);
			b.register("minecraft:parrot", MobCategory.ANIMAL, 0.40, 6.0,
					MobCapability.FLEE, MobCapability.HIDE, MobCapability.TAMEABLE,
					MobCapability.GAP_LEAP);

			// Wild pack predators (tameable where vanilla allows it).
			b.register("minecraft:wolf", MobCategory.ANIMAL, 0.30, 8.0,
					MobCapability.PACK_HUNTER, MobCapability.MELEE, MobCapability.TAMEABLE,
					MobCapability.GAP_LEAP, MobCapability.HIDE, MobCapability.RETREAT,
					MobCapability.PROTECTS_YOUNG);
			b.register("minecraft:fox", MobCategory.ANIMAL, 0.30, 10.0,
					MobCapability.PACK_HUNTER, MobCapability.MELEE, MobCapability.GAP_LEAP,
					MobCapability.FLEE, MobCapability.HIDE, MobCapability.RETREAT,
					MobCapability.PROTECTS_YOUNG);
			b.register("minecraft:cat", MobCategory.ANIMAL, 0.30, 10.0,
					MobCapability.PACK_HUNTER, MobCapability.TAMEABLE, MobCapability.GAP_LEAP,
					MobCapability.FLEE, MobCapability.HIDE, MobCapability.RETREAT);
			b.register("minecraft:ocelot", MobCategory.ANIMAL, 0.30, 10.0,
					MobCapability.PACK_HUNTER, MobCapability.TAMEABLE, MobCapability.GAP_LEAP,
					MobCapability.FLEE, MobCapability.HIDE, MobCapability.RETREAT);
			b.register("minecraft:polar_bear", MobCategory.ANIMAL, 0.25, 30.0,
					MobCapability.PACK_HUNTER, MobCapability.MELEE, MobCapability.HIDE,
					MobCapability.RETREAT, MobCapability.PROTECTS_YOUNG, MobCapability.GAP_LEAP);

			// Villagers and golems.
			b.register("minecraft:villager", MobCategory.ANIMAL, 0.50, 20.0,
					MobCapability.VILLAGER, MobCapability.FLEE, MobCapability.HIDE);
			b.register("minecraft:wandering_trader", MobCategory.ANIMAL, 0.50, 20.0,
					MobCapability.VILLAGER, MobCapability.FLEE, MobCapability.HIDE);
			b.register("minecraft:iron_golem", MobCategory.ANIMAL, 0.25, 100.0,
					MobCapability.MELEE);

			return b.build();
		}
	}
}
