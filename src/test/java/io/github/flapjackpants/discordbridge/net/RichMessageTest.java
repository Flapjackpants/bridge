package io.github.flapjackpants.discordbridge.net;

import static org.junit.jupiter.api.Assertions.*;

import io.github.flapjackpants.discordbridge.config.BridgeConfig;
import io.github.flapjackpants.discordbridge.media.MediaRef;
import io.github.flapjackpants.discordbridge.text.EmojiRef;
import io.github.flapjackpants.discordbridge.text.Emojis;
import io.github.flapjackpants.discordbridge.text.InboundFormatter;
import io.github.flapjackpants.discordbridge.text.InboundMessage;
import io.github.flapjackpants.discordbridge.text.Role;
import io.github.flapjackpants.discordbridge.text.Segment;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.List;
import net.minecraft.network.Utf8String;
import net.minecraft.network.VarInt;
import org.junit.jupiter.api.Test;

class RichMessageTest {
	private static RichMessage full() {
		return new RichMessage("Display", "user", "https://cdn.discordapp.com/av.png", "hello wörld 🎉", "Other",
				"https://discord.com/channels/1/2/3", List.of("wave", "hi"),
				List.of(new MediaRef(MediaRef.Kind.GIFV, "https://media.tenor.com/a/b.gif",
								"https://media.discordapp.net/x?width=1&height=1", 640, 360, 1234L, "image/gif", "b.gif"),
						new MediaRef(MediaRef.Kind.VIDEO, "https://cdn.discordapp.com/v.mp4", null, 10, 20, -1,
								"video/mp4", "v.mp4")),
				List.of(new EmojiRef(":smile:", Emojis.customUrl("123", false), false),
						new EmojiRef("😀", Emojis.twemojiUrl("😀"), false)), 0xE67E22);
	}

	private static RichMessage withoutEmojis() {
		RichMessage f = full();
		return new RichMessage(f.authorDisplayName(), f.authorUsername(), f.avatarUrl(), f.content(),
				f.replyToName(), f.jumpUrl(), f.stickerNames(), f.media(), List.of(), null);
	}

	private static void writeHeader(ByteBuf buf) {
		for (int i = 0; i < 6; i++) {
			Utf8String.write(buf, "", 256);
		}
	}

	@Test
	void roundTrip() {
		ByteBuf buf = Unpooled.buffer();
		RichMessage.STREAM_CODEC.encode(buf, full());
		assertEquals(full(), RichMessage.STREAM_CODEC.decode(buf));
		assertEquals(0, buf.readableBytes());
	}

	@Test
	void linkRoundTrip() {
		RichMessage f = full();
		List<MediaRef> linked = f.media().stream().map(r -> new MediaRef(r.kind(), r.url(), r.proxyUrl(), r.width(),
				r.height(), r.sizeBytes(), r.contentType(), r.fileName(), "https://tenor.com/view/x")).toList();
		RichMessage m = new RichMessage(f.authorDisplayName(), f.authorUsername(), f.avatarUrl(), f.content(),
				f.replyToName(), f.jumpUrl(), f.stickerNames(), linked, f.emojis(), f.authorColor());
		ByteBuf buf = Unpooled.buffer();
		RichMessage.STREAM_CODEC.encode(buf, m);
		RichMessage back = RichMessage.STREAM_CODEC.decode(buf);
		assertEquals(m, back);
		assertEquals("https://tenor.com/view/x", back.media().get(1).linkUrl());
		assertEquals(0, buf.readableBytes());
	}

	@Test
	void decodesWithoutTrailer() {
		RichMessage m = withoutEmojis();
		ByteBuf buf = Unpooled.buffer();
		RichMessage.STREAM_CODEC.encode(buf, m);
		buf.writerIndex(buf.writerIndex() - 7); // color int, emoji count, two empty links
		RichMessage back = RichMessage.STREAM_CODEC.decode(buf);
		assertEquals(m, back);
		assertNull(back.media().get(0).linkUrl());
		assertTrue(back.emojis().isEmpty());
		assertEquals(0, buf.readableBytes());
	}

	@Test
	void decodesV3WithoutColor() {
		ByteBuf buf = Unpooled.buffer();
		RichMessage.STREAM_CODEC.encode(buf, full());
		buf.writerIndex(buf.writerIndex() - 4);
		RichMessage back = RichMessage.STREAM_CODEC.decode(buf);
		assertNull(back.authorColor());
		assertEquals(full().emojis(), back.emojis());
	}

	@Test
	void colorOutOfRangeIsNone() {
		ByteBuf buf = Unpooled.buffer();
		RichMessage.STREAM_CODEC.encode(buf, full());
		buf.setInt(buf.writerIndex() - 4, 0x1FFFFFFF);
		assertNull(RichMessage.STREAM_CODEC.decode(buf).authorColor());
		buf.clear();
		RichMessage.STREAM_CODEC.encode(buf, full());
		buf.setInt(buf.writerIndex() - 4, 0);
		assertEquals(0, RichMessage.STREAM_CODEC.decode(buf).authorColor());
	}

