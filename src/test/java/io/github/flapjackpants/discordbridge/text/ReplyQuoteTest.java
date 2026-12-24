package io.github.flapjackpants.discordbridge.text;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.TextColor;
import org.junit.jupiter.api.Test;

class ReplyQuoteTest {
	private static ReplyQuote quote(String content) {
		return ReplyQuote.of("Bob", content, "[image]", false, 512, 5);
	}

	@Test
	void showsAuthorAndText() {
		assertEquals("  ┌─ Bob: What is that achievement", quote("What is that achievement").render(false).getString());
	}

	@Test
	void longTextIsCutButHoverKeepsIt() {
		ReplyQuote q = quote("a".repeat(100));
		assertEquals("a".repeat(44) + "…", q.text());
		HoverEvent hover = q.render(false).getSiblings().get(1).getStyle().getHoverEvent();
		assertEquals("a".repeat(100), ((HoverEvent.ShowText) hover).value().getString());
	}

	@Test
	void longNamesLeaveLessRoomForText() {
		assertEquals(32, ReplyQuote.of("Minecraft Server", "a".repeat(100), "", false, 512, 5).text().length());
		assertEquals(16, ReplyQuote.of("n".repeat(80), "a".repeat(100), "", false, 512, 5).text().length());
	}

	@Test
	void severalLinesBecomeOne() {
		ReplyQuote q = quote("one\ntwo\n\nthree");
		assertEquals("one two three", q.text());
		assertEquals("one\ntwo\n\nthree", q.fullText());
	}

	@Test
	void escapesDisappear() {
		assertEquals("some_player *hi* C:\\dir", quote("some\\_player \\*hi\\* C:\\dir").text());
	}

	@Test
	void blankUsesLabel() {
		assertEquals("[image]", quote(" ").text());
	}

	@Test
	void stripsLegacyFormatting() {
		ReplyQuote q = ReplyQuote.of("§cBob", "§lhi", "", false, 512, 5);
		assertEquals("Bob", q.author());
		assertEquals("hi", q.text());
	}

	@Test
	void highlightOnlyChangesTheName() {
		Component plain = quote("hi").render(false);
		Component highlighted = quote("hi").render(true);
		assertEquals(TextColor.fromLegacyFormat(ChatFormatting.GRAY), plain.getSiblings().get(0).getStyle().getColor());
		assertEquals(TextColor.fromLegacyFormat(ChatFormatting.YELLOW),
				highlighted.getSiblings().get(0).getStyle().getColor());
		assertEquals(plain.getSiblings().get(1), highlighted.getSiblings().get(1));
	}
}
