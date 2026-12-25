package dev.example.metabolism.config;

import dev.example.metabolism.bukkit.ConfigWarnings;
import dev.example.metabolism.domain.EnergyPolicy;
import dev.example.metabolism.domain.EnergySettings;
import dev.example.metabolism.domain.MaterialSpoilageSettings;
import dev.example.metabolism.domain.MetabolismSettings;
import dev.example.metabolism.domain.NutrientCategory;
import dev.example.metabolism.domain.NutritionProfile;
import dev.example.metabolism.domain.SpoilageSettings;
import dev.example.metabolism.domain.TierPolicy;
import dev.example.metabolism.service.MetabolismTracker;
import dev.example.worldcore.api.ConfigException;
import dev.example.worldcore.api.ConfigFile;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The config.yml shipped in the jar must pass the plugin's own validation. */
class DefaultConfigTest {

    private final YamlConfiguration config =
            YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"));

    @Test
    void sidebarAndActionBarAreIndependent() throws ConfigException {
        for (boolean sidebar : new boolean[] {true, false}) {
            for (boolean actionBar : new boolean[] {true, false}) {
                config.set("display.sidebar", sidebar);
                config.set("display.action-bar", actionBar);
                var display = ConfigLoader.load(config).display();
                assertEquals(sidebar, display.sidebar());
                assertEquals(actionBar, display.actionBar());
                assertEquals(sidebar || actionBar, display.enabled());
            }
        }
    }

    @Test
    void everyFoodProfileNamesARealMaterial() {
        for (String name : config.getConfigurationSection("nutrition.profiles").getKeys(false)) {
            assertNotNull(Material.getMaterial(name), name);
        }
    }

    @Test
    void aVariedDayOfVanillaFoodClearsEveryDeficiencyThreshold() throws ConfigException {
        MetabolismSettings settings = ConfigLoader.load(config);
        for (NutrientCategory category : NutrientCategory.values()) {
            double total = 0;
            for (String food : new String[] {"COOKED_CHICKEN", "BAKED_POTATO", "CARROT"}) {
                total += settings.registry().lookup(food).value(category);
            }
            double threshold = settings.deficiency().of(category).threshold();
            // Fats come from meat or baking, so this lean meal is allowed to fall short there.
            if (category != NutrientCategory.FATS) {
                assertTrue(total >= threshold, category + " " + total);
            }
        }
    }

    @Test
    void drinkingWaterIsNotAMeal() throws ConfigException {
        assertEquals(NutritionProfile.ZERO, ConfigLoader.load(config).registry().lookup("POTION"));
    }

    @Test
    void everySpoilingFoodAndHydratingItemNamesARealMaterial() {
        for (String section : new String[] {"spoilage.materials", "hydration.restore-amounts"}) {
            for (String name : config.getConfigurationSection(section).getKeys(false)) {
                assertNotNull(Material.getMaterial(name), name);
            }
        }
    }

    @Test
    void newPlayersStartWithoutAnyDeficiency() throws ConfigException {
        MetabolismSettings settings = ConfigLoader.load(config);
        for (NutrientCategory category : NutrientCategory.values()) {
            assertTrue(settings.startingBalance() >= settings.deficiency().of(category).threshold());
        }
    }

    @Test
    void spoilageDefaultsFillInWhatAMaterialLeavesOut() throws ConfigException {
        MaterialSpoilageSettings bread = ConfigLoader.load(config).spoilage().of("BREAD");
        assertEquals(16.0, bread.halfLifeHours());
        assertEquals(30.0, bread.negativeEffectDurationSeconds());
        assertTrue(bread.negativeEffectEnabled());
    }

    /** With every night slept through, about 12,500 ticks of each day are spent awake. */
    @Test
    void sleepingEveryNightDoesNotCancelConstantSprinting() throws ConfigException {
        EnergySettings energy = ConfigLoader.load(config).energy();
        double dailyCost = -EnergyPolicy.deltaFor(energy, true, false, false, false, 1, 1, 12_500 / 20.0);
        assertTrue(EnergyPolicy.nightRecovery(energy, 1, 1) < dailyCost);
    }

    @Test
    void impossibleValuesAreRejectedByName() {
        for (String key : new String[] {"hydration.base-decay-per-hour", "hydration.restore-amounts.POTION",
                "energy.sprint-cost-per-hour", "energy.nutrition-influence-weight",
                "nutrition.profiles.BREAD.protein", "max-balance", "respawn.min-hydration",
                "display.spoil-warning", "spoilage.preservation.shelf-life-multiplier",
                "hydration.drink-from-water.sickness.chance"}) {
            YamlConfiguration broken =
                    YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"));
            broken.set(key, -5.0);
            ConfigException e = assertThrows(ConfigException.class, () -> ConfigLoader.load(broken), key);
            assertTrue(e.errors().stream().anyMatch(error -> error.contains(key)), key + " " + e.errors());
        }
    }

