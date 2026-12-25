package dev.example.metabolism.storage;

import java.util.List;

/** The tables of this plugin's database. */
final class Schema {

    static final List<String> TABLES = List.of(
            "CREATE TABLE IF NOT EXISTS player_balance (player_id VARCHAR(36) NOT NULL PRIMARY KEY, "
                    + "protein DOUBLE PRECISION NOT NULL, carbohydrates DOUBLE PRECISION NOT NULL, "
                    + "fats DOUBLE PRECISION NOT NULL, vitamins DOUBLE PRECISION NOT NULL, "
                    + "minerals DOUBLE PRECISION NOT NULL, last_update BIGINT NOT NULL, "
                    + "recent_food VARCHAR(4000) DEFAULT '' NOT NULL)",
            "CREATE TABLE IF NOT EXISTS player_deficiency ("
                    + "player_id VARCHAR(36) NOT NULL PRIMARY KEY, protein DOUBLE PRECISION NOT NULL, "
                    + "carbohydrates DOUBLE PRECISION NOT NULL, fats DOUBLE PRECISION NOT NULL, "
                    + "vitamins DOUBLE PRECISION NOT NULL, minerals DOUBLE PRECISION NOT NULL)",
            "CREATE TABLE IF NOT EXISTS player_hydration ("
                    + "player_id VARCHAR(36) NOT NULL PRIMARY KEY, amount DOUBLE PRECISION NOT NULL, "
                    + "last_update BIGINT NOT NULL)",
            "CREATE TABLE IF NOT EXISTS player_energy (player_id VARCHAR(36) NOT NULL PRIMARY KEY, "
                    + "amount DOUBLE PRECISION NOT NULL, last_update BIGINT NOT NULL)");

    private Schema() {
    }
}
