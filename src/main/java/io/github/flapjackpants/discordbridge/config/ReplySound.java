package io.github.flapjackpants.discordbridge.config;

/** Heard when someone on Discord replies to this player's message. */
public enum ReplySound {
	XP, DISCORD;

	public ReplySound next() {
		return values()[(ordinal() + 1) % values().length];
	}
}
