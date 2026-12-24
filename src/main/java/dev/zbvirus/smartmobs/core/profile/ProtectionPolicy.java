package dev.zbvirus.smartmobs.core.profile;

import java.util.Objects;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.MobProfile;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;

/** Helpers for constructing resolved profiles and interpreting protection gates. */
public final class ProtectionPolicy {
	private static final String IRON_GOLEM_ID = "minecraft:iron_golem";

	private ProtectionPolicy() {
	}

	public static ResolvedProfile resolve(MobProfile base, boolean tamed, UUID ownerId, boolean baby, boolean neutral,
			boolean conditionalHostility, boolean burning, boolean alive) {
		return new ResolvedProfile(base, tamed, ownerId, baby, neutral, conditionalHostility, burning, alive);
	}

	public static ResolvedProfile wild(MobProfile base) {
		return resolve(base, false, null, false, false, false, false, true);
	}

	public static ResolvedProfile baby(MobProfile base) {
		return resolve(base, false, null, true, false, false, false, true);
	}

	public static ResolvedProfile tame(MobProfile base, UUID ownerId) {
		Objects.requireNonNull(ownerId, "ownerId");
		return resolve(base, true, ownerId, false, false, false, false, true);
	}

	public static ResolvedProfile neutral(MobProfile base) {
		return resolve(base, false, null, false, true, true, false, true);
	}

	public static boolean isTamedPet(ResolvedProfile profile) {
		Objects.requireNonNull(profile, "profile");
		return profile.tamed();
	}

	public static boolean isBoss(ResolvedProfile profile) {
		return Objects.requireNonNull(profile, "profile").has(MobCapability.BOSS);
	}

	public static boolean isNeutralOrConditional(ResolvedProfile profile) {
		Objects.requireNonNull(profile, "profile");
		return profile.neutral() || profile.conditionalHostility();
	}

	public static boolean isBurning(ResolvedProfile profile) {
		return Objects.requireNonNull(profile, "profile").burning();
	}

	public static boolean isActive(ResolvedProfile profile) {
		return Objects.requireNonNull(profile, "profile").alive();
	}

	/**
	 * Returns whether a profile is the safe zero-capability fallback used for unknown or
	 * modded entity ids. Such entities never receive smart targeting or behaviors.
	 */
	public static boolean isUnknownFallback(ResolvedProfile profile) {
		Objects.requireNonNull(profile, "profile");
		return profile.base().capabilities().isEmpty()
				&& profile.base().moveSpeed() <= 0.0
				&& profile.base().maxHealth() <= 1.0;
	}

	/**
	 * Returns whether a target is a vanilla-valid natural target for a hostile monster:
	 * players, villagers, and iron golems. Direct attackers are handled separately for
	 * retaliation.
	 */
	public static boolean isVanillaNaturalTarget(EntityRef target, ResolvedProfile targetProfile) {
		Objects.requireNonNull(target, "target");
		Objects.requireNonNull(targetProfile, "targetProfile");
		if (isUnknownFallback(targetProfile) || targetProfile.tamed() || targetProfile.has(MobCapability.BOSS)) {
			return false;
		}
		if (targetProfile.has(MobCapability.VILLAGER)) {
			return true;
		}
		String id = targetProfile.base().id();
		return "minecraft:player".equals(id) || IRON_GOLEM_ID.equals(id)
				|| "minecraft:villager".equals(id) || "minecraft:wandering_trader".equals(id);
	}

	/**
	 * Returns whether a profile can act as a protective animal parent: an adult, wild,
	 * non-villager animal with real animal-parent behavior. Iron golems and profiles
	 * without {@link MobCapability#PROTECTS_YOUNG} are excluded.
	 */
	public static boolean canProtectYoung(ResolvedProfile profile) {
		Objects.requireNonNull(profile, "profile");
		if (profile.tamed() || profile.baby() || profile.has(MobCapability.BOSS)) {
			return false;
		}
		if (profile.base().category() != MobCategory.ANIMAL) {
			return false;
		}
		if (profile.has(MobCapability.VILLAGER) || IRON_GOLEM_ID.equals(profile.base().id())) {
			return false;
		}
		return profile.has(MobCapability.PROTECTS_YOUNG);
	}

	/** Wild animal for pack/fear/death-site rules; excludes villagers, bosses, and tamed pets. */
	public static boolean isWildAnimal(ResolvedProfile profile) {
		Objects.requireNonNull(profile, "profile");
		if (profile.tamed() || profile.base().category() != MobCategory.ANIMAL) {
			return false;
		}
		return !profile.has(MobCapability.VILLAGER) && !profile.has(MobCapability.BOSS);
	}

