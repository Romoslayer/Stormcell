package dev.romoslayer.stormcell.client.mixin;

import dev.romoslayer.stormcell.client.LegacyRain;
import dev.romoslayer.stormcell.rain.ClientRain;
import dev.romoslayer.stormcell.rain.RainTiming;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Minecraft 1.20.x client, only with a rain map from a Stormcell server (ClientRain.active): rain and snow are drawn
 * where they are falling (LegacyRain) instead of by vanilla. Hooked at the rain level lookup, so a dimension whose own
 * effects draw its weather (a NeoForge/Forge hook just before it) keeps doing so; without a map vanilla runs as usual.
 */
@Mixin(LevelRenderer.class)
abstract class RainRendererMixin {
	@Shadow
	private int ticks;

	@Inject(method = "renderSnowAndRain", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getRainLevel(F)F"),
			cancellable = true)
	private void stormcell$rainWhereItFalls(LightTexture lightTexture, float partialTick, double camX, double camY, double camZ, CallbackInfo info) {
		if (ClientRain.active()) {
			int columns = LegacyRain.render(lightTexture, this.ticks, partialTick, camX, camY, camZ);
			if (RainTiming.ENABLED) {
				RainTiming.stop(columns, true);
			}
			info.cancel();
		}
	}

	// Development only (-Dstormcell.devRainTiming=true): the time spent drawing rain, ours or vanilla's (counted as 0 columns)
	@Inject(method = "renderSnowAndRain", at = @At("HEAD"))
	private void stormcell$timeRain(LightTexture lightTexture, float partialTick, double camX, double camY, double camZ, CallbackInfo info) {
		if (RainTiming.ENABLED) {
			RainTiming.start();
		}
	}

	@Inject(method = "renderSnowAndRain", at = @At("RETURN"))
	private void stormcell$timeVanillaRain(LightTexture lightTexture, float partialTick, double camX, double camY, double camZ, CallbackInfo info) {
		if (RainTiming.ENABLED) {
			RainTiming.stop(0, false);
		}
	}
}
