package dev.romoslayer.stormcell.world;

import dev.romoslayer.stormcell.climate.LatitudeModel;
import dev.romoslayer.stormcell.config.StormcellConfig;
import dev.romoslayer.stormcell.mc.Versioned;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

/**
 * Latitude in the temperature the game uses on the ground: rain or snow, snow piling up, water freezing, and other
 * mods' checks (Seasonfall's thaw reads the same temperature, so it does not melt snow that latitude keeps). Applied to
 * the biome temperature of a block, on the server thread only: clients, world generation and the weather simulation
 * (which adds latitude itself) never see it. It only ever cools: nowhere loses snow because it is near the equator.
 * Latitude depends on the position alone, so it never makes snow melt and refreeze from one hour to the next.
 */
public final class GroundTemperature {
	private static volatile @Nullable Thread serverThread;

	private GroundTemperature() {
	}

	/** Called when a server starts (on its thread) and stops (with null). */
	public static void setServerThread(@Nullable Thread thread) {
		serverThread = thread;
	}

	public static float adjust(float temperature, BlockPos pos) {
		if (Thread.currentThread() != serverThread) {
			return temperature;
		}
		StormcellConfig config = StormcellConfig.get();
		StormcellConfig.Latitude latitude = config.latitude;
		if (!config.general.enabled || !latitude.enabled || !latitude.affectsGroundSnow) {
			return temperature;
		}
		double offset = LatitudeModel.temperatureOffset(LatitudeModel.latitude(pos.getZ() + 0.5, latitude), latitude);
		return offset < 0.0 ? (float) (temperature + offset) : temperature;
	}

	/** For live tests: what the game decides on the ground at a spot (on the server thread, so latitude applies). */
	public static String describe(ServerLevel level, BlockPos pos) {
		Holder<Biome> biome = level.getBiome(pos);
		int seaLevel = level.getSeaLevel();
		StormcellConfig.Latitude latitude = StormcellConfig.get().latitude;
		double offset = LatitudeModel.temperatureOffset(LatitudeModel.latitude(pos.getZ() + 0.5, latitude), latitude);
		String id = biome.unwrapKey().map(Versioned::id).orElse("?");
		return String.format(Locale.ROOT, "ground at %d %d %d (%s): %s, cold enough to snow %s, latitude offset %+.3f", pos.getX(), pos.getY(),
				pos.getZ(), id, RegionalWeather.precipitationType(biome.value(), pos, seaLevel).name().toLowerCase(Locale.ROOT),
				Versioned.coldEnoughToSnow(biome.value(), pos, seaLevel), offset);
	}
}
