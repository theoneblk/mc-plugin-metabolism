package dev.example.metabolism.worldcore;

import org.bukkit.World;
import org.bukkit.block.Block;

import java.lang.reflect.Proxy;

/** A block whose temperature is fixed, because MockBukkit does not implement Block#getTemperature. */
final class StubBlock {

    static final double BLOCK_TEMPERATURE = 0.42;

    private StubBlock() {
    }

    static Block at(World world, int x, int y, int z) {
        return (Block) Proxy.newProxyInstance(Block.class.getClassLoader(), new Class<?>[] {Block.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getTemperature" -> BLOCK_TEMPERATURE;
                    case "getWorld" -> world;
                    case "getX" -> x;
                    case "getY" -> y;
                    case "getZ" -> z;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }
}
