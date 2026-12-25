package dev.example.metabolism.worldcore;

import dev.example.worldcore.api.ApiVersion;
import dev.example.worldcore.api.Key;
import dev.example.worldcore.api.WorldCore;
import dev.example.worldcore.testing.FakeWorldCore;
import net.kyori.adventure.text.Component;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.ServicePriority;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.logging.Handler;
import java.util.logging.LogRecord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldLinkTest {

    private static final Key TEMPERATURE = new Key("seasoncycle", "temperature");
    private static final Key HUD = new Key("metabolism", "hud");

    private ServerMock server;
    private WorldMock world;
    private PlayerMock player;
    private FakeWorldCore core;
    private Plugin seasonCycle;
    private Plugin metabolism;
    private WorldLink link;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        world = server.addSimpleWorld("world");
        player = server.addPlayer();
        metabolism = MockBukkit.createMockPlugin("Metabolism");
        seasonCycle = MockBukkit.createMockPlugin("SeasonCycle");
        core = WorldCoreServices.register(server);
        link = WorldLink.connect(metabolism);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private void seasonTemperature(double value) {
        core.claim(seasonCycle)
                .registerQuery(TEMPERATURE, (w, x, y, z) -> OptionalDouble.of(value));
    }

    @Test
    void refusesWhenWorldCoreIsNotRunning() {
        server.getServicesManager().unregister(WorldCore.class, core);
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> WorldLink.connect(metabolism));
        assertEquals("WorldCore is not running; see its startup error above.", e.getMessage());
    }

    @Test
    void refusesAnIncompatibleWorldCore() {
        server.getServicesManager().unregister(WorldCore.class, core);
        WorldCore old = (WorldCore) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {WorldCore.class}, (proxy, method, args) -> {
                    if (method.getName().equals("apiVersion")) {
                        return "0.1.0";
                    }
                    throw new IllegalStateException("not expected: " + method.getName());
                });
        server.getServicesManager().register(WorldCore.class, old, metabolism, ServicePriority.Normal);
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> WorldLink.connect(metabolism));
        assertTrue(e.getMessage().startsWith("WorldCore API 0.1.0 is not compatible with the "), e.getMessage());
    }

    @Test
    void aRegisteredSeasonalValueIsUsed() {
        seasonTemperature(0.05);
        assertEquals(0.05, link.temperature(StubBlock.at(world, 0, 64, 0)), 1e-9);
    }

    @Test
    void anEmptyQueryGivesTheBlockTemperature() {
        core.claim(seasonCycle)
                .registerQuery(TEMPERATURE, (w, x, y, z) -> OptionalDouble.empty());
        assertEquals(StubBlock.BLOCK_TEMPERATURE, link.temperature(StubBlock.at(world, 0, 64, 0)), 0.0);
    }

    @Test
    void noRegisteredQueryGivesTheBlockTemperature() {
        assertEquals(StubBlock.BLOCK_TEMPERATURE, link.temperature(StubBlock.at(world, 0, 64, 0)), 0.0);
    }

    @Test
    void anUnloadedChunkGivesTheBlockTemperature() {
        seasonTemperature(0.05);
        core.setChunksLoaded(false);
        assertEquals(StubBlock.BLOCK_TEMPERATURE, link.temperature(StubBlock.at(world, 0, 64, 0)), 0.0);
    }

    @Test
    void theHudIsALineThatIsSetReplacedAndCleared() {
        link.showHud(player, Component.text("Water 50%"));
        link.updateSidebar(player.getUniqueId(), List.of(Component.text("Water 50%")));
        assertEquals(List.of(Component.text("Water 50%")),
                core.sidebar().section(HUD, player.getUniqueId()).orElseThrow().lines());
        assertEquals(Component.text("Water 50%"), core.actionBar().line(HUD, player.getUniqueId()).orElseThrow());
        link.showHud(player, Component.text("Water 40%"));
        assertEquals(Component.text("Water 40%"), core.actionBar().line(HUD, player.getUniqueId()).orElseThrow());
        link.clearHud(player);
        assertFalse(core.actionBar().line(HUD, player.getUniqueId()).isPresent());
        assertFalse(core.sidebar().section(HUD, player.getUniqueId()).isPresent());
    }

    @Test
    void endingTheHudClearsTheLine() {
        link.showHud(player, Component.text("Water 50%"));
        link.updateSidebar(player.getUniqueId(), List.of(Component.text("Water 50%")));
        assertEquals(List.of(Component.text("Water 50%")),
                core.sidebar().section(HUD, player.getUniqueId()).orElseThrow().lines());
        link.clearHud(player);
        assertTrue(core.actionBar().line(HUD, player.getUniqueId()).isEmpty());
    }

    @Test
    void failuresOfWorldCoreAreLoggedOncePerKindAndNeverEscape() {
        List<LogRecord> logged = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord entry) {
                logged.add(entry);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        WorldCore broken = (WorldCore) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {WorldCore.class}, (proxy, method, args) -> {
                    if (method.getName().equals("apiVersion")) {
                        return ApiVersion.CURRENT;
                    }
                    throw new IllegalStateException("broken");
                });
        Plugin metabolism = MockBukkit.createMockPlugin("MetabolismWithBrokenWorldCore");
        metabolism.getLogger().addHandler(handler);
        server.getServicesManager().register(WorldCore.class, broken, metabolism, ServicePriority.Highest);
        WorldLink brokenLink = WorldLink.connect(metabolism);

        for (int attempt = 0; attempt < 3; attempt++) {
            assertEquals(StubBlock.BLOCK_TEMPERATURE,
                    brokenLink.temperature(StubBlock.at(world, 0, 64, 0)), 0.0);
            brokenLink.showHud(player, Component.text("Water 50%"));
            brokenLink.clearHud(player);
            brokenLink.clearHud(player);
        }
        // Clearing the HUD also updates the sidebar, a separate failure from clearing the action bar.
        assertEquals(4, logged.size());
        assertEquals(4, logged.stream().map(LogRecord::getMessage).distinct().count());
    }
}
