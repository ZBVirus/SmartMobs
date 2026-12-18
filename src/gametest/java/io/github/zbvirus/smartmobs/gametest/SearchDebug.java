package io.github.zbvirus.smartmobs.gametest;

import java.util.List;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Mob;

import io.github.zbvirus.smartmobs.chase.ChaseManager;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.memory.MemoryStore;
import io.github.zbvirus.smartmobs.memory.MobMemory;
import io.github.zbvirus.smartmobs.numbers.NumbersManager;
import io.github.zbvirus.smartmobs.patrol.PatrolManager;
import io.github.zbvirus.smartmobs.retreat.RetreatManager;
import io.github.zbvirus.smartmobs.search.SearchManager;
import io.github.zbvirus.smartmobs.state.BehaviourStates;
import io.github.zbvirus.smartmobs.threat.ThreatManager;

final class SearchDebug {
	private SearchDebug() {
	}

	static String describe(GameTestHelper context) {
		List<Mob> mobs = context.getLevel().getEntitiesOfClass(Mob.class, context.getBounds().inflate(4.0),
				mob -> true);
		if (mobs.isEmpty()) {
			return " no-mobs";
		}
		Mob mob = mobs.getFirst();
		MinecraftServer server = context.getLevel().getServer();
		long now = server.overworld().getGameTime();
		MobMemory memory = MemoryStore.memory(mob);
		return " mob=" + mob.getType() + " target=" + (mob.getTarget() != null) + " busy="
				+ BehaviourStates.busy(mob, now) + " searching=" + SearchManager.isSearching(mob) + " patrolling="
				+ PatrolManager.isPatrolling(mob) + " retreating=" + RetreatManager.isRetreating(mob) + " givingUp="
				+ ChaseManager.isGivingUp(mob, now) + " numbersBackoff=" + NumbersManager.isBackingOff(mob)
				+ " waiting=" + NumbersManager.isWaiting(mob) + " hesitate=" + ThreatManager.isHesitating(mob)
				+ " threatBackoff=" + ThreatManager.isBackingOff(mob) + " level=" + MobDifficulty.level(mob)
				+ " lastSeenAge="
				+ (memory.lastSeenPosition(now, 100000) == null ? -1 : now - memory.lastSeenTime()) + " lastEnd="
				+ SearchManager.lastEnd(mob);
	}
}
