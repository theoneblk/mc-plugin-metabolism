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
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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
        List<String> errors = new ArrayList<>();
        // NaN fails every "less than" check below, so it must be refused here, before any of them run.
        for (Map.Entry<String, Object> entry : root.getValues(true).entrySet()) {
            if (entry.getValue() instanceof Double number && !Double.isFinite(number)) {
                errors.add(entry.getKey() + " must be a finite number, not NaN or infinity");
            }
        }

        double decayHalfLifeHours = root.getDouble("decay-half-life-hours", 1.5);
        if (decayHalfLifeHours <= 0) {
            errors.add("decay-half-life-hours must be greater than 0");
        }

        double startingBalance = root.getDouble("starting-balance", 0.6);
        double maxBalance = root.getDouble("max-balance", 1.2);
        if (startingBalance < 0 || startingBalance > maxBalance) {
            errors.add("starting-balance must be between 0 and max-balance");
        }

        NutritionRegistry registry = readRegistry(root, errors);
        VarietySettings variety = readVariety(root.getConfigurationSection("variety"), errors);
        DeficiencySettings deficiency = readDeficiency(root.getConfigurationSection("deficiency"), errors);
        HydrationSettings hydration = readHydration(root.getConfigurationSection("hydration"), errors);
        EnergySettings energy = readEnergy(root.getConfigurationSection("energy"), errors);
        RegenerationSettings regeneration =
                readRegeneration(root.getConfigurationSection("regeneration"), errors);
        SpoilageSettings spoilage = readSpoilage(root.getConfigurationSection("spoilage"), errors);
        DisplaySettings display = readDisplay(root.getConfigurationSection("display"), errors);
        RespawnSettings respawn = new RespawnSettings(
                root.getDouble("respawn.min-hydration", 0.6), root.getDouble("respawn.min-energy", 0.5));
        requireFraction(respawn.minHydration(), "respawn.min-hydration", errors);
        requireFraction(respawn.minEnergy(), "respawn.min-energy", errors);

        deficiency.categories().forEach((category, settings) -> {
            if (settings.bonusFull() > maxBalance) {
                errors.add("deficiency.categories." + category + ".bonus-full must not exceed max-balance");
            }
        });

        if (!errors.isEmpty()) {
            throw new ConfigException(errors);
        }
        return new MetabolismSettings(registry, decayHalfLifeHours, startingBalance, maxBalance, variety, deficiency,
                hydration, energy, regeneration, spoilage, display, respawn);
    }

    private static DisplaySettings readDisplay(ConfigurationSection section, List<String> errors) {
        if (section == null) {
            return new DisplaySettings(true, 2.0, 0.25, false);
        }
        double updateSeconds = section.getDouble("update-seconds", 2.0);
        if (updateSeconds <= 0) {
            errors.add("display.update-seconds must be greater than 0");
        }
        double spoilWarning = section.getDouble("spoil-warning", 0.25);
        requireFraction(spoilWarning, "display.spoil-warning", errors);
        boolean actionBar = section.getBoolean("action-bar", section.getBoolean("enabled", true));
        return new DisplaySettings(actionBar, updateSeconds, spoilWarning, section.getBoolean("sidebar", false));
    }

    private static void requireNotNegative(ConfigurationSection section, List<String> errors, String... keys) {
        for (String key : keys) {
            if (section.getDouble(key) < 0) {
                errors.add(section.getCurrentPath() + "." + key + " must be at least 0");
            }
        }
    }

    private static void requireFraction(double value, String path, List<String> errors) {
        if (value < 0 || value > 1) {
            errors.add(path + " must be between 0 and 1");
        }
    }

    private static NutritionRegistry readRegistry(ConfigurationSection root, List<String> errors) {
        NutritionProfile defaultProfile = readProfile(
                root.getConfigurationSection("nutrition.default-profile"),
                "nutrition.default-profile", errors);

        Map<String, NutritionProfile> profiles = new HashMap<>();
        ConfigurationSection profilesSection = root.getConfigurationSection("nutrition.profiles");
        if (profilesSection != null) {
            for (String material : profilesSection.getKeys(false)) {
                NutritionProfile profile = readProfile(
                        profilesSection.getConfigurationSection(material),
                        "nutrition.profiles." + material, errors);
                if (profile != null) {
                    profiles.put(material.toUpperCase(Locale.ROOT), profile);
                }
            }
        }
        return new NutritionRegistry(profiles, defaultProfile == null ? NutritionProfile.ZERO : defaultProfile);
    }

    private static NutritionProfile readProfile(ConfigurationSection section, String path,
            List<String> errors) {
        if (section == null) {
            errors.add(path + ": missing section");
            return null;
        }
        requireNotNegative(section, errors, "protein", "carbohydrates", "fats", "vitamins", "minerals");
        return new NutritionProfile(
                section.getDouble("protein", 0),
                section.getDouble("carbohydrates", 0),
                section.getDouble("fats", 0),
                section.getDouble("vitamins", 0),
                section.getDouble("minerals", 0));
    }

    private static VarietySettings readVariety(ConfigurationSection section, List<String> errors) {
        if (section == null) {
            errors.add("variety: missing section");
            return new VarietySettings(0, 1.0, 1.0, 1.0);
        }
        int windowSize = section.getInt("window-size", 8);
        double repeatPenalty = section.getDouble("repeat-penalty", 0.6);
        if (windowSize < 0 || windowSize > MAX_WINDOW_SIZE) {
            errors.add("variety.window-size must be between 0 and " + MAX_WINDOW_SIZE);
        }
        double hungerRepeatPenalty = section.getDouble("hunger-repeat-penalty", 0.9);
        double minHungerMultiplier = section.getDouble("min-hunger-multiplier", 0.5);
        requireFraction(repeatPenalty, "variety.repeat-penalty", errors);
        requireFraction(hungerRepeatPenalty, "variety.hunger-repeat-penalty", errors);
        requireFraction(minHungerMultiplier, "variety.min-hunger-multiplier", errors);
        return new VarietySettings(windowSize, repeatPenalty, hungerRepeatPenalty, minHungerMultiplier);
    }

    private static DeficiencySettings readDeficiency(ConfigurationSection section, List<String> errors) {
        if (section == null) {
            errors.add("deficiency: missing section");
            return new DeficiencySettings(10.0, Map.of());
        }
        double evaluationIntervalSeconds = section.getDouble("evaluation-interval-seconds", 10.0);
        if (evaluationIntervalSeconds <= 0) {
            errors.add("deficiency.evaluation-interval-seconds must be greater than 0");
        }

        Map<NutrientCategory, CategoryDeficiencySettings> categories =
                DeficiencySettings.emptyCategories();
        ConfigurationSection categoriesSection = section.getConfigurationSection("categories");
        for (NutrientCategory category : NutrientCategory.values()) {
            String path = "deficiency.categories." + category;
            ConfigurationSection categorySection =
                    categoriesSection == null ? null : categoriesSection.getConfigurationSection(category.name());
            if (categorySection == null) {
                errors.add(path + ": missing section");
                continue;
            }
            boolean enabled = categorySection.getBoolean("enabled", true);
            double threshold = categorySection.getDouble("threshold", 0.2);
            double onsetSeconds = categorySection.getDouble("onset-seconds", 600);
            double recoverySeconds = categorySection.getDouble("recovery-seconds", 300);
            String attributeKey = categorySection.getString("attribute", defaultAttribute(category));
            double maxPenalty = categorySection.getDouble("max-penalty", 0.15);
            double bonusThreshold = categorySection.getDouble("bonus-threshold", 0.6);
            double bonusFull = categorySection.getDouble("bonus-full", 1.0);
            double maxBonus = categorySection.getDouble("max-bonus", 0.1);
            if (onsetSeconds <= 0) {
                errors.add(path + ".onset-seconds must be greater than 0");
            }
            if (recoverySeconds <= 0) {
                errors.add(path + ".recovery-seconds must be greater than 0");
            }
            if (maxPenalty < 0 || maxPenalty >= 1) {
                errors.add(path + ".max-penalty must be at least 0 and less than 1");
            }
            if (maxBonus < 0) {
                errors.add(path + ".max-bonus must be at least 0");
            }
            if (bonusThreshold < threshold || bonusFull <= bonusThreshold) {
                errors.add(path + ": needs threshold <= bonus-threshold < bonus-full");
            }
            categories.put(category, new CategoryDeficiencySettings(
                    enabled, threshold, onsetSeconds, recoverySeconds, attributeKey, maxPenalty,
                    bonusThreshold, bonusFull, maxBonus));
        }
        return new DeficiencySettings(evaluationIntervalSeconds, categories);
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

    private static HydrationSettings readHydration(ConfigurationSection section, List<String> errors) {
        if (section == null) {
            errors.add("hydration: missing section");
            return new HydrationSettings(false, 100, 10, 0, 1, 1, 10, 0, Map.of(), false, "slowness", List.of(),
                    WaterDrinkSettings.NONE);
        }
        boolean enabled = section.getBoolean("enabled", true);
        double max = section.getDouble("max", 100.0);
        double evaluationIntervalSeconds = section.getDouble("evaluation-interval-seconds", 10.0);
        double baseDecayPerHour = section.getDouble("base-decay-per-hour", 25.0);
        double sprintMultiplier = section.getDouble("sprint-multiplier", 2.0);
        double combatMultiplier = section.getDouble("combat-multiplier", 1.5);
        double combatWindowSeconds = section.getDouble("combat-window-seconds", 10.0);
        double biomeSensitivity = section.getDouble("biome-sensitivity", 0.5);
        if (max <= 0) {
            errors.add("hydration.max must be greater than 0");
        }
        if (evaluationIntervalSeconds <= 0) {
            errors.add("hydration.evaluation-interval-seconds must be greater than 0");
        }
        requireNotNegative(section, errors, "base-decay-per-hour", "sprint-multiplier", "combat-multiplier",
                "combat-window-seconds", "biome-sensitivity");

        Map<String, Double> restoreAmounts = new HashMap<>();
        ConfigurationSection restoreSection = section.getConfigurationSection("restore-amounts");
        if (restoreSection != null) {
            for (String material : restoreSection.getKeys(false)) {
                requireNotNegative(restoreSection, errors, material);
                restoreAmounts.put(material.toUpperCase(Locale.ROOT), restoreSection.getDouble(material));
            }
        }

        ConfigurationSection dehydrationSection = section.getConfigurationSection("dehydration-effect");
        boolean dehydrationEnabled = dehydrationSection != null && dehydrationSection.getBoolean("enabled", true);
        String dehydrationEffectKey =
                dehydrationSection == null ? "slowness" : dehydrationSection.getString("effect", "slowness");
        List<EffectTier> dehydrationTiers =
                readTiers(dehydrationSection, "hydration.dehydration-effect.tiers", errors);

        return new HydrationSettings(enabled, max, evaluationIntervalSeconds, baseDecayPerHour,
                sprintMultiplier, combatMultiplier, combatWindowSeconds, biomeSensitivity, restoreAmounts,
                dehydrationEnabled, dehydrationEffectKey, dehydrationTiers,
                readWaterDrinking(section.getConfigurationSection("drink-from-water"), errors));
    }

    private static WaterDrinkSettings readWaterDrinking(ConfigurationSection section, List<String> errors) {
        if (section == null) {
            return WaterDrinkSettings.NONE;
        }
        String path = "hydration.drink-from-water";
        double amount = section.getDouble("amount", 5.0);
        double cooldownSeconds = section.getDouble("cooldown-seconds", 1.0);
        double sicknessChance = section.getDouble("sickness.chance", 0.05);
        int amplifier = section.getInt("sickness.amplifier", 0);
        double durationSeconds = section.getDouble("sickness.duration-seconds", 20.0);
        if (amount < 0 || cooldownSeconds < 0) {
            errors.add(path + ": amount and cooldown-seconds must be at least 0");
        }
        requireFraction(sicknessChance, path + ".sickness.chance", errors);
        if (amplifier < 0 || durationSeconds < 0) {
            errors.add(path + ".sickness: amplifier and duration-seconds must be at least 0");
        }
        return new WaterDrinkSettings(section.getBoolean("enabled", true), amount, cooldownSeconds,
                sicknessChance, section.getString("sickness.effect", "hunger"), amplifier, durationSeconds);
    }

    private static EnergySettings readEnergy(ConfigurationSection section, List<String> errors) {
        if (section == null) {
            errors.add("energy: missing section");
            return new EnergySettings(false, 100, 10, 0, 0, 10, 0, 10, 0, 0, 1, 0, 0, 0, false, "weakness", List.of());
        }
        boolean enabled = section.getBoolean("enabled", true);
        double max = section.getDouble("max", 100.0);
        double evaluationIntervalSeconds = section.getDouble("evaluation-interval-seconds", 10.0);
        double sprintCostPerHour = section.getDouble("sprint-cost-per-hour", 120.0);
        double combatCostPerHour = section.getDouble("combat-cost-per-hour", 90.0);
        double combatWindowSeconds = section.getDouble("combat-window-seconds", 10.0);
        double miningCostPerHour = section.getDouble("mining-cost-per-hour", 90.0);
        double miningWindowSeconds = section.getDouble("mining-window-seconds", 10.0);
        double jumpCost = section.getDouble("jump-cost", 0.01);
        double baseRecoveryPerHour = section.getDouble("base-recovery-per-hour", 60.0);
        double sleepRecoveryMultiplier = section.getDouble("sleep-recovery-multiplier", 4.0);
        double nightRecoveryFraction = section.getDouble("night-recovery-fraction", 0.15);
        requireFraction(nightRecoveryFraction, "energy.night-recovery-fraction", errors);
        double nutritionInfluenceWeight = section.getDouble("nutrition-influence-weight", 0.5);
        double hydrationInfluenceWeight = section.getDouble("hydration-influence-weight", 0.5);
        if (max <= 0) {
            errors.add("energy.max must be greater than 0");
        }
        if (evaluationIntervalSeconds <= 0) {
            errors.add("energy.evaluation-interval-seconds must be greater than 0");
        }
        requireNotNegative(section, errors, "sprint-cost-per-hour", "combat-cost-per-hour",
                "combat-window-seconds", "mining-cost-per-hour", "mining-window-seconds", "jump-cost",
                "base-recovery-per-hour", "sleep-recovery-multiplier");
        requireFraction(nutritionInfluenceWeight, "energy.nutrition-influence-weight", errors);
        requireFraction(hydrationInfluenceWeight, "energy.hydration-influence-weight", errors);

        ConfigurationSection lowEnergySection = section.getConfigurationSection("low-energy-effect");
        boolean lowEnergyEnabled = lowEnergySection != null && lowEnergySection.getBoolean("enabled", true);
        String lowEnergyEffectKey =
                lowEnergySection == null ? "weakness" : lowEnergySection.getString("effect", "weakness");
        List<EffectTier> lowEnergyTiers =
                readTiers(lowEnergySection, "energy.low-energy-effect.tiers", errors);

        return new EnergySettings(enabled, max, evaluationIntervalSeconds, sprintCostPerHour,
                combatCostPerHour, combatWindowSeconds, miningCostPerHour, miningWindowSeconds, jumpCost,
                baseRecoveryPerHour, sleepRecoveryMultiplier,
                nightRecoveryFraction, nutritionInfluenceWeight, hydrationInfluenceWeight, lowEnergyEnabled,
                lowEnergyEffectKey, lowEnergyTiers);
    }

    private static List<EffectTier> readTiers(ConfigurationSection section, String path, List<String> errors) {
        List<EffectTier> tiers = new ArrayList<>();
        if (section == null) {
            return tiers;
        }
        List<Map<?, ?>> rawTiers = section.getMapList("tiers");
        for (Map<?, ?> raw : rawTiers) {
            Object below = raw.get("below-fraction");
            Object amplifier = raw.get("amplifier");
            if (!(below instanceof Number) || !(amplifier instanceof Number)) {
                errors.add(path + ": each tier needs below-fraction and amplifier");
                continue;
            }
            EffectTier tier = new EffectTier(((Number) below).doubleValue(), ((Number) amplifier).intValue());
            if (!(tier.belowFraction() >= 0 && tier.belowFraction() <= 1) || tier.amplifier() < 0) {
                errors.add(path + ": below-fraction must be between 0 and 1, and amplifier at least 0");
            }
            tiers.add(tier);
        }
        return tiers;
    }

    private static RegenerationSettings readRegeneration(ConfigurationSection section, List<String> errors) {
        if (section == null) {
            errors.add("regeneration: missing section");
            return new RegenerationSettings(false, 1, 1, 0, Map.of());
        }
        boolean enabled = section.getBoolean("enabled", true);
        double minMultiplier = section.getDouble("min-multiplier", 0.5);
        double maxMultiplier = section.getDouble("max-multiplier", 1.5);
        double hydrationWeight = section.getDouble("hydration-weight", 0.3);
        if (minMultiplier < 0 || minMultiplier > maxMultiplier) {
            errors.add("regeneration.min-multiplier must be between 0 and max-multiplier");
        }
        requireFraction(hydrationWeight, "regeneration.hydration-weight", errors);

        Map<NutrientCategory, Double> healthyTargets = new EnumMap<>(NutrientCategory.class);
        ConfigurationSection targetsSection = section.getConfigurationSection("healthy-targets");
        for (NutrientCategory category : NutrientCategory.values()) {
            double target = targetsSection == null ? 1.0 : targetsSection.getDouble(category.name(), 1.0);
            healthyTargets.put(category, target);
        }
        return new RegenerationSettings(enabled, minMultiplier, maxMultiplier, hydrationWeight, healthyTargets);
    }

    private static SpoilageSettings readSpoilage(ConfigurationSection section, List<String> errors) {
        if (section == null) {
            errors.add("spoilage: missing section");
            return new SpoilageSettings(false, Map.of(), List.of(), true, PreservationSettings.NONE);
        }
        boolean enabled = section.getBoolean("enabled", true);

        // Any key a material leaves out is taken from here.
        ConfigurationSection defaults = section.getConfigurationSection("defaults");
        Map<String, MaterialSpoilageSettings> materials = new HashMap<>();
        ConfigurationSection materialsSection = section.getConfigurationSection("materials");
        if (materialsSection != null) {
            for (String material : materialsSection.getKeys(false)) {
                ConfigurationSection materialSection = materialsSection.getConfigurationSection(material);
                String path = "spoilage.materials." + material;
                if (materialSection == null) {
                    errors.add(path + ": missing section");
                    continue;
                }
                double halfLifeHours = number(materialSection, defaults, "half-life-hours", 12.0);
                double freshnessFloor = number(materialSection, defaults, "freshness-floor", 0.5);
                double spoiledNutritionMultiplier =
                        number(materialSection, defaults, "spoiled-nutrition-multiplier", 0.5);
                if (halfLifeHours <= 0) {
                    errors.add(path + ".half-life-hours must be greater than 0");
                }
                requireFraction(freshnessFloor, path + ".freshness-floor", errors);
                requireFraction(spoiledNutritionMultiplier, path + ".spoiled-nutrition-multiplier", errors);

                boolean negativeEffectEnabled = materialSection.getBoolean("negative-effect.enabled",
                        defaults != null && defaults.getBoolean("negative-effect.enabled", false));
                String negativeEffectKey = materialSection.getString("negative-effect.effect",
                        defaults == null ? "hunger" : defaults.getString("negative-effect.effect", "hunger"));
                int negativeEffectAmplifier =
                        (int) number(materialSection, defaults, "negative-effect.amplifier", 0);
                double negativeEffectDurationSeconds =
                        number(materialSection, defaults, "negative-effect.duration-seconds", 30.0);

                if (negativeEffectAmplifier < 0 || negativeEffectDurationSeconds < 0) {
                    errors.add(path + ".negative-effect: amplifier and duration-seconds must be at least 0");
                }

                materials.put(material.toUpperCase(Locale.ROOT), new MaterialSpoilageSettings(
                        halfLifeHours, freshnessFloor, spoiledNutritionMultiplier, negativeEffectEnabled,
                        negativeEffectKey, negativeEffectAmplifier, negativeEffectDurationSeconds));
            }
        }

        List<String> storageInventoryTypes = section.getStringList("storage-inventory-types").stream()
                .map(type -> type.toUpperCase(Locale.ROOT)).toList();
        return new SpoilageSettings(enabled, materials, storageInventoryTypes,
                section.getBoolean("cold-storage-needs-ice", true),
                readPreservation(section.getConfigurationSection("preservation"), errors));
    }

    private static PreservationSettings readPreservation(ConfigurationSection section, List<String> errors) {
        if (section == null) {
            return PreservationSettings.NONE;
        }
        double shelfLifeMultiplier = section.getDouble("shelf-life-multiplier", 3.0);
        double nutritionMultiplier = section.getDouble("nutrition-multiplier", 0.8);
        if (shelfLifeMultiplier < 1) {
            errors.add("spoilage.preservation.shelf-life-multiplier must be at least 1");
        }
        requireFraction(nutritionMultiplier, "spoilage.preservation.nutrition-multiplier", errors);
        return new PreservationSettings(section.getBoolean("enabled", true),
                section.getString("ingredient", "DRIED_KELP").toUpperCase(Locale.ROOT),
                section.getStringList("foods").stream().map(food -> food.toUpperCase(Locale.ROOT)).toList(),
                shelfLifeMultiplier, nutritionMultiplier);
    }

    private static double number(ConfigurationSection section, ConfigurationSection defaults, String key,
            double fallback) {
        return section.getDouble(key, defaults == null ? fallback : defaults.getDouble(key, fallback));
    }
}
