package com.eventstamp.core;

import com.eventstamp.core.permissions.PermissionDecision;
import com.eventstamp.core.permissions.PermissionEngine;
import org.junit.Test;

import java.util.Arrays;
import java.util.UUID;

import static org.junit.Assert.*;

public class PermissionEngineTest {
    private final UUID user = UUID.randomUUID();
    private final PermissionEngine permissions = new PermissionEngine();

    @Test
    public void explicitNativeDenialOverridesOrdinaryDefaults() {
        assertTrue(permissions.hasPermission(user, "eventstamp.create", false));
        assertFalse(permissions.hasPermission(user, "eventstamp.create", () -> false));
        assertFalse(permissions.hasPermission(user, "eventstamp.export", false));
    }

    @Test
    public void roleDenialWinsOverWildcardsAndOperatorDefaults() {
        permissions.configureRole("Recorder", Arrays.asList("eventstamp.*", "-EventStamp.View.All"));
        permissions.assignPlayerRole(user, "recorder");
        assertFalse(permissions.hasPermission(user, "eventstamp.view.all", true));
        assertTrue(permissions.hasPermission(user, "eventstamp.export", false));
    }

    @Test
    public void onlyUnsetFallsThroughToRolesAndNativeChecks() {
        permissions.configureRole("guest", Arrays.asList("-eventstamp.create", "eventstamp.export"));
        permissions.assignPlayerRole(user, "guest");
        permissions.setLuckPermsProvider((id, node) -> PermissionDecision.DENY);
        assertFalse(permissions.hasPermission(user, "eventstamp.export", true));
        permissions.setLuckPermsProvider((id, node) -> PermissionDecision.ALLOW);
        assertTrue(permissions.hasPermission(user, "eventstamp.create", false));
        permissions.setLuckPermsProvider((id, node) -> PermissionDecision.UNSET);
        assertFalse(permissions.hasPermission(user, "eventstamp.create", true));
        assertTrue(permissions.hasPermission(user, "eventstamp.export", false));
        assertTrue(permissions.hasPermission(user, "eventstamp.view.team", () -> true));
    }
}
