<img src="branding/EventStamp-Canva.png" width="84" alt="EventStamp">

# EventStamp

Mark the moments you want to find again when editing a Minecraft recording. Type `/localstamp HIGHLIGHT First diamond` while playing. EventStamp saves the time, note and location. When it detects a compatible ReplayMod recorder, it also queues a named marker at the recorder’s current time.

**EventStamp 1.0.0** · [Recording and import test results](verification/replay-compatibility.md) · [Official ReplayMod downloads](https://www.replaymod.com/download/). Live markers require a matching ReplayMod build. You can compare and import finished recordings without installing ReplayMod.

## Find a moment in a recording

1. If you also record video, run `/localstamps session start` when you start recording. This gives you a fresh session clock. ReplayMod has its own clock.
2. Use `/localstamp BUILD Roof finished` as you play. Run `/localstamps list 5` to see the last five times. A **replay** time comes from ReplayMod. A **session** time counts from the EventStamp session start.
3. If chat says **Marker queued**, look for the marker in Replay Viewer. Undo removes the local record only. Remove a queued marker in Replay Viewer separately.

### Compare or import after recording

Use the following client commands in a world after ReplayMod finishes saving. These use the latest original `.mcpr` under `replay_recordings/` and the selected local session. Add a filename to choose a specific recording, including names with spaces.

| Command | Result |
|---|---|
| `/localstamps compare` | Write a report to `eventstamp/exports/` with the nearest replay marker and time difference for each stamp. |
| `/localstamps replay` | Add missing markers to a **new copy** beside the original. Open the copy in Replay Viewer. |
| `/localstamps compare Match 1.mcpr --offset -1500` | Preview moving the stamps 1.5 seconds earlier. Use the same arguments with `replay` to apply the shift. |

If you have a server export, put the full JSON file in `eventstamp/exports/`. Run `/localstamps compare Match.mcpr --from stamps.json` and then `/localstamps replay Match.mcpr --from stamps.json`. Both accept `--offset` in signed milliseconds.

**With Minecraft closed**, use the same commands from a terminal with any EventStamp 1.0.0 JAR. Replace the example paths with your files. The input can be a JSON export or the original session journal from `eventstamp/events/`.

```sh
java -jar eventstamp-fabric-1.0.0.jar compare Match.mcpr stamps.json
java -jar eventstamp-fabric-1.0.0.jar replay Match.mcpr stamps.json -1500
```

EventStamp preserves the original and the existing markers. It skips stamps outside the replay, ones tied to another recording and ones without a position. It makes no copy if nothing needs adding. Stamps with a matching recorder clock use that time, even across a pause. For older stamps and server exports the report estimates the time from UTC. Clock differences, pauses or cuts can shift the estimate. A single offset corrects only a constant difference.

The live integration uses [ReplayMod’s recorder](https://github.com/ReplayMod/ReplayMod/blob/13ca34329be20fd3f3d2b2ccb4512c7d3f028871/src/main/java/com/replaymod/recording/packet/PacketListener.java#L464-L500). Its internal methods can change between versions. The [archive workflow](contracts/exporter_contract.md) works independently of the live integration.

| While recording | In Replay Viewer |
|---|---|
| [![Two named markers at the recorder’s timestamps](docs/images/recording-timestamps.png)](docs/images/recording-timestamps.png) | [![Imported markers in Replay Viewer](docs/images/replay-viewer.png)](docs/images/replay-viewer.png) |

Both screenshots are from Fabric 1.20.4. The viewer example shows a reference marker, two live stamps and two copies deliberately shifted by 250 ms to check the import.

## Choose one JAR

**Playing on a server with EventStamp?** Just use `/stamp HIGHLIGHT First diamond`. You can join with an unmodded client. Type `/stamps` to see your notes.

**Keeping your own notes?** Open the game folder for the instance you play in. In Prism, Modrinth, CurseForge or the Minecraft Launcher, choose the JAR by the instance’s **loader and Minecraft version**. Put one EventStamp client JAR in `mods/`, restart the game and use `/localstamp HIGHLIGHT First diamond`. For Fabric, install a matching Fabric API alongside it. Keep the loader up to date for your game version.

| Client loader | Minecraft target | JAR |
|---|---|---|
| Forge | 1.8–1.12.2, where Forge is available | `eventstamp-forge-legacy-1.0.0.jar` |
| Fabric | 1.16.2–1.18.2 | `eventstamp-fabric-legacy-1.0.0.jar` |
| Fabric | 1.19–1.21.11 | `eventstamp-fabric-1.0.0.jar` |
| Fabric | 26.1–26.4.1 | `eventstamp-fabric26-1.0.0.jar` |
| Forge | 1.20.1 | `eventstamp-forge-1.0.0.jar` |
| NeoForge | 1.21–1.21.5 | `eventstamp-neoforge-1.0.0.jar` |

**Using Quilt?** The Fabric JAR and matching Fabric API passed in-game checks with Quilt Loader 0.30.2 on 1.19.2, 1.20.1, 1.21.1 and 1.21.11. See the [client test results](verification/client-compatibility.md) for exact versions and limits.

**No client build for your version?** Use the server commands on a server running EventStamp. You can import the server’s JSON export into a recording later.

**Running a server?** Put `eventstamp-bukkit-1.0.0.jar` in the server’s `plugins/` folder and restart. See the [Paper checks](verification/CANARY_PROBES_REVIEW.md) for 19 tested versions from 1.8.8 through 26.4.1. For optional proxy support, follow the [server guide](docs/server.md).

## Commands

| Action | Local client | Server |
|---|---|---|
| Save a note | `/localstamp BUILD Castle roof` | `/stamp BUILD Castle roof` |
| Mark a location | `/localstamp at 10 70 -40 Village` | `/stamp at 10 70 -40 Village` |
| Show the latest five | `/localstamps list 5` | `/stamps 5` |
| Remove your latest stamp | `/localstamps undo` | `/stamps undo` |
| Export | `/localstamps export csv` | `/stamps export csv` |
| Begin a new timeline | `/localstamps session start` | `/stamps session start` |
| Check the session | `/localstamps session info` | `/stamps session info` |
| Stop recording | `/localstamps session stop` | `/stamps session stop` |

The first session starts automatically and survives restarts. Start a new session when your recording begins. Stopping leaves the current session available for export. Server exports and session changes require permission.

The `at` command saves the coordinates you type in your notes and exports. A live ReplayMod marker uses the camera position at the time of the command. Importing the same stamp again keeps the existing marker.

| Review the last three stamps | Export a session to CSV |
|---|---|
| [![Three recent stamps in chat](docs/images/recent-stamps.png)](docs/images/recent-stamps.png) | [![CSV export confirmation at sunset](docs/images/export-csv.png)](docs/images/export-csv.png) |

The chat and export examples above show Fabric 1.21.1.

Local commands save to `eventstamp/` in that game instance. Server commands save to `plugins/EventStamp/` on the server. They stay separate, even when both are installed. A denied server command never creates a local copy. Sessions can span worlds, servers and accounts sharing a game folder.

- Find exported files in `exports/` under the corresponding folder. Use `json` for full records, `csv` or `tsv` for timecode tables, `youtube` for chapter drafts, `markers` for generic timeline JSON or `replaymod` for a raw marker array. Use the `replay` command above to merge into a playable copy. Check chapter timing against the finished video.
- Default categories are KILL, DEATH, BUILD, DISCOVERY, PVP, BOSS, FUNNY, HIGHLIGHT and CUSTOM. Unrecognized text becomes a CUSTOM note. Edit `eventstamp/categories.txt` locally or the server’s `config.yml` and restart.
- Treat exports as private. They can contain usernames, IDs, coordinates, health, effects and nearby players.
- Client mods have no bStats integration. Server and proxy metrics are on by default. [Set `bstats: false`](docs/server.md#optional-metrics) and restart to opt out.

## Build from source

Use JDK 21 for Gradle. Install JDK 25 as well for the 26.x client. The wrapper downloads the build tools.

```powershell
.\gradlew.bat -Pmods=all dist
```

On macOS or Linux run `sh gradlew -Pmods=all dist`. Installable JARs go to `build/dist/`. Substitute `bundle` for `dist` with `-Pmods=all` to also create `release/EventStamp-1.0.0.zip`. For a quicker server build, run `sh gradlew dist` or `.\gradlew.bat dist`. That also builds the proxies and legacy Forge. To add one modern client, pass `-Pmods=fabric-legacy`, `-Pmods=fabric`, `-Pmods=fabric26`, `-Pmods=forge-modern` or `-Pmods=neoforge`.

## License

EventStamp code is licensed under the [GNU General Public License, version 3 only](LICENSE) (`GPL-3.0-only`). The server and proxy plugins include [bStats](https://github.com/Bastian/bStats-Metrics) under its [MIT license](adapters/licenses/bstats.txt).

The Canva logo and Minecraft screenshots are separate from the code license. Minecraft belongs to Mojang and Microsoft. EventStamp is an independent project with no affiliation with Mojang or Microsoft.
