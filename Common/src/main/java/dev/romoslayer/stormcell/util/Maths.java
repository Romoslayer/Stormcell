package dev.romoslayer.stormcell.util;

/**
 * Clamping, as Minecraft's Mth.clamp did before 26.4 removed it (Java's own Math.clamp needs Java 21, which 1.20.1 does
 * not have). NaN passes through unchanged, as it did with Mth.clamp.
 */
public final class Maths {
	private Maths() {
	}

	public static double clamp(double value, double min, double max) {
		return value < min ? min : Math.min(value, max);
	}

	public static float clamp(float value, float min, float max) {
		return value < min ? min : Math.min(value, max);
	}

	public static int clamp(int value, int min, int max) {
		return value < min ? min : Math.min(value, max);
	}
}
