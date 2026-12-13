package dev.romoslayer.stormcell.compat;

import dev.romoslayer.stormcell.Stormcell;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.server.level.ServerLevel;

/**
 * Reads the local solar time from Daybreak through its public API ({@code DaybreakApi.localSolarTimeOfDay}, or
 * {@code localTimeOfDay} on Daybreak 1.0, which has no seasonal day length), without
 * Stormcell depending on it: the API is looked up reflectively when Daybreak is installed and ignored otherwise.
 * Daybreak never changes the world clock itself, so its answer replaces the world time of day rather than adding to it.
 */
public final class DaybreakBridge {
	private static final String MOD_ID = "daybreak";
	private static final String API_CLASS = "dev.romoslayer.daybreak.api.DaybreakApi";

	private static boolean resolved;
	private static boolean available;
	private static MethodHandle localSolarTimeOfDay;

	private DaybreakBridge() {
	}

	/** Called when a server starts or the config is reloaded, so a newly installed Daybreak is picked up. */
	public static void reset() {
		resolved = false;
		available = false;
	}

	public static boolean isAvailable() {
		return resolve();
	}

	/**
	 * The local solar time of day at a block X (0 sunrise, 6000 noon, 12000 sunset, 18000 midnight), or -1 if Daybreak
	 * cannot answer.
	 */
	public static long localSolarTimeOfDay(ServerLevel level, double x) {
		if (!resolve()) {
			return -1L;
		}
		try {
			return (long) localSolarTimeOfDay.invoke(level, x);
		} catch (Throwable e) {
			Stormcell.LOGGER.warn("Could not read the local time from Daybreak; using the world time until the next reload", e);
			available = false;
			return -1L;
		}
	}

	private static boolean resolve() {
		if (resolved) {
			return available;
		}
		resolved = true;
		available = false;
		if (!Stormcell.platform().isModLoaded(MOD_ID)) {
			return false;
		}
		try {
			Class<?> api = Class.forName(API_CLASS);
			MethodType type = MethodType.methodType(long.class, ServerLevel.class, double.class);
			try {
				// Follows the sun, including seasonal day length (Daybreak 1.1 and later)
				localSolarTimeOfDay = MethodHandles.publicLookup().findStatic(api, "localSolarTimeOfDay", type);
			} catch (NoSuchMethodException e) {
				// Daybreak 1.0: the local clock, with equal days and nights
				localSolarTimeOfDay = MethodHandles.publicLookup().findStatic(api, "localTimeOfDay", type);
			}
			available = true;
			Stormcell.LOGGER.info("Daybreak found: the daily temperature follows the local time of day");
		} catch (ReflectiveOperationException | LinkageError e) {
			Stormcell.LOGGER.warn("Daybreak is installed but its time API could not be found; using the world time", e);
		}
		return available;
	}
}
