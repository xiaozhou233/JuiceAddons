package cn.xiaozhou233.juiceaddons.pathfinding;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;

/**
 * Process-wide chunk/level revision counter shared by every path search.
 *
 * <p>Registering the Fabric listeners once here lets the debug module and any
 * API-created requests all react to chunk changes without each request
 * registering (and leaking) its own listeners.</p>
 */
@Environment(EnvType.CLIENT)
final class PathEvents {

    private static long levelEpoch;
    private static long chunkLoadEpoch;
    private static long chunkUnloadEpoch;
    private static long lastChunkEventAt;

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

    static long lastChunkEventAt() {
        return lastChunkEventAt;
    }
}
