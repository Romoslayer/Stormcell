package dev.romoslayer.stormcell.rain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.romoslayer.stormcell.config.StormcellConfig;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RainMapTest {
	@TempDir
	Path configDir;

	@BeforeEach
	void setUp() {
		StormcellConfig.load(this.configDir);
		ClientRain.reset();
	}

	@AfterEach
	void tearDown() {
		ClientRain.reset();
	}

	/** Rain falling east of x = 100, fading in over 40 blocks: a storm edge. */
	private static float edge(int x, int z) {
		return Math.max(0.0F, Math.min(1.0F, (x - 100) / 40.0F));
	}

	@Test
	void theMapFollowsTheRainAndCoversTheDrawDistance() {
		RainMap map = RainMap.around(110, -37, RainMapTest::edge);
		assertTrue(Math.abs(map.centreX() - 110) < RainMap.SPACING && Math.abs(map.centreZ() + 37) < RainMap.SPACING);
		assertTrue(RainMap.HALF * RainMap.SPACING >= new StormcellConfig.Rendering().rainDrawDistance + 2 * RainMap.SPACING,
				"the map reaches past the default draw distance");
		for (int x = 50; x <= 170; x += 3) {
			assertEquals(edge(x, 0), map.level(x, -37), 0.08F, "at x " + x + " (samples a few blocks apart round off the corners of the edge)");
		}
		assertEquals(0.0F, map.maxWithin(40, -37, 30), 1.0E-6F, "dry well west of the edge");
		assertEquals(1.0F, map.maxWithin(110, -37, 64), 1.0E-6F, "full rain within reach");
		// beyond the map the edge value carries on rather than dropping to 0
		assertEquals(1.0F, map.level(10_000, -37), 1.0E-6F);
	}

	@Test
	void farColumnsStillFaceTheCamera() {
		for (int dx = -64; dx <= 64; dx++) {
			for (int dz = -64; dz <= 64; dz++) {
				int x = RainColumns.tableX(dx, dz);
				int z = RainColumns.tableZ(dx, dz);
				assertTrue(Math.abs(x) <= RainColumns.TABLE_REACH && Math.abs(z) <= RainColumns.TABLE_REACH, dx + "," + dz);
				if (Math.abs(dx) <= RainColumns.TABLE_REACH && Math.abs(dz) <= RainColumns.TABLE_REACH) {
					assertEquals(dx, x, "vanilla's range is untouched");
					assertEquals(dz, z);
				} else {
					assertTrue(x != 0 || z != 0, "never the camera's own column");
					double angle = Math.atan2(dz, dx) - Math.atan2(z, x);
					angle = Math.abs(Math.atan2(Math.sin(angle), Math.cos(angle)));
					assertTrue(angle < 0.04, "same direction at " + dx + "," + dz + ": " + x + "," + z);
				}
			}
		}
	}

	@Test
	void mapsSurviveTheNetwork() {
		RainMap map = RainMap.around(-5000, 12345, (x, z) -> (x * 31 + z * 17 & 255) / 255.0F);
		ByteBuf buf = Unpooled.buffer();
		map.write(buf);
		assertTrue(buf.readableBytes() < 800, "small: " + buf.readableBytes() + " bytes");
		RainMap copy = RainMap.read(buf);
		assertTrue(copy.sameAs(map));
		assertEquals(0, buf.readableBytes());
		ByteBuf none = Unpooled.buffer();
		RainMap.NONE.write(none);
		assertTrue(RainMap.read(none).isEmpty());
	}

	@Test
	void theClientBlendsANewMapInInsteadOfJumping() {
		long t0 = 1_000_000_000_000L;
		assertFalse(ClientRain.active(t0), "nothing received yet: vanilla rain");
		RainMap dry = RainMap.around(0, 0, (x, z) -> 0.0F);
		RainMap wet = RainMap.around(0, 0, (x, z) -> 1.0F);
		ClientRain.received(dry, t0);
		assertTrue(ClientRain.active(t0));
		assertEquals(0.0F, ClientRain.level(0, 0, t0), 1.0E-6F);
		ClientRain.received(wet, t0 + 2_000_000_000L);
		assertEquals(0.0F, ClientRain.level(0, 0, t0 + 2_000_000_000L), 1.0E-6F, "starts from what was on screen");
		assertEquals(0.5F, ClientRain.level(0, 0, t0 + 2_500_000_000L), 0.01F, "half way through the blend");
		// a third map half way through: the new blend starts from the half-blended picture, not from either map
		ClientRain.received(dry, t0 + 2_500_000_000L);
		assertEquals(0.5F, ClientRain.level(0, 0, t0 + 2_500_000_000L), 0.01F);
		assertEquals(0.0F, ClientRain.level(0, 0, t0 + 3_600_000_000L), 1.0E-6F);
		assertTrue(ClientRain.active(t0 + 3_600_000_000L));
		assertFalse(ClientRain.active(t0 + 9_000_000_000L), "stale maps are ignored");
		ClientRain.received(wet, t0 + 10_000_000_000L);
		ClientRain.received(RainMap.NONE, t0 + 10_100_000_000L);
		assertFalse(ClientRain.active(t0 + 10_100_000_000L), "an empty map hands the rain back to vanilla");
		ClientRain.received(wet, t0 + 11_000_000_000L);
		StormcellConfig.get().rendering.drawRainWhereItFalls = false;
		assertFalse(ClientRain.active(t0 + 11_000_000_000L), "switched off on the client");
	}
}
