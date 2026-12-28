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
		assertTrue(channels.anyMessageChannel());
		assertEquals("chat=on, bar=on, particles=on", channels.summary());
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
		assertEquals("chat=off, bar=off, particles=off", noParticles.summary());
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
}
