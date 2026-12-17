package dev.romoslayer.stormcell.client.mixin;

import dev.romoslayer.stormcell.rain.ClientRain;
import dev.romoslayer.stormcell.rain.RainSounds;
import dev.romoslayer.stormcell.rain.RainTiming;
import dev.romoslayer.stormcell.util.Maths;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Minecraft 1.20/1.21 client, only with a rain map: rain falling a few dozen blocks away is heard (see RainSounds). */
@Mixin(LevelRenderer.class)
abstract class RainSoundMixin {
	@Unique
	private int stormcell$rainSoundTicks;

	@Inject(method = "tickRain", at = @At("TAIL"))
	private void stormcell$nearbyRain(Camera camera, CallbackInfo info) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null || ++this.stormcell$rainSoundTicks % 3 != 0 || !ClientRain.active()) {
			return;
		}
		Vec3 position = camera.getPosition();
		RainSounds.Sound sound = RainSounds.nearby(position.x, position.z, level.getRainLevel(1.0F), ClientRain::level);
		if (sound == null) {
			return;
		}
		BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, BlockPos.containing(sound.x(), position.y, sound.z()));
		if (level.getBiome(ground).value().getPrecipitationAt(ground) != Biome.Precipitation.RAIN) {
			return;  // snow falls silently, and nothing falls in deserts
		}
		int y = Maths.clamp(ground.getY(), Mth.floor(position.y) - 6, Mth.floor(position.y) + 2);
		level.playLocalSound(new BlockPos(ground.getX(), y, ground.getZ()), SoundEvents.WEATHER_RAIN, SoundSource.WEATHER, sound.volume(), 1.0F, false);
		if (RainTiming.ENABLED) {
			RainTiming.sound();
		}
	}
}
