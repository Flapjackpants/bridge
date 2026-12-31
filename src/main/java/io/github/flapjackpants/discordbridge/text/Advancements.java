package io.github.flapjackpants.discordbridge.text;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.jspecify.annotations.Nullable;

/** Reads vanilla "X has made the advancement [Y]" chat messages. */
public final class Advancements {
	private Advancements() {}

	public static boolean isAnnouncement(Component message) {
		return message.getContents() instanceof TranslatableContents t
				&& t.getKey().startsWith("chat.type.advancement.");
	}

	/** Vanilla puts the player's entity tooltip on the display name; null when it is absent. */
	public static @Nullable UUID player(Component message) {
		return message.getContents() instanceof TranslatableContents t && t.getArgs().length > 0
				&& t.getArgs()[0] instanceof Component name
				&& name.getStyle().getHoverEvent() instanceof HoverEvent.ShowEntity show ? show.entity().uuid : null;
	}

	/** Vanilla puts "title, newline, description" in the advancement name's hover text; empty when it is absent. */
	public static String description(Component message) {
		if (!(message.getContents() instanceof TranslatableContents t) || t.getArgs().length < 2
				|| !(t.getArgs()[1] instanceof Component name)) {
			return "";
		}
		return name.visit((style, text) -> {
			if (style.getHoverEvent() instanceof HoverEvent.ShowText show) {
				List<Component> parts = show.value().getSiblings();
				return parts.isEmpty() ? Optional.empty() : Optional.of(parts.getLast().getString());
			}
			return Optional.<String>empty();
		}, "", Style.EMPTY).orElse("");
	}
}
