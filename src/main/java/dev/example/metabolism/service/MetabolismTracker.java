package dev.example.metabolism.service;

import dev.example.metabolism.domain.DeficiencyPolicy;
import dev.example.metabolism.domain.DietaryBalance;
import dev.example.metabolism.domain.MetabolismSettings;
import dev.example.metabolism.domain.NutrientCategory;
import dev.example.metabolism.domain.NutritionProfile;
import dev.example.metabolism.domain.PlayerState;
import dev.example.metabolism.domain.RegenerationPolicy;
import dev.example.metabolism.domain.VarietyPolicy;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks every player's full metabolism state: dietary balance, variety memory, deficiency,
 * hydration, and energy. Deliberately Bukkit-free so it can be unit-tested without a server;
 * the plugin class and its scheduled tasks wire it to events and the game clock.
 */
public final class MetabolismTracker {

    private final Map<UUID, PlayerState> players = new LinkedHashMap<>();
    /** Players whose state may differ from what is stored. Concurrent: failed saves report back from their thread. */
    private final Set<UUID> unsaved = ConcurrentHashMap.newKeySet();
    private MetabolismSettings settings;

    public MetabolismTracker(MetabolismSettings settings) {
        this.settings = settings;
    }

    public void updateSettings(MetabolismSettings settings) {
        this.settings = settings;
    }

    public MetabolismSettings settings() {
        return settings;
    }

    /**
     * Returns the player's state, creating it fresh if this is their first appearance. Callers may
     * change it, so it is included in the next {@link #takeUnsaved}.
     */
    public PlayerState stateFor(UUID player, long now) {
        unsaved.add(player);
        return players.computeIfAbsent(player, id ->
                PlayerState.fresh(now, settings.startingBalance(), settings.hydration().max(),
                        settings.energy().max()));
    }

    /** @param freshnessMultiplier 1.0 when spoilage is disabled or the food is fresh */
    public void recordMeal(UUID player, String materialKey, double freshnessMultiplier, long now) {
        NutritionProfile profile = settings.registry().lookup(materialKey);
        if (profile.equals(NutritionProfile.ZERO)) {
            return; // a drink such as water: no nutrition, and it must not displace food from memory
        }
        double varietyMultiplier = varietyMultiplier(player, materialKey);
        PlayerState state = stateFor(player, now);
        state.balance().applyMeal(profile, varietyMultiplier * freshnessMultiplier, settings.maxBalance(), now);
        state.recentFood().record(materialKey, settings.variety().windowSize());
    }

    /** How much of a food's nutrients it would give now, given how often it was eaten recently. */
    public double varietyMultiplier(UUID player, String materialKey) {
        return VarietyPolicy.repeatMultiplier(recentlyEaten(player, materialKey), settings.variety().repeatPenalty());
    }

    /** How much of a food's normal hunger it would fill now; ask before recording the meal. */
    public double hungerMultiplier(UUID player, String materialKey) {
        return Math.max(settings.variety().minHungerMultiplier(), VarietyPolicy.repeatMultiplier(
                recentlyEaten(player, materialKey), settings.variety().hungerRepeatPenalty()));
    }

    /** A read only: it does not create or mark the player as changed, so it cannot cause a needless save. */
    private int recentlyEaten(UUID player, String materialKey) {
        PlayerState state = players.get(player);
        return state == null ? 0 : state.recentFood().occurrencesOf(materialKey, settings.variety().windowSize());
    }

    /** Adds the water in a food or drink, if hydration is enabled and it has any. */
    public void drink(UUID player, String materialKey, long now) {
        hydrate(player, settings.hydration().restoreAmountFor(materialKey), now);
    }

    /** Adds one sip taken straight from a water block. */
    public void sipWater(UUID player, long now) {
        hydrate(player, settings.hydration().drinking().amount(), now);
    }

    private void hydrate(UUID player, double amount, long now) {
        if (settings.hydration().enabled() && amount > 0) {
            stateFor(player, now).hydration().restore(amount, settings.hydration().max(), now);
        }
    }

    /** Raises hydration and energy to the configured minimum; never lowers them. */
    public void recoverFromDeath(UUID player, long now) {
        PlayerState state = stateFor(player, now);
        double hydrationMax = settings.hydration().max();
        double energyMax = settings.energy().max();
        state.hydration().restore(Math.max(0,
                settings.respawn().minHydration() * hydrationMax - state.hydration().value()), hydrationMax, now);
        state.energy().adjust(Math.max(0,
                settings.respawn().minEnergy() * energyMax - state.energy().value()), energyMax, now);
    }

    public Map<NutrientCategory, Double> inspectBalance(UUID player) {
        PlayerState state = players.get(player);
        if (state == null) {
            return new DietaryBalance(settings.startingBalance(), 0L).snapshot();
        }
        return state.balance().snapshot();
    }

    /** Overall diet quality in {@code [0, 1]}, measured against the configured healthy targets. */
    public double nutritionFraction(UUID player) {
        return RegenerationPolicy.nutritionFraction(settings.regeneration(), inspectBalance(player));
    }

    /** Hydration in {@code [0, 1]}; {@code 1.0} when hydration is disabled, so it never penalizes. */
    public double hydrationFraction(UUID player) {
        return settings.hydration().enabled()
                ? Math.min(1.0, inspectHydration(player) / settings.hydration().max()) : 1.0;
    }

    /** Energy in {@code [0, 1]}; like hydration, a stored value can exceed a maximum lowered since. */
    public double energyFraction(UUID player) {
        return Math.min(1.0, inspectEnergy(player) / settings.energy().max());
    }

    public double inspectHydration(UUID player) {
        PlayerState state = players.get(player);
        return state == null ? settings.hydration().max() : state.hydration().value();
    }

    public double inspectEnergy(UUID player) {
        PlayerState state = players.get(player);
        return state == null ? settings.energy().max() : state.energy().value();
    }

    /** What each enabled nutrient currently does to its attribute, as a fraction; negative is a penalty. */
    public Map<NutrientCategory, Double> inspectChanges(UUID player) {
        PlayerState state = players.get(player);
        Map<NutrientCategory, Double> balance = inspectBalance(player);
        Map<NutrientCategory, Double> changes = new EnumMap<>(NutrientCategory.class);
        settings.deficiency().categories().forEach((category, nutrient) -> {
            if (nutrient.enabled()) {
                double severity = state == null ? 0.0 : state.deficiency().severityOf(category);
                changes.put(category, DeficiencyPolicy.changeFor(nutrient, severity, balance.get(category)));
            }
        });
        return changes;
    }

    public void restore(UUID player, PlayerState state) {
        players.put(player, state);
    }

    /** Puts a player back to how a new player starts. */
    public void reset(UUID player, long now) {
        players.remove(player);
        stateFor(player, now);
    }

    /**
     * Independent copies, safe to hand to another thread, of every state that may have changed since
     * the last call. Hand them to {@link #markUnsaved} if they could not be stored.
     */
    public Map<UUID, PlayerState> takeUnsaved() {
        Map<UUID, PlayerState> copies = new LinkedHashMap<>();
        for (UUID id : Set.copyOf(unsaved)) {
            unsaved.remove(id);
            copies.put(id, players.get(id).copy());
        }
        return copies;
    }

    /** Includes these players in the next {@link #takeUnsaved}. Safe to call from any thread. */
    public void markUnsaved(Set<UUID> ids) {
        unsaved.addAll(ids);
    }

    public Map<UUID, PlayerState> all() {
        return Map.copyOf(players);
    }
}
