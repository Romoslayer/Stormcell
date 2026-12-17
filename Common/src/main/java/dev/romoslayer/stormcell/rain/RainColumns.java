package dev.romoslayer.stormcell.rain;

/**
 * Vanilla turns each rain column to face the camera with a 32 x 32 table indexed by the column's offset from the camera
 * (up to 16 blocks each way), which is all the further vanilla draws rain. When Stormcell draws rain further out, an
 * offset beyond the table is scaled back along the same direction, so the column still faces the camera.
 */
public final class RainColumns {
	/** The largest offset the vanilla table covers safely on both sides. */
	public static final int TABLE_REACH = 15;

	private RainColumns() {
	}

	/** The X offset to look up for a column at (dx, dz) from the camera. */
	public static int tableX(int dx, int dz) {
		return fit(dx, dz);
	}

	/** The Z offset to look up for a column at (dx, dz) from the camera. */
	public static int tableZ(int dx, int dz) {
		return fit(dz, dx);
	}

	/**
	 * How sparse the columns are at an offset from the camera: every block within 12, then every 2nd block out to 32
	 * and every 4th beyond (each drawn that much wider), which keeps rain 48 blocks out to a few times vanilla's cost.
	 */
	public static int stride(int dx, int dz) {
		int reach = Math.max(Math.abs(dx), Math.abs(dz));
		return reach <= 12 ? 1 : reach <= 32 ? 2 : 4;
	}

	/**
	 * How opaque a column is before the local rain strength: vanilla's own fade near the camera, and far-off columns,
	 * which stand for several and are seen through a long stretch of falling rain, drawn stronger instead of fainter.
	 */
	public static float opacity(float vanilla, int stride) {
		return stride <= 1 ? vanilla : Math.min(1.0F, 0.6F + 0.1F * stride);
	}

	/**
	 * How strongly a column's rain shows: the rain strength itself near the camera; far off, moderate rain is lifted
	 * (strength^0.7) so a storm's body reads as a curtain rather than only its heavy core.
	 */
	public static float strength(float level, int stride) {
		return stride <= 1 ? level : (float) Math.pow(Math.max(0.0F, level), 0.7);
	}

	/**
	 * The colour of a column (ARGB): vanilla's white near the camera, turning grey from 24 to 72 blocks out, as rain
	 * looks from a distance.
	 */
	public static int color(float alpha, int dx, int dz) {
		int reach = Math.max(Math.abs(dx), Math.abs(dz));
		float grey = Math.max(0.0F, Math.min(1.0F, (reach - 24) / 48.0F));
		int r = Math.round(255 - grey * (255 - 150));
		int g = Math.round(255 - grey * (255 - 156));
		int b = Math.round(255 - grey * (255 - 166));
		int a = Math.round(Math.max(0.0F, Math.min(1.0F, alpha)) * 255.0F);
		return a << 24 | r << 16 | g << 8 | b;
	}

	/** Whether a column is drawn at its stride (the grid is fixed to the world, so it does not shimmer as the camera moves). */
	public static boolean drawn(int x, int z, int dx, int dz) {
		int stride = stride(dx, dz);
		return Math.floorMod(x, stride) == 0 && Math.floorMod(z, stride) == 0;
	}

	private static int fit(int value, int other) {
		int reach = Math.max(Math.abs(value), Math.abs(other));
		if (reach <= TABLE_REACH) {
			return value;
		}
		return Math.round(value * (float) TABLE_REACH / reach);
	}
}
