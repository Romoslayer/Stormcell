package dev.romoslayer.stormcell.climate;

import dev.romoslayer.stormcell.config.StormcellConfig;

/**
 * The daily rise and fall of the temperature: coldest just before sunrise, warming through the morning, warmest in
 * mid-afternoon (the ground keeps warming after noon), then cooling through the evening and night. Clouds, damp air and
 * open water flatten the swing; dry land exaggerates it.
 */
public final class DailyCycle {
	public static final long DAY = 24000L;

	private DailyCycle() {
	}

	/** -1 in the coldest hour to 1 in the warmest, eased between them; the two legs may differ in length. */
	public static double shape(long timeOfDay, int coldest, int warmest) {
		long rise = Math.floorMod((long) warmest - coldest, DAY);
		if (rise == 0) {
			rise = DAY / 2;
		}
		long t = Math.floorMod(timeOfDay - coldest, DAY);
		if (t < rise) {
			return -Math.cos(Math.PI * t / rise);
		}
		return Math.cos(Math.PI * (t - rise) / (double) (DAY - rise));
	}

	/**
	 * How much of the daily swing a place gets.
	 *
	 * @param cloud      0 (clear sky) to 1 (thick cloud or rain)
	 * @param humidity   the air's humidity, 0 to 1
	 * @param waterShare share of the place that is ocean or river, 0 to 1
	 */
	public static double swingFactor(double cloud, double humidity, double waterShare, StormcellConfig.Atmosphere config) {
		double factor = 1.0 - config.cloudDailySwingDamping * clamp01(cloud);
		if (config.biomeDailySwing) {
			// Plains (humidity 0.4) keep the configured swing; deserts swing up to 30% more, jungles up to 30% less
			factor *= Math.max(0.7, Math.min(1.3, 1.0 + 0.75 * (0.4 - humidity)));
			factor *= 1.0 - 0.5 * clamp01(waterShare);
		}
		return factor;
	}

	private static double clamp01(double value) {
		return Double.isNaN(value) ? 0.0 : Math.max(0.0, Math.min(1.0, value));
	}
}
