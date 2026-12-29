# EventStamp 1.0.0 recording compatibility

## What worked

The suite passed 67 profiles across 55 Minecraft Java releases on 29 December 2026. Each run used a separate game directory on Windows x64. Only one Minecraft client ran at a time. Multiplayer tests used a temporary loopback server and a test player. Fabric 1.16.4 and 1.16.5 recorded in single-player.

| Test | Profiles | What a pass means |
|---|---:|---|
| Live recording | 51 | A real ReplayMod recorder saved the two EventStamp markers and an independent reference marker. |
| In-game import | 13 | EventStamp compared and imported a finished recording from another profile using in-game commands without a live recorder. |
| Server import | 2 | ReplayMod recorded on a Fabric client and EventStamp ran on Paper. Both server stamps imported into the matching replay. |
| Cross-version server import | 1 | A vanilla 1.13.2 client saved stamps on Paper. With a time offset they imported into a 1.14.4 replay. |

**Minecraft 1.8 requires care.** On Forge 11.14.4.1563, [ReplayMod 2.6.1](https://www.replaymod.com/download/download_new.php?version=1.8-2.6.1) passed. ReplayMod 2.6.15 crashed on launch while patching ItemRenderer, including in a control run with EventStamp removed. Minecraft 1.8.9 has its own passing ReplayMod build.

The [official ReplayMod downloads](https://www.replaymod.com/download/) do not cover every EventStamp version or loader. The 26.1 build also worked on 26.1.1 and 26.1.2 in these tests. Import-only rows verify editing an existing recording. Use the recording’s Minecraft version and a compatible ReplayMod build to play the result. A cross-version import does not convert packets to a new protocol.

**Retests.** Fabric 1.19.2 timed out during the first world join and passed with a fresh instance. On Forge 1.10.2, ReplayMod failed to save twice in a deeply nested game directory. It wrote the temporary mods.json file outside the recording directory and then could not find it. The same builds passed in a shorter directory. If this happens, try a short game folder and confirm ReplayMod saves a test recording before starting a long session.

## What was measured

For each live recording the test agent sampled the recorder immediately before both commands. The maximum difference from these independent samples was 0 ms. Both recorded timestamps, labels and camera coordinates matched the EventStamp journal and exported marker array. The checker used ReplayStudio from the actual ReplayMod JAR to read both the saved file and the edited copy. It required two extra markers at +250 ms, unchanged packet data and unchanged original files. Comparing the edited copy and repeating the import confirmed that already marked events were skipped.

Replay Viewer also opened three edited files in real clients. On Fabric 1.17 and 1.20.4 it played command-line imports. On Fabric 1.21.1 it played the result of the NeoForge 1.21.1 in-game import. All three cameras initialized and playback advanced. Each viewer timeline contained all five expected markers with matching names and times. Other profiles used ReplayStudio readback without an additional viewer launch.

In 29 runs, ReplayMod logged a rejected packet write while its recording thread was shutting down at disconnect. The saved files passed the marker checks. Playback checks cover the start of the replay and its timeline. They cannot establish whether a final packet was dropped.

All nine release JARs also passed [27 offline checks](evidence/replay-cli.json) against real 1.8.9, 1.20.1 and 26.1 recordings. Every profile used the exact release JAR, verified by SHA-256. Separate checks passed on [19 Paper builds](CANARY_PROBES_REVIEW.md) and [three proxies](network-test.md).

The test player issued commands through the actual loader handlers. Tests used a minimal asset index. Authenticated accounts, launcher interfaces, third-party modpacks, video rendering and audio were outside scope. UTC estimates from server clocks may drift after pauses and cuts. A constant offset only corrects a constant clock difference.

## Per-profile results

All rows passed. Times are the two source stamps on the recording clock, in milliseconds. In-game imports also verified two new markers 250 ms later. See the [loader and Fabric API versions](client-compatibility.md) for the corresponding client builds.

| Tested profile | Test | Recording version | ReplayMod build | Marker times (ms) |
|---|---|---|---|---:|
| forge-1.8 | Live recording | 1.8 | 1.8-2.6.1 | 4462, 5596 |
| forge-1.8.8 | In-game import | 1.12.2 | 1.12.2-2.6.28 | 5267, 6400 |
| forge-1.8.9 | Live recording | 1.8.9 | 1.8.9-2.6.28 | 7839, 9039 |
| forge-1.9 | In-game import | 1.12.2 | 1.12.2-2.6.28 | 5267, 6400 |
| forge-1.9.4 | Live recording | 1.9.4 | 1.9.4-2.6.28 | 5918, 7119 |
| forge-1.10 | In-game import | 1.12.2 | 1.12.2-2.6.28 | 5267, 6400 |
| forge-1.10.2 | Live recording | 1.10.2 | 1.10.2-2.6.28 | 13364, 14505 |
| forge-1.11 | Live recording | 1.11 | 1.11-2.6.28 | 6014, 7147 |
| forge-1.11.2 | Live recording | 1.11.2 | 1.11.2-2.6.28 | 5543, 6675 |
| forge-1.12 | Live recording | 1.12 | 1.12-2.6.28 | 7853, 9021 |
| forge-1.12.1 | Live recording | 1.12.1 | 1.12.1-2.6.28 | 8190, 9576 |
| forge-1.12.2 | Live recording | 1.12.2 | 1.12.2-2.6.28 | 5267, 6400 |
| forge-1.20.1 | In-game import | 1.20.1 | 1.20.1-2.6.28 | 4451, 5593 |
| fabric-1.16.2 | Live recording | 1.16.2 | 1.16.4-2.6.28 | 6298, 7473 |
| fabric-1.16.3 | Live recording | 1.16.3 | 1.16.4-2.6.28 | 5528, 6661 |
| fabric-1.16.4 | Live recording | 1.16.4 | 1.16.4-2.6.28 | 4363, 5496 |
| fabric-1.16.5 | Live recording | 1.16.5 | 1.16.4-2.6.28 | 4282, 5411 |
| fabric-1.17 | Live recording | 1.17 | 1.17-2.6.12 | 4074, 5233 |
| fabric-1.17.1 | Live recording | 1.17.1 | 1.17.1-2.6.28 | 5026, 6151 |
| fabric-1.18 | Live recording | 1.18 | 1.18.1-2.6.28 | 4301, 5418 |
| fabric-1.18.1 | Live recording | 1.18.1 | 1.18.1-2.6.28 | 4557, 5696 |
| fabric-1.18.2 | Live recording | 1.18.2 | 1.18.2-2.6.28 | 5617, 6759 |
| fabric-1.19 | Live recording | 1.19 | 1.19-2.6.28 | 5799, 6975 |
| fabric-1.19.1 | Live recording | 1.19.1 | 1.19.1-2.6.28 | 6024, 7166 |
| fabric-1.19.2 | Live recording | 1.19.2 | 1.19.2-2.6.28 | 6730, 7879 |
| fabric-1.19.3 | Live recording | 1.19.3 | 1.19.3-2.6.28 | 4302, 5411 |
| fabric-1.19.4 | Live recording | 1.19.4 | 1.19.4-2.6.28 | 4161, 5264 |
| fabric-1.20 | Live recording | 1.20 | 1.20.1-2.6.28 | 13667, 15550 |
| fabric-1.20.1 | Live recording | 1.20.1 | 1.20.1-2.6.28 | 4451, 5593 |
| fabric-1.20.2 | Live recording | 1.20.2 | 1.20.2-2.6.28 | 4045, 5217 |
| fabric-1.20.3 | Live recording | 1.20.3 | 1.20.4-2.6.28 | 4119, 5224 |
| fabric-1.20.4 | Live recording | 1.20.4 | 1.20.4-2.6.28 | 13916, 15766 |
| fabric-1.20.5 | In-game import | 1.20.1 | 1.20.1-2.6.28 | 4451, 5593 |
| fabric-1.20.6 | Live recording | 1.20.6 | 1.20.6-2.6.28 | 5061, 6201 |
| fabric-1.21 | Live recording | 1.21 | 1.21-2.6.28 | 4093, 5264 |
| fabric-1.21.1 | Live recording | 1.21.1 | 1.21-2.6.28 | 4647, 5755 |
| fabric-1.21.2 | Live recording | 1.21.2 | 1.21.2-2.6.28 | 3936, 5105 |
| fabric-1.21.3 | Live recording | 1.21.3 | 1.21.2-2.6.28 | 5611, 6747 |
| fabric-1.21.4 | Live recording | 1.21.4 | 1.21.4-2.6.28 | 4738, 5876 |
| fabric-1.21.5 | Live recording | 1.21.5 | 1.21.5-2.6.28 | 4843, 5982 |
| fabric-1.21.6 | Live recording | 1.21.6 | 1.21.7-2.6.28 | 3810, 4977 |
| fabric-1.21.7 | Live recording | 1.21.7 | 1.21.7-2.6.28 | 4135, 5237 |
| fabric-1.21.8 | Live recording | 1.21.8 | 1.21.7-2.6.28 | 4596, 5730 |
| fabric-1.21.9 | Live recording | 1.21.9 | 1.21.10-2.6.28 | 4885, 5989 |
| fabric-1.21.10 | Live recording | 1.21.10 | 1.21.10-2.6.28 | 4257, 5426 |
| fabric-1.21.11 | Live recording | 1.21.11 | 1.21.11-2.6.28 | 4450, 5553 |
| fabric-26.1 | Live recording | 26.1 | 26.1-2.6.28 | 4508, 5677 |
| fabric-26.1.1 | Live recording | 26.1.1 | 26.1-2.6.28 | 5107, 6240 |
| fabric-26.1.2 | Live recording | 26.1.2 | 26.1-2.6.28 | 4605, 5739 |
| fabric-26.2 | Live recording | 26.2 | 26.2-2.6.28 | 5978, 7112 |
| fabric-26.3 | Live recording | 26.3 | 26.3-2.6.28 | 7883, 9197 |
| fabric-26.4 | In-game import | 26.3 | 26.3-2.6.28 | 7883, 9197 |
| fabric-26.4.1 | In-game import | 26.3 | 26.3-2.6.28 | 7883, 9197 |
| quilt-1.19.2 | Live recording | 1.19.2 | 1.19.2-2.6.28 | 6127, 7232 |
| quilt-1.20.1 | Live recording | 1.20.1 | 1.20.1-2.6.28 | 3816, 4958 |
| quilt-1.21.1 | Live recording | 1.21.1 | 1.21-2.6.28 | 5220, 6326 |
| quilt-1.21.11 | Live recording | 1.21.11 | 1.21.11-2.6.28 | 3880, 5052 |
| liteloader-1.12.2 | Live recording | 1.12.2 | 1.12.2-2.6.28 | 13520, 14686 |
| neoforge-1.21 | In-game import | 1.21 | 1.21-2.6.28 | 4093, 5264 |
| neoforge-1.21.1 | In-game import | 1.21.1 | 1.21-2.6.28 | 4647, 5755 |
| neoforge-1.21.2 | In-game import | 1.21.2 | 1.21.2-2.6.28 | 3936, 5105 |
| neoforge-1.21.3 | In-game import | 1.21.3 | 1.21.2-2.6.28 | 5611, 6747 |
| neoforge-1.21.4 | In-game import | 1.21.4 | 1.21.4-2.6.28 | 4738, 5876 |
| neoforge-1.21.5 | In-game import | 1.21.5 | 1.21.5-2.6.28 | 4843, 5982 |
| paper-1.13.2 | Cross-version server import | 1.14.4 | 1.14.4-2.6.28 | 1000, 2117 |
| paper-1.14.4 | Server import | 1.14.4 | 1.14.4-2.6.28 | 4246, 5364 |
| paper-1.15.2 | Server import | 1.15.2 | 1.15.2-2.6.28 | 4293, 5417 |
