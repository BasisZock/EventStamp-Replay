package com.eventstamp.bukkit;

import com.eventstamp.bukkit.commands.StampCommand;
import com.eventstamp.bukkit.listeners.BukkitEventListener;
import com.eventstamp.core.EventStampCore;
import com.eventstamp.core.model.EventRecord;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

/** Real commands, default configuration, capture and disk storage with a simulated Bukkit host. */
public class StampCommandTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private final EventStampBukkitPlugin plugin = mock(EventStampBukkitPlugin.class, RETURNS_DEEP_STUBS);
    private EventStampCore core;
    private StampCommand commands;
    private Player alice, bob;

    @Before public void setup() throws Exception {
        core = new EventStampCore(folder.newFolder("data").toPath());
        when(plugin.getCore()).thenReturn(core);
        when(plugin.getDataFolder()).thenReturn(folder.getRoot());
        when(plugin.getDescription().getVersion()).thenReturn("1.0.0");
        when(plugin.getServer().getName()).thenReturn("Spigot");
        when(plugin.getServer().getBukkitVersion()).thenReturn("1.8.8");
        try (InputStreamReader reader = new InputStreamReader(
                getClass().getResourceAsStream("/config.yml"), StandardCharsets.UTF_8)) {
            YamlConfiguration config = YamlConfiguration.loadConfiguration(reader);
            when(plugin.getConfig()).thenReturn(config);
            when(plugin.getCategories()).thenReturn(config.getStringList("categories"));
        }
        commands = new StampCommand(plugin);
        alice = player("Alice");
        bob = player("Bob");
    }

    private Player player(String name) {
        World world = mock(World.class);
        when(world.getName()).thenReturn("world");
        when(world.getEnvironment()).thenReturn(World.Environment.NORMAL);
        when(world.getFullTime()).thenReturn(123L);
        Player player = mock(Player.class);
        when(player.getName()).thenReturn(name);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        doReturn(plugin.getServer()).when(player).getServer();
        when(player.getLocation()).thenReturn(new Location(world, 10, 60, 20));
        for (String action : new String[]{"create", "view.own", "undo.own"}) {
            when(plugin.allowed(player, "eventstamp." + action)).thenReturn(true);
        }
        return player;
    }

    private boolean run(Player sender, String line) {
        String[] parts = line.split(" ", 2);
        Command command = mock(Command.class);
        when(command.getName()).thenReturn(parts[0]);
        String[] args = parts.length == 1 ? new String[0] : parts[1].split(" ");
        return commands.onCommand(sender, command, parts[0], args);
    }

    @Test public void listAndUndoOnlyAffectOwnedStamps() {
        assertTrue(run(alice, "stamp build First house"));
        assertTrue(run(bob, "stamp Secret base"));
        EventRecord house = core.getActiveSessionEvents().get(0);
        assertEquals("BUILD", house.getCategory());
        assertEquals("First house", house.getDescription());
        assertEquals(123L, house.getGameTicks());
        assertEquals(60, house.getPosition().getY(), 0);

        assertTrue(run(alice, "stamps"));
        assertTrue(run(alice, "stamps list --player Bob"));
        verify(alice, times(2)).sendMessage(contains("First house"));
        verify(alice, never()).sendMessage(contains("Secret base"));
        assertTrue(run(alice, "stamps undo"));
        assertEquals(1, core.getActiveSessionEvents().size());
        assertEquals("Secret base", core.getActiveSessionEvents().get(0).getDescription());
    }

    @Test public void exportCannotExpandVisibilityOrChoosePaths() throws Exception {
        assertTrue(run(alice, "stamp Mine"));
        assertTrue(run(bob, "stamp Private"));
        File exports = new File(folder.getRoot(), "exports");
        assertTrue(run(alice, "stamps export csv"));
        assertFalse(exports.exists());
        when(plugin.allowed(alice, "eventstamp.export")).thenReturn(true);
        assertTrue(run(alice, "stamps export csv all"));
        assertFalse(run(alice, "stampexport ../../outside"));
        assertFalse(exports.exists());
        assertTrue(run(alice, "stamps export csv own"));
        File[] files = exports.listFiles();
        assertNotNull(files);
        assertEquals(1, files.length);
        String csv = new String(Files.readAllBytes(files[0].toPath()), StandardCharsets.UTF_8);
        assertTrue(csv.contains("Mine"));
        assertFalse(csv.contains("Private"));
    }

    @Test public void creationDenialAlsoBlocksAutomaticStamps() {
        when(plugin.allowed(alice, "eventstamp.create")).thenReturn(false);
        assertTrue(run(alice, "stamp denied"));
        verify(alice).sendMessage(contains("eventstamp.create"));
        death(alice);
        assertTrue(core.getActiveSessionEvents().isEmpty());
    }

    @Test public void onlyAdminsCanDisableAutomaticDeaths() {
        assertTrue(run(alice, "stamps config player-death off"));
        death(alice);
        assertEquals("DEATH", core.getActiveSessionEvents().get(0).getCategory());
        when(plugin.allowed(alice, "eventstamp.admin")).thenReturn(true);
        assertTrue(run(alice, "stamps config player-death off"));
        verify(plugin).saveConfig();
        death(alice);
        assertEquals(1, core.getActiveSessionEvents().size());
    }

    private void death(Player player) {
        PlayerDeathEvent event = mock(PlayerDeathEvent.class);
        when(event.getEntity()).thenReturn(player);
        new BukkitEventListener(plugin).onPlayerDeath(event);
    }
}
