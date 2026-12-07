package cn.xiaozhou233.juiceaddons.pathfinding;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Process-wide chunk/level revision counters shared by every path search.
 *
 * <p>Registering the Fabric listeners once here lets the debug module and any
 * API-created requests all react to chunk changes without each request
 * registering (and leaking) its own listeners.</p>
 *
 * <p>Unloads also carry their chunk position. A search only needs to restart
 * when an unloaded chunk is actually part of the remaining plan; chunks
 * unloading behind the player must not wipe an otherwise valid path.</p>
 */
@Environment(EnvType.CLIENT)
final class PathEvents {

    private static final int MAX_UNLOAD_HISTORY = 512;

    private static long levelEpoch;
    private static long chunkLoadEpoch;
    private static long chunkUnloadEpoch;
    private static long chunkEventSequence;
    private static long lastChunkEventAt;

    private static final Deque<ChunkEvent> RECENT_UNLOADS = new ArrayDeque<>();

    static {
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register(
                (client, level) -> levelEpoch++
        );
        ClientChunkEvents.CHUNK_LOAD.register((level, chunk) -> {
            chunkLoadEpoch++;
            lastChunkEventAt = System.nanoTime();
        });
        ClientChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> {
            chunkUnloadEpoch++;
            lastChunkEventAt = System.nanoTime();

            ChunkPos pos = chunk.getPos();
            RECENT_UNLOADS.addLast(new ChunkEvent(++chunkEventSequence, pos.x(), pos.z()));
            while (RECENT_UNLOADS.size() > MAX_UNLOAD_HISTORY) {
                RECENT_UNLOADS.removeFirst();
            }
        });
    }

    private PathEvents() {
    }

    static long levelEpoch() {
        return levelEpoch;
    }

    static long chunkLoadEpoch() {
        return chunkLoadEpoch;
    }

    static long chunkUnloadEpoch() {
        return chunkUnloadEpoch;
    }

    static long chunkEventSequence() {
        return chunkEventSequence;
    }

    /**
     * Returns unload events newer than {@code sequence}. If the caller fell
     * behind the ring buffer, every buffered event is returned so the caller
     * can conservatively invalidate its cache.
     */
    static List<ChunkEvent> unloadsAfter(long sequence) {
        if (RECENT_UNLOADS.isEmpty()) {
            return List.of();
        }

        long oldest = RECENT_UNLOADS.peekFirst().sequence();
        if (sequence + 1 < oldest) {
            return new ArrayList<>(RECENT_UNLOADS);
        }

        List<ChunkEvent> result = new ArrayList<>();
        for (ChunkEvent event : RECENT_UNLOADS) {
            if (event.sequence() > sequence) {
                result.add(event);
            }
        }
        return result;
    }

    static long lastChunkEventAt() {
        return lastChunkEventAt;
    }

    record ChunkEvent(long sequence, int x, int z) {
    }
}
