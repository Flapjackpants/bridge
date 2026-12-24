package io.github.flapjackpants.discordbridge.gametest;

import io.github.flapjackpants.discordbridge.client.ClientSettingsScreen;
import io.github.flapjackpants.discordbridge.config.BridgeConfig;
import io.github.flapjackpants.discordbridge.net.BridgeNetworking;
import io.github.flapjackpants.discordbridge.net.RichMessage;
import io.github.flapjackpants.discordbridge.text.ComponentRenderer;
import io.github.flapjackpants.discordbridge.text.InboundFormatter;
import io.github.flapjackpants.discordbridge.text.InboundMessage;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotComparisonAlgorithm;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotComparisonOptions;

/**
 * Plays Discord messages into a real client and compares screenshots with src/gametest/resources/templates.
 * No Discord connection is involved.
 */
public final class ChatAppearanceTest implements FabricClientGameTest {
	/** Absorbs off-by-one blur rounding; the default (0.005) would miss a recolored name or a cut-off label. */
	private static final float MAX_DIFFERENCE = 0.00005f;

	@Override
	public void runTest(ClientGameTestContext context) {
		context.getInput().resizeWindow(640, 480); // GUI scale 2 gives 320x240, the smallest screen the game lays out
		context.runOnClient(mc -> mc.options.textBackgroundOpacity().set(1.0)); // keeps the world out of the picture
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitFor(mc -> BridgeNetworking.anyRich());
			sendAll(world);
			assertChat(context, "chat-role-colors-and-prefix");

			context.getInput().lookAt(0, 90); // plain grass behind the menu; the sky changes between runs
			context.setScreen(() -> new ClientSettingsScreen(null));
			context.waitTicks(5);
			assertRegion(context, "settings-screen", 14, 124, 612, 234);
			// these fail unless the button exists and shows exactly this state
			context.clickScreenButton("Role colors: ON");
			context.clickScreenButton("Show prefix: ON");
			context.clickScreenButton("gui.done");

			sendAll(world);
			assertChat(context, "chat-plain");
		}
	}

	private static void assertChat(ClientGameTestContext context, String template) {
		context.waitTicks(10);
		assertRegion(context, template, 0, 346, 300, 54); // the newest three lines
	}

	private static void assertRegion(ClientGameTestContext context, String template, int x, int y, int w, int h) {
		context.assertScreenshotEquals(TestScreenshotComparisonOptions.of(template)
				.withRegion(x, y, w, h)
				.withAlgorithm(TestScreenshotComparisonAlgorithm.meanSquaredDifference(MAX_DIFFERENCE))
				.save());
	}

	private static void sendAll(TestSingleplayerContext world) {
		world.getServer().runOnServer(server -> {
			for (InboundMessage in : List.of(message("Role", null, 0xE67E22), message("Role", "Bob", 0xE67E22),
					message("NoRole", null, null))) {
				BridgeConfig cfg = new BridgeConfig();
				BridgeNetworking.broadcast(server, ComponentRenderer.render(InboundFormatter.format(in, cfg), cfg),
						RichMessage.from(in, cfg));
			}
		});
	}

	private static InboundMessage message(String author, String replyTo, Integer color) {
		return new InboundMessage(author, author, "hello", replyTo, List.of(), List.of(),
				"https://discord.com/channels/1/2/3", null, List.of(), List.of(), color);
	}
}
