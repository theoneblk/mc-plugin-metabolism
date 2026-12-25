package dev.example.metabolism.bukkit;

import dev.example.metabolism.config.ConfigLoader;
import dev.example.metabolism.domain.MetabolismSettings;
import dev.example.worldcore.api.ConfigException;
import dev.example.worldcore.api.ConfigFile;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigWarningsTest {

    private static final Set<String> CONTAINERS = Set.of("BARREL", "CHEST", "SHULKER_BOX");

    private static YamlConfiguration shipped() {
        return YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"));
    }

    /** Reads the shipped file with one change, as the plugin does. */
    private static ConfigFile.Loaded<MetabolismSettings> load(String key, Object value) throws ConfigException {
        YamlConfiguration config = shipped();
        config.set(key, value);
        return load(config);
    }

    private static ConfigFile.Loaded<MetabolismSettings> load(YamlConfiguration config) throws ConfigException {
        return ConfigFile.parse(config.saveToString(), shipped().saveToString(), ConfigWarnings::example,
                (read, warnings) -> {
                    warnings.addAll(ConfigWarnings.check(read, CONTAINERS::contains));
                    return ConfigLoader.load(read);
                });
    }

    private static List<String> check(String key, Object value) throws ConfigException {
        return load(key, value).warnings();
    }

    private static void assertWarnsOnce(String key, Object value) throws ConfigException {
        List<String> warnings = check(key, value);
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.getFirst().startsWith(key), warnings.toString());
    }

    @Test
    void theShippedConfigHasNoWarnings() throws ConfigException {
        assertEquals(List.of(), load(shipped()).warnings());
    }

    @Test
    void misspelledOptionsAreReported() throws ConfigException {
        assertWarnsOnce("variety.repeat-penalti", 0.5);
        assertWarnsOnce("nutrition.profiles.BREAD.protien", 0.5);
        assertWarnsOnce("spoilage.materials.BREAD.half-life", 5);
    }

    @Test
    void unknownMaterialsAreRefused() {
        assertUnknown("hydration.restore-amounts.POTOIN", 5, "hydration.restore-amounts", "POTOIN");
        assertUnknown("nutrition.profiles.BRAED.protein", 0.5, "nutrition.profiles", "BRAED");
        assertUnknown("spoilage.materials.BRAED.half-life-hours", 5, "spoilage.materials", "BRAED");
        assertUnknown("spoilage.preservation.ingredient", "SALT", "spoilage.preservation.ingredient", "SALT");
        assertUnknown("spoilage.preservation.foods", List.of("BRAED"), "spoilage.preservation.foods", "BRAED");
    }

    private static void assertUnknown(String key, Object value, String path, String name) {
        List<String> errors = assertThrows(ConfigException.class, () -> load(key, value)).errors();
        assertTrue(errors.contains(path + " has an unknown material: " + name), errors.toString());
    }

    @Test
    void valuesOfTheWrongTypeAreReported() throws ConfigException {
        assertRefused("energy.max", "1,5");
        assertRefused("energy.enabled", "maybe");
        assertRefused("hydration.restore-amounts.POTION", "lots");
        assertRefused("nutrition.profiles.BREAD.protein", "lots");
    }

    private static void assertRefused(String key, Object value) {
        List<String> errors = assertThrows(ConfigException.class, () -> load(key, value)).errors();
        assertTrue(errors.getFirst().startsWith(key + " must be"), errors.toString());
    }

    @Test
    void validCustomisationsAreNotReported() throws ConfigException {
        assertEquals(List.of(), check("energy.max", 50));
        assertEquals(List.of(), check("nutrition.profiles.cooked_beef.protein", 1));
        assertEquals(List.of(), check("spoilage.materials.BREAD.negative-effect.enabled", false));
        assertEquals(List.of(), check("spoilage.defaults.half-life-hours", 8));
        assertEquals(List.of(), check("spoilage.storage-inventory-types", List.of("barrel")));
    }

    @Test
    void unknownContainersAreReported() throws ConfigException {
        assertEquals(1, check("spoilage.storage-inventory-types", List.of("BARREL", "FRIDGE")).size());
    }

    @Test
    void preservationThatCannotWorkIsReported() throws ConfigException {
        assertEquals(1, check("spoilage.preservation.foods", List.of("beef", "DRIED_KELP")).size());
    }

    @Test
    void anOlderConfigGetsTheNewFeaturesWithoutWarnings() throws ConfigException {
        YamlConfiguration old = shipped();
        old.set("spoilage.preservation", null);
        old.set("hydration.drink-from-water", null);
        old.set("respawn", null);
        old.set("spoilage.materials.COD", null);

        ConfigFile.Loaded<MetabolismSettings> loaded = load(old);
        MetabolismSettings settings = loaded.settings();

        assertTrue(settings.spoilage().preservation().enabled());
        assertEquals(19, settings.spoilage().preservation().foods().size());
        assertTrue(settings.hydration().drinking().enabled());
        assertEquals(List.of(), loaded.warnings());
    }

    @Test
    void aMissingVersionCountsAsTheFirst() throws ConfigException {
        List<String> warnings = check("config-version", null);
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.getFirst().startsWith("config-version is missing"), warnings.toString());
    }
}
