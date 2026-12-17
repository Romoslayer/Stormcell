package dev.romoslayer.stormcell.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.romoslayer.stormcell.rain.ClientRain;
import dev.romoslayer.stormcell.rain.RainColumns;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Minecraft 1.21.x client, only with a rain map (ClientRain.active): draws rain and snow where they are falling, in
 * place of vanilla's LevelRenderer.renderSnowAndRain (same textures, shader and streak animation). Columns reach out
 * to the configured draw distance, sparser and wider far off (RainColumns), each at the strength of the rain at its
 * own spot.
 */
public final class LegacyRain {
	private static final ResourceLocation RAIN = ResourceLocation.withDefaultNamespace("textures/environment/rain.png");
	private static final ResourceLocation SNOW = ResourceLocation.withDefaultNamespace("textures/environment/snow.png");

	private LegacyRain() {
	}

	/** @return the rain and snow columns drawn */
	public static int render(LightTexture lightTexture, int ticks, float partialTick, double camX, double camY, double camZ) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return 0;
		}
		int radius = ClientRain.drawDistance();
		int cx = Mth.floor(camX);
		int cy = Mth.floor(camY);
		int cz = Mth.floor(camZ);
		lightTexture.turnOnLightLayer();
		Tesselator tesselator = Tesselator.getInstance();
		RenderSystem.disableCull();
		RenderSystem.enableBlend();
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(Minecraft.useShaderTransparency());
		RenderSystem.setShader(GameRenderer::getParticleShader);
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		float time = ticks + partialTick;
		int columns = 0;
		// rain first, then snow, each in one draw
		for (int pass = 0; pass < 2; pass++) {
			Biome.Precipitation wanted = pass == 0 ? Biome.Precipitation.RAIN : Biome.Precipitation.SNOW;
			BufferBuilder builder = null;
			for (int z = cz - radius; z <= cz + radius; z++) {
				for (int x = cx - radius; x <= cx + radius; x++) {
					int dx = x - cx;
					int dz = z - cz;
					if (!RainColumns.drawn(x, z, dx, dz)) {
						continue;
					}
					float strength = ClientRain.level(x + 0.5, z + 0.5);
					if (strength < 0.004F) {
						continue;
					}
					pos.set(x, camY, z);
					Biome biome = level.getBiome(pos).value();
					if (!biome.hasPrecipitation()) {
						continue;
					}
					int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
					int bottom = Math.max(cy - radius, ground);
					int top = Math.max(cy + radius, ground);
					if (bottom == top) {
						continue;
					}
					pos.set(x, bottom, z);
					if (biome.getPrecipitationAt(pos) != wanted) {
						continue;
					}
					if (builder == null) {
						RenderSystem.setShaderTexture(0, pass == 0 ? RAIN : SNOW);
						builder = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
					}
					columns++;
					int stride = RainColumns.stride(dx, dz);
					double relX = x + 0.5 - camX;
					double relZ = z + 0.5 - camZ;
					double distance = Math.sqrt(relX * relX + relZ * relZ);
					// half-width across the line of sight, as vanilla's facing table, times the stride
					double halfX = distance < 1.0E-4 ? 0.5 : -relZ / distance * 0.5 * stride;
					double halfZ = distance < 1.0E-4 ? 0.0 : relX / distance * 0.5 * stride;
					float fade = (float) Math.min(1.0, distance * distance / ((double) radius * radius));
					float vanilla = pass == 0 ? 1.0F - 0.5F * fade : 0.8F - 0.3F * fade;
					float alpha = RainColumns.opacity(vanilla, stride) * RainColumns.strength(strength, stride);
					int color = RainColumns.color(alpha, dx, dz);
					float a = (color >>> 24) / 255.0F;
					float r = (color >> 16 & 0xFF) / 255.0F;
					float g = (color >> 8 & 0xFF) / 255.0F;
					float b = (color & 0xFF) / 255.0F;
					RandomSource random = RandomSource.create((long) (x * x * 3121 + x * 45238971 ^ z * z * 418711 + z * 13761));
					pos.set(x, Math.max(ground, cy), z);
					int light = LevelRenderer.getLightColor(level, pos);
					float u0;
					float v0;
					float vScroll;
					if (pass == 0) {
						int offset = x * x * 3121 + x * 45238971 + z * z * 418711 + z * 13761 & 0xFF;
						float speed = 3.0F + random.nextFloat();
						vScroll = -((ticks & 131071) + offset + partialTick) / 32.0F * speed % 32.0F;
						u0 = 0.0F;
						v0 = 0.0F;
					} else {
						vScroll = -((ticks & 511) + partialTick) / 512.0F;
						u0 = (float) (random.nextDouble() + time * 0.01 * (float) random.nextGaussian());
						v0 = (float) (random.nextDouble() + time * (float) random.nextGaussian() * 0.001);
						// snow is lit a little brighter, as vanilla does (block light low, sky light high)
						int sky = light >> 16 & 0xFFFF;
						int block = light & 0xFFFF;
						light = (block * 3 + 240) / 4 | (sky * 3 + 240) / 4 << 16;
					}
					float x0 = (float) (relX - halfX);
					float x1 = (float) (relX + halfX);
					float z0 = (float) (relZ - halfZ);
					float z1 = (float) (relZ + halfZ);
					float yTop = (float) (top - camY);
					float yBottom = (float) (bottom - camY);
					float uLeft = u0;
					float uRight = u0 + stride;
					float vBottom = bottom * 0.25F + vScroll + v0;
					float vTop = top * 0.25F + vScroll + v0;
					builder.addVertex(x0, yTop, z0).setUv(uLeft, vBottom).setColor(r, g, b, a).setLight(light);
					builder.addVertex(x1, yTop, z1).setUv(uRight, vBottom).setColor(r, g, b, a).setLight(light);
					builder.addVertex(x1, yBottom, z1).setUv(uRight, vTop).setColor(r, g, b, a).setLight(light);
					builder.addVertex(x0, yBottom, z0).setUv(uLeft, vTop).setColor(r, g, b, a).setLight(light);
				}
			}
			if (builder != null) {
				MeshData mesh = builder.build();
				if (mesh != null) {
					BufferUploader.drawWithShader(mesh);
				}
			}
		}
		RenderSystem.enableCull();
		RenderSystem.disableBlend();
		RenderSystem.depthMask(true);
		lightTexture.turnOffLightLayer();
		return columns;
	}
}
