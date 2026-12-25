package dev.example.metabolism.storage;

import dev.example.metabolism.domain.NutrientCategory;
import dev.example.metabolism.domain.PlayerState;
import dev.example.worldcore.api.StorageException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class H2MetabolismRepositoryTest {

    private static final UUID PLAYER = new UUID(1, 2);

    @TempDir
    private Path folder;

    private H2MetabolismRepository open() throws StorageException {
        H2MetabolismRepository repository = new H2MetabolismRepository(folder.resolve("metabolism"));
        return repository;
    }


    private static PlayerState sampleState() {
        PlayerState state = PlayerState.fresh(5L, 0.6, 100, 100);
        state.hydration().deplete(30, 100, 6L);
        state.energy().adjust(-45, 100, 7L);
        state.recentFood().record("BREAD", 8);
        state.recentFood().record("APPLE", 8);
        state.deficiency().advance(NutrientCategory.FATS, true, 25, 100, 100);
        return state;
    }

    @Test
    void everythingSurvivesARestart() throws StorageException {
        H2MetabolismRepository first = open();
        first.save(Map.of(PLAYER, PlayerState.fresh(1L, 0.1, 100, 100)));
        first.save(Map.of(PLAYER, sampleState()));
        first.close();

        H2MetabolismRepository second = open();
        Map<UUID, PlayerState> loaded = second.loadAll();
        second.close();

        assertEquals(1, loaded.size());
        PlayerState state = loaded.get(PLAYER);
        assertEquals(sampleState().balance().snapshot(), state.balance().snapshot());
        assertEquals(sampleState().deficiency().snapshot(), state.deficiency().snapshot());
        assertEquals(List.of("BREAD", "APPLE"), state.recentFood().snapshot());
        assertEquals(70, state.hydration().value(), 1e-9);
        assertEquals(55, state.energy().value(), 1e-9);
    }


    /** 170 is the largest window-size ConfigLoader accepts. */
    @Test
    void theLongestAllowedFoodHistoryFits() throws StorageException {
        PlayerState state = sampleState();
        for (int i = 0; i < 170; i++) {
            state.recentFood().record("ENCHANTED_GOLDEN_APPLE", 170);
        }
        H2MetabolismRepository repository = open();
        repository.save(Map.of(PLAYER, state));
        assertEquals(170, repository.loadAll().get(PLAYER).recentFood().snapshot().size());
        repository.close();
    }
}
