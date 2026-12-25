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
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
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
        try {
            database = Database.open(databasePath, Schema.TABLES);
        } catch (SQLException e) {
            throw new StorageException("Could not open the database: " + e.getMessage(), e);
        }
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

    private void loadBalances(Map<UUID, PlayerState> result) throws SQLException {
        String sql = "SELECT player_id, protein, carbohydrates, fats, vitamins, minerals, "
                + "last_update, recent_food FROM player_balance";
        try (PreparedStatement ps = database.connection().prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                UUID playerId = UUID.fromString(rs.getString(1));
                long now = rs.getLong(7);
                result.put(playerId, new PlayerState(
                        new DietaryBalance(readNutrients(rs), now),
                        deserializeRecentFood(rs.getString(8)),
                        new DeficiencyState(),
                        HydrationState.full(UNREAD_LEVEL, now),
                        EnergyState.full(UNREAD_LEVEL, now)));
            }
        }
    }

    private void loadDeficiencies(Map<UUID, PlayerState> result) throws SQLException {
        String sql = "SELECT player_id, protein, carbohydrates, fats, vitamins, minerals "
                + "FROM player_deficiency";
        try (PreparedStatement ps = database.connection().prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                PlayerState state = result.get(UUID.fromString(rs.getString(1)));
                if (state != null) {
                    state.replaceDeficiency(new DeficiencyState(readNutrients(rs)));
                }
            }
        }
    }

    private void loadHydration(Map<UUID, PlayerState> result) throws SQLException {
        String sql = "SELECT player_id, amount, last_update FROM player_hydration";
        try (PreparedStatement ps = database.connection().prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                PlayerState state = result.get(UUID.fromString(rs.getString(1)));
                if (state != null) {
                    state.replaceHydration(new HydrationState(rs.getDouble(2), rs.getLong(3)));
                }
            }
        }
    }

    private void loadEnergy(Map<UUID, PlayerState> result) throws SQLException {
        String sql = "SELECT player_id, amount, last_update FROM player_energy";
        try (PreparedStatement ps = database.connection().prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                PlayerState state = result.get(UUID.fromString(rs.getString(1)));
                if (state != null) {
                    state.replaceEnergy(new EnergyState(rs.getDouble(2), rs.getLong(3)));
                }
            }
        }
    }

    @Override
    public synchronized void save(Map<UUID, PlayerState> players) throws StorageException {
        try {
            database.inTransaction(connection -> {
                try (PreparedStatement balanceStmt = database.connection().prepareStatement(UPSERT_BALANCE);
                     PreparedStatement deficiencyStmt = database.connection().prepareStatement(UPSERT_DEFICIENCY);
                     PreparedStatement hydrationStmt = database.connection().prepareStatement(UPSERT_HYDRATION);
                     PreparedStatement energyStmt = database.connection().prepareStatement(UPSERT_ENERGY)) {
                    for (Map.Entry<UUID, PlayerState> entry : players.entrySet()) {
                        String playerId = entry.getKey().toString();
                        PlayerState state = entry.getValue();

                        balanceStmt.setString(1, playerId);
                        writeNutrients(balanceStmt, state.balance().snapshot());
                        balanceStmt.setLong(7, state.balance().lastUpdateEpochMillis());
                        balanceStmt.setString(8, serializeRecentFood(state.recentFood().snapshot()));
                        balanceStmt.addBatch();

                        deficiencyStmt.setString(1, playerId);
                        writeNutrients(deficiencyStmt, state.deficiency().snapshot());
                        deficiencyStmt.addBatch();

                        hydrationStmt.setString(1, playerId);
                        hydrationStmt.setDouble(2, state.hydration().value());
                        hydrationStmt.setLong(3, state.hydration().lastUpdateEpochMillis());
                        hydrationStmt.addBatch();

                        energyStmt.setString(1, playerId);
                        energyStmt.setDouble(2, state.energy().value());
                        energyStmt.setLong(3, state.energy().lastUpdateEpochMillis());
                        energyStmt.addBatch();
                    }
                    balanceStmt.executeBatch();
                    deficiencyStmt.executeBatch();
                    hydrationStmt.executeBatch();
                    energyStmt.executeBatch();
                }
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

    private static void writeNutrients(PreparedStatement ps, Map<NutrientCategory, Double> nutrients)
            throws SQLException {
        for (int i = 0; i < NUTRIENT_COLUMNS.size(); i++) {
            ps.setDouble(i + 2, nutrients.get(NUTRIENT_COLUMNS.get(i)));
        }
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
        try {
            database.backUpTo(file);
        } catch (SQLException e) {
            throw new StorageException("Could not back up to " + file + ": " + e.getMessage(), e);
        }
    }

    @Override
    public synchronized void close() {
        try {
            database.close();
        } catch (SQLException ignored) {
            // best effort
        }
    }
}
