# Discord Bridge

Fabric mod that links a Minecraft server's chat to a Discord channel.
<img width="1300" height="472" alt="image" src="https://github.com/user-attachments/assets/c91b066a-f651-4d0e-92fd-13b77c0d5fe5" />


## Features

- Minecraft → Discord: chat appears under the player's name and head avatar. Joins, leaves, deaths and advancements appear under the server's name and icon as colored cards with the player's head. Server start/stop appears there as plain text. All go through a webhook.
- Discord → Minecraft: messages appear as colored system messages with a hover showing the Discord account and a clickable link to the message. Attachments appear as clickable `[image]` / `[file: name]` labels.
- Discord replies show the original message in a gray line above them; hover it for more of the text. A player whose Minecraft message is answered sees their name in yellow and hears a ping; modded clients can choose the sound. Without a webhook the bridge cannot tell whose message it was, so there is no highlight or ping.
- Works with vanilla clients. Mass mentions (`@everyone`, `@here`) are neutralized in both directions.

## Requirements

- Minecraft 26.4 or 26.4.1
- Java 25
- [Fabric Loader](https://fabricmc.net/use/) 0.19.3 or newer and [Fabric API](https://modrinth.com/mod/fabric-api)
- A Discord bot (see [Discord bot setup](#discord-bot-setup))
- Optional: [Mod Menu](https://modrinth.com/mod/modmenu) on clients, for the in-game settings screen

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/server/) for your Minecraft version.
2. Put `discordbridge-<version>.jar` and Fabric API into the server's `mods/` folder.
3. Start the server once. It writes `config/discordbridge-server.json` and logs one warning until the token and channel are set.

## Discord bot setup

1. Open the [Discord Developer Portal](https://discord.com/developers/applications) → **New Application**.
2. **Bot** tab → copy the token (**Reset Token** if needed).
3. On the same tab, enable **Message Content Intent**.
4. **OAuth2 → URL Generator**: scope `bot`; permissions **View Channel**, **Send Messages**, **Read Message History**, **Embed Links**, **Manage Webhooks**. Open the generated URL and invite the bot to your server.
5. In Discord enable Developer Mode (User Settings → Advanced), right-click the target channel → **Copy ID**.
6. Put the token and channel ID in the config (below), then run `discordbridge reload` from the console.

Without **Manage Webhooks** the bridge falls back to bot messages formatted as `**Name**: text`, and `/discordbridge status` shows the reason. Without **Embed Links** as well, player events are plain text instead of cards. A player whose name contains `discord` or `clyde` is always sent this way, because Discord refuses those webhook names.

The server icon is found the way Minecraft finds it for the server list: `server-icon.png` in the server folder, otherwise `icon.png` inside the world save. Singleplayer worlds get an `icon.png` automatically; dedicated servers do not. The bridge uploads it as the webhook's avatar on start and on `/discordbridge reload`, replacing any avatar set by hand. With neither file, the webhook keeps its current avatar.

## Configuration

File: `config/discordbridge-server.json`. The token can instead come from the environment variable `DISCORDBRIDGE_TOKEN`, which takes precedence when non-blank.

| Key | Default | Meaning |
|-----|---------|---------|
| `token` | `""` | Bot token. Never share it. |
| `channelId` | `""` | Numeric ID of the bridged channel. |
| `enableInSingleplayer` | `false` | Run the bridge in singleplayer worlds. |
| `useWebhook` | `true` | Send chat through a webhook named `Minecraft Bridge`. |
| `avatarUrlTemplate` | `https://mc-heads.net/avatar/{uuid}/64` | Avatar URL for chat and player event cards; `{uuid}` and `{name}` are replaced. |
| `serverName` | `Minecraft Server` | Name shown on server events. Up to 80 characters; must not contain `discord` or `clyde`. |
| `discordPrefix` | `[Discord] ` | Prefix on Discord messages shown to vanilla clients (modded clients use their own setting). |
| `prefixColor` | `#5865F2` | Prefix color. |
| `nameColor` | `#7289DA` | Author name color, when no role color is shown. |
| `messageColor` | `#FFFFFF` | Message text color. |
| `relayJoinLeave` | `true` | Relay joins and leaves. |
| `relayDeaths` | `true` | Relay player deaths. |
| `relayAdvancements` | `true` | Relay advancements announced in chat. |
| `relayServerStatus` | `true` | Relay server start/stop. |
| `maxInboundLength` | `512` | Max characters of an inbound Discord message. |
| `maxInboundLines` | `5` | Max lines of an inbound Discord message. |
| `richMedia` | `true` | Send rich messages to modded clients that completed the handshake. |
| `mediaAllowedHosts` | Discord CDN/proxy, Tenor, Giphy, Imgur, Klipy | HTTPS hosts media URLs may use; `*.` prefix matches subdomains. File-only. |
| `mediaMaxItems` | `4` | Media items per message (hard cap 16). File-only. |
| `mediaPreviewSize` | `256` | Longest side in pixels of proxy-resized previews. File-only. |

Existing config files keep their saved `mediaAllowedHosts`; delete the key to pick up new defaults.
Existing server config files also keep their saved `discordPrefix`.

## Modded clients

Clients with the mod get rich messages (author, avatar, media list) after a `discordbridge:hello` handshake.
Vanilla clients, and everyone when `richMedia` is `false`, see the same chat line as before.
Media URLs are limited to `mediaAllowedHosts`; the server never fetches media itself. Download size limits are set per client (`maxDownloadBytes`). When media shows inline, its link is hidden; failed or oversized media keep the link with `(epic embed fail)` or `(media too large)`.
Discord emojis show inline at text size: custom, animated and other-server (Nitro) emojis from `cdn.discordapp.com`, Unicode emojis as Twemoji from `cdn.jsdelivr.net`. These two hosts are used for emoji images even when they are not in `allowedHosts`. With `mode` `OFF` or `showInChatOverlay` `false`, or if an image fails, the emoji shows as text (`:name:`). Vanilla clients always see text.
Rich messages need the same mod version on server and client (protocol v4). Mismatched versions get plain chat.
The client prefix, prefix color and role colors below apply only when the server has `richMedia` on.

### Client settings

File: `config/discordbridge-client.json`. Editable in-game through [Mod Menu](https://modrinth.com/mod/modmenu) (optional): Mods → Discord Bridge → Configure. Esc and Done both save.

| Key | Default | Meaning |
|-----|---------|---------|
| `mode` | `ANIMATED` | `OFF` (no media fetched, text only), `STATIC` (first frame only), `ANIMATED`. |
| `maxDisplayHeight` | `90` | Max media height in GUI pixels, 16–240. |
| `memoryBudgetMiB` | `96` | Decoded-media memory budget, 8–1024. |
| `maxDownloadBytes` | `8388608` | Largest media file downloaded, 64 KiB–32 MiB (slider: 1–32 MiB). |
| `clickToReveal` | `false` | Hide media until clicked. |
| `showInChatOverlay` | `true` | `false` turns media off: nothing is fetched and links stay as plain text. |
| `discordPrefix` | `[Discord]` | Prefix before Discord messages; blank hides it. |
| `showPrefix` | `true` | `false` hides the prefix. |
| `discordColor` | `#5865F2` | Prefix color (`#RRGGBB`). |
| `replySound` | `XP` | Sound when someone on Discord replies to your message: `XP` (experience orb) or `DISCORD` (a Discord-style chime made for this mod, not Discord's own sound). |
| `roleColors` | `true` | Color author names with their Discord role color. Authors without a colored role keep the server's `nameColor`; gradient roles use their first color. |

Other keys in the file are file-only.

## Commands

Require operator level (same as `/whitelist`).

- `/discordbridge status` — state, bot, channel, webhook, dropped messages, last error, config problems.
- `/discordbridge reload` — reload the config from disk and reconnect.
- `/discordbridge set <key> <value>` — change a setting (`richMedia` and every other settable key above; the `media*` keys are file-only, `token` is console only). `channelId` and `useWebhook` reconnect; the rest apply immediately.
- `/discordbridge token <token>` — console only; players are refused.

## Security

The bot token grants full control of the bot. Never share it, commit it, or type it in in-game chat. Set it in the config file, the `DISCORDBRIDGE_TOKEN` environment variable, or the server console. The mod never logs or echoes the token.

## Build

```bash
./gradlew build
```

The shaded jar is `build/libs/discordbridge-<version>.jar`. Run the tests alone with `./gradlew test`.

```bash
./gradlew runClientGameTest
```

This opens a real Minecraft client, sends it Discord-style messages, clicks through the settings screen, and compares screenshots with the reference images in `src/gametest/resources/templates`. It needs a display and no Discord bot, and `build` does not run it. The screenshots it took are in `build/run/clientGameTest/screenshots`.

After an intended visual change, delete the affected reference image and run it again to save a new one. Look at the new image before you commit it: a missing reference is saved, not reported as a failure.

## License

[MIT](LICENSE) © Flapjackpants
