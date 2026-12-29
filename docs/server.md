# EventStamp server guide

Place `eventstamp-bukkit-1.0.0.jar` in `plugins/` and start the server. Check `/plugins` and try `/stamp BUILD First house`. [Paper’s installation guide](https://docs.papermc.io/paper/adding-plugins/) covers plugin troubleshooting.

For a recording, use `/stamps export json own` and copy the exported JSON from `plugins/EventStamp/exports/` to the editing computer. Follow [Compare or import after recording](../README.md#compare-or-import-after-recording). Server stamps use UTC for replay alignment because the server cannot read the client’s recording clock. Check the report before importing.

## Defaults

- Players can create, list and undo their own stamps. Operators can read all stamps, export, change automatic triggers and manage sessions. The console owns its own stamps.
- Player deaths and boss kills are captured automatically. Ordinary kills are off. These triggers respect the player’s create permission and the session’s recording state.
- The server captures location, player state and up to eight visible players within 20 blocks. Set either nearby limit or radius to zero to disable the nearby list. Review `plugins/EventStamp/config.yml` and restart after editing.
- Keep one writer per data folder. Back up `plugins/EventStamp/data/` before moving a session. Each session has a JSON Lines file in `data/events/`. The session list lives in `data/sessions.json`.

## Optional metrics

[bStats](https://bstats.org/) is **on by default** for servers and proxies. To opt out, set `bstats: false` in the EventStamp file for that installation and restart. Existing `false` settings stay in effect after upgrades. A missing setting defaults to `true`.

To disable bStats globally, set `enabled: false` in its YAML file or `enabled=false` in Velocity’s text file and restart. EventStamp respects this even when its own setting is on.

| Platform and statistics | EventStamp setting | Global bStats setting |
|---|---|---|
| [Paper / Bukkit](https://bstats.org/plugin/bukkit/EventStamp) | `plugins/EventStamp/config.yml` | `plugins/bStats/config.yml` |
| [BungeeCord / Waterfall](https://bstats.org/plugin/bungeecord/EventStamp) | `plugins/EventStamp/config.properties` | `plugins/bStats/config.yml` |
| [Velocity](https://bstats.org/plugin/velocity/EventStamp) | `plugins/eventstamp/config.properties` | `plugins/bStats/config.txt` |

bStats receives a random server ID, player count, online mode, software versions, operating system, CPU architecture and core count. Proxies also report the number of configured backends. EventStamp adds no custom charts and sends no stamps, timestamps from your sessions, player identities, notes or coordinates. Client mods do not include bStats.

## Commands

```text
/stamps list --last 5 --category BUILD --player Alex
/stamps list --session <uuid>
/stamps export json own
/stamps export csv team
/stamps export youtube all
/stamps session info
/stamps session list
/stamps session stop
/stamps session start
/stamps config
/stamps config kills on
```

Use a count from 1 to 50. Filters narrow what you can already see. The session list shows up to ten IDs. Export uses the selected current session and your widest permitted scope by default. To export your own stamps only, specify `own`. The aliases `/stampundo` and `/stampexport` still work. Trigger names are `player-death`, `boss-kills` and `kills`.

## Permissions

| Permission | Default |
|---|---|
| `eventstamp.create`, `eventstamp.view.own`, `eventstamp.undo.own` | Everyone |
| `eventstamp.view.team`, `eventstamp.view.all` | Operators |
| `eventstamp.export`, `eventstamp.admin`, `eventstamp.*` | Operators |

LuckPerms 5 has first choice when installed. Unset decisions fall through to a role assigned by UUID in `config.yml`, then Bukkit permissions. Prefix a role permission with `-` to deny it. A provider error denies the action. Team visibility compares the viewer’s current main scoreboard team name with the team recorded at capture. An export also requires access to the selected scope and own records.

## Optional network mirror

Install `eventstamp-velocity-1.0.0.jar` on Velocity or `eventstamp-bungee-1.0.0.jar` on BungeeCord or Waterfall. Use the proxy’s `plugins/` folder. Install the Bukkit plugin on each backend. Verify that every route passes through a proxy with EventStamp and block direct connections **before** setting `proxy.enabled` to true on a backend. Full records travel on a player connection and could reach the client on a misconfigured route. See [Paper’s plugin messaging guidance](https://docs.papermc.io/velocity/dev/plugin-messaging/).

Use `/proxystamps list [server]` for the latest five mirrored entries and `/proxystamps export [server]` for a JSON file in the proxy plugin’s exports folder. Grant `eventstamp.proxy.view` only to network administrators. Export also needs `eventstamp.proxy.export`. These permissions cover the whole network, independently of backend roles.

The mirror forwards new stamps and undo operations when a player connection is available. It cannot catch up notifications missed while offline or synchronize config and session controls. Backend files remain authoritative. [Live proxy tests](../verification/network-test.md) describe the tested setups.

## Optional local API

Set a long, random `api.token` using printable ASCII without spaces, then enable `api.enabled` and restart. The default port is 8088. The service binds to `127.0.0.1` and accepts read-only requests. Protect the token like an administrator credential. It grants access to **all sessions and players** on that server.

```text
GET /api/v1/sessions
GET /api/v1/events?session=<uuid>&category=BUILD&player=Alex&limit=50&offset=0
Authorization: Bearer <token>
```

Send the authorization header with both requests. Only `session` is required on the events endpoint. Both endpoints take an offset and a limit of 1–500 with defaults of 0 and 100. The player filter accepts a name or UUID.
