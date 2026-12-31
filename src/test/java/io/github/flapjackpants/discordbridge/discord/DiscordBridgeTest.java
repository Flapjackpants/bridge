package io.github.flapjackpants.discordbridge.discord;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.List;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import org.junit.jupiter.api.Test;

class DiscordBridgeTest {
	private static final String HEAD = "https://mc-heads.net/avatar/abc/64";

	@Test
	void playerCard() {
		MessageEmbed e = DiscordBridge.playerEmbed("a_b_ made it", "*Do it*", HEAD, 0xF1C40F);
		assertEquals("a_b_ made it", e.getAuthor().getName());
		assertEquals(HEAD, e.getAuthor().getIconUrl());
		assertEquals("*Do it*", e.getDescription());
		assertEquals(0xF1C40F, e.getColorRaw());
	}

	@Test
	void blankDescriptionIsLeftOut() {
		assertNull(DiscordBridge.playerEmbed("X left the game", "", HEAD, 0).getDescription());
	}

	@Test
	void badIconUrlKeepsTheCard() {
		for (String url : Arrays.asList(null, "", "not a url", "https://x.test/" + "a".repeat(2000))) {
			MessageEmbed e = DiscordBridge.playerEmbed("X joined the game", "", url, 0);
			assertEquals("X joined the game", e.getAuthor().getName());
			assertNull(e.getAuthor().getIconUrl());
		}
	}

	@Test
	void replyLabel() {
		assertEquals("X died", DiscordBridge.cardText(List.of(DiscordBridge.playerEmbed("X died", "", HEAD, 0))));
		assertEquals("[message]", DiscordBridge.cardText(List.of()));
		assertEquals("[message]", DiscordBridge.cardText(List.of(new EmbedBuilder().setTitle("t").build())));
	}
}
