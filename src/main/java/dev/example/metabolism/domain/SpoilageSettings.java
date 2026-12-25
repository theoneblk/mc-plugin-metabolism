package dev.example.metabolism.domain;

import java.util.List;
import java.util.Locale;
import java.util.Map;

public record SpoilageSettings(
        boolean enabled,
        Map<String, MaterialSpoilageSettings> materials,
        List<String> storageInventoryTypes,
        boolean coldStorageNeedsIce,
        PreservationSettings preservation) {

    public SpoilageSettings {
        materials = Map.copyOf(materials);
        storageInventoryTypes = List.copyOf(storageInventoryTypes);
    }

    /** @return settings for {@code materialKey}, or {@code null} if that material isn't tracked */
    public MaterialSpoilageSettings of(String materialKey) {
        return materials.get(materialKey.toUpperCase(Locale.ROOT));
    }
}
