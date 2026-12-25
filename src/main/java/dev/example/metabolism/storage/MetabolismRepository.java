package dev.example.metabolism.storage;

import dev.example.metabolism.domain.PlayerState;
import dev.example.worldcore.api.StorageException;

import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

/**
 * Storage boundary. The rest of the plugin only knows this interface, so the
 * H2 implementation can later be joined by another database.
 *
 * <p>Implementations must never be called from the main thread except during
 * startup and shutdown.
 */
public interface MetabolismRepository extends AutoCloseable {

    Map<UUID, PlayerState> loadAll() throws StorageException;

    /** Upserts every given player's state in one batch. */
    void save(Map<UUID, PlayerState> players) throws StorageException;

    /** Writes a copy of everything stored to a new zip file. */
    void backUpTo(Path file) throws StorageException;

    @Override
    void close();
}
