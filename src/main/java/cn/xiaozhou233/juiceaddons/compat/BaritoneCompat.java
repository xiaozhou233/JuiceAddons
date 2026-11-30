package cn.xiaozhou233.juiceaddons.compat;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Optional Baritone integration.
 *
 * <p>Baritone runs its background work (chunk cache packing, periodic cache saves and
 * elytra pathfinding) on non-daemon threads. Minecraft 26.2 starts a shutdown watchdog
 * after the main loop returns and force-stops the JVM if non-daemon threads are still
 * alive, which is reported as a {@code Client shutdown from post-main} crash. Shutting
 * Baritone's executors down when the client stops lets the JVM exit normally.</p>
 */
public final class BaritoneCompat {
	private static final String MOD_ID = "baritone";
	private static final Logger LOGGER = LoggerFactory.getLogger("juiceaddons/baritone");
	private static final int MAX_FIELD_DEPTH = 3;
	private static final long SHUTDOWN_TIMEOUT_MS = 2000L;

	private BaritoneCompat() {
	}

	public static boolean isLoaded() {
		return FabricLoader.getInstance().isModLoaded(MOD_ID);
	}

	/**
	 * @return the Baritone instance for the running client, or {@code null} when Baritone is absent
	 */
	public static IBaritone getBaritone() {
		return isLoaded() ? BaritoneAPI.getProvider().getBaritoneForMinecraft(Minecraft.getInstance()) : null;
	}

	public static void shutdownExecutors() {
		if (!isLoaded()) {
			return;
		}

		List<ExecutorService> executors = new ArrayList<>();
		try {
			Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());
			for (IBaritone baritone : BaritoneAPI.getProvider().getAllBaritones()) {
				collectStaticExecutors(baritone.getClass(), executors);
				collectInstanceExecutors(baritone, 0, visited, executors);
			}
		} catch (Throwable t) {
			LOGGER.warn("Failed to collect Baritone executors", t);
			return;
		}

		if (executors.isEmpty()) {
			return;
		}

		for (ExecutorService executor : executors) {
			try {
				executor.shutdownNow();
			} catch (Throwable t) {
				LOGGER.warn("Failed to shut down Baritone executor {}", executor, t);
			}
		}
		LOGGER.debug("Shut down {} Baritone executor(s)", executors.size());

		long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(SHUTDOWN_TIMEOUT_MS);
		for (ExecutorService executor : executors) {
			try {
				long remaining = deadline - System.nanoTime();
				if (remaining > 0L) {
					executor.awaitTermination(remaining, TimeUnit.NANOSECONDS);
				}
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return;
			}
		}
	}

	private static void collectStaticExecutors(Class<?> type, List<ExecutorService> executors) {
		for (Class<?> current = type; isBaritoneClass(current); current = current.getSuperclass()) {
			for (Field field : current.getDeclaredFields()) {
				if (Modifier.isStatic(field.getModifiers())
						&& ExecutorService.class.isAssignableFrom(field.getType())) {
					addExecutor(field, null, executors);
				}
			}
		}
	}

	private static void collectInstanceExecutors(Object instance, int depth, Set<Object> visited,
			List<ExecutorService> executors) {
		if (instance == null || depth > MAX_FIELD_DEPTH || !isBaritoneClass(instance.getClass())
				|| !visited.add(instance)) {
			return;
		}

		for (Class<?> current = instance.getClass(); isBaritoneClass(current); current = current.getSuperclass()) {
			for (Field field : current.getDeclaredFields()) {
				if (Modifier.isStatic(field.getModifiers())) {
					continue;
				}

				Class<?> fieldType = field.getType();
				if (ExecutorService.class.isAssignableFrom(fieldType)) {
					addExecutor(field, instance, executors);
				} else if (isBaritoneClass(fieldType)) {
					try {
						field.setAccessible(true);
						collectInstanceExecutors(field.get(instance), depth + 1, visited, executors);
					} catch (Throwable t) {
						LOGGER.debug("Unable to inspect Baritone field {}.{}", current.getSimpleName(), field.getName(), t);
					}
				}
			}
		}
	}

	private static void addExecutor(Field field, Object instance, List<ExecutorService> executors) {
		try {
			field.setAccessible(true);
			Object value = field.get(instance);
			if (value instanceof ExecutorService executor && !executors.contains(executor)) {
				executors.add(executor);
			}
		} catch (Throwable t) {
			LOGGER.debug("Unable to access Baritone executor field {}", field, t);
		}
	}

	private static boolean isBaritoneClass(Class<?> type) {
		return type != null && type.getName().startsWith(MOD_ID + ".");
	}
}
