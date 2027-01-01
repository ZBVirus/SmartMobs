package dev.zbvirus.smartmobs.mc.sensors;

import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.FlankWhy;
import dev.zbvirus.smartmobs.core.api.GroupAuthority;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.GroupWhy;
import dev.zbvirus.smartmobs.core.api.MemoryView;
import dev.zbvirus.smartmobs.core.api.SenseSnapshot;
import dev.zbvirus.smartmobs.mc.leader.LeaderSystem;

/** Immutable result of one bounded sensor pass. */
public record SenseBundle(
		SenseSnapshot senses,
		MemoryView memory,
		GroupView group,
		LeaderSystem.CoordinationResult coordination) {
	public SenseBundle {
		if (coordination == null) {
			coordination = LeaderSystem.CoordinationResult.fromLegacyGroup(group, null);
		}
	}

	/** Legacy constructor preserving the original three-component bundle. */
	public SenseBundle(SenseSnapshot senses, MemoryView memory, GroupView group) {
		this(senses, memory, group, LeaderSystem.CoordinationResult.fromLegacyGroup(group, null));
	}

	public GroupWhy groupWhy() {
		return coordination.why();
	}

	public GroupAuthority groupAuthority() {
		return coordination.authority();
	}

	public Optional<FlankWhy> flankWhy() {
		return coordination.why().flank();
	}

	public boolean hasFlankSlot() {
		return coordination.flankAssigned();
	}

	public int flankSlot() {
		return coordination.why().flank().map(FlankWhy::slot).orElse(0);
	}

	public int flankMaxSlots() {
		return coordination.why().flank().map(FlankWhy::maxSlots).orElse(0);
	}
}
