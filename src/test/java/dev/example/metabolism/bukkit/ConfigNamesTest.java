package dev.example.metabolism.bukkit;

import dev.example.metabolism.config.ConfigLoader;
import dev.example.metabolism.domain.MetabolismSettings;
import dev.example.worldcore.api.ConfigException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ConfigNamesTest {

    private static final Set<String> EFFECTS = Set.of("slowness", "weakness", "hunger");
    private static final Set<String> ATTRIBUTES = Set.of("attack_damage", "movement_speed", "max_health",
            "attack_speed", "block_break_speed");

    private static List<String> check(String key, String value) throws ConfigException {
        YamlConfiguration config =
                YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"));
        if (key != null) {
            config.set(key, value);
        }
        MetabolismSettings settings = ConfigLoader.load(config);
        return ConfigNames.check(settings, EFFECTS::contains, ATTRIBUTES::contains);
    }

    @Test
    void theDefaultConfigIsAccepted() throws ConfigException {
        assertEquals(List.of(), check(null, null));
    }

    @Test
    void misspelledNamesAreReportedOnce() throws ConfigException {
        assertEquals(1, check("deficiency.categories.PROTEIN.attribute", "atack_damage").size());
        assertEquals(1, check("energy.low-energy-effect.effect", "weekness").size());
        assertEquals(1, check("hydration.drink-from-water.sickness.effect", "hungry").size());
    }

    @Test
    void namesThatCannotBeKeysAreUnknownRatherThanAnError() {
        assertNull(ConfigNames.vanillaKey("attack damage!"));
    }
}
