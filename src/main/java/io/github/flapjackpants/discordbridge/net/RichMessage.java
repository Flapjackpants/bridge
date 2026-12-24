package io.github.flapjackpants.discordbridge.net;

import io.github.flapjackpants.discordbridge.config.BridgeConfig;
import io.github.flapjackpants.discordbridge.media.MediaRef;
import io.github.flapjackpants.discordbridge.text.EmojiRef;
import io.github.flapjackpants.discordbridge.text.Emojis;
import io.github.flapjackpants.discordbridge.text.InboundFormatter;
import io.github.flapjackpants.discordbridge.text.InboundMessage;
import io.github.flapjackpants.discordbridge.text.TextSanitizer;
import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.network.Utf8String;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.StreamCodec;
import org.jspecify.annotations.Nullable;

/**
 * Wire format is documented in the Spec 2 handoff; v2 appends one linkUrl string per media entry after the media list.
 * v3 appends an emoji count, then text/url/animated per emoji.
 * v4 appends the author's role color as an int, {@link #NO_COLOR} for none.
 */
public record RichMessage(String authorDisplayName, String authorUsername, @Nullable String avatarUrl,
		String content, @Nullable String replyToName, String jumpUrl,
		List<String> stickerNames, List<MediaRef> media, List<EmojiRef> emojis,
		@Nullable Integer authorColor) {
	private static final int NO_COLOR = -1;
	private static final int MAX_NAME = 256;
	private static final int MAX_URL = 2048;
	private static final int MAX_CONTENT = 4096;
	private static final int MAX_TYPE = 128;
	private static final int MAX_STICKERS = 8;
	private static final int MAX_MEDIA = 16;
	private static final int MAX_EMOJIS = Emojis.MAX_EMOJIS;
	private static final int MAX_EMOJI_TEXT = 128;

	public static final StreamCodec<ByteBuf, RichMessage> STREAM_CODEC = StreamCodec.of(
			RichMessage::encode, RichMessage::decode);

	public static RichMessage from(InboundMessage m, BridgeConfig cfg) {
		String content = m.content() == null || m.content().isBlank()
				? ""
				: TextSanitizer.forMinecraft(m.content(), cfg.maxInboundLength, cfg.maxInboundLines);
		return new RichMessage(
				TextSanitizer.stripLegacyFormatting(m.authorDisplayName()),
				TextSanitizer.stripLegacyFormatting(m.authorUsername()),
				m.authorAvatarUrl(),
				content,
				m.replyToName() == null ? null : TextSanitizer.stripLegacyFormatting(m.replyToName()),
				m.jumpUrl(),
				m.stickerNames().stream().map(TextSanitizer::stripLegacyFormatting).toList(),
				m.media(),
				InboundFormatter.bodyPieces(m, cfg).stream()
						.map(Emojis.Piece::emoji)
						.filter(Objects::nonNull)
						.toList(),
				m.authorColor());
	}

	private static void encode(ByteBuf buf, RichMessage v) {
		writeStr(buf, v.authorDisplayName, MAX_NAME);
		writeStr(buf, v.authorUsername, MAX_NAME);
		writeStr(buf, v.avatarUrl, MAX_URL);
		writeStr(buf, v.content, MAX_CONTENT);
		writeStr(buf, v.replyToName, MAX_NAME);
		writeStr(buf, v.jumpUrl, MAX_URL);
		int stickers = Math.min(v.stickerNames.size(), MAX_STICKERS);
		VarInt.write(buf, stickers);
		for (int i = 0; i < stickers; i++) {
			writeStr(buf, v.stickerNames.get(i), MAX_NAME);
		}
		int media = Math.min(v.media.size(), MAX_MEDIA);
		VarInt.write(buf, media);
		for (int i = 0; i < media; i++) {
			MediaRef r = v.media.get(i);
			VarInt.write(buf, r.kind().ordinal());
			writeStr(buf, r.url(), MAX_URL);
			writeStr(buf, r.proxyUrl(), MAX_URL);
			VarInt.write(buf, r.width());
			VarInt.write(buf, r.height());
			buf.writeLong(r.sizeBytes());
			writeStr(buf, r.contentType(), MAX_TYPE);
			writeStr(buf, r.fileName(), MAX_NAME);
		}
		for (int i = 0; i < media; i++) {
			writeStr(buf, v.media.get(i).linkUrl(), MAX_URL);
		}
		int emojis = Math.min(v.emojis.size(), MAX_EMOJIS);
		VarInt.write(buf, emojis);
		for (int i = 0; i < emojis; i++) {
			EmojiRef e = v.emojis.get(i);
			writeStr(buf, e.text(), MAX_EMOJI_TEXT);
			writeStr(buf, e.url(), MAX_URL);
			buf.writeBoolean(e.animated());
		}
		buf.writeInt(v.authorColor == null ? NO_COLOR : v.authorColor);
	}

	private static RichMessage decode(ByteBuf buf) {
		String display = readStr(buf, MAX_NAME);
		String username = readStr(buf, MAX_NAME);
		String avatar = readStr(buf, MAX_URL);
		String content = readStr(buf, MAX_CONTENT);
		String replyTo = readStr(buf, MAX_NAME);
		String jump = readStr(buf, MAX_URL);
		int stickerCount = VarInt.read(buf);
		if (stickerCount < 0 || stickerCount > MAX_STICKERS) {
			throw new DecoderException("Bad sticker count " + stickerCount);
		}
		List<String> stickers = new ArrayList<>(stickerCount);
		for (int i = 0; i < stickerCount; i++) {
			String s = readStr(buf, MAX_NAME);
			stickers.add(s == null ? "" : s);
		}
		int mediaCount = VarInt.read(buf);
		if (mediaCount < 0 || mediaCount > MAX_MEDIA) {
			throw new DecoderException("Bad media count " + mediaCount);
		}
		List<MediaRef> media = new ArrayList<>(mediaCount);
		MediaRef.Kind[] kinds = MediaRef.Kind.values();
		for (int i = 0; i < mediaCount; i++) {
			int ordinal = VarInt.read(buf);
			if (ordinal < 0 || ordinal >= kinds.length) {
				throw new DecoderException("Bad media kind " + ordinal);
			}
			String url = readStr(buf, MAX_URL);
			String proxy = readStr(buf, MAX_URL);
			int w = VarInt.read(buf);
			int h = VarInt.read(buf);
			long size = buf.readLong();
			String type = readStr(buf, MAX_TYPE);
			String name = readStr(buf, MAX_NAME);
			media.add(new MediaRef(kinds[ordinal], url, proxy, w, h, size, type, name));
		}
		if (buf.isReadable()) {
			for (int i = 0; i < mediaCount; i++) {
				String link = readStr(buf, MAX_URL);
				MediaRef r = media.get(i);
				media.set(i, new MediaRef(r.kind(), r.url(), r.proxyUrl(), r.width(), r.height(), r.sizeBytes(),
						r.contentType(), r.fileName(), link));
			}
		}
		List<EmojiRef> emojis = List.of();
		if (buf.isReadable()) {
			int emojiCount = VarInt.read(buf);
			if (emojiCount < 0 || emojiCount > MAX_EMOJIS) {
				throw new DecoderException("Bad emoji count " + emojiCount);
			}
			List<EmojiRef> decoded = new ArrayList<>(emojiCount);
			for (int i = 0; i < emojiCount; i++) {
				String text = readStr(buf, MAX_EMOJI_TEXT);
				String url = readStr(buf, MAX_URL);
				boolean animated = buf.readBoolean();
				if (text == null || url == null) {
					continue;
				}
				decoded.add(new EmojiRef(text, url, animated));
			}
			emojis = List.copyOf(decoded);
		}
		Integer color = null;
		if (buf.isReadable()) {
			int rgb = buf.readInt();
			color = rgb < 0 || rgb > 0xFFFFFF ? null : rgb;
		}
		return new RichMessage(display == null ? "" : display, username == null ? "" : username, avatar,
				content == null ? "" : content, replyTo, jump == null ? "" : jump,
				List.copyOf(stickers), List.copyOf(media), emojis, color);
	}

	private static void writeStr(ByteBuf buf, @Nullable String s, int max) {
		String t = s == null ? "" : s;
		if (t.length() > max) {
			int end = max;
			if (Character.isHighSurrogate(t.charAt(end - 1))) {
				end--;
			}
			t = t.substring(0, end);
		}
		Utf8String.write(buf, t, max);
	}

	private static @Nullable String readStr(ByteBuf buf, int max) {
		String s = Utf8String.read(buf, max);
		return s.isEmpty() ? null : s;
	}
}
