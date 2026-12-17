package dev.romoslayer.stormcell.rain;

import dev.romoslayer.stormcell.config.StormcellConfig;
import org.jspecify.annotations.Nullable;

/**
 * Client side (only in games that have Stormcell): the latest rain maps from the server, so rain is drawn where it is
 * falling. A new map is blended in over {@link #BLEND_NANOS} from the previous one, so a passing storm edge slides
 * instead of stepping once a second. Without a recent map (a server without Stormcell, an unmanaged dimension, the
 * feature switched off) {@link #active()} is false and rain is drawn exactly as vanilla draws it.
 */
public final class ClientRain {
	static final long BLEND_NANOS = 1_000_000_000L;
	/** A map older than this is ignored (the server stopped sending: left the server, feature turned off). */
	static final long STALE_NANOS = 5_000_000_000L;

	private record Snapshot(@Nullable RainMap previous, RainMap current, long receivedAt) {
	}

	private static volatile @Nullable Snapshot snapshot;

	private ClientRain() {
	}

	/** A map from the server (any thread). An empty map ends the local rain until the next real one. */
	public static void received(RainMap map) {
		received(map, System.nanoTime());
	}

	static void received(RainMap map, long now) {
		Snapshot old = snapshot;
		if (map.isEmpty()) {
			snapshot = null;
			return;
		}
		RainMap previous = null;
		if (old != null && now - old.receivedAt() < STALE_NANOS) {
			// Start the blend from what is on screen right now, even if the last blend has not finished
			boolean blending = old.previous() != null && now - old.receivedAt() < BLEND_NANOS;
			previous = blending ? blendedCopy(old, now) : old.current();
		}
		snapshot = new Snapshot(previous, map, now);
	}

	/** Forgets the maps (disconnecting). */
	public static void reset() {
		snapshot = null;
	}

	/** Whether rain should be drawn from the maps rather than vanilla's single strength. */
	public static boolean active() {
		return active(System.nanoTime());
	}

	static boolean active(long now) {
		Snapshot current = snapshot;
		return current != null && now - current.receivedAt() < STALE_NANOS && StormcellConfig.get().rendering.drawRainWhereItFalls;
	}

	/** How far out rain is drawn when the maps are in use (blocks). */
	public static int drawDistance() {
		return StormcellConfig.get().rendering.rainDrawDistance;
	}

	/** The rain strength to draw at a point (0 when not active). */
	public static float level(double x, double z) {
		return level(x, z, System.nanoTime());
	}

	static float level(double x, double z, long now) {
		Snapshot current = snapshot;
		if (current == null) {
			return 0.0F;
		}
		float target = current.current().level(x, z);
		RainMap previous = current.previous();
		if (previous == null) {
			return target;
		}
		float t = Math.min(1.0F, Math.max(0.0F, (now - current.receivedAt()) / (float) BLEND_NANOS));
		float from = previous.level(x, z);
		return from + (target - from) * t;
	}

	/** The strongest rain within a distance of a point, from both maps being blended (0 when not active). */
	public static float maxWithin(double x, double z, double distance) {
		Snapshot current = snapshot;
		if (current == null) {
			return 0.0F;
		}
		float max = current.current().maxWithin(x, z, distance);
		RainMap previous = current.previous();
		return previous == null ? max : Math.max(max, previous.maxWithin(x, z, distance));
	}

	/** The map on screen part-way through a blend, frozen into a plain map on the newer map's grid. */
	private static RainMap blendedCopy(Snapshot old, long now) {
		RainMap grid = old.current();
		RainMap previous = old.previous();
		float t = Math.min(1.0F, Math.max(0.0F, (now - old.receivedAt()) / (float) BLEND_NANOS));
		return RainMap.around(grid.centreX(), grid.centreZ(), (x, z) -> {
			float target = grid.level(x, z);
			float from = previous == null ? target : previous.level(x, z);
			return from + (target - from) * t;
		});
	}
}
