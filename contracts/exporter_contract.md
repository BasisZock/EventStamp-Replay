# Export formats v1

Exports select the current session. A stopped session can still be exported. The server enforces the requested visibility scope before formatting. The client writes in its own game directory.

| Format | Output |
|---|---|
| `json` | UTF-8 array of v1 event records, including extension fields |
| `csv`, `tsv` | UTF-8 tables with the columns below, quoted delimiters, newlines and doubled quotes. Formula-like text receives a leading apostrophe. |
| `youtube` | Draft using recorded offsets, beginning at 00:00. Adjacent titles under ten seconds apart are merged. Use a single recording per session. |
| `markers` | Array of objects with numeric `time` in milliseconds and a `name`, ordered by recorded offset |
| `replaymod` | Raw ReplayStudio marker array with `realTimestamp` in milliseconds and nested `value.name` and `value.position`. Only positioned stamps with a representable time are included. |

Table header

```text
id,timestamp_utc,recording_time_ms,timecode,clock,game_ticks,category,description,player_name,world,x,y,z
```

The historical `flashback` alias still selects the generic format. For CSV and TSV the clock column distinguishes recorder and session offsets.

## ReplayMod

The [ReplayStudio marker format](https://github.com/ReplayMod/ReplayStudio/blob/a2e312635cd305d0dd57218b810c6088b59c18b0/src/main/java/com/replaymod/replaystudio/replay/AbstractReplayFile.java#L216-L269) requires x, y, z, yaw, pitch and roll. The export uses neutral angles for a manual point and zero roll. The journal keeps missing angles absent.

For `compare` and `replay`, a matching `replay_started_ms` selects the recorded time. For other stamps without a recorder clock, subtract `metaData.json`’s `date` from the stamp UTC time. Add the user’s signed offset before filtering to the inclusive range from zero to `duration`. The report shows the stamp time minus the nearest original marker time. The same label at the same millisecond counts as already marked.

Only `replay` creates a new archive, combining the existing root `markers.json` with the new markers and copying all other entries including `recording.tmcpr` and its checksum. Original and earlier output files stay intact. The optional live integration queues a marker with the current camera through ReplayMod itself. Neither path has been tested with a receiver yet.

The optional authenticated JSON API exposes sessions and paginated records. See the [server guide](../docs/server.md).
