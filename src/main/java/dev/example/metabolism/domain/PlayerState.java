package dev.example.metabolism.domain;

/** One player's full runtime state: dietary balance, variety memory, deficiency, hydration, energy. */
public final class PlayerState {

    private final DietaryBalance balance;
    private final RecentFoodWindow recentFood;
    private DeficiencyState deficiency;
    private HydrationState hydration;
    private EnergyState energy;

    public PlayerState(DietaryBalance balance, RecentFoodWindow recentFood, DeficiencyState deficiency,
            HydrationState hydration, EnergyState energy) {
        this.balance = balance;
        this.recentFood = recentFood;
        this.deficiency = deficiency;
        this.hydration = hydration;
        this.energy = energy;
    }

    public static PlayerState fresh(long now, double startingBalance, double hydrationMax,
            double energyMax) {
        return new PlayerState(new DietaryBalance(startingBalance, now), new RecentFoodWindow(), new DeficiencyState(),
                HydrationState.full(hydrationMax, now), EnergyState.full(energyMax, now));
    }

    /** An independent copy, safe to hand to another thread. */
    public PlayerState copy() {
        return new PlayerState(
                new DietaryBalance(balance.snapshot(), balance.lastUpdateEpochMillis()),
                new RecentFoodWindow(recentFood.snapshot()),
                new DeficiencyState(deficiency.snapshot()),
                new HydrationState(hydration.value(), hydration.lastUpdateEpochMillis()),
                new EnergyState(energy.value(), energy.lastUpdateEpochMillis()));
    }

    public DietaryBalance balance() {
        return balance;
    }

    public RecentFoodWindow recentFood() {
        return recentFood;
    }

    public DeficiencyState deficiency() {
        return deficiency;
    }

    public void replaceDeficiency(DeficiencyState deficiency) {
        this.deficiency = deficiency;
    }

    public HydrationState hydration() {
        return hydration;
    }

    public void replaceHydration(HydrationState hydration) {
        this.hydration = hydration;
    }

    public EnergyState energy() {
        return energy;
    }

    public void replaceEnergy(EnergyState energy) {
        this.energy = energy;
    }
}
