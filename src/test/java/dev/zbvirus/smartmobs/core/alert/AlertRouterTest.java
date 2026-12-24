package dev.zbvirus.smartmobs.core.alert;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.Difficulty;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.profile.MobProfileRegistry;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import org.junit.jupiter.api.Test;

class AlertRouterTest {
	private static final String OVERWORLD = "minecraft:overworld";
	private static final String NETHER = "minecraft:the_nether";
	private final MobProfileRegistry registry = MobProfileRegistry.vanillaDefaults();

	private static EntityRef ref(String seed, EntityKind kind) {
		return new EntityRef(UUID.nameUUIDFromBytes(seed.getBytes()), kind);
	}

	private ResolvedProfile wild(String id) {
		return ProtectionPolicy.wild(registry.resolve(id));
	}

	private RuleSnapshot normal() {
		return new RuleSnapshot(true, true, Difficulty.NORMAL, 0);
	}

	private RuleSnapshot peaceful() {
		return new RuleSnapshot(true, true, Difficulty.PEACEFUL, 0);
	}

	private static EntityObservation obs(String seed, EntityKind kind, ResolvedProfile profile) {
		return new EntityObservation(ref(seed, kind), new Vec3(1, 64, 1), profile, 1.0);
	}

	@Test
	void animalAttackedAlertsSameSpeciesOnlyAndExcludesTamed() {
		AlertRouter router = new AlertRouter();
		EntityRef source = ref("cow-source", EntityKind.PASSIVE_MOB);
		EntityRef cow = ref("cow-ally", EntityKind.PASSIVE_MOB);
		EntityRef pig = ref("pig", EntityKind.PASSIVE_MOB);
		EntityRef tamedCow = ref("tamed-cow", EntityKind.TAMED_PET);
		UUID owner = UUID.randomUUID();
		List<EntityObservation> nearby = List.of(
				obs("cow-ally", EntityKind.PASSIVE_MOB, wild("minecraft:cow")),
				obs("pig", EntityKind.PASSIVE_MOB, wild("minecraft:pig")),
				obs("tamed-cow", EntityKind.TAMED_PET, ProtectionPolicy.tame(registry.resolve("minecraft:cow"), owner)));
		List<Alert> alerts = router.route(AlertKind.ATTACKED, source, wild("minecraft:cow"), ref("player", EntityKind.PLAYER),
				new Vec3(0, 64, 0), OVERWORLD, 100, nearby, GroupView.ungrouped(), normal());
		assertEquals(1, alerts.size());
		assertEquals(cow, alerts.get(0).recipient());
		assertEquals(AlertKind.ATTACKED, alerts.get(0).kind());
		assertEquals(OVERWORLD, alerts.get(0).levelKey());
		assertEquals(1, alerts.get(0).hop());
		assertFalse(alerts.get(0).recipient().equals(pig));
		assertFalse(alerts.get(0).recipient().equals(tamedCow));

		// Tamed source never alerts.
		assertTrue(router.route(AlertKind.ATTACKED, source,
				ProtectionPolicy.tame(registry.resolve("minecraft:cow"), owner), ref("player", EntityKind.PLAYER),
				new Vec3(0, 64, 0), OVERWORLD, 100, nearby, GroupView.ungrouped(), normal()).isEmpty());
	}

