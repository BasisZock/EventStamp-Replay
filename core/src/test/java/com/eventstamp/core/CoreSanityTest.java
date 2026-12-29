package com.eventstamp.core;

import com.eventstamp.core.export.ExportEngine;
import com.eventstamp.core.json.SimpleJson;
import com.eventstamp.core.model.*;
import com.eventstamp.core.permissions.PermissionDecision;
import com.eventstamp.core.permissions.PermissionEngine;
import com.eventstamp.core.storage.EventStorage;

import java.nio.file.Path;
import java.util.*;

public class CoreSanityTest {

    @org.junit.Rule public final org.junit.rules.TemporaryFolder folder = new org.junit.rules.TemporaryFolder();

    @org.junit.Test public void roundTrip() throws Exception {
        System.out.println("Starting CoreSanityTest...");

        // 1. SimpleJson Test
        Map<String, Object> testMap = new LinkedHashMap<String, Object>();
        testMap.put("name", "EventStamp");
        testMap.put("count", 42);
        testMap.put("active", true);
        testMap.put("tags", Arrays.asList("mc", "stamp", "v1"));
        String json = SimpleJson.stringify(testMap);
        Map<String, Object> parsed = SimpleJson.parseObject(json);
        assert "EventStamp".equals(parsed.get("name")) : "SimpleJson name mismatch";
        assert ((Number)parsed.get("count")).intValue() == 42 : "SimpleJson count mismatch";
        System.out.println("PASS: SimpleJson serialization and parsing verified.");

        // 2. EventRecord Roundtrip
        EventRecord record = new EventRecord.Builder()
            .id(UUID.randomUUID().toString())
            .sessionId(UUID.randomUUID().toString())
            .category("HIGHLIGHT")
            .description("Mace smash kill")
            .tags(Arrays.asList("mace", "pvp"))
            .gameTicks(5000)
            .player(new PlayerSnapshot(UUID.randomUUID().toString(), "Player1", "Blue"))
            .position(new PositionSnapshot(100.5, 70.0, -200.5, 90.0f, 0.0f))
            .playerState(new PlayerStateSnapshot(18.0, 20, Collections.singletonList("speed")))
            .provenance(new ProvenanceSnapshot("Hub-1", "world", "overworld"))
            .environment(new EnvironmentSnapshot("1.0.0", "1.21.4", "Paper"))
            .build();

        String recordJson = record.toJson();
        EventRecord decoded = EventRecord.fromMap(SimpleJson.parseObject(recordJson));
        assert record.getId().equals(decoded.getId()) : "EventRecord ID mismatch";
        assert record.getCategory().equals(decoded.getCategory()) : "EventRecord Category mismatch";
        assert record.getPosition().getX() == decoded.getPosition().getX() : "Position X mismatch";
        System.out.println("PASS: EventRecord model roundtrip serialization verified.");

        // 3. Storage & Undo Test
        Path tempDir = folder.getRoot().toPath();
        EventStorage storage = new EventStorage(tempDir);
        storage.saveEvent(record);
        List<EventRecord> fetched = storage.getEventsForSession(record.getSessionId());
        assert fetched.size() == 1 : "Expected 1 event in storage";
        assert fetched.get(0).getId().equals(record.getId()) : "Stored record ID mismatch";

        boolean undone = storage.undoLastEvent(record.getSessionId(), record.getPlayer().getUuid());
        assert undone : "Undo failed";
        List<EventRecord> afterUndo = storage.getEventsForSession(record.getSessionId());
        assert afterUndo.isEmpty() : "Storage should be empty after undo";
        System.out.println("PASS: EventStorage atomic persistence and undo verified.");

        // 4. Permissions Chain Test (R05)
        PermissionEngine pe = new PermissionEngine();
        UUID playerUuid = UUID.randomUUID();

        // Ordinary player has baseline create perms
        assert pe.hasPermission(playerUuid, "eventstamp.create", false) : "Should have create by default";
        assert !pe.hasPermission(playerUuid, "eventstamp.admin", false) : "Should NOT have admin by default";
        assert pe.hasPermission(playerUuid, "eventstamp.admin", true) : "OP should have admin";

        // LuckPerms explicit DENY cannot be bypassed by OP
        pe.setLuckPermsProvider(new PermissionEngine.LuckPermsProvider() {
            public PermissionDecision checkPermission(UUID u, String p) {
                if ("eventstamp.create".equals(p)) return PermissionDecision.DENY;
                return PermissionDecision.UNSET;
            }
        });
        assert !pe.hasPermission(playerUuid, "eventstamp.create", true) : "LuckPerms explicit DENY must not be bypassed by OP!";
        System.out.println("PASS: PermissionEngine R05 decision chain verified.");

        // 5. Exporters Test (R07)
        List<EventRecord> exportList = Collections.singletonList(record);
        String csv = ExportEngine.toCsv(exportList);
        assert csv.contains("Mace smash kill") : "CSV missing description";
        String tsv = ExportEngine.toTsv(exportList);
        assert tsv.contains("Mace smash kill") : "TSV missing description";
        String yt = ExportEngine.toYouTubeChapters(exportList, System.currentTimeMillis() - 5000);
        assert yt.contains("HIGHLIGHT:") : "YouTube chapters missing category";
        String rm = ExportEngine.toReplayModMarkers(exportList, System.currentTimeMillis() - 5000);
        assert rm.contains("[HIGHLIGHT] Mace smash kill") : "ReplayMod markers mismatch";
        System.out.println("PASS: ExportEngine (CSV, TSV, YouTube, ReplayMod/Flashback) verified.");

        System.out.println("ALL CORE SANITY CHECKS PASSED SUCCESSFULLY!");
    }
}
