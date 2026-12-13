package dev.romoslayer.stormcell.compat;

import dev.romoslayer.stormcell.Stormcell;
import dev.romoslayer.stormcell.api.ClimateModifiers;
import dev.romoslayer.stormcell.api.StormcellApi;
import dev.romoslayer.stormcell.climate.LatitudeModel;
import dev.romoslayer.stormcell.config.StormcellConfig;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;

/**
 * Reads the seasonal climate from Seasonfall through its public API ({@code SeasonfallApi.climate}), without Stormcell
 * depending on it: the API is looked up reflectively when Seasonfall is installed and ignored otherwise. Answers are
 * cached per biome for one tick. Stands down if Seasonfall registers a provider through {@link StormcellApi} instead,
 * and gives up quietly if the API ever changes shape.
 *
 * <p>With latitude on, the seasonal temperature is also shaped by where a spot lies: its swing around the biome's
 * yearly average is weaker near the equator and stronger toward the poles, and the southern half of the world takes
 * the climate of half a year later (opposite seasons). Both need {@code SeasonfallApi.climate(Holder, float)}, which
 * reports the climate of any time of year; with a Seasonfall that lacks it the whole world shares one season. Stormcell
 * never keeps a calendar of its own: the time of year always comes from Seasonfall.
 */
public final class SeasonfallBridge {
	private static final String MOD_ID = "seasonfall";
	private static final String API_CLASS = "dev.romoslayer.seasonfall.api.SeasonfallApi";
	private static final String MODIFIERS_CLASS = "dev.romoslayer.seasonfall.api.ClimateModifiers";

	private static boolean resolved;
	private static boolean available;
	private static MethodHandle hasSeasons;
	private static MethodHandle climate;
	private static MethodHandle temperatureOffset;
	private static MethodHandle humidityMultiplier;
	private static MethodHandle precipitationMultiplier;
	private static MethodHandle stormProbabilityMultiplier;
	private static MethodHandle yearProgress;
	/** {@code climate(Holder, float yearProgress)}; null with a Seasonfall that does not offer it. */
	private static MethodHandle climateAt;

	/** Samples of the year used to work out a biome's yearly average seasonal temperature. */
	private static final int YEAR_SAMPLES = 16;

	private static final Map<Biome, ClimateModifiers> CACHE = new IdentityHashMap<>();
	private static final Map<Biome, ClimateModifiers> OPPOSITE = new IdentityHashMap<>();
	private static final Map<Biome, Float> YEARLY_MEAN = new IdentityHashMap<>();
	private static float tickYearProgress = Float.NaN;
	private static final Map<ServerLevel, Boolean> SEASONAL_LEVELS = new IdentityHashMap<>();

	private SeasonfallBridge() {
	}

	/** Called once per server tick: answers are reused within a tick, never across ticks. */
	public static void tick() {
		CACHE.clear();
		OPPOSITE.clear();
		SEASONAL_LEVELS.clear();
		tickYearProgress = Float.NaN;
	}

	/** Called when a server starts or the config is reloaded, so a newly installed Seasonfall is picked up. */
	public static void reset() {
		resolved = false;
		available = false;
		climateAt = null;
		YEARLY_MEAN.clear();
		tick();
	}

	/** Whether this Seasonfall can report the climate of any time of year (needed for latitude-shaped seasons). */
	public static boolean hasClimateAtAnyTime() {
		return isAvailable() && climateAt != null;
	}

	/** Whether Seasonfall is installed and its API was found. */
	public static boolean isAvailable() {
		return resolve() && !ClimateProviderRegistry.hasProviderFrom(MOD_ID);
	}

	static ClimateModifiers modifiers(ServerLevel level, BlockPos pos, Holder<Biome> biome) {
		if (!resolve() || ClimateProviderRegistry.hasProviderFrom(MOD_ID)) {
			return ClimateModifiers.NONE;
		}
		try {
			Boolean seasonal = SEASONAL_LEVELS.get(level);
			if (seasonal == null) {
				seasonal = (boolean) hasSeasons.invoke(level);
				SEASONAL_LEVELS.put(level, seasonal);
			}
			if (!seasonal) {
				return ClimateModifiers.NONE;
			}
			ClimateModifiers cached = CACHE.get(biome.value());
			if (cached == null) {
				Object result = climate.invoke(biome);
				cached = result == null ? ClimateModifiers.NONE : new ClimateModifiers((float) temperatureOffset.invoke(result),
						(float) humidityMultiplier.invoke(result), (float) precipitationMultiplier.invoke(result),
						(float) stormProbabilityMultiplier.invoke(result));
				CACHE.put(biome.value(), cached);
			}
			StormcellConfig.Latitude latitude = StormcellConfig.get().latitude;
			if (!latitude.enabled || climateAt == null || pos == null || cached == ClimateModifiers.NONE) {
				return cached;
			}
			return shaped(biome, cached, LatitudeModel.latitude(pos.getZ() + 0.5, latitude), latitude);
		} catch (Throwable e) {
			Stormcell.LOGGER.warn("Could not read the seasonal climate from Seasonfall; the season link is off until the next reload", e);
			available = false;
			return ClimateModifiers.NONE;
		}
	}

