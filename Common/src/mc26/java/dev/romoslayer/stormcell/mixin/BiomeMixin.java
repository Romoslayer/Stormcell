package dev.romoslayer.stormcell.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.romoslayer.stormcell.world.GroundTemperature;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Latitude in the temperature of a block on the server (rain or snow, snow cover, ice); see GroundTemperature. */
@Mixin(Biome.class)
abstract class BiomeMixin {
	@ModifyReturnValue(method = "getTemperature(Lnet/minecraft/core/BlockPos;I)F", at = @At("RETURN"))
	private float stormcell$latitude(float temperature, BlockPos pos, int seaLevel) {
		return GroundTemperature.adjust(temperature, pos);
	}
}
