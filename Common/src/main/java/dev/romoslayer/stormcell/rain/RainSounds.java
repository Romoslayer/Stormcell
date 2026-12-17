package dev.romoslayer.stormcell.rain;

import org.jspecify.annotations.Nullable;

/**
 * Client side, with a rain map: rain falling nearby is heard before it arrives. Vanilla only plays rain sounds from
 * the few blocks round the camera, and a quiet sound is inaudible beyond 16 blocks, so the rain a few dozen blocks away
 * is played from close by, in its direction, at a volume that falls with its distance. While it rains where the player
 * stands, vanilla's own rain sounds take over.
 */
public final class RainSounds {
	/** Rain strength from which vanilla treats the spot as raining (and plays its own rain sounds). */
	static final float VANILLA_RAINING = 0.2F;
	/** How far off rain is listened for (blocks). */
	static final int REACH = 48;
	/** Where the sound is placed, at most this far from the camera, so it is never cut off. */
	static final double SOURCE_DISTANCE = 6.0;
	private static final int DIRECTIONS = 16;

	private RainSounds() {
	}

	@FunctionalInterface
	public interface Levels {
		float at(double x, double z);
	}

	/** Where to play a nearby rain sound from, and how loud. */
	public record Sound(double x, double z, float volume) {
	}

	/**
	 * The rain to be heard round a camera, or null when there is none worth hearing or it already rains at the camera.
	 *
	 * @param here the rain strength vanilla is showing at the camera
	 */
	public static @Nullable Sound nearby(double x, double z, float here, Levels levels) {
		if (here >= VANILLA_RAINING) {
			return null;
		}
		double bestWeight = 0.0;
		double bestAngle = 0.0;
		for (int direction = 0; direction < DIRECTIONS; direction++) {
			double angle = direction * 2.0 * Math.PI / DIRECTIONS;
			for (int distance = 8; distance <= REACH; distance += 8) {
				float level = levels.at(x + Math.cos(angle) * distance, z + Math.sin(angle) * distance);
				double weight = level * (1.0 - distance / (REACH + 8.0));
				if (weight > bestWeight) {
					bestWeight = weight;
					bestAngle = angle;
				}
			}
		}
		if (bestWeight < 0.04) {
			return null;
		}
		float volume = (float) Math.min(0.2, 0.25 * bestWeight);
		return new Sound(x + Math.cos(bestAngle) * SOURCE_DISTANCE, z + Math.sin(bestAngle) * SOURCE_DISTANCE, volume);
	}
}
