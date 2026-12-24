package dev.zbvirus.smartmobs.core.profile;

import java.util.Objects;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.MobProfile;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;

/** Builds {@link ResolvedProfile} instances from entity ids using a profile registry. */
public final class ProfileResolver {
	private final MobProfileRegistry registry;

	public ProfileResolver(MobProfileRegistry registry) {
		this.registry = Objects.requireNonNull(registry, "registry");
	}

	public static ProfileResolver vanillaDefaults() {
		return new ProfileResolver(MobProfileRegistry.vanillaDefaults());
	}

	public MobProfileRegistry registry() {
		return registry;
	}

	public MobProfile profile(String id) {
		return registry.resolve(id);
	}

	public ResolvedProfile resolve(String id, boolean tamed, UUID ownerId, boolean baby, boolean neutral,
			boolean conditionalHostility, boolean burning, boolean alive) {
		return ProtectionPolicy.resolve(registry.resolve(id), tamed, ownerId, baby, neutral,
				conditionalHostility, burning, alive);
	}

	public ResolvedProfile resolve(MobProfile base, boolean tamed, UUID ownerId, boolean baby, boolean neutral,
			boolean conditionalHostility, boolean burning, boolean alive) {
		return ProtectionPolicy.resolve(base, tamed, ownerId, baby, neutral, conditionalHostility, burning, alive);
	}

	public ResolvedProfile wild(String id) {
		return ProtectionPolicy.wild(registry.resolve(id));
	}

	public ResolvedProfile baby(String id) {
		return ProtectionPolicy.baby(registry.resolve(id));
	}

	public ResolvedProfile tame(String id, UUID ownerId) {
		return ProtectionPolicy.tame(registry.resolve(id), ownerId);
	}

	public ResolvedProfile neutral(String id) {
		return ProtectionPolicy.neutral(registry.resolve(id));
	}
}
