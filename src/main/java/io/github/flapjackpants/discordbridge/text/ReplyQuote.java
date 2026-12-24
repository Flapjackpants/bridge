package io.github.flapjackpants.discordbridge.text;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;

/**
 * The chat line above a Discord reply: who is being answered and what they said.
 *
 * @param text one short line
 * @param fullText shown on hover
 * @param fromMinecraft the answered message was sent by the Minecraft player named {@code author}
 */
public record ReplyQuote(String author, String text, String fullText, boolean fromMinecraft) {
	private static final int LINE_LENGTH = 48; // author and text; about one chat line at the default width
	private static final int MIN_TEXT = 16; // for very long author names, which may wrap

	/** {@code strippedContent} is the message without markdown; {@code attachmentLabel} stands in when it is blank. */
	public static ReplyQuote of(String author, String strippedContent, String attachmentLabel, boolean fromMinecraft,
			int maxLength, int maxLines) {
		String source = strippedContent.isBlank() ? attachmentLabel : strippedContent;
		String plain = source.replaceAll("\\\\([\\p{Punct}])", "$1"); // Discord hides the backslash of an escape
		String name = TextSanitizer.stripLegacyFormatting(author);
		return new ReplyQuote(name,
				TextSanitizer.forMinecraft(plain.replaceAll("\\s+", " "),
						Math.max(LINE_LENGTH - name.length(), MIN_TEXT), 1),
				TextSanitizer.forMinecraft(plain, maxLength, maxLines), fromMinecraft);
	}

	/** {@code highlight}: the viewer is the player being answered. */
	public Component render(boolean highlight) {
		return Component.literal("  ┌─ ").withStyle(ChatFormatting.DARK_GRAY)
				.append(Component.literal(author).withStyle(highlight ? ChatFormatting.YELLOW : ChatFormatting.GRAY))
				.append(Component.literal(": " + text).withStyle(style -> style.withColor(ChatFormatting.GRAY)
						.withHoverEvent(new HoverEvent.ShowText(Component.literal(fullText)))));
	}
}