	@Test
	void preyPanicExcludesPredatorsVillagersAndTamed() {
		AlertRouter router = new AlertRouter();
		EntityRef source = ref("cow-fleeing", EntityKind.PASSIVE_MOB);
		List<EntityObservation> nearby = List.of(
				obs("pig", EntityKind.PASSIVE_MOB, wild("minecraft:pig")),
				obs("sheep", EntityKind.PASSIVE_MOB, wild("minecraft:sheep")),
				obs("wolf", EntityKind.HOSTILE_MOB, wild("minecraft:wolf")),
				obs("villager", EntityKind.VILLAGER, wild("minecraft:villager")),
				obs("tamed-pig", EntityKind.TAMED_PET,
						ProtectionPolicy.tame(registry.resolve("minecraft:pig"), UUID.randomUUID())));
		List<Alert> alerts = router.route(AlertKind.FLEEING, source, wild("minecraft:cow"),
				ref("wolf-attacker", EntityKind.HOSTILE_MOB), new Vec3(0, 64, 0), OVERWORLD, 100, nearby,
				GroupView.ungrouped(), normal());
		assertEquals(2, alerts.size());
		assertTrue(alerts.stream().anyMatch(a -> a.recipient().equals(ref("pig", EntityKind.PASSIVE_MOB))));
		assertTrue(alerts.stream().anyMatch(a -> a.recipient().equals(ref("sheep", EntityKind.PASSIVE_MOB))));
		assertFalse(alerts.stream().anyMatch(a -> a.recipient().equals(ref("wolf", EntityKind.HOSTILE_MOB))));
		assertFalse(alerts.stream().anyMatch(a -> a.recipient().equals(ref("villager", EntityKind.VILLAGER))));
	}

	@Test
	void monsterAlertsSameTypeAndReportsToLeaderEvenWithoutSight() {
		AlertRouter router = new AlertRouter();
		EntityRef source = ref("zombie-source", EntityKind.HOSTILE_MOB);
		EntityRef zombie = ref("zombie-ally", EntityKind.HOSTILE_MOB);
		EntityRef husk = ref("husk", EntityKind.HOSTILE_MOB);
		EntityRef leader = ref("zombie-leader", EntityKind.HOSTILE_MOB);
		List<EntityObservation> nearby = List.of(
				obs("zombie-ally", EntityKind.HOSTILE_MOB, wild("minecraft:zombie")),
				obs("husk", EntityKind.HOSTILE_MOB, wild("minecraft:husk")));
		GroupView group = new GroupView(Optional.of(leader), List.of(source, zombie, leader), List.of(), 1,
				Optional.empty(), 0);
		EntityRef target = ref("player", EntityKind.PLAYER);
		List<Alert> alerts = router.route(AlertKind.ATTACKED, source, wild("minecraft:zombie"), target,
				new Vec3(0, 64, 0), OVERWORLD, 100, nearby, group, normal());
		assertEquals(2, alerts.size());
		assertTrue(alerts.stream().anyMatch(a -> a.recipient().equals(zombie)));
		assertTrue(alerts.stream().anyMatch(a -> a.recipient().equals(leader)));
		assertFalse(alerts.stream().anyMatch(a -> a.recipient().equals(husk)));

		// Rules/protection gates.
		assertTrue(router.route(AlertKind.ATTACKED, source, wild("minecraft:zombie"), target,
				new Vec3(0, 64, 0), OVERWORLD, 200, nearby, GroupView.ungrouped(), peaceful()).isEmpty());
		assertTrue(router.route(AlertKind.ATTACKED, source, ProtectionPolicy.neutral(registry.resolve("minecraft:zombie")),
				target, new Vec3(0, 64, 0), OVERWORLD, 200, nearby, GroupView.ungrouped(), normal()).isEmpty());
		assertTrue(router.route(AlertKind.ATTACKED, source, wild("minecraft:wither"), target,
				new Vec3(0, 64, 0), OVERWORLD, 200, nearby, GroupView.ungrouped(), normal()).isEmpty());
	}