	@Test
	void nullsRoundTrip() {
		RichMessage m = new RichMessage("a", "b", null, "c", null, "", List.of(),
				List.of(new MediaRef(MediaRef.Kind.STATIC, null, null, 0, 0, -1, "", "")), List.of(), null);
		ByteBuf buf = Unpooled.buffer();
		RichMessage.STREAM_CODEC.encode(buf, m);
		RichMessage back = RichMessage.STREAM_CODEC.decode(buf);
		assertEquals(m, back);
		assertNull(back.avatarUrl());
		assertNull(back.replyToName());
		assertNull(back.media().get(0).url());
		assertNull(back.media().get(0).proxyUrl());
	}

	@Test
	void clipsLongStringsAndCounts() {
		List<String> stickers = java.util.Collections.nCopies(10, "s");
		MediaRef ref = new MediaRef(MediaRef.Kind.STATIC, null, null, 0, 0, -1, "", "");
		RichMessage m = new RichMessage("n".repeat(300), "u", null, "c", null, "", stickers,
				java.util.Collections.nCopies(20, ref), List.of(), null);
		ByteBuf buf = Unpooled.buffer();
		RichMessage.STREAM_CODEC.encode(buf, m);
		RichMessage back = RichMessage.STREAM_CODEC.decode(buf);
		assertEquals(256, back.authorDisplayName().length());
		assertEquals(8, back.stickerNames().size());
		assertEquals(16, back.media().size());
	}

	@Test
	void rejectsBadCounts() {
		ByteBuf buf = Unpooled.buffer();
		writeHeader(buf);
		VarInt.write(buf, 0);
		VarInt.write(buf, 17);
		assertThrows(DecoderException.class, () -> RichMessage.STREAM_CODEC.decode(buf));
		ByteBuf buf2 = Unpooled.buffer();
		writeHeader(buf2);
		VarInt.write(buf2, 9);
		assertThrows(DecoderException.class, () -> RichMessage.STREAM_CODEC.decode(buf2));
	}

	@Test
	void rejectsBadKind() {
		ByteBuf buf = Unpooled.buffer();
		writeHeader(buf);
		VarInt.write(buf, 0);
		VarInt.write(buf, 1);
		VarInt.write(buf, 9);
		Utf8String.write(buf, "", 2048);
		Utf8String.write(buf, "", 2048);
		VarInt.write(buf, 0);
		VarInt.write(buf, 0);
		buf.writeLong(-1);
		Utf8String.write(buf, "", 128);
		Utf8String.write(buf, "", 256);
		assertThrows(DecoderException.class, () -> RichMessage.STREAM_CODEC.decode(buf));
	}

	@Test
	void rejectsBadEmojiCount() {
		ByteBuf buf = Unpooled.buffer();
		writeHeader(buf);
		VarInt.write(buf, 0);
		VarInt.write(buf, 0);
		VarInt.write(buf, 65);
		assertThrows(DecoderException.class, () -> RichMessage.STREAM_CODEC.decode(buf));
	}

	@Test
	void fromSanitizes() {
		InboundMessage in = new InboundMessage("§aBob", "§bbob", "§chi", "§dAl", List.of(), List.of("§eS"),
				"https://j", "https://cdn.discordapp.com/av.png", List.of());
		RichMessage r = RichMessage.from(in, new BridgeConfig());
		assertEquals("hi", r.content());
		assertEquals("Bob", r.authorDisplayName());
		assertEquals("bob", r.authorUsername());
		assertEquals("Al", r.replyToName());
		assertEquals(List.of("S"), r.stickerNames());
		assertEquals("https://cdn.discordapp.com/av.png", r.avatarUrl());
		assertEquals("", RichMessage.from(new InboundMessage("a", "b", "  ", null, List.of(), List.of(), "j"),
				new BridgeConfig()).content());
	}

	@Test
	void fromCollectsEmojis() {
		InboundMessage in = new InboundMessage("a", "b", "a :x: 😀", null, List.of(), List.of(), "j",
				null, List.of(), List.of(new Emojis.CustomTag("x", "7", false)), 0x123456);
		RichMessage r = RichMessage.from(in, new BridgeConfig());
		assertEquals(0x123456, r.authorColor());
		assertEquals(List.of(":x:", "😀"), r.emojis().stream().map(EmojiRef::text).toList());
		List<String> segmentEmojis = InboundFormatter.format(in, new BridgeConfig()).stream()
				.filter(s -> s.role() == Role.EMOJI).map(Segment::text).toList();
		assertEquals(segmentEmojis, r.emojis().stream().map(EmojiRef::text).toList());
	}
}
