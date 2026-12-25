package dev.example.metabolism.bukkit;

import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TimedEffectsTest {

    @Test
    void noEffectDueLeavesOtherSourcesEffectsAlone() {
        List<String> calls = new ArrayList<>();
        Player player = (Player) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {Player.class}, (proxy, method, args) -> {
                    calls.add(method.getName());
                    return null;
                });

        TimedEffects.renew(player, null, -1, 10.0);

        assertEquals(List.of(), calls);
    }
}