	@Test
	void perSourceCooldownPreventsSpamAndTierZeroCooldownAllowsImmediate() {
		AlertRouter router = new AlertRouter();
		EntityRef source = ref("cow-source", EntityKind.PASSIVE_MOB);
		List<EntityObservation> nearby = List.of(
				obs("cow-ally", EntityKind.PASSIVE_MOB, wild("minecraft:cow")));
		assertEquals(1, router.route(AlertKind.SIGHTING, source, wild("minecraft:cow"),
				ref("player", EntityKind.PLAYER), new Vec3(0, 64, 0), OVERWORLD, 100, nearby,
				GroupView.ungrouped(), normal()).size());
		assertTrue(router.route(AlertKind.SIGHTING, source, wild("minecraft:cow"),
				ref("player", EntityKind.PLAYER), new Vec3(0, 64, 0), OVERWORLD, 105, nearby,
				GroupView.ungrouped(), normal()).isEmpty());
		assertEquals(1, router.route(AlertKind.SIGHTING, source, wild("minecraft:cow"),
				ref("player", EntityKind.PLAYER), new Vec3(0, 64, 0), OVERWORLD, 110, nearby,
				GroupView.ungrouped(), normal()).size());
		// Different kind has separate key.
		assertEquals(1, router.route(AlertKind.FLEEING, source, wild("minecraft:cow"),
				ref("player", EntityKind.PLAYER), new Vec3(0, 64, 0), OVERWORLD, 101, nearby,
				GroupView.ungrouped(), normal()).size());
		assertTrue(router.trackedSourceCount() <= AlertRouter.DEFAULT_MAX_TRACKED_SOURCES);

		AlertRouter fast = new AlertRouter(0, 2, 40);
		assertEquals(1, fast.route(AlertKind.SIGHTING, source, wild("minecraft:cow"),
				ref("player", EntityKind.PLAYER), new Vec3(0, 64, 0), OVERWORLD, 100, nearby,
				GroupView.ungrouped(), normal()).size());
		assertEquals(1, fast.route(AlertKind.SIGHTING, source, wild("minecraft:cow"),
				ref("player", EntityKind.PLAYER), new Vec3(0, 64, 0), OVERWORLD, 100, nearby,
				GroupView.ungrouped(), normal()).size());

		GroupView tier4 = new GroupView(Optional.empty(), List.of(), List.of(), 4, Optional.empty(), 0);
		AlertRouter tiered = new AlertRouter(10, 2, 40);
		assertEquals(1, tiered.route(AlertKind.SIGHTING, source, wild("minecraft:cow"),
				ref("player", EntityKind.PLAYER), new Vec3(0, 64, 0), OVERWORLD, 100, nearby, tier4,
				normal()).size());
		assertEquals(1, tiered.route(AlertKind.SIGHTING, source, wild("minecraft:cow"),
				ref("player", EntityKind.PLAYER), new Vec3(0, 64, 0), OVERWORLD, 100, nearby, tier4,
				normal()).size());
	}

	@Test
	void hopAndTimeCapsStopPropagationLoops() {
		AlertRouter router = new AlertRouter(0, 2, 40);
		EntityRef source = ref("cow1", EntityKind.PASSIVE_MOB);
		EntityRef receiver = ref("cow2", EntityKind.PASSIVE_MOB);
		List<EntityObservation> nearby = List.of(
				obs("cow2", EntityKind.PASSIVE_MOB, wild("minecraft:cow")));
		List<Alert> first = router.route(AlertKind.FLEEING, source, wild("minecraft:cow"),
				ref("player", EntityKind.PLAYER), new Vec3(0, 64, 0), OVERWORLD, 100, nearby,
				GroupView.ungrouped(), normal());
		assertEquals(1, first.size());
		assertEquals(1, first.get(0).hop());

		List<EntityObservation> nextNearby = List.of(
				obs("cow3", EntityKind.PASSIVE_MOB, wild("minecraft:cow")));
		List<Alert> second = router.relay(first.get(0), receiver, wild("minecraft:cow"),
				new Vec3(1, 64, 1), 105, nextNearby, GroupView.ungrouped(), normal());
		assertEquals(1, second.size());
		assertEquals(2, second.get(0).hop());
		assertEquals(100, second.get(0).createdAtTick());

		// Hop cap: a hop-2 alert cannot relay further.
		assertTrue(router.relay(second.get(0), ref("cow3", EntityKind.PASSIVE_MOB), wild("minecraft:cow"),
				new Vec3(2, 64, 2), 106, nearby, GroupView.ungrouped(), normal()).isEmpty());

		// Time cap: hop-1 alert older than 40 ticks cannot relay.
		assertTrue(router.relay(first.get(0), receiver, wild("minecraft:cow"),
				new Vec3(1, 64, 1), 141, nextNearby, GroupView.ungrouped(), normal()).isEmpty());
	}

