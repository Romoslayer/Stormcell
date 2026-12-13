package dev.romoslayer.stormcell.climate;

import dev.romoslayer.stormcell.config.StormcellConfig;

/**
 * Where a spot lies between the equator and the poles, and what that does to its climate. Pure arithmetic on the Z
 * coordinate (north is negative Z), so it costs next to nothing and gives the same answer for the same spot every time.
 * The result is always bounded, however far out a spot is.
 */
public final class LatitudeModel {
	/** Latitude band (as a fraction of the way to the pole) over which the two hemispheres' seasons are blended. */
	private static final double SEASON_BLEND = 0.1;

	private LatitudeModel() {
	}

	/** -1 at the north pole, 0 on the equator, 1 at the south pole. */
	public static double latitude(double z, StormcellConfig.Latitude config) {
		double u = (z - config.equatorZ) / config.poleDistanceBlocks;
		if (!Double.isFinite(u)) {
			return 0.0;
		}
		if (StormcellConfig.Latitude.REPEAT.equals(config.beyondThePoles)) {
			// A triangle wave: equator, south pole, equator, north pole, equator... with period 4
			double p = u - 4.0 * Math.floor((u + 1.0) / 4.0);
			return p <= 1.0 ? p : 2.0 - p;
		}
		return Math.max(-1.0, Math.min(1.0, u));
	}

	/** 0 on the equator to 1 at a pole: slow at first, fastest in the middle latitudes (sin squared of the angle). */
	public static double polarity(double latitude) {
		double s = Math.sin(Math.abs(latitude) * Math.PI * 0.5);
		return s * s;
	}

	/** How much latitude shifts the temperature here (vanilla scale), before biome limits. */
	public static double temperatureOffset(double latitude, StormcellConfig.Latitude config) {
		return config.equatorTemperatureOffset + (config.poleTemperatureOffset - config.equatorTemperatureOffset) * polarity(latitude);
	}

	/**
	 * A biome temperature shifted by latitude, without changing what the biome is: a frozen biome is never warmed up to
	 * the snow threshold, so snowy places stay snowy even on the equator.
	 */
	public static double adjust(double temperature, double offset, double snowThreshold) {
		if (offset > 0.0 && temperature < snowThreshold) {
			return Math.max(temperature, Math.min(temperature + offset, snowThreshold - 0.01));
		}
		return temperature + offset;
	}

	/** How strong the seasons are here: the equator's strength, 1 in the middle latitudes, the poles' strength. */
	public static double seasonStrength(double latitude, StormcellConfig.Latitude config) {
		double p = polarity(latitude);
		if (p < 0.5) {
			return config.seasonStrengthAtEquator + (1.0 - config.seasonStrengthAtEquator) * (p * 2.0);
		}
		return 1.0 + (config.seasonStrengthAtPoles - 1.0) * ((p - 0.5) * 2.0);
	}

	/**
	 * How much of the southern hemisphere's season applies here: 0 in the north, 1 in the south, blended across a band
	 * around the equator so the seasons do not flip at a line.
	 */
	public static double southernShare(double latitude) {
		double t = Math.max(0.0, Math.min(1.0, (latitude + SEASON_BLEND) / (2.0 * SEASON_BLEND)));
		return t * t * (3.0 - 2.0 * t);
	}

	/** Degrees of latitude, for display: negative north, positive south. */
	public static double degrees(double latitude) {
		return latitude * 90.0;
	}
}
