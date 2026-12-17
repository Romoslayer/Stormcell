package dev.romoslayer.stormcell.rain;

import dev.romoslayer.stormcell.Stormcell;

/**
 * Development only (-Dstormcell.devRainTiming=true on the game client): logs how long the game spends each frame
 * collecting rain columns and building them, every 600 frames, split by whether the rain map was in use, so the cost of
 * drawing rain where it falls can be compared with vanilla's.
 */
public final class RainTiming {
	public static final boolean ENABLED = Boolean.getBoolean("stormcell.devRainTiming");
	private static final int REPORT_FRAMES = 600;

	private static long started;
	private static long collectNanos;
	private static long buildNanos;
	private static long columns;
	private static int frames;
	private static int activeFrames;
	private static int nearbySounds;

	/** A nearby rain sound was played (RainSounds). */
	public static void sound() {
		nearbySounds++;
	}

	private RainTiming() {
	}

	public static void start() {
		started = System.nanoTime();
	}

	/** @param columnCount the columns collected (the collecting step), or -1 for the building step */
	public static void stop(int columnCount, boolean active) {
		long spent = System.nanoTime() - started;
		if (columnCount < 0) {
			buildNanos += spent;
			return;
		}
		collectNanos += spent;
		columns += columnCount;
		frames++;
		if (active) {
			activeFrames++;
		}
		if (frames >= REPORT_FRAMES) {
			Stormcell.LOGGER.info("[rain timing] {} frames ({} with the rain map): collect {} us, build {} us, {} columns per frame, {} nearby rain sounds",
					frames, activeFrames, collectNanos / frames / 1000, buildNanos / frames / 1000, columns / frames, nearbySounds);
			collectNanos = buildNanos = columns = 0;
			frames = activeFrames = nearbySounds = 0;
		}
	}
}
