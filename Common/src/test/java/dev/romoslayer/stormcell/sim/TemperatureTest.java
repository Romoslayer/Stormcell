package dev.romoslayer.stormcell.sim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.romoslayer.stormcell.api.ClimateModifiers;
import dev.romoslayer.stormcell.climate.BiomeClimate;
import dev.romoslayer.stormcell.climate.DailyCycle;
import dev.romoslayer.stormcell.climate.LatitudeModel;
import dev.romoslayer.stormcell.config.StormcellConfig;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The daily temperature cycle and latitude, through the real simulation. */
class TemperatureTest {
	private static final float NOISE = 0.08F;

	@TempDir
	Path configDir;

	@BeforeEach
	void defaults() {
		StormcellConfig.load(this.configDir);
		StormcellConfig.get().generation.formationChancePerMinute = 0.0;
		// the latitude tests below are written around an equator at Z = 0 with latitude on
		StormcellConfig.get().latitude.enabled = true;
		StormcellConfig.get().latitude.equatorZ = 0.0;
	}

	private static LevelWeather weather(FakeEnvironment environment) {
		return new LevelWeather(environment, null, 42L);
	}

	/** Sets the time of day and runs one simulation step, so every cell near a player is refreshed at that time. */
	private static void at(FakeEnvironment environment, LevelWeather weather, long dayTime) {
		environment.dayTime = dayTime;
		environment.run(weather, StormcellConfig.get().general.simulationIntervalTicks + 1, true);
	}

	// ---- Daily cycle

	@Test
	void dailyShapeIsColdestBeforeSunriseAndWarmestInTheAfternoon() {
		assertEquals(-1.0, DailyCycle.shape(23500, 23500, 8000), 1.0E-9);
		assertEquals(1.0, DailyCycle.shape(8000, 23500, 8000), 1.0E-9);
		double previous = -2.0;
		for (long t = 23500; t <= 23500 + 8500; t += 250) {
			double value = DailyCycle.shape(t, 23500, 8000);
			assertTrue(value >= previous, "warms all morning: " + t);
			previous = value;
		}
		for (long t = 8000; t <= 23500; t += 250) {
			double value = DailyCycle.shape(t, 23500, 8000);
			assertTrue(value <= previous, "cools all evening and night: " + t);
			previous = value;
		}
		assertTrue(DailyCycle.shape(9000, 23500, 8000) > DailyCycle.shape(3000, 23500, 8000), "afternoon warmer than morning");
		assertTrue(DailyCycle.shape(-500, 23500, 8000) == DailyCycle.shape(23500, 23500, 8000), "wraps around the day");
	}

	@Test
	void aStationaryPlaceWarmsByDayAndCoolsAtNight() {
		FakeEnvironment environment = new FakeEnvironment(FakeEnvironment.plains()).player(128, 128);
		LevelWeather weather = weather(environment);
		at(environment, weather, 0);
		long warmest = -1;
		long coldest = -1;
		float max = -10.0F;
		float min = 10.0F;
		for (long t = 0; t < 24000; t += 500) {
			at(environment, weather, t);
			float daily = weather.temperatureParts(128, 128).daily();
			if (daily > max) {
				max = daily;
				warmest = t;
			}
			if (daily < min) {
				min = daily;
				coldest = t;
			}
		}
		// Each reading is taken one step (about 100 ticks) after the set time
		assertTrue(warmest >= 7500 && warmest <= 8500, "warmest at " + warmest);
		assertTrue(coldest >= 23000 || coldest <= 500, "coldest at " + coldest);
		double swing = StormcellConfig.get().atmosphere.dayNightTemperatureSwing;
		assertEquals(swing, max, 0.02, "plains under a clear sky get the configured swing");
		assertEquals(-swing, min, 0.02);

		at(environment, weather, 8000);
		float afternoon = weather.localWeather(128, 128).temperature();
		at(environment, weather, 20000);
		float night = weather.localWeather(128, 128).temperature();
		assertTrue(afternoon - night > 0.12F, "afternoon " + afternoon + " vs night " + night);
	}

	@Test
	void cloudsAndWaterFlattenTheDailySwing() {
		FakeEnvironment environment = new FakeEnvironment(FakeEnvironment.plains()).player(128, 128).player(8128, 128);
		LevelWeather weather = weather(environment);
		weather.spawnStorm(StormSystem.Kind.RAIN_SYSTEM, 128, 128, 0.9, 20L * 60 * 60, LevelWeather.Overflow.REJECT);
		at(environment, weather, 7800);
		at(environment, weather, 7900);
		float overcast = weather.temperatureParts(128, 128).daily();
		float clear = weather.temperatureParts(8128, 128).daily();
		assertTrue(clear > 0.07F, "clear afternoon: " + clear);
		assertTrue(overcast < clear * 0.7F, "overcast " + overcast + " vs clear " + clear);

		BiomeClimate ocean = new BiomeClimate(null, 0.5F, 0.5F, true, true, 1.0F, 1.0F, false);
		FakeEnvironment sea = new FakeEnvironment(ocean).player(128, 128);
		LevelWeather seaWeather = weather(sea);
		at(sea, seaWeather, 7900);
		assertTrue(seaWeather.temperatureParts(128, 128).daily() < clear * 0.75F, "open water swings much less");
	}

