package dev.example.metabolism.domain;

import java.util.Map;

/**
 * Material key (for example a {@code Material} name, or a custom item's
 * registered key) to nutritional profile. Unlisted keys fall back to
 * {@link #defaultProfile}, so unknown or third-party items never fail lookup.
 */
public final class NutritionRegistry {

    private final Map<String, NutritionProfile> profiles;
    private final NutritionProfile defaultProfile;

    public NutritionRegistry(Map<String, NutritionProfile> profiles, NutritionProfile defaultProfile) {
        this.profiles = Map.copyOf(profiles);
        this.defaultProfile = defaultProfile;
    }

    public NutritionProfile lookup(String materialKey) {
        return profiles.getOrDefault(materialKey.toUpperCase(java.util.Locale.ROOT), defaultProfile);
    }
}
