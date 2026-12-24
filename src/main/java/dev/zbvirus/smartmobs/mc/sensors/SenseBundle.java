package dev.zbvirus.smartmobs.mc.sensors;

import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.MemoryView;
import dev.zbvirus.smartmobs.core.api.SenseSnapshot;

/** Immutable result of one bounded sensor pass. */
public record SenseBundle(SenseSnapshot senses, MemoryView memory, GroupView group) {
}
