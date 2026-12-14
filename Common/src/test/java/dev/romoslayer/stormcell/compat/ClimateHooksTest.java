package dev.romoslayer.stormcell.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.romoslayer.seasonfall.api.SeasonfallApi;
import dev.romoslayer.stormcell.Stormcell;
import dev.romoslayer.stormcell.api.ClimateModifiers;
import dev.romoslayer.stormcell.config.StormcellConfig;
import dev.romoslayer.stormcell.platform.Platform;
import java.nio.file.Path;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ClimateHooksTest {
	private static final String SEASONFALL_PROVIDER = "seasonfall:climate";
	private static final String OTHER_PROVIDER = "othermod:climate";
	private static final Holder<Biome> BIOME = Holder.direct(null);

	@TempDir
	Path dir;

	@BeforeEach
	void setUp() {
		Stormcell.init(new Platform() {
			@Override
			public Path configDir() {
				return ClimateHooksTest.this.dir;
			}

			@Override
			public boolean isModLoaded(String modId) {
				return modId.equals("seasonfall");
			}
		});
		SeasonfallBridge.reset();
		StormcellConfig.get().latitude.enabled = true;
		StormcellConfig.get().latitude.equatorZ = 0.0;
		SeasonfallApi.seasons = true;
		SeasonfallApi.answer = new dev.romoslayer.seasonfall.api.ClimateModifiers(0.3F, 1.2F, 0.8F, 1.5F);
		SeasonfallApi.calls = 0;
	}

	@AfterEach
	void tearDown() {
		ClimateProviderRegistry.unregister(SEASONFALL_PROVIDER);
		ClimateProviderRegistry.unregister(OTHER_PROVIDER);
		SeasonfallBridge.reset();
	}

	@Test
	void seasonfallIsReadThroughItsApi() {
		assertTrue(SeasonfallBridge.isAvailable());
		ClimateModifiers modifiers = ClimateHooks.modifiers(null, null, BIOME);
		assertEquals(new ClimateModifiers(0.3F, 1.2F, 0.8F, 1.5F), modifiers);
		ClimateHooks.modifiers(null, null, BIOME);
		assertEquals(1, SeasonfallApi.calls, "answers are cached within a tick");
		SeasonfallBridge.tick();
		ClimateHooks.modifiers(null, null, BIOME);
		assertEquals(2, SeasonfallApi.calls, "and asked again next tick");
	}

	/** The seasonal temperature at a Z coordinate, in the fake Seasonfall's year (see SeasonfallApi.offsetAt). */
	private static float seasonalAt(double z) {
		SeasonfallBridge.tick();
		return ClimateHooks.modifiers(null, BlockPos.containing(0, 63, z), BIOME).temperatureOffset();
	}

	@Test
	void latitudeShapesTheSeasonsAndTheSouthHasTheOppositeOne() {
		SeasonfallApi.year = 0.375F;
		SeasonfallApi.answer = new dev.romoslayer.seasonfall.api.ClimateModifiers(SeasonfallApi.offsetAt(0.375F), 1.0F, 1.0F, 1.0F);
		assertTrue(SeasonfallBridge.hasClimateAtAnyTime());
		float summer = SeasonfallApi.offsetAt(0.375F);
		float winter = SeasonfallApi.offsetAt(0.875F);
		float mean = -0.2F;
		StormcellConfig.Latitude config = StormcellConfig.get().latitude;
		assertEquals(summer, seasonalAt(-10000), 1.0E-4F, "45 degrees north gets Seasonfall's seasons as they are");
		assertEquals(mean + (summer - mean) * config.seasonStrengthAtPoles, seasonalAt(-20000), 1.0E-4F, "stronger at the pole");
		assertEquals(winter, seasonalAt(10000), 1.0E-4F, "45 degrees south has winter while the north has summer");
		assertEquals(mean + (winter - mean) * config.seasonStrengthAtPoles, seasonalAt(20000), 1.0E-4F);
		assertEquals(mean, seasonalAt(0), 1.0E-4F, "the equator sits between the two, near the yearly average");
		for (double z = -3000; z < 3000; z += 100) {
			assertTrue(Math.abs(seasonalAt(z) - seasonalAt(z + 100)) < 0.03F, "no seam across the equator at " + z);
		}

		config.oppositeSeasons = false;
		assertEquals(summer, seasonalAt(10000), 1.0E-4F, "one season for the whole world when switched off");
		config.oppositeSeasons = true;
		config.enabled = false;
		assertEquals(summer, seasonalAt(20000), 1.0E-4F, "without latitude Seasonfall's answer is used as it is");
	}

	@Test
	void groundTemperatureOnlyCoolsAndOnlyOnTheServerThread() throws Exception {
		StormcellConfig.Latitude config = StormcellConfig.get().latitude;
		dev.romoslayer.stormcell.world.GroundTemperature.setServerThread(Thread.currentThread());
		try {
			BlockPos pole = new BlockPos(0, 70, -25000);
			BlockPos equator = new BlockPos(0, 70, 0);
			assertEquals(0.8F + (float) config.poleTemperatureOffset, dev.romoslayer.stormcell.world.GroundTemperature.adjust(0.8F, pole), 1.0E-5F);
			config.equatorTemperatureOffset = 0.3;
			assertEquals(0.1F, dev.romoslayer.stormcell.world.GroundTemperature.adjust(0.1F, equator), "never warms the ground");
			float[] elsewhere = new float[1];
			Thread other = new Thread(() -> elsewhere[0] = dev.romoslayer.stormcell.world.GroundTemperature.adjust(0.8F, pole));
			other.start();
			other.join();
			assertEquals(0.8F, elsewhere[0], "clients and world generation are not affected");
			config.affectsGroundSnow = false;
			assertEquals(0.8F, dev.romoslayer.stormcell.world.GroundTemperature.adjust(0.8F, pole));
		} finally {
			dev.romoslayer.stormcell.world.GroundTemperature.setServerThread(null);
		}
	}

	@Test
	void dimensionsWithoutSeasonsAreNeutral() {
		SeasonfallApi.seasons = false;
		assertEquals(ClimateModifiers.NONE, ClimateHooks.modifiers(null, null, BIOME));
	}

	@Test
	void aRegisteredSeasonfallProviderReplacesTheBridge() {
		ClimateProviderRegistry.register(SEASONFALL_PROVIDER, (level, pos, biome) -> new ClimateModifiers(0.1F, 1.0F, 1.0F, 1.0F));
		ClimateModifiers modifiers = ClimateHooks.modifiers(null, null, BIOME);
		assertEquals(0.1F, modifiers.temperatureOffset(), 1.0E-6F, "applied once, not twice");
		assertEquals(0, SeasonfallApi.calls);
	}

	@Test
	void hugeCombinedValuesAreClamped() {
		ClimateProviderRegistry.register(OTHER_PROVIDER, (level, pos, biome) -> new ClimateModifiers(1.0E30F, 3.0E38F, Float.MAX_VALUE, Float.NaN));
		SeasonfallApi.answer = new dev.romoslayer.seasonfall.api.ClimateModifiers(1.0E30F, 3.0E38F, Float.MAX_VALUE, 2.0F);
		ClimateModifiers modifiers = ClimateHooks.modifiers(null, null, BIOME);
		assertTrue(Float.isFinite(modifiers.temperatureOffset()) && Math.abs(modifiers.temperatureOffset()) <= 5.0F);
		assertTrue(modifiers.humidityMultiplier() <= 20.0F);
		assertTrue(modifiers.precipitationMultiplier() <= 20.0F);
		assertTrue(Float.isFinite(modifiers.stormProbabilityMultiplier()));
	}
}
