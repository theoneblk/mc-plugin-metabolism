package dev.example.metabolism.listener;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CakeListenerTest {

    @Test
    void plainAndCandleCakesAreCake() {
        assertTrue(CakeListener.isCake(Material.CAKE));
        assertTrue(CakeListener.isCake(Material.CANDLE_CAKE));
        assertTrue(CakeListener.isCake(Material.RED_CANDLE_CAKE));
        assertFalse(CakeListener.isCake(Material.RED_CANDLE));
    }
}
