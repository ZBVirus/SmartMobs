package io.github.zbvirus.smartmobs.search;

import net.minecraft.world.entity.Mob;

/**
 * Called when a search ends, with the search state that ended, the reason and the game
 * time. The patrol in package {@code patrol} listens for the clean
 * {@link SearchEnd#FINISHED_NOT_FOUND} end state through this hook.
 */
@FunctionalInterface
public interface SearchEndListener {
	void onSearchEnded(Mob mob, SearchState state, SearchEnd end, long now);
}
