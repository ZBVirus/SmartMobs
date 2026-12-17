package io.github.zbvirus.smartmobs.flee;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.phys.AABB;

import io.github.zbvirus.smartmobs.memory.MemoryStore;
import io.github.zbvirus.smartmobs.memory.MobMemory;

/**
 * The server side of the herd alarm: one bounded query around the animal that just started
 * to flee, then the pure {@link HerdAlarmRules} decide which herd-mates are alarmed.
 * Distance only: no line of sight is checked, because the alarm is a signal from a
 * herd-mate rather than knowledge of the threat.
 */
final class HerdAlarm {
	private HerdAlarm() {
	}

	/** An animal alarmed by a fleeing herd-mate, with the flee state it gets. */
	record Alarmed(Animal animal, FleeState state) {
	}

	/**
	 * Alarms the herd-mates of a fleeing animal, if the alarm is enabled and runs at the
	 * animal's level. At most one bounded entity query is made and at most
	 * {@code tuning.max()} animals are alarmed.
	 *
	 * @param source       the animal that just started fleeing
	 * @param sourceState  its flee state
	 * @param threat       the threat it is fleeing from
	 * @param tuning       the herd alarm options
	 * @param fleeTuning   the flee options
	 * @param now          the current game time
	 * @param activeIds    the animals that are already fleeing
	 */
	static List<Alarmed> spread(Animal source, FleeState sourceState, ThreatCandidate threat, HerdAlarmTuning tuning,
			FleeTuning fleeTuning, long now, Set<UUID> activeIds) {
		if (!tuning.enabled() || !fleeTuning.enabled() || threat == null || sourceState.level() < fleeTuning.baseLevel()) {
			return List.of();
		}
		if (!(source.level() instanceof ServerLevel level)) {
			return List.of();
		}

		double radius = tuning.radius();
		AABB box = source.getBoundingBox().inflate(radius);
		List<Animal> animals = new ArrayList<>(
				level.getEntitiesOfClass(Animal.class, box, animal -> animal != source && animal.isAlive() && !animal.isRemoved()));

		List<AlarmCandidate> candidates = new ArrayList<>(animals.size());
		Map<UUID, Animal> byId = new HashMap<>();
		for (Animal mate : animals) {
			UUID id = mate.getUUID();
			byId.put(id, mate);
			MobMemory memory = MemoryStore.memory(mate);
			candidates.add(new AlarmCandidate(id, mate.getType() == source.getType(), source.distanceToSqr(mate),
					activeIds.contains(id),
					FleeRules.skipped(mate.isLeashed(), mate.isPassenger(), mate.isVehicle(), mate.isInLove(), false),
					FleeManager.hasVanillaEscapeGoal(mate), memory.nextAlarmTime()));
		}

		List<AlarmCandidate> chosen = HerdAlarmRules.choose(candidates, tuning, now);
		if (chosen.isEmpty()) {
			return List.of();
		}

		List<Alarmed> alarmed = new ArrayList<>(chosen.size());
		for (AlarmCandidate candidate : chosen) {
			Animal mate = byId.get(candidate.id());
			MobMemory memory = MemoryStore.memory(mate);
			memory.setNextAlarmTime(HerdAlarmRules.nextAlarmTime(now, tuning.cooldownTicks()));
			FleeState state = HerdAlarmRules.alarmedState(sourceState.level(), now, fleeTuning.minFleeTicks(), mate.getX(),
					mate.getZ(), threat.x(), threat.z(), fleeTuning.fleeDistance());
			alarmed.add(new Alarmed(mate, state));
		}

		return alarmed;
	}
}
