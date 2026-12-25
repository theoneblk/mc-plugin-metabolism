package dev.example.metabolism.listener;

import org.bukkit.event.EventHandler;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class FoodConsumeListenerTest {

    @Test
    void cancelledMealsAreIgnored() throws NoSuchMethodException {
        EventHandler handler = FoodConsumeListener.class
                .getMethod("onConsume", PlayerItemConsumeEvent.class)
                .getAnnotation(EventHandler.class);
        assertTrue(handler.ignoreCancelled());
    }
}
