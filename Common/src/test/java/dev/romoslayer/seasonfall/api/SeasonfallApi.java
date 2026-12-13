package dev.romoslayer.seasonfall.api;

import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;

/**
 * Test stand-in with the same signatures as Seasonfall's real API (checked with javap against
 * seasonfall-fabric-1.0.0+26.3.jar): lets the bridge's reflection be exercised without Seasonfall on the classpath.
 * {@link #yearProgress()} and {@link #climate(Holder, float)} match the climate-at-any-time API Stormcell uses for
 * latitude-shaped seasons when Seasonfall offers it.
 */
public final class SeasonfallApi {
	public static boolean seasons = true;
	public static ClimateModifiers answer = ClimateModifiers.NEUTRAL;
	public static int calls;
	public static float year = 0.375F;

	private SeasonfallApi() {
	}

	public static boolean hasSeasons(ServerLevel level) {
		return seasons;
	}

	public static ClimateModifiers climate(Holder<Biome> biome) {
		calls++;
		return answer;
	}

	public static float yearProgress() {
		return year;
	}

	/** A made-up year: warmest in mid-summer (0.375), coldest in mid-winter (0.875), averaging -0.2. */
	public static ClimateModifiers climate(Holder<Biome> biome, float yearProgress) {
		return new ClimateModifiers(offsetAt(yearProgress), 1.0F, 1.0F, 1.0F);
	}

	public static float offsetAt(float yearProgress) {
		return (float) (-0.2 + 0.5 * Math.cos(2.0 * Math.PI * (yearProgress - 0.375)));
	}
}
