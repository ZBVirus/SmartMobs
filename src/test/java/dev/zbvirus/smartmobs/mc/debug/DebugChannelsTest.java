package dev.zbvirus.smartmobs.mc.debug;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class DebugChannelsTest {
	@Test
	void defaultsEnableAllChannels() {
		DebugChannels channels = DebugChannels.DEFAULT;
		assertTrue(channels.chat());
		assertTrue(channels.bar());
		assertTrue(channels.particles());
		assertTrue(channels.labels());
		assertTrue(channels.anyMessageChannel());
		assertEquals("chat=on, bar=on, particles=on, labels=on", channels.summary());
	}

	@Test
	void withHelpersSetIndividualChannelsImmutably() {
		DebugChannels channels = DebugChannels.DEFAULT;
		DebugChannels noChat = channels.withChat(false);
		assertFalse(noChat.chat());
		assertTrue(noChat.bar());
		assertTrue(noChat.particles());
		assertTrue(channels.chat());

		DebugChannels noBar = noChat.withBar(false);
		assertFalse(noBar.bar());
		DebugChannels noParticles = noBar.withParticles(false);
		assertFalse(noParticles.particles());
		assertTrue(noParticles.labels());
		assertEquals("chat=off, bar=off, particles=off, labels=on", noParticles.summary());

		DebugChannels noLabels = noParticles.withLabels(false);
		assertFalse(noLabels.labels());
		assertEquals("chat=off, bar=off, particles=off, labels=off", noLabels.summary());
	}

	@Test
	void toggleHelpersFlipOnlyTheirChannel() {
		DebugChannels channels = DebugChannels.DEFAULT.toggleChat();
		assertFalse(channels.chat());
		assertTrue(channels.bar());
		assertTrue(channels.particles());

		channels = channels.toggleBar();
		assertFalse(channels.bar());
		assertFalse(channels.chat());
		assertTrue(channels.particles());

		channels = channels.toggleParticles();
		assertFalse(channels.particles());
		assertFalse(channels.anyMessageChannel());
		assertTrue(channels.labels());

		channels = channels.toggleLabels();
		assertFalse(channels.labels());
		assertTrue(channels.summary().contains("labels=off"));

		channels = channels.toggleChat();
		assertTrue(channels.anyMessageChannel());
		assertTrue(channels.summary().contains("chat=on"));
	}

	@Test
	void bothMessageChannelsOffSkipsMessagesRegardlessOfFocus() {
		DebugChannels channels = DebugChannels.DEFAULT.withChat(false).withBar(false);
		assertTrue(channels.particles());
		assertFalse(channels.anyMessageChannel());
		assertFalse(channels.shouldSendMessage(true));
		assertFalse(channels.shouldSendMessage(false));
	}

	@Test
	void shouldSendMessageCombinesFocusAndChannelState() {
		UUID focusedMob = UUID.randomUUID();
		UUID otherMob = UUID.randomUUID();
		Set<UUID> focus = Set.of(focusedMob);
		DebugChannels chatOnly = DebugChannels.DEFAULT.withBar(false);
		DebugChannels barOnly = DebugChannels.DEFAULT.withChat(false);

		assertTrue(chatOnly.shouldSendMessage(DebugFocusPolicy.matches(focus, focusedMob)));
		assertFalse(chatOnly.shouldSendMessage(DebugFocusPolicy.matches(focus, otherMob)));
		assertTrue(barOnly.shouldSendMessage(DebugFocusPolicy.matches(focus, focusedMob)));
		assertFalse(barOnly.shouldSendMessage(DebugFocusPolicy.matches(focus, null)));
		assertFalse(barOnly.shouldSendMessage(DebugFocusPolicy.matches(Set.of(), focusedMob)
				&& false));
		assertTrue(barOnly.shouldSendMessage(DebugFocusPolicy.matches(Set.of(), otherMob)));
	}

	@Test
	void labelsChannelTogglesIndependentlyOfMessageChannelsAndParticles() {
		DebugChannels noLabels = DebugChannels.DEFAULT.toggleLabels();
		assertFalse(noLabels.labels());
		assertTrue(noLabels.chat());
		assertTrue(noLabels.bar());
		assertTrue(noLabels.particles());
		assertTrue(noLabels.anyMessageChannel());

		DebugChannels onlyLabels = DebugChannels.DEFAULT
				.withChat(false).withBar(false).withParticles(false);
		assertTrue(onlyLabels.labels());
		assertFalse(onlyLabels.anyMessageChannel());
		assertEquals("chat=off, bar=off, particles=off, labels=on", onlyLabels.summary());
	}
}
