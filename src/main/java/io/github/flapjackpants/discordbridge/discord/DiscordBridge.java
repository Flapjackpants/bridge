package io.github.flapjackpants.discordbridge.discord;

import io.github.flapjackpants.discordbridge.config.BridgeConfig;
import io.github.flapjackpants.discordbridge.media.MediaPipeline;
import io.github.flapjackpants.discordbridge.net.BridgeNetworking;
import io.github.flapjackpants.discordbridge.net.RichMessage;
import io.github.flapjackpants.discordbridge.text.AttachmentRef;
import io.github.flapjackpants.discordbridge.text.ComponentRenderer;
import io.github.flapjackpants.discordbridge.text.Emojis;
import io.github.flapjackpants.discordbridge.text.Emphasis;
import io.github.flapjackpants.discordbridge.text.InboundFormatter;
import io.github.flapjackpants.discordbridge.text.InboundMessage;
import io.github.flapjackpants.discordbridge.text.ReplyQuote;
import io.github.flapjackpants.discordbridge.text.Segment;
import io.github.flapjackpants.discordbridge.text.TextSanitizer;
import java.awt.Color;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.EnumSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.EmbedType;
import net.dv8tion.jda.api.entities.Icon;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.Webhook;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.events.message.MessageUpdateEvent;
import net.dv8tion.jda.api.events.session.ReadyEvent;
import net.dv8tion.jda.api.events.session.SessionDisconnectEvent;
import net.dv8tion.jda.api.events.session.SessionResumeEvent;
import net.dv8tion.jda.api.exceptions.InsufficientPermissionException;
import net.dv8tion.jda.api.exceptions.InvalidTokenException;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.requests.restaction.AuditableRestAction;
import net.dv8tion.jda.api.utils.ImageProxy;
import net.dv8tion.jda.api.utils.MarkdownSanitizer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class DiscordBridge {
	private static final Logger LOG = LoggerFactory.getLogger("discordbridge");
	/** Identifies our webhook across restarts; Discord refuses names containing "discord". */
	private static final String WEBHOOK_NAME = "Minecraft Bridge";
	private static final long EMBED_WAIT_MS = 1500;
	// Discord can take seconds to unfurl a large media link (a 4.6 MB GIF took ~2.6 s); update events end the wait early
	private static final long MEDIA_EMBED_WAIT_MS = 8000;

	public enum State { DISABLED, CONNECTING, CONNECTED, FAILED }

	public record Status(State state, @Nullable String botTag, @Nullable String channelName,
			boolean webhookActive, long dropped, @Nullable String lastError) {}

	private final MinecraftServer server;
	private final BridgeConfig cfg;
	private final OutboundBatcher batcher = new OutboundBatcher(200);
	private final Map<Long, Message> awaitingEmbeds = new ConcurrentHashMap<>();

	private volatile State state = State.DISABLED;
	private volatile @Nullable String botTag;
	private volatile @Nullable String channelName;
	private volatile @Nullable String lastError;
	private volatile @Nullable JDA jda;
	private volatile @Nullable TextChannel channel;
	private volatile @Nullable Webhook webhook;
	private volatile boolean iconSent;
	private volatile @Nullable ScheduledExecutorService scheduler;

	public DiscordBridge(MinecraftServer server, BridgeConfig cfg) {
		this.server = server;
		this.cfg = cfg;
	}

	public synchronized void start() {
		List<String> problems = cfg.validate();
		if (!problems.isEmpty()) {
			state = State.DISABLED;
			LOG.warn("Discord bridge disabled: {}. See README.", String.join("; ", problems));
			return;
		}
		state = State.CONNECTING;
		try {
			jda = JDABuilder.createLight(cfg.effectiveToken(),
							EnumSet.of(GatewayIntent.GUILD_MESSAGES, GatewayIntent.MESSAGE_CONTENT))
					.addEventListeners(new Listener())
					.build();
		} catch (InvalidTokenException | IllegalArgumentException e) {
			fail("Invalid bot token");
		} catch (Exception e) {
			fail("Could not start Discord client: " + e.getClass().getSimpleName());
		}
	}

	public synchronized void stop(Duration timeout) {
		JDA j = jda;
		jda = null;
		if (state == State.CONNECTED) {
			batcher.flushNow(this::deliver);
		}
		awaitingEmbeds.clear();
		ScheduledExecutorService s = scheduler;
		scheduler = null;
		if (s != null) {
			s.shutdownNow();
		}
		if (j != null) {
			j.shutdown();
			try {
				if (!j.awaitShutdown(timeout)) {
					j.shutdownNow();
				}
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				j.shutdownNow();
			}
		}
		channel = null;
		webhook = null;
		state = State.DISABLED;
	}

	public void sendChat(ServerPlayer player, String rawMessage) {
		String content = TextSanitizer.forDiscord(rawMessage);
		if (content.isBlank()) {
			return;
		}
		batcher.enqueue(new OutboundBatcher.Outbound(player.getName().getString(), avatarUrl(player), content));
	}

	/** Null when a hand-edited config has no template. */
	private @Nullable String avatarUrl(ServerPlayer player) {
		return cfg.avatarUrlTemplate == null ? null : cfg.avatarUrlTemplate
				.replace("{uuid}", player.getUUID().toString().replace("-", ""))
				.replace("{name}", player.getName().getString());
	}

	public void sendEvent(String plainText, Emphasis emphasis) {
		String content = TextSanitizer.forDiscordEvent(plainText, emphasis);
		if (!content.isBlank()) {
			batcher.enqueue(new OutboundBatcher.Outbound(null, null, content));
		}
	}

	/** Sends a card with the player's head. {@code description} may be blank. */
	public void sendPlayerEvent(ServerPlayer player, String text, String description, int color) {
		String content = TextSanitizer.forDiscordEvent(text, Emphasis.BOLD);
		if (content.isBlank()) {
			return;
		}
		String detail = TextSanitizer.forDiscordEvent(description, Emphasis.ITALIC);
		MessageEmbed embed = playerEmbed(text, detail, avatarUrl(player), color);
		if (!detail.isEmpty() && content.length() + 1 + detail.length() <= Message.MAX_CONTENT_LENGTH) {
			content += "\n" + detail;
		}
		batcher.enqueue(new OutboundBatcher.Outbound(null, null, content, List.of(embed)));
	}

	static MessageEmbed playerEmbed(String text, String description, @Nullable String iconUrl, int color) {
		// JDA throws on a bad URL, and avatarUrlTemplate is free text; a card without a head is better than none
		boolean iconOk = iconUrl != null && iconUrl.length() <= MessageEmbed.URL_MAX_LENGTH
				&& EmbedBuilder.URL_PATTERN.matcher(iconUrl).matches();
		return new EmbedBuilder()
				.setAuthor(TextSanitizer.forEmbedAuthor(text), null, iconOk ? iconUrl : null)
				.setDescription(description)
				.setColor(color)
				.build();
	}

	public Status status() {
		return new Status(state, botTag, channelName, webhook != null, batcher.droppedCount(), lastError);
	}

	private void fail(String error) {
		lastError = error;
		state = State.FAILED;
		LOG.error("Discord bridge failed: {}", error);
	}

	private void connected() {
		ScheduledExecutorService ses = Executors.newSingleThreadScheduledExecutor(r -> {
			Thread t = new Thread(r, "discordbridge-outbound");
			t.setDaemon(true);
			return t;
		});
		scheduler = ses;
		state = State.CONNECTED;
		lastError = null;
		LOG.info("Discord bridge connected as {} in {}", botTag, channelName);
		batcher.start(ses, Duration.ofMillis(750), this::deliver);
	}

	private void webhookFallback(Throwable err) {
		LOG.warn("Cannot use a webhook; falling back to bot messages: {}", err.getMessage());
		webhook = null;
		connected();
		lastError = "Webhook unavailable: " + err.getMessage();
	}

	private void findOrCreateWebhook(TextChannel ch) {
		long self = ch.getJDA().getSelfUser().getIdLong();
		ch.retrieveWebhooks().queue(list -> {
			Webhook found = list.stream()
					.filter(w -> WEBHOOK_NAME.equals(w.getName())
							&& w.getOwnerAsUser() != null
							&& w.getOwnerAsUser().getIdLong() == self)
					.findFirst().orElse(null);
			if (found != null) {
				useWebhook(found);
			} else {
				ch.createWebhook(WEBHOOK_NAME).queue(this::useWebhook, this::webhookFallback);
			}
		}, this::webhookFallback);
	}

	private void useWebhook(Webhook w) {
		webhook = w;
		uploadIcon(w, this::connected);
	}

	/** Same rule as the server list: server-icon.png, else the icon.png inside the world save. */
	private Optional<Path> iconFile() {
		return Optional.of(server.getFile("server-icon.png")).filter(Files::isRegularFile)
				.or(() -> server.getWorldScreenshotFile().filter(Files::isRegularFile));
	}

	/** Makes the server icon the webhook's own avatar, which server events show. Runs {@code then} in every case. */
	private void uploadIcon(Webhook w, Runnable then) {
		Path icon = iconFile().orElse(null);
		if (icon == null) {
			then.run();
			return;
		}
		iconSent = true;
		Consumer<Throwable> failed = err -> {
			LOG.warn("Could not set {} as the webhook avatar: {}", icon, err.getMessage());
			then.run();
		};
		AuditableRestAction<Void> upload;
		try {
			upload = w.getManager().setAvatar(Icon.from(Files.readAllBytes(icon), Icon.IconType.PNG));
		} catch (IOException | RuntimeException e) {
			failed.accept(e);
			return;
		}
		upload.queue(ok -> then.run(), failed);
	}

	private void deliver(OutboundBatcher.Outbound o) {
		TextChannel ch = channel;
		if (ch == null) {
			return;
		}
		Webhook wh = webhook;
		if (wh != null && !iconSent) {
			uploadIcon(wh, () -> {}); // the game writes a new world's icon.png only after the first player joins
		}
		String name = o.authorName() == null ? cfg.effectiveServerName() : o.authorName();
		if (wh == null || !TextSanitizer.isWebhookNameAllowed(name)) {
			String text = o.authorName() == null
					? o.content()
					: "**" + MarkdownSanitizer.escape(o.authorName()) + "**: " + o.content();
			boolean cards = !o.embeds().isEmpty()
					&& ch.getGuild().getSelfMember().hasPermission(ch, Permission.MESSAGE_EMBED_LINKS);
			(cards ? ch.sendMessageEmbeds(o.embeds()) : ch.sendMessage(text))
					.setAllowedMentions(EnumSet.noneOf(Message.MentionType.class))
					.queue(null, err -> LOG.warn("Failed to send Discord message: {}", err.getMessage()));
		} else {
			(o.embeds().isEmpty() ? wh.sendMessage(o.content()) : wh.sendMessageEmbeds(o.embeds()))
					.setUsername(name)
					.setAvatarUrl(o.avatarUrl())
					.setAllowedMentions(EnumSet.noneOf(Message.MentionType.class))
					.queue(null, err -> LOG.warn("Failed to send Discord webhook message: {}", err.getMessage()));
		}
	}

	private InboundMessage toInbound(Message message) {
		User author = message.getAuthor();
		String displayName = message.getMember() != null
				? message.getMember().getEffectiveName()
				: author.getEffectiveName();
		Message ref = message.getReferencedMessage();
		String replyTo = ref == null ? null : ref.getAuthor().getEffectiveName();
		List<AttachmentRef> attachments = message.getAttachments().stream()
				.map(a -> new AttachmentRef(a.getFileName(), a.getUrl(), a.isImage()))
				.toList();
		List<String> stickers = message.getStickers().stream().map(s -> s.getName()).toList();
		ImageProxy avatar = message.getMember() != null
				? message.getMember().getEffectiveAvatar()
				: author.getEffectiveAvatar();
		Color roleColor = message.getMember() == null ? null : message.getMember().getColors().getPrimary();
		MediaPipeline.Policy policy = MediaPipeline.Policy.from(cfg);
		String avatarUrl = avatar.getUrl(64);
		return new InboundMessage(displayName, author.getName(), message.getContentDisplay(), replyTo,
				attachments, stickers, message.getJumpUrl(),
				policy.allows(avatarUrl) ? avatarUrl : null,
				MediaPipeline.process(mediaCandidates(message), policy),
				Emojis.parseCustomTags(message.getContentRaw()),
				roleColor == null ? null : roleColor.getRGB() & 0xFFFFFF);
	}

	/** Null when the message is not a reply, or the original was deleted. */
	private @Nullable ReplyQuote quoteOf(Message message) {
		Message ref = message.getReferencedMessage();
		if (ref == null) {
			return null;
		}
		String label = !ref.getAttachments().isEmpty()
				? (ref.getAttachments().get(0).isImage() ? "[image]" : "[file: " + ref.getAttachments().get(0).getFileName() + "]")
				: !ref.getStickers().isEmpty() ? "[sticker: " + ref.getStickers().get(0).getName() + "]"
				: cardText(ref.getEmbeds());
		Webhook wh = webhook;
		boolean fromMinecraft = wh != null && ref.getAuthor().getIdLong() == wh.getIdLong();
		return ReplyQuote.of(ref.getAuthor().getEffectiveName(), ref.getContentStripped(), label, fromMinecraft,
				cfg.maxInboundLength, cfg.maxInboundLines);
	}

	/** The event text of a player card, which has no message content of its own. */
	static String cardText(List<MessageEmbed> embeds) {
		MessageEmbed.AuthorInfo author = embeds.isEmpty() ? null : embeds.get(0).getAuthor();
		return author == null || author.getName() == null ? "[message]" : author.getName();
	}

	private static List<MediaPipeline.Candidate> mediaCandidates(Message m) {
		List<MediaPipeline.Candidate> out = new ArrayList<>();
		for (Message.Attachment a : m.getAttachments()) {
			out.add(new MediaPipeline.Candidate(MediaPipeline.Source.ATTACHMENT, a.getUrl(), a.getProxyUrl(),
					a.getWidth(), a.getHeight(), a.getSize(), a.getContentType(), a.getFileName(),
					null, null, 0, 0, null, a.getUrl()));
		}
		for (MessageEmbed e : m.getEmbeds()) {
			MessageEmbed.Thumbnail thumb = e.getThumbnail();
			switch (e.getType()) {
				case IMAGE -> {
					MessageEmbed.Thumbnail t = e.getThumbnail();
					MessageEmbed.ImageInfo img = e.getImage();
					if (t != null) {
						out.add(new MediaPipeline.Candidate(MediaPipeline.Source.EMBED_IMAGE, t.getUrl(),
								t.getProxyUrl(), t.getWidth(), t.getHeight(), -1, null, null,
								null, null, 0, 0, null, e.getUrl()));
					} else if (img != null) {
						out.add(new MediaPipeline.Candidate(MediaPipeline.Source.EMBED_IMAGE, img.getUrl(),
								img.getProxyUrl(), img.getWidth(), img.getHeight(), -1, null, null,
								null, null, 0, 0, null, e.getUrl()));
					}
				}
				case GIFV, VIDEO -> {
					MessageEmbed.VideoInfo v = e.getVideoInfo();
					if (v == null && thumb == null) {
						continue;
					}
					out.add(new MediaPipeline.Candidate(
							e.getType() == EmbedType.GIFV
									? MediaPipeline.Source.EMBED_GIFV
									: MediaPipeline.Source.EMBED_VIDEO,
							v == null ? null : v.getUrl(), null,
							v == null ? 0 : v.getWidth(), v == null ? 0 : v.getHeight(), -1, null, null,
							thumb == null ? null : thumb.getUrl(), thumb == null ? null : thumb.getProxyUrl(),
							thumb == null ? 0 : thumb.getWidth(), thumb == null ? 0 : thumb.getHeight(), null, e.getUrl()));
				}
				default -> { }
			}
		}
		return out;
	}

	private void dispatch(Message message) {
		InboundMessage in = toInbound(message);
		List<Segment> segments = InboundFormatter.format(in, cfg);
		if (segments.isEmpty()) {
			return;
		}
		Component fallback = ComponentRenderer.render(segments, cfg);
		RichMessage rich = cfg.richMedia && BridgeNetworking.anyRich() ? RichMessage.from(in, cfg) : null;
		ReplyQuote quote = quoteOf(message);
		server.execute(() -> {
			if (quote != null) {
				BridgeNetworking.broadcastQuote(server, quote);
			}
			BridgeNetworking.broadcast(server, fallback, rich);
		});
	}

	private final class Listener extends ListenerAdapter {
		@Override
		public void onReady(ReadyEvent e) {
			if (state == State.CONNECTED) {
				return;
			}
			JDA j = e.getJDA();
			botTag = j.getSelfUser().getAsTag();
			TextChannel ch = j.getTextChannelById(cfg.channelIdLong().orElse(0));
			if (ch == null) {
				fail("Channel not found or bot cannot see it");
				return;
			}
			channel = ch;
			channelName = "#" + ch.getName();
			if (!cfg.useWebhook) {
				connected();
				return;
			}
			try {
				findOrCreateWebhook(ch);
			} catch (InsufficientPermissionException ex) {
				webhookFallback(ex); // JDA throws this instead of calling the failure callback
			}
		}

		@Override
		public void onSessionDisconnect(SessionDisconnectEvent e) {
			LOG.info("Discord session disconnected; JDA will reconnect");
		}

		@Override
		public void onSessionResume(SessionResumeEvent e) {
			LOG.info("Discord session resumed");
		}

		@Override
		public void onMessageReceived(MessageReceivedEvent e) {
			if (e.getChannel().getIdLong() != cfg.channelIdLong().orElse(0)) {
				return;
			}
			if (e.getAuthor().isBot() || e.getAuthor().isSystem() || e.isWebhookMessage()) {
				return;
			}
			Message msg = e.getMessage();
			ScheduledExecutorService ses = scheduler;
			if (ses != null && cfg.richMedia && BridgeNetworking.anyRich()
					&& MediaPipeline.mayGainEmbeds(msg.getContentRaw(), msg.getEmbeds().size(),
							msg.getAttachments().size())) {
				long id = msg.getIdLong();
				long wait = MediaPipeline.linksAllowedMedia(msg.getContentRaw(), MediaPipeline.Policy.from(cfg))
						? MEDIA_EMBED_WAIT_MS
						: EMBED_WAIT_MS;
				awaitingEmbeds.put(id, msg);
				ses.schedule(() -> {
					Message m = awaitingEmbeds.remove(id);
					if (m != null) {
						dispatch(m);
					}
				}, wait, TimeUnit.MILLISECONDS);
				return;
			}
			dispatch(msg);
		}

		@Override
		public void onMessageUpdate(MessageUpdateEvent e) {
			if (e.getChannel().getIdLong() != cfg.channelIdLong().orElse(0)) {
				return;
			}
			Message m = e.getMessage();
			if (!m.getEmbeds().isEmpty() && awaitingEmbeds.remove(m.getIdLong()) != null) {
				dispatch(m);
			}
		}
	}
}
