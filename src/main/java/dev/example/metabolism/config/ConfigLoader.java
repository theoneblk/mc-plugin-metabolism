package dev.example.metabolism.config;

import dev.example.metabolism.domain.CategoryDeficiencySettings;
import dev.example.metabolism.domain.DeficiencySettings;
import dev.example.metabolism.domain.DisplaySettings;
import dev.example.metabolism.domain.EffectTier;
import dev.example.metabolism.domain.EnergySettings;
import dev.example.metabolism.domain.HydrationSettings;
import dev.example.metabolism.domain.MaterialSpoilageSettings;
import dev.example.metabolism.domain.MetabolismSettings;
import dev.example.metabolism.domain.NutrientCategory;
import dev.example.metabolism.domain.NutritionProfile;
import dev.example.metabolism.domain.NutritionRegistry;
import dev.example.metabolism.domain.PreservationSettings;
import dev.example.metabolism.domain.RegenerationSettings;
import dev.example.metabolism.domain.RespawnSettings;
import dev.example.metabolism.domain.SpoilageSettings;
import dev.example.metabolism.domain.VarietySettings;
import dev.example.metabolism.domain.WaterDrinkSettings;
import dev.example.worldcore.api.ConfigException;
import dev.example.worldcore.api.ConfigReader;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** Reads and validates config.yml. Every problem is reported with the key that caused it. */
public final class ConfigLoader {

    /**
     * The history is stored in 4000 characters, and one that does not fit would fail the save for
     * everyone. The longest vanilla food name takes 23 with its separator.
     */
    static final int MAX_WINDOW_SIZE = 170;

    private ConfigLoader() {
    }

    public static MetabolismSettings load(ConfigurationSection root) throws ConfigException {
        ConfigReader in = new ConfigReader();
        double decayHalfLifeHours = in.aboveZero(root, "decay-half-life-hours", 1.5);
        double startingBalance = in.atLeastZero(root, "starting-balance", 0.6);
        double maxBalance = in.number(root, "max-balance", 1.2);
        if (startingBalance > maxBalance) {
            in.error("starting-balance", "must not exceed max-balance");
        }

        NutritionRegistry registry = readRegistry(root, in);
        VarietySettings variety = readVariety(root.getConfigurationSection("variety"), in);
        DeficiencySettings deficiency = readDeficiency(root.getConfigurationSection("deficiency"), in);
        HydrationSettings hydration = readHydration(root.getConfigurationSection("hydration"), in);
        EnergySettings energy = readEnergy(root.getConfigurationSection("energy"), in);
        RegenerationSettings regeneration =
                readRegeneration(root.getConfigurationSection("regeneration"), in);
        SpoilageSettings spoilage = readSpoilage(root.getConfigurationSection("spoilage"), in);
        DisplaySettings display = readDisplay(root.getConfigurationSection("display"), in);
        RespawnSettings respawn = new RespawnSettings(
                in.chance(root, "respawn.min-hydration", 0.6), in.chance(root, "respawn.min-energy", 0.5));

        if (deficiency.categories().values().stream().anyMatch(settings -> settings.bonusFull() > maxBalance)) {
            in.error("deficiency.bonus-full", "must not exceed max-balance");
        }

        if (!in.errors().isEmpty()) {
            throw new ConfigException(in.errors());
        }
        return new MetabolismSettings(registry, decayHalfLifeHours, startingBalance, maxBalance, variety, deficiency,
                hydration, energy, regeneration, spoilage, display, respawn);
    }

    private static DisplaySettings readDisplay(ConfigurationSection section, ConfigReader in) {
        if (section == null) {
            return new DisplaySettings(true, 0.25, false);
        }
        double spoilWarning = in.chance(section, "spoil-warning", 0.25);
        boolean actionBar = section.getBoolean("action-bar", section.getBoolean("enabled", true));
        return new DisplaySettings(actionBar, spoilWarning, section.getBoolean("sidebar", false));
    }

    private static NutritionRegistry readRegistry(ConfigurationSection root, ConfigReader in) {
        NutritionProfile defaultProfile = readProfile(
                root.getConfigurationSection("nutrition.default-profile"),
                "nutrition.default-profile", in);

        Map<String, NutritionProfile> profiles = new HashMap<>();
        ConfigurationSection profilesSection = root.getConfigurationSection("nutrition.profiles");
        if (profilesSection != null) {
            for (String material : profilesSection.getKeys(false)) {
                NutritionProfile profile = readProfile(
                        profilesSection.getConfigurationSection(material),
                        "nutrition.profiles." + material, in);
                Material known = in.material("nutrition.profiles", material);
                if (profile != null && known != null) {
                    profiles.put(known.name(), profile);
                }
            }
        }
        return new NutritionRegistry(profiles, defaultProfile == null ? NutritionProfile.ZERO : defaultProfile);
    }

