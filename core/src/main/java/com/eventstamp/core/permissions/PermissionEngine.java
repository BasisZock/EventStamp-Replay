package com.eventstamp.core.permissions;

import java.util.*;
import java.util.function.BooleanSupplier;

public class PermissionEngine {

    public interface LuckPermsProvider {
        PermissionDecision checkPermission(UUID playerUuid, String permission);
    }

    private LuckPermsProvider luckPermsProvider;
    private final Map<String, Set<String>> rolePermissions = new HashMap<String, Set<String>>();
    private final Map<UUID, String> playerRoles = new HashMap<UUID, String>();

    public void setLuckPermsProvider(LuckPermsProvider provider) {
        this.luckPermsProvider = provider;
    }

    public void configureRole(String roleName, Collection<String> permissions) {
        Set<String> normalized = new HashSet<>();
        for (String permission : permissions) {
            normalized.add(permission.trim().toLowerCase(Locale.ROOT));
        }
        rolePermissions.put(roleName.toLowerCase(Locale.ROOT), normalized);
    }

    public void assignPlayerRole(UUID playerUuid, String roleName) {
        playerRoles.put(playerUuid, roleName.toLowerCase(Locale.ROOT));
    }

    /**
     * R05 evaluation chain:
     * 1. LuckPerms (explicit ALLOW/DENY terminates immediately, no bypass)
     * 2. Configured EventStamp roles (if configured)
     * 3. Native OP / default fallback policy
     */
    public boolean hasPermission(UUID playerUuid, String permission, boolean isNativeOp) {
        return hasPermission(playerUuid, permission, () -> isNativeOp ||
            "eventstamp.create".equalsIgnoreCase(permission) ||
            "eventstamp.view.own".equalsIgnoreCase(permission) ||
            "eventstamp.undo.own".equalsIgnoreCase(permission));
    }

    // Bukkit already applies its own defaults. Respect explicit false there as well.
    public boolean hasPermission(UUID playerUuid, String permission, BooleanSupplier nativeCheck) {
        permission = permission.toLowerCase(Locale.ROOT);
        if (luckPermsProvider != null && playerUuid != null) {
            PermissionDecision lpDecision = luckPermsProvider.checkPermission(playerUuid, permission);
            if (lpDecision != PermissionDecision.UNSET) return lpDecision == PermissionDecision.ALLOW;
        }

        if (playerUuid != null && playerRoles.containsKey(playerUuid)) {
            Set<String> perms = rolePermissions.get(playerRoles.get(playerUuid));
            if (perms == null || perms.contains("-" + permission) ||
                perms.contains("-eventstamp.*") || perms.contains("-*")) return false;
            if (perms.contains(permission) || perms.contains("eventstamp.*") || perms.contains("*")) return true;
        }
        return nativeCheck.getAsBoolean();
    }
}
