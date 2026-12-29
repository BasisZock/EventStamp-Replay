# EventStamp 1.0.0 on Paper

All 19 builds passed on 29 December 2026. Each test booted the same server twice. The tested `eventstamp-bukkit-1.0.0.jar` had SHA-256 `dad3e2c82a8cedd28ae3b7fddd0ee2c5b26d9788f8639ddbea1a888450ca9e07`.

| Java | Minecraft version and Paper build |
|---|---|
| 1.8.0_442 | 1.8.8 (#443), 1.9.4 (#775), 1.10.2 (#918), 1.11.2 (#1106), 1.12.2 (#1620), 1.13.2 (#657), 1.14.4 (#245), 1.15.2 (#393), 1.16.5 (#794) |
| 17.0.21.1 | 1.17.1 (#411), 1.18.2 (#388), 1.19.4 (#550) |
| 21.0.13.1 | 1.20.1 (#196), 1.21.4 (#1), 1.21.11 (#133) |
| 25.0.5.1 | 26.1.2 (#74), 26.2 (#135), 26.3 (#278), 26.4.1 (#91) |

The server console created two stamps, undid the second, filtered the list and exported CSV. The test matched the remaining event ID to the journal. After restarting, it listed the session again, exported JSON and compared the full record with the journal.

Each server ran in a temporary directory on loopback. Tests used the plugin’s opt-out setting. To disable the default bStats metrics on your server, set `bstats: false` in the plugin config and restart.

See [recording checks](replay-compatibility.md) for the player workflow and [proxy checks](network-test.md) for the three network setups. These results apply to the listed Paper builds. Standalone Spigot, Folia and third-party permissions integrations were outside this run.