	/** The seasonal climate here once latitude has shaped it (see the class description). */
	private static ClimateModifiers shaped(Holder<Biome> biome, ClimateModifiers here, double latitude, StormcellConfig.Latitude config) throws Throwable {
		ClimateModifiers season = here;
		double south = config.oppositeSeasons ? LatitudeModel.southernShare(latitude) : 0.0;
		if (south > 0.0) {
			ClimateModifiers opposite = OPPOSITE.get(biome.value());
			if (opposite == null) {
				float phase = yearProgress() + 0.5F;
				opposite = climateAt(biome, phase - (float) Math.floor(phase));
				OPPOSITE.put(biome.value(), opposite);
			}
			season = south >= 1.0 ? opposite : blend(here, opposite, (float) south);
		}
		float mean = yearlyMean(biome);
		float strength = (float) LatitudeModel.seasonStrength(latitude, config);
		return new ClimateModifiers(mean + (season.temperatureOffset() - mean) * strength, season.humidityMultiplier(), season.precipitationMultiplier(),
				season.stormProbabilityMultiplier());
	}

	private static ClimateModifiers blend(ClimateModifiers a, ClimateModifiers b, float t) {
		return new ClimateModifiers(a.temperatureOffset() + (b.temperatureOffset() - a.temperatureOffset()) * t,
				a.humidityMultiplier() + (b.humidityMultiplier() - a.humidityMultiplier()) * t,
				a.precipitationMultiplier() + (b.precipitationMultiplier() - a.precipitationMultiplier()) * t,
				a.stormProbabilityMultiplier() + (b.stormProbabilityMultiplier() - a.stormProbabilityMultiplier()) * t);
	}

	/** A biome's seasonal temperature offset averaged over the year, worked out once per biome. */
	private static float yearlyMean(Holder<Biome> biome) throws Throwable {
		Float known = YEARLY_MEAN.get(biome.value());
		if (known != null) {
			return known;
		}
		double total = 0.0;
		for (int i = 0; i < YEAR_SAMPLES; i++) {
			total += climateAt(biome, (i + 0.5F) / YEAR_SAMPLES).temperatureOffset();
		}
		float mean = (float) (total / YEAR_SAMPLES);
		YEARLY_MEAN.put(biome.value(), mean);
		return mean;
	}

	private static float yearProgress() throws Throwable {
		if (Float.isNaN(tickYearProgress)) {
			tickYearProgress = (float) yearProgress.invoke();
		}
		return tickYearProgress;
	}

	private static ClimateModifiers climateAt(Holder<Biome> biome, float phase) throws Throwable {
		Object result = climateAt.invoke(biome, phase);
		if (result == null) {
			return ClimateModifiers.NONE;
		}
		return new ClimateModifiers((float) temperatureOffset.invoke(result), (float) humidityMultiplier.invoke(result),
				(float) precipitationMultiplier.invoke(result), (float) stormProbabilityMultiplier.invoke(result));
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
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			Class<?> api = Class.forName(API_CLASS);
			Class<?> modifiers = Class.forName(MODIFIERS_CLASS);
			hasSeasons = lookup.findStatic(api, "hasSeasons", MethodType.methodType(boolean.class, ServerLevel.class));
			climate = lookup.findStatic(api, "climate", MethodType.methodType(modifiers, Holder.class));
			temperatureOffset = lookup.findVirtual(modifiers, "temperatureOffset", MethodType.methodType(float.class));
			humidityMultiplier = lookup.findVirtual(modifiers, "humidityMultiplier", MethodType.methodType(float.class));
			precipitationMultiplier = lookup.findVirtual(modifiers, "precipitationMultiplier", MethodType.methodType(float.class));
			stormProbabilityMultiplier = lookup.findVirtual(modifiers, "stormProbabilityMultiplier", MethodType.methodType(float.class));
			available = true;
			try {
				yearProgress = lookup.findStatic(api, "yearProgress", MethodType.methodType(float.class));
				climateAt = lookup.findStatic(api, "climate", MethodType.methodType(modifiers, Holder.class, float.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				climateAt = null;
			}
			Stormcell.LOGGER.info(climateAt != null ? "Seasonfall found: the seasons will shape Stormcell's climate, opposite in the two hemispheres"
					: "Seasonfall found: the seasons will shape Stormcell's climate (this Seasonfall cannot report other times of year, so the whole world shares one season)");
		} catch (ReflectiveOperationException | LinkageError e) {
			Stormcell.LOGGER.warn("Seasonfall is installed but its climate API could not be found; the season link is off", e);
		}
		return available;
	}
}
