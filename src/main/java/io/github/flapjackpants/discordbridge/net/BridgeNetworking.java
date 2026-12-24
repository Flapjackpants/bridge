package io.github.flapjackpants.discordbridge.net;

import io.github.flapjackpants.discordbridge.text.ReplyQuote;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Server-side handshake state. Static so it survives bridge restarts. */
public final class BridgeNetworking {
	private static final Logger LOG = LoggerFactory.getLogger("discordbridge");
	private static final Map<UUID, Integer> VERSIONS = new ConcurrentHashMap<>();

	private BridgeNetworking() {}

	public static void registerServer() {
		ServerPlayNetworking.registerGlobalReceiver(HelloPayload.TYPE, (payload, ctx) -> {
			ServerPlayer player = ctx.player();
			OptionalInt v = BridgeProtocol.negotiate(payload.protocolVersion());
			if (v.isEmpty()) {
				VERSIONS.remove(player.getUUID());
				LOG.debug("{} sent unsupported discordbridge protocol {}", player.getName().getString(),
						payload.protocolVersion());
				return;
			}
			VERSIONS.put(player.getUUID(), v.getAsInt());
			LOG.debug("{} negotiated discordbridge protocol v{}", player.getName().getString(), v.getAsInt());
			if (ServerPlayNetworking.canSend(player, HelloPayload.TYPE)) {
				ctx.responseSender().sendPacket(new HelloPayload(v.getAsInt()));
			}
		});
	}

	public static boolean isRich(ServerPlayer p) {
		return VERSIONS.containsKey(p.getUUID()) && ServerPlayNetworking.canSend(p, RichMessagePayload.TYPE);
	}

	public static boolean anyRich() {
		return !VERSIONS.isEmpty();
	}

	public static void forget(UUID player) {
		VERSIONS.remove(player);
	}

	public static void clear() {
		VERSIONS.clear();
	}

	/** Shows the quote to everyone, with a highlight and a ping for the player being answered. Server thread only. */
	public static void broadcastQuote(MinecraftServer server, ReplyQuote quote) {
		ServerPlayer target = quote.fromMinecraft() ? server.getPlayerList().getPlayerByName(quote.author()) : null;
		Component plain = quote.render(false);
		server.getPlayerList().broadcastSystemMessage(plain, p -> p == target ? quote.render(true) : plain, false);
		if (target == null) {
			return;
		}
		if (ServerPlayNetworking.canSend(target, ReplyPingPayload.TYPE)) {
			ServerPlayNetworking.send(target, new ReplyPingPayload()); // the client plays the sound its player chose
		} else {
			target.connection.send(new ClientboundSoundEntityPacket(
					BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.EXPERIENCE_ORB_PICKUP),
					SoundSource.PLAYERS, target, 0.5f, 1.0f, target.getRandom().nextLong()));
		}
	}

	/** Server thread only. */
	public static void broadcast(MinecraftServer server, Component fallback, @Nullable RichMessage rich) {
		if (rich == null) {
			server.getPlayerList().broadcastSystemMessage(fallback, false);
			return;
		}
		server.getPlayerList().broadcastSystemMessage(fallback, p -> isRich(p) ? null : fallback, false);
		RichMessagePayload payload = new RichMessagePayload(fallback, rich);
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (isRich(p)) {
				ServerPlayNetworking.send(p, payload);
			}
		}
	}
}