	@Test
	void alertsNeverCrossDimensions() {
		AlertRouter router = new AlertRouter();
		EntityRef source = ref("zombie-source", EntityKind.HOSTILE_MOB);
		EntityRef ally = ref("zombie-ally", EntityKind.HOSTILE_MOB);
		EntityRef leader = ref("zombie-leader", EntityKind.HOSTILE_MOB);
		List<EntityObservation> nearby = List.of(
				obs("zombie-ally", EntityKind.HOSTILE_MOB, wild("minecraft:zombie")));
		Map<EntityRef, String> levels = Map.of(ally, NETHER, leader, NETHER);
		GroupView group = new GroupView(Optional.of(leader), List.of(source, ally, leader), List.of(), 1,
				Optional.empty(), 0);
		List<Alert> alerts = router.route(AlertKind.ATTACKED, source, wild("minecraft:zombie"),
				ref("player", EntityKind.PLAYER), new Vec3(0, 64, 0), OVERWORLD, 100, nearby, levels, group,
				normal());
		assertTrue(alerts.isEmpty());

		Map<EntityRef, String> sameLevel = Map.of(ally, OVERWORLD);
		List<Alert> visible = router.route(AlertKind.SIGHTING, source, wild("minecraft:zombie"),
				ref("player", EntityKind.PLAYER), new Vec3(0, 64, 0), OVERWORLD, 100, nearby, sameLevel,
				GroupView.ungrouped(), normal());
		assertEquals(1, visible.size());
		assertEquals(OVERWORLD, visible.get(0).levelKey());
	}
	@Test
	void relayDoesNotEchoOriginalSourceOrRecipient() {
		AlertRouter router = new AlertRouter(0, 2, 40);
		EntityRef a = ref("cow-a", EntityKind.PASSIVE_MOB);
		EntityRef b = ref("cow-b", EntityKind.PASSIVE_MOB);
		EntityRef c = ref("cow-c", EntityKind.PASSIVE_MOB);
		List<EntityObservation> firstNearby = List.of(
				obs("cow-b", EntityKind.PASSIVE_MOB, wild("minecraft:cow")));
		List<EntityObservation> nearby = List.of(
				obs("cow-b", EntityKind.PASSIVE_MOB, wild("minecraft:cow")),
				obs("cow-c", EntityKind.PASSIVE_MOB, wild("minecraft:cow")),
				obs("cow-a", EntityKind.PASSIVE_MOB, wild("minecraft:cow")));
		List<Alert> first = router.route(AlertKind.FLEEING, a, wild("minecraft:cow"),
				ref("wolf", EntityKind.HOSTILE_MOB), new Vec3(0, 64, 0), OVERWORLD, 100, firstNearby,
				GroupView.ungrouped(), normal());
		assertEquals(1, first.size());
		Alert hop1 = first.get(0);
		assertEquals(ref("cow-b", EntityKind.PASSIVE_MOB), hop1.recipient());

		List<Alert> relayed = router.relay(hop1, hop1.recipient(), wild("minecraft:cow"),
				new Vec3(1, 64, 1), 105, nearby, GroupView.ungrouped(), normal());
		assertEquals(1, relayed.size());
		assertEquals(c, relayed.get(0).recipient());
		assertFalse(relayed.stream().anyMatch(alert -> alert.recipient().equals(a)));
		assertFalse(relayed.stream().anyMatch(alert -> alert.recipient().equals(b)));
		assertEquals(2, relayed.get(0).hop());

		// Hop cap still stops a hop-2 alert from relaying again.
		assertTrue(router.relay(relayed.get(0), c, wild("minecraft:cow"), new Vec3(2, 64, 2), 106,
				nearby, GroupView.ungrouped(), normal()).isEmpty());
	}