    private static NutritionProfile readProfile(ConfigurationSection section, String path,
            ConfigReader in) {
        if (section == null) {
            in.error(path, "is missing");
            return null;
        }
        return new NutritionProfile(
                in.atLeastZero(section, "protein", 0),
                in.atLeastZero(section, "carbohydrates", 0),
                in.atLeastZero(section, "fats", 0),
                in.atLeastZero(section, "vitamins", 0),
                in.atLeastZero(section, "minerals", 0));
    }

    private static VarietySettings readVariety(ConfigurationSection section, ConfigReader in) {
        if (section == null) {
            in.error("variety", "is missing");
            return new VarietySettings(0, 1.0, 1.0, 1.0);
        }
        return new VarietySettings(in.integer(section, "window-size", 8, 0, MAX_WINDOW_SIZE),
                in.chance(section, "repeat-penalty", 0.6),
                in.chance(section, "hunger-repeat-penalty", 0.9),
                in.chance(section, "min-hunger-multiplier", 0.5));
    }

    private static DeficiencySettings readDeficiency(ConfigurationSection section, ConfigReader in) {
        if (section == null) {
            in.error("deficiency", "is missing");
            return new DeficiencySettings(Map.of());
        }
        double threshold = in.number(section, "threshold", 0.2);
        double onsetSeconds = in.aboveZero(section, "onset-seconds", 600);
        double recoverySeconds = in.aboveZero(section, "recovery-seconds", 300);
        double bonusThreshold = in.number(section, "bonus-threshold", 0.6);
        double bonusFull = in.number(section, "bonus-full", 1.0);
        if (bonusThreshold < threshold || bonusFull <= bonusThreshold) {
            in.error("deficiency", "needs threshold <= bonus-threshold < bonus-full");
        }

        Map<NutrientCategory, CategoryDeficiencySettings> categories =
                DeficiencySettings.emptyCategories();
        ConfigurationSection categoriesSection = section.getConfigurationSection("categories");
        for (NutrientCategory category : NutrientCategory.values()) {
            String path = "deficiency.categories." + category;
            ConfigurationSection categorySection =
                    categoriesSection == null ? null : categoriesSection.getConfigurationSection(category.name());
            if (categorySection == null) {
                in.error(path, "is missing");
                continue;
            }
            boolean enabled = categorySection.getBoolean("enabled", true);
            String attributeKey = categorySection.getString("attribute", defaultAttribute(category));
            double maxPenalty = in.number(categorySection, "max-penalty", 0.15);
            double maxBonus = in.atLeastZero(categorySection, "max-bonus", 0.1);
            if (maxPenalty < 0 || maxPenalty >= 1) {
                in.error(path + ".max-penalty", "must be at least 0 and less than 1");
            }
            categories.put(category, new CategoryDeficiencySettings(
                    enabled, threshold, onsetSeconds, recoverySeconds, attributeKey, maxPenalty,
                    bonusThreshold, bonusFull, maxBonus));
        }
        return new DeficiencySettings(categories);
    }

    private static String defaultAttribute(NutrientCategory category) {
        return switch (category) {
            case PROTEIN -> "attack_damage";
            case CARBOHYDRATES -> "movement_speed";
            case FATS -> "max_health";
            case VITAMINS -> "attack_speed";
            case MINERALS -> "block_break_speed";
        };
    }

    private static HydrationSettings readHydration(ConfigurationSection section, ConfigReader in) {
        if (section == null) {
            in.error("hydration", "is missing");
            return new HydrationSettings(false, 100, 0, 1, 1, 10, 0, Map.of(), false, "slowness", List.of(),
                    WaterDrinkSettings.NONE);
        }
        boolean enabled = section.getBoolean("enabled", true);
        double max = in.aboveZero(section, "max", 100.0);
        double baseDecayPerHour = in.atLeastZero(section, "base-decay-per-hour", 25.0);
        double sprintMultiplier = in.atLeastZero(section, "sprint-multiplier", 2.0);
        double combatMultiplier = in.atLeastZero(section, "combat-multiplier", 1.5);
        double combatWindowSeconds = in.atLeastZero(section, "combat-window-seconds", 10.0);
        double biomeSensitivity = in.atLeastZero(section, "biome-sensitivity", 0.5);
        Map<String, Double> restoreAmounts = new HashMap<>();
        ConfigurationSection restoreSection = section.getConfigurationSection("restore-amounts");
        if (restoreSection != null) {
            for (String material : restoreSection.getKeys(false)) {
                double amount = in.atLeastZero(restoreSection, material, 0);
                Material known = in.material("hydration.restore-amounts", material);
                if (known != null) {
                    restoreAmounts.put(known.name(), amount);
                }
            }
        }

        ConfigurationSection dehydrationSection = section.getConfigurationSection("dehydration-effect");
        boolean dehydrationEnabled = dehydrationSection != null && dehydrationSection.getBoolean("enabled", true);
        String dehydrationEffectKey =
                dehydrationSection == null ? "slowness" : dehydrationSection.getString("effect", "slowness");
        List<EffectTier> dehydrationTiers =
                readTiers(dehydrationSection, "hydration.dehydration-effect.tiers", in);

        return new HydrationSettings(enabled, max, baseDecayPerHour,
                sprintMultiplier, combatMultiplier, combatWindowSeconds, biomeSensitivity, restoreAmounts,
                dehydrationEnabled, dehydrationEffectKey, dehydrationTiers,
                readWaterDrinking(section.getConfigurationSection("drink-from-water"), in));
    }

