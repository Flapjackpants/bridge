package io.github.flapjackpants.discordbridge.text;

import static org.junit.jupiter.api.Assertions.*;

import io.github.flapjackpants.discordbridge.config.BridgeConfig;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.junit.jupiter.api.Test;

class ComponentRendererTest {
	@Test
	void replacesFirstChild() {
		Style blue = Style.EMPTY.withColor(TextColor.fromRgb(0x0000FF));
		MutableComponent root = Component.literal("");
		root.append(Component.literal("[D] ").withStyle(Style.EMPTY.withColor(TextColor.fromRgb(0x123456))));
		root.append(Component.literal("<A>").withStyle(blue));
		root.append(Component.literal(" hi"));
		Component out = ComponentRenderer.withPrefix(root, "[X] ", 0xFF0000);
		assertEquals("[X] <A> hi", out.getString());
		assertEquals(0xFF0000, out.getSiblings().get(0).getStyle().getColor().getValue());
		assertEquals(blue, out.getSiblings().get(1).getStyle());
	}

	@Test
	void noChildrenUnchanged() {
		Component c = Component.literal("plain");
		assertSame(c, ComponentRenderer.withPrefix(c, "[X] ", 0xFF0000));
	}

	@Test
	void emojiLooksLikeBody() {
		Component out = ComponentRenderer.render(List.of(
				new Segment(" hi ", Role.BODY, null, null),
				new Segment(":x:", Role.EMOJI, null, null)), new BridgeConfig());
		assertEquals(" hi :x:", out.getString());
		assertEquals(2, out.getSiblings().size());
		assertEquals(out.getSiblings().get(0).getStyle().getColor().getValue(),
				out.getSiblings().get(1).getStyle().getColor().getValue());
	}

	@Test
	void nameColorOnlyTouchesName() {
		BridgeConfig cfg = new BridgeConfig();
		Component before = ComponentRenderer.render(InboundFormatter.format(new InboundMessage("Al", "al_u", "hi",
				null, List.of(), List.of(), "https://discord.com/channels/1/2/3"), cfg), cfg);
		Component after = ComponentRenderer.withNameColor(ComponentRenderer.withPrefix(before, "", 0xFF0000), 0xE67E22);
		assertEquals("<Al>", after.getSiblings().get(1).getString());
		Style style = after.getSiblings().get(1).getStyle();
		assertEquals(0xE67E22, style.getColor().getValue());
		assertEquals(before.getSiblings().get(1).getStyle().getHoverEvent(), style.getHoverEvent());
		assertEquals(before.getSiblings().get(1).getStyle().getClickEvent(), style.getClickEvent());
		assertNotNull(style.getClickEvent());
		assertEquals(before.getSiblings().get(2), after.getSiblings().get(2));
	}

	@Test
	void nameColorWithoutNameUnchanged() {
		Component c = Component.literal("plain");
		assertSame(c, ComponentRenderer.withNameColor(c, 0xFF0000));
	}
}
