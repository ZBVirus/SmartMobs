package io.github.zbvirus.smartmobs.flee;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.memory.MemoryStore;
import io.github.zbvirus.smartmobs.memory.MobMemory;
import io.github.zbvirus.smartmobs.place.PlaceMemoryManager;
import io.github.zbvirus.smartmobs.state.DecisionRolls;

/**
 * The server side of the herd alarm. The first ring is one bounded distance-only query
 * around the animal that just started to flee. Each animal that was alarmed in the previous
 * pass then gets one bounded query of its own and alarms visible herd-mates within
 * {@code herdAlarmHopDistance}, so the alarm travels along a line-of-sight chain.
 */
final class HerdAlarm {
	private HerdAlarm() {
	}

	/** An animal alarmed by a fleeing herd-mate, with the flee state it gets. */
	record Alarmed(Animal animal, FleeState state) {
	}

	/**
	 * Alarms the herd-mates of a fleeing animal by distance, if the alarm is enabled and
	 * runs at the animal's level. At most one bounded entity query is made and at most
	 * {@code tuning.max()} animals are alarmed. No line of sight is checked, because the
	 * alarm is a signal from a herd-mate rather than knowledge of the threat.
	 */
	static List<Alarmed> spread(Animal source, FleeState sourceState, ThreatCandidate threat, Vec3 threatEye,
			HerdAlarmTuning tuning, FleeTuning fleeTuning, SafePathingTuning safeTuning, long now,
			Set<UUID> activeIds) {
		if (!tuning.enabled() || !fleeTuning.enabled() || threat == null || sourceState.level() < tuning.baseLevel()) {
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
					FleeManager.hasVanillaEscapeGoal(mate), memory.nextAlarmTime(), true));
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
			FleeState state = alarmedState(level, mate, threat.x(), threat.z(), threatEye, sourceState.level(), now,
					fleeTuning, safeTuning);
			alarmed.add(new Alarmed(mate, state));
		}

		return alarmed;
	}

	/**
	 * The flee state of an alarmed herd-mate, choosing a hidden point when the flee option
	 * is on and skipping dangerous destinations when safe pathing is on.
	 */
	private static FleeState alarmedState(ServerLevel level, Animal mate, double threatX, double threatZ,
			Vec3 threatEye, int levelValue, long now, FleeTuning fleeTuning, SafePathingTuning safeTuning) {
		boolean tryToHide = fleeTuning.tryToHide()
				&& DecisionRolls.roll(mate, DecisionRolls.FLEE_HIDE,
						ConfigManager.config().get(ConfigOptions.FLEE_HIDE_CHANCE), now);
		boolean[] hidden = tryToHide
				? HideSight.hiddenAngles(level, threatEye, mate, threatX, threatZ, fleeTuning.fleeDistance())
				: new boolean[HidePoint.CANDIDATE_COUNT];
		boolean[] dangerous = SafePathCheck.dangerousAngles(level, mate, threatX, threatZ, fleeTuning.fleeDistance(),
				safeTuning);
		PlaceMemoryManager.markBlockedAngles(mate, levelValue, threatX, threatZ, fleeTuning.fleeDistance(), now,
				dangerous);
		return HerdAlarmRules.alarmedState(levelValue, now, fleeTuning.minFleeTicks(), mate.getX(), mate.getZ(),
				threatX, threatZ, fleeTuning.fleeDistance(), tryToHide, hidden,
				safeTuning.enabled() || PlaceMemoryManager.isEnabled(), dangerous);
	}

	/**
	 * Passes an alarm on from one animal that was alarmed in the previous pass to the
	 * same-type animals it can see within {@code herdAlarmHopDistance}, up to
	 * {@code tuning.max()} of them, nearest first. At most one bounded entity query and at
	 * most {@code tuning.max()} eye-to-eye line-of-sight raycasts are made. The alarmed
	 * animals flee from the threat position of the animal that alarmed the source.
	 */
	static List<Alarmed> spreadChain(Animal source, FleeState sourceState, Vec3 threatEye, HerdAlarmTuning tuning,
			FleeTuning fleeTuning, SafePathingTuning safeTuning, long now, Set<UUID> activeIds) {
		if (!tuning.enabled() || !fleeTuning.enabled() || sourceState.level() < tuning.baseLevel()) {
			return List.of();
		}
		if (!(source.level() instanceof ServerLevel level)) {
			return List.of();
		}

		double hop = tuning.hopDistance();
		AABB box = source.getBoundingBox().inflate(hop);
		List<Animal> animals = new ArrayList<>(
				level.getEntitiesOfClass(Animal.class, box, animal -> animal != source && animal.isAlive() && !animal.isRemoved()));

		List<AlarmCandidate> reachable = new ArrayList<>();
		Map<UUID, Animal> byId = new HashMap<>();
		for (Animal mate : animals) {
			UUID id = mate.getUUID();
			MobMemory memory = MemoryStore.memory(mate);
			AlarmCandidate candidate = new AlarmCandidate(id, mate.getType() == source.getType(),
					source.distanceToSqr(mate), activeIds.contains(id),
					FleeRules.skipped(mate.isLeashed(), mate.isPassenger(), mate.isVehicle(), mate.isInLove(), false),
					FleeManager.hasVanillaEscapeGoal(mate), memory.nextAlarmTime(), false);
			if (HerdAlarmRules.chainEligibleWithoutSight(candidate, tuning, now)) {
				byId.put(id, mate);
				reachable.add(candidate);
			}
		}
		reachable.sort(Comparator.comparingDouble(AlarmCandidate::distanceSq)
				.thenComparing(candidate -> candidate.id().toString()));

		List<AlarmCandidate> visible = new ArrayList<>();
		for (int i = 0; i < reachable.size() && i < tuning.max(); i++) {
			AlarmCandidate candidate = reachable.get(i);
			if (canSee(source, byId.get(candidate.id()))) {
				visible.add(new AlarmCandidate(candidate.id(), candidate.sameType(), candidate.distanceSq(),
						candidate.alreadyFleeing(), candidate.skipped(), candidate.vanillaEscape(),
						candidate.nextAlarmTime(), true));
			}
		}

		List<AlarmCandidate> chosen = HerdAlarmRules.chooseChain(visible, tuning, now);
		if (chosen.isEmpty()) {
			return List.of();
		}

		List<Alarmed> alarmed = new ArrayList<>(chosen.size());
		for (AlarmCandidate candidate : chosen) {
			Animal mate = byId.get(candidate.id());
			MobMemory memory = MemoryStore.memory(mate);
			memory.setNextAlarmTime(HerdAlarmRules.nextAlarmTime(now, tuning.cooldownTicks()));
			FleeState state = alarmedState(level, mate, threatEye.x(), threatEye.z(), threatEye, sourceState.level(),
					now, fleeTuning, safeTuning);
			alarmed.add(new Alarmed(mate, state));
		}

		return alarmed;
	}

	/** Vanilla block raycast from the source's eyes to the other animal's eyes. */
	private static boolean canSee(Animal source, Animal other) {
		Vec3 from = source.getEyePosition();
		Vec3 to = other.getEyePosition();
		HitResult hit = source.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
				source));
		return hit.getType() == HitResult.Type.MISS;
	}
}