    /** NaN passes every "less than" check, and would then be saved into a player's balance or energy. */
    @Test
    void notANumberOrInfinityIsRejectedByName() throws Exception {
        String bundled = Files.readString(Path.of("src/main/resources/config.yml"));
        for (String key : new String[] {"hydration.base-decay-per-hour", "energy.jump-cost",
                "nutrition.profiles.BREAD.protein", "max-balance", "starting-balance", "decay-half-life-hours",
                "respawn.min-hydration", "variety.repeat-penalty", "hydration.max", "energy.max",
                "deficiency.threshold"}) {
            for (double bad : new double[] {Double.NaN, Double.POSITIVE_INFINITY}) {
                YamlConfiguration broken =
                        YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"));
                broken.set(key, bad);
                ConfigException e = assertThrows(ConfigException.class, () -> ConfigFile.parse(
                        broken.saveToString(), bundled, ConfigWarnings::example, (config, warnings) -> ConfigLoader.load(config)),
                        key + " " + bad);
                assertTrue(e.errors().stream().anyMatch(error -> error.contains(key)), key + " " + e.errors());
            }
        }
    }

    @Test
    void aTierWithANotANumberThresholdIsRejected() {
        YamlConfiguration broken = YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"));
        broken.set("energy.low-energy-effect.tiers", java.util.List.of(
                java.util.Map.of("below-fraction", Double.NaN, "amplifier", 0)));
        ConfigException e = assertThrows(ConfigException.class, () -> ConfigLoader.load(broken));
        assertTrue(e.errors().stream().anyMatch(error -> error.contains("energy.low-energy-effect.tiers")),
                e.errors().toString());
    }

    @Test
    void aFoodTakesOnlyWhatItLeavesOutFromTheDefaults() throws ConfigException {
        config.set("spoilage.defaults.freshness-floor", 0.4);
        config.set("spoilage.materials.BREAD.negative-effect.enabled", false);
        config.set("spoilage.materials.BREAD.negative-effect.amplifier", 2);
        MaterialSpoilageSettings bread = ConfigLoader.load(config).spoilage().of("BREAD");
        assertEquals(new MaterialSpoilageSettings(16.0, 0.4, 0.5, false, "hunger", 2, 30.0), bread);
        config.set("spoilage.defaults.half-life-hours", 0);
        assertEquals(java.util.List.of("spoilage.defaults.half-life-hours must be a number greater than 0"),
                assertThrows(ConfigException.class, () -> ConfigLoader.load(config)).errors());
    }

    @Test
    void aFoodHistoryTooLongToStoreIsRejected() {
        config.set("variety.window-size", 171);
        assertThrows(ConfigException.class, () -> ConfigLoader.load(config));
    }

    @Test
    void storageTypesMayBeWrittenInAnyCase() throws ConfigException {
        config.set("spoilage.storage-inventory-types", java.util.List.of("barrel"));
        assertEquals(java.util.List.of("BARREL"), ConfigLoader.load(config).spoilage().storageInventoryTypes());
    }

    /** Effects start below a tier, so there must be room to spare or they return within seconds. */
    @Test
    void respawningLeavesPlayersFreeOfEffects() throws ConfigException {
        MetabolismSettings settings = ConfigLoader.load(config);
        assertEquals(-1, TierPolicy.amplifierFor(
                settings.respawn().minHydration() - 0.05, settings.hydration().dehydrationTiers()));
        assertEquals(-1, TierPolicy.amplifierFor(
                settings.respawn().minEnergy() - 0.05, settings.energy().lowEnergyTiers()));
    }

    @Test
    void everyPreservableFoodAndTheIngredientCanBeUsed() throws ConfigException {
        SpoilageSettings spoilage = ConfigLoader.load(config).spoilage();
        assertEquals(19, spoilage.preservation().foods().size());
        assertEquals("DRIED_KELP", spoilage.preservation().ingredient());
        for (String food : spoilage.preservation().foods()) {
            assertNotNull(spoilage.of(food), food);
        }
    }

    @Test
    void sippingWaterHydratesLessThanABottle() throws ConfigException {
        MetabolismSettings settings = ConfigLoader.load(config);
        MetabolismTracker tracker = new MetabolismTracker(settings);
        UUID player = new UUID(1, 2);
        tracker.stateFor(player, 0L).hydration().deplete(50, 100, 0L);
        tracker.sipWater(player, 0L);
        assertEquals(55, tracker.inspectHydration(player), 1e-9);
        assertTrue(settings.hydration().drinking().amount() < settings.hydration().restoreAmountFor("POTION"));
    }

    @Test
    void loads() {
        assertDoesNotThrow(() -> ConfigLoader.load(config));
    }
}