    private static WaterDrinkSettings readWaterDrinking(ConfigurationSection section, ConfigReader in) {
        if (section == null) {
            return WaterDrinkSettings.NONE;
        }
        double amount = in.atLeastZero(section, "amount", 5.0);
        double cooldownSeconds = in.atLeastZero(section, "cooldown-seconds", 1.0);
        double sicknessChance = in.chance(section, "sickness.chance", 0.05);
        int amplifier = in.integer(section, "sickness.amplifier", 0, 0);
        double durationSeconds = in.atLeastZero(section, "sickness.duration-seconds", 20.0);
        return new WaterDrinkSettings(section.getBoolean("enabled", true), amount, cooldownSeconds,
                sicknessChance, section.getString("sickness.effect", "hunger"), amplifier, durationSeconds);
    }

    private static EnergySettings readEnergy(ConfigurationSection section, ConfigReader in) {
        if (section == null) {
            in.error("energy", "is missing");
            return new EnergySettings(false, 100, 0, 0, 10, 0, 10, 0, 0, 0, 0, 0, false, "weakness", List.of());
        }
        boolean enabled = section.getBoolean("enabled", true);
        double max = in.aboveZero(section, "max", 100.0);
        double sprintCostPerHour = in.atLeastZero(section, "sprint-cost-per-hour", 120.0);
        double combatCostPerHour = in.atLeastZero(section, "combat-cost-per-hour", 90.0);
        double combatWindowSeconds = in.atLeastZero(section, "combat-window-seconds", 10.0);
        double miningCostPerHour = in.atLeastZero(section, "mining-cost-per-hour", 90.0);
        double miningWindowSeconds = in.atLeastZero(section, "mining-window-seconds", 10.0);
        double jumpCost = in.atLeastZero(section, "jump-cost", 0.01);
        double baseRecoveryPerHour = in.atLeastZero(section, "base-recovery-per-hour", 60.0);
        double nightRecoveryFraction = in.chance(section, "night-recovery-fraction", 0.15);
        double nutritionInfluenceWeight = in.chance(section, "nutrition-influence-weight", 0.5);
        double hydrationInfluenceWeight = in.chance(section, "hydration-influence-weight", 0.5);
        ConfigurationSection lowEnergySection = section.getConfigurationSection("low-energy-effect");
        boolean lowEnergyEnabled = lowEnergySection != null && lowEnergySection.getBoolean("enabled", true);
        String lowEnergyEffectKey =
                lowEnergySection == null ? "weakness" : lowEnergySection.getString("effect", "weakness");
        List<EffectTier> lowEnergyTiers =
                readTiers(lowEnergySection, "energy.low-energy-effect.tiers", in);

        return new EnergySettings(enabled, max, sprintCostPerHour,
                combatCostPerHour, combatWindowSeconds, miningCostPerHour, miningWindowSeconds, jumpCost,
                baseRecoveryPerHour,
                nightRecoveryFraction, nutritionInfluenceWeight, hydrationInfluenceWeight, lowEnergyEnabled,
                lowEnergyEffectKey, lowEnergyTiers);
    }

    private static List<EffectTier> readTiers(ConfigurationSection section, String path, ConfigReader in) {
        List<EffectTier> tiers = new ArrayList<>();
        if (section == null) {
            return tiers;
        }
        List<Map<?, ?>> rawTiers = section.getMapList("tiers");
        for (Map<?, ?> raw : rawTiers) {
            Object below = raw.get("below-fraction");
            Object amplifier = raw.get("amplifier");
            if (!(below instanceof Number) || !(amplifier instanceof Number)) {
                in.error(path, "each tier needs below-fraction and amplifier");
                continue;
            }
            EffectTier tier = new EffectTier(((Number) below).doubleValue(), ((Number) amplifier).intValue());
            if (!(tier.belowFraction() >= 0 && tier.belowFraction() <= 1) || tier.amplifier() < 0) {
                in.error(path, "below-fraction must be between 0 and 1, and amplifier at least 0");
            }
            tiers.add(tier);
        }
        return tiers;
    }