	@Test
	void relayedMonsterAlertSkipsLeaderDuplicateAndOriginalSource() {
		AlertRouter router = new AlertRouter(0, 2, 40);
		EntityRef source = ref("zombie-source", EntityKind.HOSTILE_MOB);
		EntityRef receiver = ref("zombie-receiver", EntityKind.HOSTILE_MOB);
		EntityRef third = ref("zombie-third", EntityKind.HOSTILE_MOB);
		EntityRef leader = ref("zombie-leader", EntityKind.HOSTILE_MOB);
		List<EntityObservation> firstNearby = List.of(
				obs("zombie-receiver", EntityKind.HOSTILE_MOB, wild("minecraft:zombie")));
		List<EntityObservation> nearby = List.of(
				obs("zombie-receiver", EntityKind.HOSTILE_MOB, wild("minecraft:zombie")),
				obs("zombie-third", EntityKind.HOSTILE_MOB, wild("minecraft:zombie")),
				obs("zombie-source", EntityKind.HOSTILE_MOB, wild("minecraft:zombie")),
				obs("zombie-leader", EntityKind.HOSTILE_MOB, wild("minecraft:zombie")));
		GroupView group = new GroupView(Optional.of(leader), List.of(source, receiver, leader), List.of(), 1,
				Optional.empty(), 0);
		EntityRef target = ref("player", EntityKind.PLAYER);
		List<Alert> first = router.route(AlertKind.ATTACKED, source, wild("minecraft:zombie"), target,
				new Vec3(0, 64, 0), OVERWORLD, 100, firstNearby, group, normal());
		assertEquals(2, first.size());
		Alert toReceiver = first.stream().filter(alert -> alert.recipient().equals(receiver)).findFirst()
				.orElseThrow();

		List<Alert> relayed = router.relay(toReceiver, receiver, wild("minecraft:zombie"),
				new Vec3(1, 64, 1), 105, nearby, group, normal());
		assertEquals(1, relayed.size());
		assertEquals(third, relayed.get(0).recipient());
		assertFalse(relayed.stream().anyMatch(alert -> alert.recipient().equals(leader)));
		assertFalse(relayed.stream().anyMatch(alert -> alert.recipient().equals(source)));
		assertFalse(relayed.stream().anyMatch(alert -> alert.recipient().equals(receiver)));
	}

	@Test
	void neutralAnimalRecipientsAreExcludedFromAlerts() {
		AlertRouter router = new AlertRouter();
		EntityRef source = ref("cow-source", EntityKind.PASSIVE_MOB);
		EntityRef neutralCow = ref("neutral-cow", EntityKind.PASSIVE_MOB);
		EntityRef wildCow = ref("wild-cow", EntityKind.PASSIVE_MOB);
		List<EntityObservation> nearby = List.of(
				obs("neutral-cow", EntityKind.PASSIVE_MOB, ProtectionPolicy.neutral(registry.resolve("minecraft:cow"))),
				obs("wild-cow", EntityKind.PASSIVE_MOB, wild("minecraft:cow")));
		List<Alert> alerts = router.route(AlertKind.ATTACKED, source, wild("minecraft:cow"),
				ref("player", EntityKind.PLAYER), new Vec3(0, 64, 0), OVERWORLD, 100, nearby,
				GroupView.ungrouped(), normal());
		assertEquals(1, alerts.size());
		assertEquals(wildCow, alerts.get(0).recipient());
		assertFalse(alerts.stream().anyMatch(alert -> alert.recipient().equals(neutralCow)));

		// Neutral animals never join prey panic either.
		AlertRouter panicRouter = new AlertRouter();
		List<Alert> panic = panicRouter.route(AlertKind.FLEEING, source, wild("minecraft:cow"),
				ref("wolf", EntityKind.HOSTILE_MOB), new Vec3(0, 64, 0), OVERWORLD, 100, nearby,
				GroupView.ungrouped(), normal());
		assertEquals(1, panic.size());
		assertEquals(wildCow, panic.get(0).recipient());
	}
}
