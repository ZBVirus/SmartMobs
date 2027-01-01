package dev.zbvirus.smartmobs.core.group;

/** Immutable description of what changed between two directive plans. */
public record DirectiveDiff(
		boolean semanticChanged,
		boolean kindChanged,
		boolean targetChanged,
		boolean destinationChanged,
		boolean urgencyChanged,
		boolean renewed) {
	public static DirectiveDiff none() {
		return new DirectiveDiff(false, false, false, false, false, false);
	}
}
