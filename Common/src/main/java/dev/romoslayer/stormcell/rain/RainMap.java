package dev.romoslayer.stormcell.rain;

import io.netty.buffer.ByteBuf;

/**
 * How much rain a client should draw around one player: a square grid of rain strengths (0 to 1, the same scale as
 * vanilla's rain level) sampled every {@link #SPACING} blocks, read back with bilinear blending. The server sends one to
 * each player whose game also has Stormcell (see RainMapSync), so that game can draw rain where it is actually falling
 * instead of one strength for its whole view (see ClientRain).
 */
public final class RainMap {
	/** Blocks between two samples. */
	public static final int SPACING = 8;
	/** Samples from the centre to each edge: the map reaches 88 blocks out, past the furthest the rain is drawn. */
	public static final int HALF = 11;
	public static final int SIZE = HALF * 2 + 1;
	/** A map with no samples: the dimension is not Stormcell's, so the client goes back to vanilla rain. */
	public static final RainMap NONE = new RainMap(0, 0, 0, new byte[0]);

	private final int originX;
	private final int originZ;
	private final int size;
	private final byte[] levels;

	/**
	 * @param originX block X of the first sample
	 * @param originZ block Z of the first sample
	 * @param size samples per side (0 for {@link #NONE})
	 * @param levels size x size rain strengths, row by row (Z), 0-255 for 0-1
	 */
	public RainMap(int originX, int originZ, int size, byte[] levels) {
		if (levels.length != size * size) {
			throw new IllegalArgumentException("expected " + size * size + " samples, got " + levels.length);
		}
		this.originX = originX;
		this.originZ = originZ;
		this.size = size;
		this.levels = levels;
	}

	/** Builds a map centred on a block, sampling the rain strength the client should show at each point. */
	public static RainMap around(int blockX, int blockZ, Sampler sampler) {
		int originX = Math.floorDiv(blockX, SPACING) * SPACING - HALF * SPACING;
		int originZ = Math.floorDiv(blockZ, SPACING) * SPACING - HALF * SPACING;
		byte[] levels = new byte[SIZE * SIZE];
		for (int row = 0; row < SIZE; row++) {
			for (int column = 0; column < SIZE; column++) {
				float level = sampler.rainAt(originX + column * SPACING, originZ + row * SPACING);
				levels[row * SIZE + column] = (byte) Math.round(Math.max(0.0F, Math.min(1.0F, level)) * 255.0F);
			}
		}
		return new RainMap(originX, originZ, SIZE, levels);
	}

	@FunctionalInterface
	public interface Sampler {
		float rainAt(int x, int z);
	}

	public boolean isEmpty() {
		return this.size == 0;
	}

	public int originX() {
		return this.originX;
	}

	public int originZ() {
		return this.originZ;
	}

	/** The block in the middle of the map. */
	public int centreX() {
		return this.originX + HALF * SPACING;
	}

	public int centreZ() {
		return this.originZ + HALF * SPACING;
	}

	private float sample(int column, int row) {
		column = Math.max(0, Math.min(this.size - 1, column));
		row = Math.max(0, Math.min(this.size - 1, row));
		return (this.levels[row * this.size + column] & 0xFF) / 255.0F;
	}

	/** The rain strength at a point, blended between the four nearest samples; beyond the edge the edge's value. */
	public float level(double x, double z) {
		if (this.size == 0) {
			return 0.0F;
		}
		double gridX = (x - this.originX) / SPACING;
		double gridZ = (z - this.originZ) / SPACING;
		if (!Double.isFinite(gridX) || !Double.isFinite(gridZ)) {
			return 0.0F;
		}
		gridX = Math.max(0.0, Math.min(this.size - 1, gridX));
		gridZ = Math.max(0.0, Math.min(this.size - 1, gridZ));
		int column = (int) Math.floor(gridX);
		int row = (int) Math.floor(gridZ);
		float fx = (float) (gridX - column);
		float fz = (float) (gridZ - row);
		float top = this.sample(column, row) + (this.sample(column + 1, row) - this.sample(column, row)) * fx;
		float bottom = this.sample(column, row + 1) + (this.sample(column + 1, row + 1) - this.sample(column, row + 1)) * fx;
		return top + (bottom - top) * fz;
	}

	/** The strongest rain sampled within a distance of a point (corners of the square included), for skipping work. */
	public float maxWithin(double x, double z, double distance) {
		float max = 0.0F;
		for (int row = 0; row < this.size; row++) {
			double sampleZ = this.originZ + row * SPACING;
			if (Math.abs(sampleZ - z) > distance + SPACING) {
				continue;
			}
			for (int column = 0; column < this.size; column++) {
				double sampleX = this.originX + column * SPACING;
				if (Math.abs(sampleX - x) <= distance + SPACING) {
					max = Math.max(max, (this.levels[row * this.size + column] & 0xFF) / 255.0F);
				}
			}
		}
		return max;
	}

	public void write(ByteBuf buf) {
		buf.writeInt(this.originX);
		buf.writeInt(this.originZ);
		buf.writeByte(this.size);
		buf.writeBytes(this.levels);
	}

	public static RainMap read(ByteBuf buf) {
		int originX = buf.readInt();
		int originZ = buf.readInt();
		int size = buf.readUnsignedByte();
		if (size > 64) {
			throw new IllegalArgumentException("rain map too large: " + size);
		}
		byte[] levels = new byte[size * size];
		buf.readBytes(levels);
		return new RainMap(originX, originZ, size, levels);
	}

	public boolean sameAs(RainMap other) {
		return other != null && this.originX == other.originX && this.originZ == other.originZ && this.size == other.size
				&& java.util.Arrays.equals(this.levels, other.levels);
	}
}
