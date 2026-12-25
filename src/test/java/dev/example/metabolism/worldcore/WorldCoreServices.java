package dev.example.metabolism.worldcore;

import dev.example.worldcore.api.WorldCore;
import dev.example.worldcore.testing.FakeWorldCore;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.ServicePriority;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

/**
 * Installs WorldCore on a simulated server: MockBukkit does not enforce {@code depend}, so a test
 * that loads Metabolism must first register the WorldCore service the way WorldCore would.
 */
public final class WorldCoreServices {

    private WorldCoreServices() {
    }

    /** Registers a fake WorldCore service from a plugin named WorldCore, and returns it. */
    public static FakeWorldCore register(ServerMock server) {
        Plugin worldCore = MockBukkit.createMockPlugin("WorldCore");
        FakeWorldCore core = new FakeWorldCore();
        server.getServicesManager().register(WorldCore.class, core, worldCore, ServicePriority.Normal);
        return core;
    }
}