	@Test
	void localTimeTravelsEastToWest() {
		FakeEnvironment environment = new FakeEnvironment(FakeEnvironment.plains()).player(128, 128).player(6128, 128);
		// Daybreak's default: one day per 24000 blocks, so 6000 blocks east is 6 hours later
		environment.ticksPerBlockEast = 1.0;
		LevelWeather weather = weather(environment);
		at(environment, weather, 1900);
		LevelWeather.TemperatureParts west = weather.temperatureParts(128, 128);
		LevelWeather.TemperatureParts east = weather.temperatureParts(6128, 128);
		assertEquals(6000, Math.floorMod(east.localTimeOfDay() - west.localTimeOfDay(), 24000L));
		assertTrue(east.daily() > west.daily() + 0.05F, "mid-afternoon in the east, morning in the west: " + east + " / " + west);
	}

	// ---- Latitude

	@Test
	void latitudeCoolsTowardBothPolesAndStopsAtThem() {
		double[] zs = {0, -5000, -10000, -20000, -60000, 10000, 20000};
		FakeEnvironment environment = new FakeEnvironment(FakeEnvironment.plains());
		for (double z : zs) {
			environment.player(128, z + 128);
		}
		LevelWeather weather = weather(environment);
		environment.run(weather, 400, true);
		float[] parts = new float[zs.length];
		StormcellConfig.Latitude config = StormcellConfig.get().latitude;
		for (int i = 0; i < zs.length; i++) {
			parts[i] = weather.temperatureParts(128, zs[i] + 128).latitude();
			double cellCenterZ = Math.floorDiv((int) zs[i] + 128, 256) * 256 + 128;
			assertEquals(LatitudeModel.temperatureOffset(LatitudeModel.latitude(cellCenterZ, config), config), parts[i], 1.0E-4,
					"plains take the latitude offset as it is, once: z=" + zs[i]);
		}
		assertTrue(parts[0] > parts[1] && parts[1] > parts[2] && parts[2] > parts[3], "colder further north");
		assertEquals(parts[3], parts[4], 0.001, "beyond the pole it stays polar (the -20000 cell centre is just short of it)");
		assertEquals(parts[2], parts[5], 0.03, "the south mirrors the north");
		assertEquals(config.poleTemperatureOffset, parts[6], 0.01);
		assertEquals(0.0, parts[0], 0.01, "the equator keeps the biome's own temperature by default");
	}

	@Test
	void biomesKeepTheirCharacter() {
		StormcellConfig.Latitude config = StormcellConfig.get().latitude;
		double threshold = StormcellConfig.get().elevation.snowTemperatureThreshold;
		// A snowy biome on a warm equator is never warmed out of the snow
		assertTrue(LatitudeModel.adjust(0.1, 0.3, threshold) < threshold);
		assertEquals(-0.5 + 0.3, LatitudeModel.adjust(-0.5, 0.3, threshold), 1.0E-9);
		assertEquals(0.8 + 0.3, LatitudeModel.adjust(0.8, 0.3, threshold), 1.0E-9);

		FakeEnvironment desert = new FakeEnvironment(FakeEnvironment.climate(2.0F, 0.0F, false, 0.1F, 0.2F)).player(128, -30000);
		LevelWeather desertWeather = weather(desert);
		at(desert, desertWeather, 6000);
		assertTrue(desertWeather.localWeather(128, -30000).temperature() > 1.0F, "a desert stays hot even at the pole");

		FakeEnvironment taiga = new FakeEnvironment(FakeEnvironment.climate(0.25F, 0.8F, true, 1.0F, 1.0F)).player(128, -30000).player(128, 128);
		LevelWeather taigaWeather = weather(taiga);
		at(taiga, taigaWeather, 8000);
		assertTrue(taigaWeather.localWeather(128, -30000).temperature() < StormcellConfig.get().elevation.snowTemperatureThreshold,
				"polar taiga gets snowstorms, even in the afternoon");
		assertTrue(taigaWeather.localWeather(128, 128).temperature() > StormcellConfig.get().elevation.snowTemperatureThreshold,
				"taiga near the equator still rains in the afternoon");
		assertEquals(config.poleTemperatureOffset, taigaWeather.temperatureParts(128, -30000).latitude(), 0.01);
	}

