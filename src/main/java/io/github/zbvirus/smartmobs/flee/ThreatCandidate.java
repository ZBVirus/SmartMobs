package io.github.zbvirus.smartmobs.flee;

import java.util.Objects;
import java.util.UUID;

/**
 * One possible threat, with every fact the pure flee rules need. The server adapter fills
 * the facts in from the world: distance, line of sight, whether the animal can see the
 * target, and for a player whether it is sprinting or holding a weapon.
 *
 * @param id            the entity's UUID
 * @param kind          what kind of threat it is
 * @param distanceSq    squared distance from the animal
 * @param x             the threat's x position
 * @param y             the threat's y position
 * @param z             the threat's z position
 * @param visible       whether the animal has line of sight to it
 * @param owner         whether it is the tamed animal's owner
 * @param sprinting     whether the player is sprinting
 * @param holdingWeapon whether the player holds a sword or an axe in the main hand
 */
public record ThreatCandidate(UUID id, ThreatKind kind, double distanceSq, double x, double y, double z,
		boolean visible, boolean owner, boolean sprinting, boolean holdingWeapon) {
	public ThreatCandidate {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(kind, "kind");
	}

	/** A threat that is not a player. */
	public static ThreatCandidate ofEntity(UUID id, ThreatKind kind, double distanceSq, double x, double y, double z,
			boolean visible, boolean owner) {
		return new ThreatCandidate(id, kind, distanceSq, x, y, z, visible, owner, false, false);
	}

	/** A player threat. */
	public static ThreatCandidate ofPlayer(UUID id, double distanceSq, double x, double y, double z, boolean visible,
			boolean owner, boolean sprinting, boolean holdingWeapon) {
		return new ThreatCandidate(id, ThreatKind.PLAYER, distanceSq, x, y, z, visible, owner, sprinting, holdingWeapon);
	}
}
