package io.github.flapjackpants.discordbridge.client;

import io.github.flapjackpants.discordbridge.client.media.ChatMedia;
import io.github.flapjackpants.discordbridge.client.media.ClientMediaManager;
import io.github.flapjackpants.discordbridge.config.ClientMediaConfig;
import io.github.flapjackpants.discordbridge.net.BridgeProtocol;
import io.github.flapjackpants.discordbridge.net.HelloPayload;
import io.github.flapjackpants.discordbridge.net.ReplyPingPayload;
import io.github.flapjackpants.discordbridge.net.RichMessage;
import io.github.flapjackpants.discordbridge.net.RichMessagePayload;
import io.github.flapjackpants.discordbridge.text.ComponentRenderer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class DiscordBridgeClient implements ClientModInitializer {
	private static final Logger LOG = LoggerFactory.getLogger("discordbridge");
	private static final SoundEvent REPLY_PING =
			SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("discordbridge", "reply_ping"));

	@Override
	public void onInitializeClient() {
		ClientSettings.init();
		ClientMediaManager.init();
		ClientSettings.addListener(c -> Minecraft.getInstance().execute(
				() -> Minecraft.getInstance().gui.hud.getChat().rescaleChat()));

		ClientPlayNetworking.registerGlobalReceiver(HelloPayload.TYPE, (payload, ctx) ->
				LOG.debug("discordbridge server protocol v{}", payload.protocolVersion()));

		ClientPlayNetworking.registerGlobalReceiver(RichMessagePayload.TYPE, (payload, ctx) -> {
			ClientMediaConfig cfg = ClientSettings.get();
			Component shown = ComponentRenderer.withPrefix(payload.fallback(), cfg.prefixText(), cfg.prefixRgb());
			RichMessage message = payload.message();
			if (cfg.roleColors && message.authorColor() != null) {
				shown = ComponentRenderer.withNameColor(shown, message.authorColor());
			}
			ChatMedia.register(shown, message.media(), message.emojis());
			ctx.client().gui.chatListener().handleSystemMessage(shown, false);
		});

		ClientPlayNetworking.registerGlobalReceiver(ReplyPingPayload.TYPE, (payload, ctx) -> {
			SoundEvent sound = switch (ClientSettings.get().replySound()) {
				case XP -> SoundEvents.EXPERIENCE_ORB_PICKUP;
				case DISCORD -> REPLY_PING;
			};
			ctx.client().getSoundManager().play(SimpleSoundInstance.forUI(Holder.direct(sound), 1.0f, 0.5f));
		});

		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			if (ClientPlayNetworking.canSend(HelloPayload.TYPE)) {
				sender.sendPacket(new HelloPayload(BridgeProtocol.VERSION));
			}
		});
	}
}
