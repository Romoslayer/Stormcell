package dev.romoslayer.stormcell.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.romoslayer.stormcell.rain.RainSounds;
import org.junit.jupiter.api.Test;

class DistantThunderTest {
	@Test
	void farThunderIsQuieterDeeperAndLater() {
		assertNull(DistantThunder.rumble(200, 256, 1500), "close enough to hear the bolt itself");
		assertNull(DistantThunder.rumble(1600, 256, 1500), "out of hearing");
		DistantThunder.Rumble near = DistantThunder.rumble(300, 256, 1500);
		DistantThunder.Rumble far = DistantThunder.rumble(1400, 256, 1500);
		assertNotNull(near);
		assertNotNull(far);
		assertTrue(near.volume() > far.volume() && near.volume() <= 1.0F && far.volume() > 0.0F);
		assertTrue(near.pitch() > far.pitch() && far.pitch() >= 0.5F);
		// sound travels 343 blocks a second: 1 km away is heard about 3 seconds later
		assertEquals(58, DistantThunder.rumble(1000, 256, 1500).delayTicks());
		assertNull(DistantThunder.rumble(300, 256, 0), "switched off by a zero range");
	}

	@Test
	void rainNearbyIsHeardFromItsDirection() {
		// raining from 20 blocks east of the camera onwards
		RainSounds.Levels east = (x, z) -> x >= 20 ? 0.8F : 0.0F;
		RainSounds.Sound sound = RainSounds.nearby(0, 0, 0.0F, east);
		assertNotNull(sound);
		assertTrue(sound.x() > 3 && Math.abs(sound.z()) < 3, "from the east: " + sound);
		assertTrue(sound.volume() > 0.0F && sound.volume() <= 0.2F);
		assertNull(RainSounds.nearby(0, 0, 0.5F, east), "vanilla plays the rain where it rains on the player");
		assertNull(RainSounds.nearby(0, 0, 0.0F, (x, z) -> 0.0F), "nothing to hear");
		RainSounds.Sound closer = RainSounds.nearby(0, 0, 0.0F, (x, z) -> x >= 8 ? 0.8F : 0.0F);
		assertTrue(closer.volume() > sound.volume(), "closer rain is louder");
	}
}
