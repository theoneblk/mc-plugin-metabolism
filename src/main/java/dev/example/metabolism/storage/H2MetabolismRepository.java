package dev.example.metabolism.storage;

import dev.example.metabolism.domain.DeficiencyState;
import dev.example.metabolism.domain.DietaryBalance;
import dev.example.metabolism.domain.EnergyState;
import dev.example.metabolism.domain.HydrationState;
import dev.example.metabolism.domain.NutrientCategory;
import dev.example.metabolism.domain.PlayerState;
import dev.example.metabolism.domain.RecentFoodWindow;
import dev.example.worldcore.api.Database;
import dev.example.worldcore.api.StorageException;

import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * File-backed H2 storage using a single connection.
 *
 * <p>A single connection is deliberate: all writes come from one storage
 * thread, so a pool would add lifecycle complexity without benefit. Methods are
 * synchronized so startup and shutdown calls cannot overlap a running batch.
 */
public final class H2MetabolismRepository implements MetabolismRepository {

    /** Stands in while loading, until the player's own hydration and energy are read. */
    private static final double UNREAD_LEVEL = 100.0;

    /** In the order every statement here names them, whatever the order of the enum. */
    private static final List<NutrientCategory> NUTRIENT_COLUMNS = List.of(NutrientCategory.PROTEIN,
            NutrientCategory.CARBOHYDRATES, NutrientCategory.FATS, NutrientCategory.VITAMINS,
            NutrientCategory.MINERALS);

    private static final String UPSERT_BALANCE =
            "MERGE INTO player_balance (player_id, protein, carbohydrates, fats, vitamins, "
                    + "minerals, last_update, recent_food) KEY (player_id) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
    private static final String UPSERT_DEFICIENCY =
            "MERGE INTO player_deficiency (player_id, protein, carbohydrates, fats, vitamins, "
                    + "minerals) KEY (player_id) VALUES (?, ?, ?, ?, ?, ?)";
    private static final String UPSERT_HYDRATION =
            "MERGE INTO player_hydration (player_id, amount, last_update) KEY (player_id) VALUES (?, ?, ?)";
    private static final String UPSERT_ENERGY =
            "MERGE INTO player_energy (player_id, amount, last_update) KEY (player_id) VALUES (?, ?, ?)";

    private final Database database;

    /** @param databasePath path without extension; H2 appends {@code .mv.db} */
    public H2MetabolismRepository(Path databasePath) throws StorageException {
        database = Database.open(databasePath, Schema.TABLES);
    }

    @Override
    public synchronized Map<UUID, PlayerState> loadAll() throws StorageException {
        try {
            Map<UUID, PlayerState> result = new LinkedHashMap<>();
            loadBalances(result);
            loadDeficiencies(result);
            loadHydration(result);
            loadEnergy(result);
            return result;
        } catch (SQLException e) {
            throw new StorageException("Could not load player state: " + e.getMessage(), e);
        }
    }

    private void loadBalances(Map<UUID, PlayerState> result) throws SQLException, StorageException {
        String sql = "SELECT player_id, protein, carbohydrates, fats, vitamins, minerals, "
                + "last_update, recent_food FROM player_balance";
        database.query(sql, rs -> {
            UUID playerId = UUID.fromString(rs.getString(1));
            long now = rs.getLong(7);
            result.put(playerId, new PlayerState(
                    new DietaryBalance(readNutrients(rs), now),
                    deserializeRecentFood(rs.getString(8)),
                    new DeficiencyState(),
                    HydrationState.full(UNREAD_LEVEL, now),
                    EnergyState.full(UNREAD_LEVEL, now)));
        });
    }

    private void loadDeficiencies(Map<UUID, PlayerState> result) throws SQLException, StorageException {
        String sql = "SELECT player_id, protein, carbohydrates, fats, vitamins, minerals "
                + "FROM player_deficiency";
        database.query(sql, rs -> {
            PlayerState state = result.get(UUID.fromString(rs.getString(1)));
            if (state != null) {
                state.replaceDeficiency(new DeficiencyState(readNutrients(rs)));
            }
        });
    }

    private void loadHydration(Map<UUID, PlayerState> result) throws SQLException, StorageException {
        String sql = "SELECT player_id, amount, last_update FROM player_hydration";
        database.query(sql, rs -> {
            PlayerState state = result.get(UUID.fromString(rs.getString(1)));
            if (state != null) {
                state.replaceHydration(new HydrationState(rs.getDouble(2), rs.getLong(3)));
            }
        });
    }

    private void loadEnergy(Map<UUID, PlayerState> result) throws SQLException, StorageException {
        String sql = "SELECT player_id, amount, last_update FROM player_energy";
        database.query(sql, rs -> {
            PlayerState state = result.get(UUID.fromString(rs.getString(1)));
            if (state != null) {
                state.replaceEnergy(new EnergyState(rs.getDouble(2), rs.getLong(3)));
            }
        });
    }

    @Override
    public synchronized void save(Map<UUID, PlayerState> players) throws StorageException {
        try {
            database.inTransaction(connection -> {
                Collection<Map.Entry<UUID, PlayerState>> all = players.entrySet();
                database.batch(UPSERT_BALANCE, all, entry -> {
                    PlayerState state = entry.getValue();
                    return nutrientRow(entry.getKey(), state.balance().snapshot(),
                            state.balance().lastUpdateEpochMillis(), serializeRecentFood(state.recentFood().snapshot()));
                });
                database.batch(UPSERT_DEFICIENCY, all, entry -> nutrientRow(entry.getKey(),
                        entry.getValue().deficiency().snapshot()));
                database.batch(UPSERT_HYDRATION, all, entry -> new Object[] {entry.getKey().toString(),
                        entry.getValue().hydration().value(), entry.getValue().hydration().lastUpdateEpochMillis()});
                database.batch(UPSERT_ENERGY, all, entry -> new Object[] {entry.getKey().toString(),
                        entry.getValue().energy().value(), entry.getValue().energy().lastUpdateEpochMillis()});
            });
        } catch (SQLException e) {
            throw new StorageException("Could not save player state: " + e.getMessage(), e);
        }
    }

    /** Reads the five nutrient columns, which follow the player id in every table that has them. */
    private static Map<NutrientCategory, Double> readNutrients(ResultSet rs) throws SQLException {
        Map<NutrientCategory, Double> nutrients = new EnumMap<>(NutrientCategory.class);
        for (int i = 0; i < NUTRIENT_COLUMNS.size(); i++) {
            nutrients.put(NUTRIENT_COLUMNS.get(i), rs.getDouble(i + 2));
        }
        return nutrients;
    }

    /** The player id, the five nutrient columns, then the rest. */
    private static Object[] nutrientRow(UUID player, Map<NutrientCategory, Double> nutrients, Object... rest) {
        List<Object> row = new ArrayList<>();
        row.add(player.toString());
        NUTRIENT_COLUMNS.forEach(category -> row.add(nutrients.get(category)));
        row.addAll(Arrays.asList(rest));
        return row.toArray();
    }

    private static String serializeRecentFood(List<String> foodKeys) {
        return String.join(",", foodKeys);
    }

    private static RecentFoodWindow deserializeRecentFood(String stored) {
        if (stored == null || stored.isEmpty()) {
            return new RecentFoodWindow();
        }
        return new RecentFoodWindow(new ArrayList<>(Arrays.asList(stored.split(","))));
    }

    @Override
    public void backUpTo(Path file) throws StorageException {
        database.backUpTo(file);
    }

    @Override
    public synchronized void close() {
        database.close();
    }
}
