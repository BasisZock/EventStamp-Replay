# EventStamp 1.0.0 proxy checks

A test player connected through each proxy to a single Paper 1.8.8 build 443 server using Minecraft protocol 47. The local test used the Bukkit plugin with proxy forwarding enabled and the matching proxy adapter. BungeeCord and Waterfall share one JAR.

| Proxy | Java | Result |
|---|---:|---|
| velocity-3.4.0-566.jar | 21 | Passed |
| BungeeCord-2121.jar | 25 | Passed |
| waterfall-1.21-615.jar | 21 | Passed |

The player saved two stamps and undid the second. The proxy listed and exported the remaining stamp. Its event ID and backend matched the server record. Both endpoints used loopback and global bStats reporting was disabled.

These checks cover a single connected backend per proxy. Switching servers, failover, authenticated accounts and modern backend protocols were outside this run.

| File | Tested SHA-256 |
|---|---|
| eventstamp-bukkit-1.0.0.jar | `dad3e2c82a8cedd28ae3b7fddd0ee2c5b26d9788f8639ddbea1a888450ca9e07` |
| eventstamp-bungee-1.0.0.jar | `d22f4935eed5845f67705aa2bc99722511d79343bd54cb8e90bfe19e8dfb4859` |
| eventstamp-velocity-1.0.0.jar | `28ee04c23820b2ce328bc254de403b754e4b14abefd80097a7b4c3cabe5f91d2` |