	/**
	 * Whether a death contributes to the shared wild-animal death-site trigger.
	 * Tamed pets, monsters, players, villagers, golems, and bosses do not count.
	 */
	public static boolean countsForDeathSite(ResolvedProfile profile) {
		Objects.requireNonNull(profile, "profile");
		if (!isWildAnimal(profile)) {
			return false;
		}
		return !IRON_GOLEM_ID.equals(profile.base().id());
	}

	/** Hostile monster behaviors are allowed only for living, active, non-boss wild monsters. */
	public static boolean hostileBehaviorsAllowed(ResolvedProfile profile, RuleSnapshot rules) {
		Objects.requireNonNull(profile, "profile");
		Objects.requireNonNull(rules, "rules");
		if (rules.peaceful() || !profile.alive() || profile.tamed() || profile.has(MobCapability.BOSS)) {
			return false;
		}
		if (profile.base().category() != MobCategory.MONSTER) {
			return false;
		}
		return !profile.neutral();
	}

	/** Leader behaviors are suppressed by peaceful rules, bosses, tamed pets, and neutral mobs. */
	public static boolean leaderBehaviorsAllowed(ResolvedProfile profile, RuleSnapshot rules) {
		Objects.requireNonNull(profile, "profile");
		Objects.requireNonNull(rules, "rules");
		if (rules.peaceful() || !profile.alive() || profile.tamed() || profile.has(MobCapability.BOSS)) {
			return false;
		}
		if (profile.neutral() || !profile.has(MobCapability.LEADER_CAPABLE)
				|| !profile.has(MobCapability.OVERWORLD_HOSTILE)) {
			return false;
		}
		return profile.base().category() == MobCategory.MONSTER;
	}

	/** Fear/hide/retreat rules for wild animals and active monsters. */
	public static boolean fearBehaviorsAllowed(ResolvedProfile profile, RuleSnapshot rules) {
		Objects.requireNonNull(profile, "profile");
		Objects.requireNonNull(rules, "rules");
		if (!profile.alive() || profile.tamed() || profile.has(MobCapability.BOSS)) {
			return false;
		}
		if (profile.base().category() == MobCategory.MONSTER) {
			return !rules.peaceful() && !profile.neutral();
		}
		return true;
	}

	public static boolean isOwner(ResolvedProfile profile, EntityRef candidate) {
		Objects.requireNonNull(profile, "profile");
		Objects.requireNonNull(candidate, "candidate");
		return profile.tamed() && profile.ownerId() != null && profile.ownerId().equals(candidate.id());
	}

	/** Tamed pets never flee their owner. */
	public static boolean wouldFleeOwner(ResolvedProfile profile, EntityRef threat) {
		return isOwner(profile, threat);
	}

	/**
	 * Returns whether {@code self} may target {@code target}. Rejects dead/boss targets,
	 * self-targeting, targeting the owner of a tamed pet, and hostile targeting in peaceful.
	 */
	public static boolean canTarget(EntityRef self, ResolvedProfile selfProfile, EntityRef target,
			ResolvedProfile targetProfile, RuleSnapshot rules) {
		return canTarget(self, selfProfile, target, targetProfile, rules, false);
	}

	/**
	 * Returns whether {@code self} may target {@code target}. When {@code directAttacker} is
	 * true (an attacker grudge, direct threat fact, or vanilla aggro target), retaliation
	 * against any valid attacker kind is allowed; natural hostile selection is restricted to
	 * vanilla-valid targets ({@link #isVanillaNaturalTarget(EntityRef, ResolvedProfile)}).
	 */
	public static boolean canTarget(EntityRef self, ResolvedProfile selfProfile, EntityRef target,
			ResolvedProfile targetProfile, RuleSnapshot rules, boolean directAttacker) {
		Objects.requireNonNull(self, "self");
		Objects.requireNonNull(selfProfile, "selfProfile");
		Objects.requireNonNull(target, "target");
		Objects.requireNonNull(targetProfile, "targetProfile");
		Objects.requireNonNull(rules, "rules");
		if (isUnknownFallback(selfProfile) || isUnknownFallback(targetProfile)) {
			return false;
		}
		if (!selfProfile.alive() || !targetProfile.alive()) {
			return false;
		}
		if (self.id().equals(target.id())) {
			return false;
		}
		if (selfProfile.has(MobCapability.BOSS) || targetProfile.has(MobCapability.BOSS)) {
			return false;
		}
		if (isOwner(selfProfile, target)) {
			return false;
		}
		if (rules.peaceful() && selfProfile.base().category() == MobCategory.MONSTER) {
			return false;
		}
		if (isWildAnimal(selfProfile) && targetProfile.tamed()) {
			return false;
		}
		if (selfProfile.base().category() == MobCategory.MONSTER) {
			if (!directAttacker) {
				if (selfProfile.neutral()) {
					return false;
				}
				if (targetProfile.neutral()) {
					return false;
				}
				if (!isVanillaNaturalTarget(target, targetProfile)) {
					return false;
				}
			}
		}
		return true;
	}
}
