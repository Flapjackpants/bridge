package io.github.flapjackpants.discordbridge.text;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.SharedConstants;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class AdvancementsTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	/** Uses vanilla's own name component, so a change in its shape fails here. */
	private static Component announcement(Component title) {
		Component name = Advancement.name(Advancement.Builder.advancement()
				.display(Items.TNT, title, Component.literal("Have a Sulfur Cube absorb a TNT block"),
						AdvancementType.TASK, true, true, false)
				.build(Identifier.fromNamespaceAndPath("test", "uh_oh")));
		return Component.translatable("chat.type.advancement.task", Component.literal("EtCh4"), name);
	}

	@Test
	void readsVanillaAnnouncement() {
		Component message = announcement(Component.literal("Uh-Oh"));
		assertTrue(Advancements.isAnnouncement(message));
		assertEquals("EtCh4 has made the advancement [Uh-Oh]", message.getString());
		assertEquals("Have a Sulfur Cube absorb a TNT block", Advancements.description(message));
	}

	@Test
	void titleWithSeveralParts() {
		assertEquals("Have a Sulfur Cube absorb a TNT block",
				Advancements.description(announcement(Component.literal("Uh").append("-Oh"))));
	}

	@Test
	void otherMessagesIgnored() {
		assertFalse(Advancements.isAnnouncement(Component.literal("EtCh4 has made the advancement [Uh-Oh]")));
		assertFalse(Advancements.isAnnouncement(Component.translatable("multiplayer.player.joined", "EtCh4")));
	}

	@Test
	void missingDescription() {
		assertEquals("", Advancements.description(Component.literal("x")));
		assertEquals("", Advancements.description(Component.translatable("chat.type.advancement.task", "a")));
		assertEquals("", Advancements.description(
				Component.translatable("chat.type.advancement.task", "a", Component.literal("[b]"))));
	}
}
