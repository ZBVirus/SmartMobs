package dev.zbvirus.smartmobs.core.api;

/**
 * Organization tier parameters. Tiers are capped at {@link #MAX_TIER}.
 *
 * <table>
 *   <caption>Tier table</caption>
 *   <tr><th>Tier</th><th>Command</th><th>Shared</th><th>Alert cooldown</th><th>Retreat threshold</th><th>Max flankers</th></tr>
 *   <tr><td>1</td><td>16</td><td>32</td><td>10t</td><td>25%</td><td>1</td></tr>
 *   <tr><td>2</td><td>20</td><td>40</td><td>5t</td><td>30%</td><td>2</td></tr>
 *   <tr><td>3</td><td>24</td><td>48</td><td>2t</td><td>35%</td><td>3</td></tr>
 *   <tr><td>4</td><td>28</td><td>56</td><td>0t</td><td>40%</td><td>4</td></tr>
 * </table>
 */
public record OrganizationProfile(
		int tier,
		double commandRadius,
		double sharedKnowledgeRadius,
		int alertCooldownTicks,
		double retreatHealthThreshold,
		int maxFlankers) {
	public static final int MIN_TIER = 1;
	public static final int MAX_TIER = 4;

	public OrganizationProfile {
		if (tier < MIN_TIER || tier > MAX_TIER) {
			throw new IllegalArgumentException("tier must be in [" + MIN_TIER + ", " + MAX_TIER + "]");
		}
		if (!Double.isFinite(commandRadius) || commandRadius <= 0.0) {
			throw new IllegalArgumentException("commandRadius must be finite and positive");
		}
		if (!Double.isFinite(sharedKnowledgeRadius) || sharedKnowledgeRadius < commandRadius) {
			throw new IllegalArgumentException("sharedKnowledgeRadius must be finite and at least commandRadius");
		}
		if (alertCooldownTicks < 0) {
			throw new IllegalArgumentException("alertCooldownTicks must be non-negative");
		}
		if (!Double.isFinite(retreatHealthThreshold) || retreatHealthThreshold <= 0.0 || retreatHealthThreshold > 1.0) {
			throw new IllegalArgumentException("retreatHealthThreshold must be in (0, 1]");
		}
		if (maxFlankers < 1) {
			throw new IllegalArgumentException("maxFlankers must be at least 1");
		}
	}

	public static OrganizationProfile forTier(int tier) {
		return switch (tier) {
			case 1 -> new OrganizationProfile(1, 16.0, 32.0, 10, 0.25, 1);
			case 2 -> new OrganizationProfile(2, 20.0, 40.0, 5, 0.30, 2);
			case 3 -> new OrganizationProfile(3, 24.0, 48.0, 2, 0.35, 3);
			case 4 -> new OrganizationProfile(4, 28.0, 56.0, 0, 0.40, 4);
			default -> throw new IllegalArgumentException("tier must be in [" + MIN_TIER + ", " + MAX_TIER + "]");
		};
	}
}
