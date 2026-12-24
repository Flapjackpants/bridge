package io.github.flapjackpants.discordbridge.net;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Tells a modded client that its player was replied to, so it can play the sound that player chose. */
public record ReplyPingPayload() implements CustomPacketPayload {
	public static final Type<ReplyPingPayload> TYPE =
			new Type<>(Identifier.fromNamespaceAndPath("discordbridge", "reply_ping"));
	public static final StreamCodec<ByteBuf, ReplyPingPayload> CODEC = StreamCodec.unit(new ReplyPingPayload());

	@Override
	public Type<ReplyPingPayload> type() {
		return TYPE;
	}
}
