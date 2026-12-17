package dev.romoslayer.stormcell.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.romoslayer.stormcell.rain.ClientRain;
import dev.romoslayer.stormcell.rain.RainColumns;
import dev.romoslayer.stormcell.rain.RainTiming;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 26.x client, only with a rain map from a Stormcell server (ClientRain.active): rain is drawn where it is falling.
 * The renderer runs whenever there is rain within the draw distance (not only overhead), reaches out to the configured
 * distance instead of the Weather Radius option (fewer, wider columns far off), skips dry columns, and gives each
 * column the strength of the rain at its own spot. Without a map every hook hands back vanilla's value.
 * The column-building method is prepareInstances in 26.3 and 26.4 and renderInstances in 26.2 (same code).
 */
@Mixin(WeatherEffectRenderer.class)
abstract class RainRendererMixin {
	/** Above any camera's range, so vanilla draws a zero-height column, which it skips. */
	private static final int SKIPPED_HEIGHT = 1 << 20;
	/** Whether this frame's rain comes from the rain map: decided once per frame, read for every column. */
	private boolean stormcell$active;

	@ModifyExpressionValue(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getRainLevel(F)F"))
	private float stormcell$rainNearby(float rainLevel, @Local(argsOnly = true) Vec3 camera) {
		this.stormcell$active = ClientRain.active();
		if (!this.stormcell$active) {
			return rainLevel;
		}
		return ClientRain.maxWithin(camera.x, camera.z, ClientRain.drawDistance());
	}

	@ModifyExpressionValue(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/OptionInstance;get()Ljava/lang/Object;"))
	private Object stormcell$drawDistance(Object radius) {
		if (!this.stormcell$active || !(radius instanceof Integer vanilla)) {
			return radius;
		}
		return Math.max(vanilla, ClientRain.drawDistance());
	}

	// Columns that are dry, or between the sparser far-off columns, are skipped before vanilla does any work on them:
	// a terrain height above the camera's whole range makes the column zero blocks tall, which vanilla leaves out.
	@WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/multiplayer/ClientLevel;getHeight(Lnet/minecraft/world/level/levelgen/Heightmap$Types;II)I"))
	private int stormcell$skipColumns(ClientLevel level, Heightmap.Types type, int x, int z, Operation<Integer> original,
			@Local(argsOnly = true) Vec3 camera) {
		if (this.stormcell$active) {
			int dx = x - (int) Math.floor(camera.x);
			int dz = z - (int) Math.floor(camera.z);
			if (!RainColumns.drawn(x, z, dx, dz) || ClientRain.level(x + 0.5, z + 0.5) < 0.004F) {
				return SKIPPED_HEIGHT;
			}
		}
		return original.call(level, type, x, z);
	}

	// Far-off columns stand for the ones skipped around them, so they are drawn that much wider
	@ModifyConstant(method = {"prepareInstances", "renderInstances"}, constant = @Constant(floatValue = 2.0F))
	private float stormcell$widenFarColumns(float half, @Local WeatherEffectRenderer.ColumnInstance column, @Local(argsOnly = true) Vec3 camera) {
		if (!this.stormcell$active) {
			return half;
		}
		return half / RainColumns.stride(column.x() - (int) Math.floor(camera.x), column.z() - (int) Math.floor(camera.z));
	}

	// Each column's colour: vanilla's white scaled by the rain at its own spot near the camera; far off a stronger,
	// greying curtain (RainColumns)
	@WrapOperation(method = {"prepareInstances", "renderInstances"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ARGB;white(F)I"))
	private int stormcell$localStrength(float alpha, Operation<Integer> original, @Local WeatherEffectRenderer.ColumnInstance column,
			@Local(argsOnly = true, ordinal = 1) float intensity, @Local(argsOnly = true) Vec3 camera) {
		if (!this.stormcell$active || intensity <= 0.0F) {
			return original.call(alpha);
		}
		int dx = column.x() - (int) Math.floor(camera.x);
		int dz = column.z() - (int) Math.floor(camera.z);
		int stride = RainColumns.stride(dx, dz);
		float level = ClientRain.level(column.x() + 0.5, column.z() + 0.5);
		return RainColumns.color(RainColumns.opacity(alpha / intensity, stride) * RainColumns.strength(level, stride), dx, dz);
	}

	// A wider far-off column repeats the rain texture across its width instead of stretching it, so the streaks stay thin
	@ModifyConstant(method = {"prepareInstances", "renderInstances"}, constant = @Constant(floatValue = 1.0F, ordinal = 1))
	private float stormcell$tileFarColumns(float width, @Local WeatherEffectRenderer.ColumnInstance column, @Local(argsOnly = true) Vec3 camera) {
		if (!this.stormcell$active) {
			return width;
		}
		return width * RainColumns.stride(column.x() - (int) Math.floor(camera.x), column.z() - (int) Math.floor(camera.z));
	}

	// Development only (-Dstormcell.devRainTiming=true): the time spent collecting and building the rain columns
	@Inject(method = "extractRenderState", at = @At("HEAD"))
	private void stormcell$timeStart(CallbackInfo info) {
		if (RainTiming.ENABLED) {
			RainTiming.start();
		}
	}

	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void stormcell$timeCollect(ClientLevel level, float partialTicks, Vec3 camera, WeatherRenderState state, CallbackInfo info) {
		if (RainTiming.ENABLED) {
			RainTiming.stop(state.rainColumns.size() + state.snowColumns.size(), this.stormcell$active);
		}
	}

	@Inject(method = "prepare", at = @At("HEAD"), require = 0)  // 26.2 calls this step render
	private void stormcell$timePrepareStart(CallbackInfo info) {
		if (RainTiming.ENABLED) {
			RainTiming.start();
		}
	}

	@Inject(method = "prepare", at = @At("TAIL"), require = 0)
	private void stormcell$timePrepare(CallbackInfo info) {
		if (RainTiming.ENABLED) {
			RainTiming.stop(-1, this.stormcell$active);
		}
	}

	// The column's facing comes from a table indexed by its offset from the camera, which only covers vanilla's 16
	// blocks: the two camera positions read for that index are shifted so the offset is scaled back into the table.
	@ModifyExpressionValue(method = {"prepareInstances", "renderInstances"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;floor(D)I", ordinal = 0))
	private int stormcell$tableZ(int cameraZ, @Local WeatherEffectRenderer.ColumnInstance column, @Local(argsOnly = true) Vec3 camera) {
		int dx = column.x() - (int) Math.floor(camera.x);
		int dz = column.z() - cameraZ;
		return column.z() - RainColumns.tableZ(dx, dz);
	}

	@ModifyExpressionValue(method = {"prepareInstances", "renderInstances"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;floor(D)I", ordinal = 1))
	private int stormcell$tableX(int cameraX, @Local WeatherEffectRenderer.ColumnInstance column, @Local(argsOnly = true) Vec3 camera) {
		int dx = column.x() - cameraX;
		int dz = column.z() - (int) Math.floor(camera.z);
		return column.x() - RainColumns.tableX(dx, dz);
	}
}