	@Test
	void seasonsAndLatitudeAreEachCountedOnce() {
		FakeEnvironment environment = new FakeEnvironment(FakeEnvironment.plains()).player(128, -10000);
		environment.modifiers = new ClimateModifiers(0.3F, 1.0F, 1.0F, 1.0F);
		LevelWeather weather = weather(environment);
		at(environment, weather, 3000);
		LevelWeather.TemperatureParts parts = weather.temperatureParts(128, -10000);
		float total = weather.localWeather(128, -10000).temperature();
		float rest = total - 0.8F - 0.3F - parts.latitude() - parts.daily();
		assertTrue(Math.abs(rest) <= NOISE + 1.0E-4F, "only the regional noise is left over: " + rest);
		assertTrue(parts.latitude() < -0.3F, "45 degrees north is cooler: " + parts.latitude());
	}

	@Test
	void latitudeCanBeSwitchedOff() {
		StormcellConfig.get().latitude.enabled = false;
		FakeEnvironment environment = new FakeEnvironment(FakeEnvironment.plains()).player(128, -30000);
		LevelWeather weather = weather(environment);
		at(environment, weather, 6000);
		assertEquals(0.0F, weather.temperatureParts(128, -30000).latitude());
	}

	@Test
	void repeatingBandsAreBoundedAndContinuous() {
		StormcellConfig.Latitude config = new StormcellConfig.Latitude();
		config.equatorZ = 0.0;
		config.beyondThePoles = StormcellConfig.Latitude.REPEAT;
		double pole = config.poleDistanceBlocks;
		assertEquals(0.0, LatitudeModel.latitude(0, config), 1.0E-9);
		assertEquals(1.0, LatitudeModel.latitude(pole, config), 1.0E-9);
		assertEquals(0.0, LatitudeModel.latitude(2 * pole, config), 1.0E-9);
		assertEquals(-1.0, LatitudeModel.latitude(3 * pole, config), 1.0E-9);
		assertEquals(-1.0, LatitudeModel.latitude(-pole, config), 1.0E-9);
		assertEquals(LatitudeModel.latitude(1234, config), LatitudeModel.latitude(1234 + 4 * pole, config), 1.0E-9);
		for (double z = -5 * pole; z < 5 * pole; z += 97) {
			double a = LatitudeModel.latitude(z, config);
			double b = LatitudeModel.latitude(z + 97, config);
			assertTrue(Math.abs(a) <= 1.0 && Math.abs(a - b) < 0.01, "no jumps at z=" + z);
		}
	}

	@Test
	void extremeCoordinatesStayFinite() {
		for (String mode : new String[] {StormcellConfig.Latitude.POLAR, StormcellConfig.Latitude.REPEAT}) {
			StormcellConfig.get().latitude.beyondThePoles = mode;
			StormcellConfig.Latitude config = StormcellConfig.get().latitude;
			for (double z : new double[] {-3.0E7, 3.0E7, Double.MAX_VALUE, -Double.MAX_VALUE, Double.NaN}) {
				double latitude = LatitudeModel.latitude(z, config);
				assertTrue(Double.isFinite(latitude) && Math.abs(latitude) <= 1.0, mode + " " + z);
				assertTrue(Double.isFinite(LatitudeModel.temperatureOffset(latitude, config)));
				assertTrue(Double.isFinite(LatitudeModel.seasonStrength(latitude, config)));
			}
			FakeEnvironment environment = new FakeEnvironment(FakeEnvironment.plains()).player(-29_999_000, 29_999_000);
			environment.ticksPerBlockEast = 1.0;
			LevelWeather weather = weather(environment);
			at(environment, weather, 6000);
			float temperature = weather.localWeather(-29_999_000, 29_999_000).temperature();
			assertTrue(Float.isFinite(temperature) && temperature > -2.0F && temperature < 3.0F, mode + ": " + temperature);
		}
	}

	@Test
	void seasonStrengthGrowsTowardThePoles() {
		StormcellConfig.Latitude config = new StormcellConfig.Latitude();
		assertEquals(config.seasonStrengthAtEquator, LatitudeModel.seasonStrength(0.0, config), 1.0E-9);
		assertEquals(1.0, LatitudeModel.seasonStrength(0.5, config), 1.0E-9);
		assertEquals(config.seasonStrengthAtPoles, LatitudeModel.seasonStrength(-1.0, config), 1.0E-9);
		assertEquals(0.0, LatitudeModel.southernShare(-0.5), 1.0E-9);
		assertEquals(0.5, LatitudeModel.southernShare(0.0), 1.0E-9);
		assertEquals(1.0, LatitudeModel.southernShare(0.5), 1.0E-9);
	}
}
