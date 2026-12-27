package io.github.flapjackpants.discordbridge.gametest;

import io.github.flapjackpants.discordbridge.client.ClientSettingsScreen;
import io.github.flapjackpants.discordbridge.config.BridgeConfig;
import io.github.flapjackpants.discordbridge.net.BridgeNetworking;
import io.github.flapjackpants.discordbridge.net.RichMessage;
import io.github.flapjackpants.discordbridge.text.ComponentRenderer;
import io.github.flapjackpants.discordbridge.text.InboundFormatter;
import io.github.flapjackpants.discordbridge.text.InboundMessage;
import io.github.flapjackpants.discordbridge.text.ReplyQuote;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotComparisonAlgorithm;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotComparisonOptions;
import net.minecraft.server.MinecraftServer;

/**
 * Plays Discord messages into a real client and compares screenshots with src/gametest/resources/templates.
 * No Discord connection is involved.
 */
public final class ChatAppearanceTest implements FabricClientGameTest {
	/** Absorbs off-by-one blur rounding; the default (0.005) would miss a recolored name or a cut-off label. */
	private static final float MAX_DIFFERENCE = 0.00005f;
	private static final String XP_SOUND = "minecraft:entity.experience_orb.pickup";
	private static final String DISCORD_SOUND = "discordbridge:reply_ping";

	@Override
	public void runTest(ClientGameTestContext context) {
		context.getInput().resizeWindow(640, 480); // GUI scale 2 gives 320x240, the smallest screen the game lays out
		context.runOnClient(mc -> mc.options.textBackgroundOpacity().set(1.0)); // keeps the world out of the picture
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitFor(mc -> BridgeNetworking.anyRich());
			List<String> pings = new CopyOnWriteArrayList<>();
			context.runOnClient(mc -> mc.getSoundManager().addListener((sound, events, range, loaded) -> {
				String id = sound.getIdentifier().toString();
				if (id.equals(XP_SOUND) || id.equals(DISCORD_SOUND)) {
					pings.add(id);
				}
			}));
			sendAll(world);
			assertChat(context, "chat-role-colors-and-prefix");

			assertPings(pings, XP_SOUND);

			context.getInput().lookAt(0, 90); // plain grass behind the menu; the sky changes between runs
			context.setScreen(() -> new ClientSettingsScreen(null));
			context.waitTicks(5);
			assertRegion(context, "settings-screen", 14, 112, 612, 300);
			// these fail unless the button exists and shows exactly this state
			context.clickScreenButton("Role colors: ON");
			context.clickScreenButton("Show prefix: ON");
			context.clickScreenButton("Reply sound: XP");
			context.clickScreenButton("gui.done");

			sendAll(world);
			assertChat(context, "chat-plain");
			assertPings(pings, XP_SOUND, DISCORD_SOUND);
		}
	}

	/** Each round has one reply to this player, so it adds exactly one sound. */
	private static void assertPings(List<String> heard, String... expected) {
		if (!heard.equals(List.of(expected))) {
			throw new AssertionError("Expected reply sounds " + List.of(expected) + ", heard " + heard);
		}
	}

	private static void assertChat(ClientGameTestContext context, String template) {
		context.waitTicks(10);
		assertRegion(context, template, 0, 292, 640, 108); // the newest six lines
	}

	private static void assertRegion(ClientGameTestContext context, String template, int x, int y, int w, int h) {
		context.assertScreenshotEquals(TestScreenshotComparisonOptions.of(template)
				.withRegion(x, y, w, h)
				.withAlgorithm(TestScreenshotComparisonAlgorithm.meanSquaredDifference(MAX_DIFFERENCE))
				.save());
	}

	/** Six lines: a message, a reply to someone on Discord, a reply to this player, a message without a role color. */
	private static void sendAll(TestSingleplayerContext world) {
		world.getServer().runOnServer(server -> {
			String player = server.getPlayerList().getPlayers().getFirst().getPlainTextName();
			send(server, null, "Role", 0xE67E22);
			send(server, ReplyQuote.of("Minecraft Server", "Steve has made the advancement [Stone Age]", "", false, 512, 5), "Role", 0xE67E22);
			send(server, ReplyQuote.of(player, "a message that is too long to show on a single line", "", true, 512, 5),
					"Role", 0xE67E22);
			send(server, null, "NoRole", null);
		});
	}

	private static void send(MinecraftServer server, ReplyQuote quote, String author, Integer color) {
		BridgeConfig cfg = new BridgeConfig();
		InboundMessage in = new InboundMessage(author, author, "hello", null, List.of(), List.of(),
				"https://discord.com/channels/1/2/3", null, List.of(), List.of(), color);
		if (quote != null) {
			BridgeNetworking.broadcastQuote(server, quote);
		}
		BridgeNetworking.broadcast(server, ComponentRenderer.render(InboundFormatter.format(in, cfg), cfg),
				RichMessage.from(in, cfg));
	}
}
