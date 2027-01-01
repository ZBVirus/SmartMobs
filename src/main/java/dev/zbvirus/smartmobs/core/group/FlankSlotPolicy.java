package dev.zbvirus.smartmobs.core.group;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import dev.zbvirus.smartmobs.core.api.EntityRef;

/**
 * Pure flank-slot stability policy.
 *
 * <p>Slots are one-based and bounded by the tier's {@code maxFlankers}. Incumbents keep
 * their slot while still on the roster and permitted by the cap; tier shrink keeps the
 * lowest occupied slot numbers and releases the highest. Vacancies refill in ascending free
 * slot order with new holders chosen in UUID order. There is no discretionary preemption.
 */
public final class FlankSlotPolicy {
	private static final Comparator<EntityRef> ENTITY_ORDER = Comparator
			.comparing((EntityRef ref) -> ref.id())
			.thenComparingInt(ref -> ref.kind().ordinal());

	private FlankSlotPolicy() {
	}

	/**
	 * Flank slot assignment.
	 *
	 * @param slot one-based slot number
	 * @param member assigned member
	 * @param sinceTick game time when the member took the slot
	 */
	public record FlankSlot(int slot, EntityRef member, long sinceTick) {
		public FlankSlot {
			if (slot < 1) {
				throw new IllegalArgumentException("slot must be at least 1");
			}
			Objects.requireNonNull(member, "member");
			if (sinceTick < 0) {
				throw new IllegalArgumentException("sinceTick must be non-negative");
			}
		}
	}

	/**
	 * Reconciles flank slots against the current roster and tier cap.
	 *
	 * @param now current game time
	 * @param maxFlankers tier maximum flank slots
	 * @param incumbents current slots
	 * @param rosterMembers current roster members
	 * @return updated slots sorted by slot
	 */
	public static List<FlankSlot> reconcile(
			long now,
			int maxFlankers,
			List<FlankSlot> incumbents,
			Collection<EntityRef> rosterMembers) {
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}
		if (maxFlankers < 0) {
			throw new IllegalArgumentException("maxFlankers must be non-negative");
		}
		Objects.requireNonNull(incumbents, "incumbents");
		Objects.requireNonNull(rosterMembers, "rosterMembers");
		Set<EntityRef> roster = new HashSet<>();
		for (EntityRef member : rosterMembers) {
			if (member == null) {
				throw new NullPointerException("rosterMembers must not contain null");
			}
			roster.add(member);
		}

		List<FlankSlot> ordered = new ArrayList<>(incumbents.size());
		Set<Integer> seenSlots = new HashSet<>();
		Set<EntityRef> seenMembers = new HashSet<>();
		for (FlankSlot incumbent : incumbents) {
			if (incumbent == null) {
				throw new NullPointerException("incumbents must not contain null");
			}
			if (!seenSlots.add(incumbent.slot())) {
				throw new IllegalArgumentException("incumbent flank slots must be unique");
			}
			if (!seenMembers.add(incumbent.member())) {
				throw new IllegalArgumentException("incumbent flank members must be unique");
			}
			ordered.add(incumbent);
		}
		ordered.sort(Comparator.comparingInt(FlankSlot::slot));

		List<FlankSlot> kept = new ArrayList<>();
		Set<Integer> occupied = new HashSet<>();
		for (FlankSlot incumbent : ordered) {
			if (incumbent.slot() > maxFlankers || kept.size() >= maxFlankers) {
				continue;
			}
			if (!roster.contains(incumbent.member())) {
				continue;
			}
			kept.add(incumbent);
			occupied.add(incumbent.slot());
		}

		Set<EntityRef> slotted = new HashSet<>();
		for (FlankSlot slot : kept) {
			slotted.add(slot.member());
		}
		List<EntityRef> available = new ArrayList<>();
		for (EntityRef member : roster) {
			if (!slotted.contains(member)) {
				available.add(member);
			}
		}
		available.sort(ENTITY_ORDER);

		int nextMember = 0;
		for (int slot = 1; slot <= maxFlankers && nextMember < available.size(); slot++) {
			if (occupied.contains(slot)) {
				continue;
			}
			kept.add(new FlankSlot(slot, available.get(nextMember++), now));
		}
		kept.sort(Comparator.comparingInt(FlankSlot::slot));
		return List.copyOf(kept);
	}

	/** Releases any slot held by the supplied member. */
	public static List<FlankSlot> release(List<FlankSlot> slots, EntityRef member) {
		Objects.requireNonNull(slots, "slots");
		Objects.requireNonNull(member, "member");
		List<FlankSlot> result = new ArrayList<>();
		for (FlankSlot slot : slots) {
			if (slot == null) {
				throw new NullPointerException("slots must not contain null");
			}
			if (!slot.member().equals(member)) {
				result.add(slot);
			}
		}
		return List.copyOf(result);
	}

	/** Fills free slots from the supplied roster members in UUID order without displacing incumbents. */
	public static List<FlankSlot> fill(
			long now,
			int maxFlankers,
			List<FlankSlot> incumbents,
			Collection<EntityRef> rosterMembers) {
		return reconcile(now, maxFlankers, incumbents, rosterMembers);
	}
}