    private static RegenerationSettings readRegeneration(ConfigurationSection section, ConfigReader in) {
        if (section == null) {
            in.error("regeneration", "is missing");
            return new RegenerationSettings(false, 1, 1, 0);
        }
        boolean enabled = section.getBoolean("enabled", true);
        double minMultiplier = in.atLeastZero(section, "min-multiplier", 0.5);
        double maxMultiplier = in.number(section, "max-multiplier", 1.5);
        double hydrationWeight = in.chance(section, "hydration-weight", 0.3);
        if (minMultiplier > maxMultiplier) {
            in.error("regeneration.min-multiplier", "must not exceed max-multiplier");
        }

        return new RegenerationSettings(enabled, minMultiplier, maxMultiplier, hydrationWeight);
    }

    private static SpoilageSettings readSpoilage(ConfigurationSection section, ConfigReader in) {
        if (section == null) {
            in.error("spoilage", "is missing");
            return new SpoilageSettings(false, Map.of(), List.of(), true, PreservationSettings.NONE);
        }
        boolean enabled = section.getBoolean("enabled", true);

        // Any key a material leaves out is taken from here.
        MaterialSpoilageSettings defaults = readFood(in, section, "defaults.",
                new MaterialSpoilageSettings(12.0, 0.5, 0.5, false, "hunger", 0, 30.0));
        Map<String, MaterialSpoilageSettings> materials = new HashMap<>();
        ConfigurationSection materialsSection = section.getConfigurationSection("materials");
        if (materialsSection != null) {
            for (String material : materialsSection.getKeys(false)) {
                if (materialsSection.getConfigurationSection(material) == null) {
                    in.error("spoilage.materials." + material, "must be a section");
                    continue;
                }
                MaterialSpoilageSettings food = readFood(in, materialsSection, material + ".", defaults);
                Material known = in.material("spoilage.materials", material);
                if (known != null) {
                    materials.put(known.name(), food);
                }
            }
        }

        List<String> storageInventoryTypes = section.getStringList("storage-inventory-types").stream()
                .map(type -> type.toUpperCase(Locale.ROOT)).toList();
        return new SpoilageSettings(enabled, materials, storageInventoryTypes,
                section.getBoolean("cold-storage-needs-ice", true),
                readPreservation(section.getConfigurationSection("preservation"), in));
    }

    private static MaterialSpoilageSettings readFood(ConfigReader in, ConfigurationSection section, String prefix,
            MaterialSpoilageSettings fallback) {
        return new MaterialSpoilageSettings(
                in.aboveZero(section, prefix + "half-life-hours", fallback.halfLifeHours()),
                in.chance(section, prefix + "freshness-floor", fallback.freshnessFloor()),
                in.chance(section, prefix + "spoiled-nutrition-multiplier", fallback.spoiledNutritionMultiplier()),
                in.bool(section, prefix + "negative-effect.enabled", fallback.negativeEffectEnabled()),
                section.getString(prefix + "negative-effect.effect", fallback.negativeEffectKey()),
                in.integer(section, prefix + "negative-effect.amplifier", fallback.negativeEffectAmplifier(), 0),
                in.atLeastZero(section, prefix + "negative-effect.duration-seconds",
                        fallback.negativeEffectDurationSeconds()));
    }

    private static PreservationSettings readPreservation(ConfigurationSection section, ConfigReader in) {
        if (section == null) {
            return PreservationSettings.NONE;
        }
        double shelfLifeMultiplier = in.number(section, "shelf-life-multiplier", 3.0);
        double nutritionMultiplier = in.chance(section, "nutrition-multiplier", 0.8);
        if (shelfLifeMultiplier < 1) {
            in.error("spoilage.preservation.shelf-life-multiplier", "must be at least 1");
        }
        Material ingredient = in.material("spoilage.preservation.ingredient",
                section.getString("ingredient", "DRIED_KELP"));
        List<String> foods = section.getStringList("foods").stream()
                .map(food -> in.material("spoilage.preservation.foods", food))
                .filter(Objects::nonNull).map(Material::name).toList();
        return new PreservationSettings(section.getBoolean("enabled", true),
                ingredient == null ? "DRIED_KELP" : ingredient.name(), foods,
                shelfLifeMultiplier, nutritionMultiplier);
    }
}
