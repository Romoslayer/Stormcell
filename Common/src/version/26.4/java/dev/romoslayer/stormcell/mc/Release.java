package dev.romoslayer.stormcell.mc;

import com.mojang.brigadier.arguments.ArgumentType;
import java.util.function.Predicate;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.DoubleArgument;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The calls that differ between 26.x releases (here 26.4, which moved the permission levels, takes biome lookups in
 * block coordinates, renamed the generator's height query and accepts only its own wrapped
 * argument types); see Versioned for the rest.
 */
public final class Release {
	private Release() {
	}

	/** A decimal command argument between min and max. */
	public static ArgumentType<Double> doubleArg(double min, double max) {
		return DoubleArgument.doubleArg(min, max);
	}

	public static Predicate<CommandSourceStack> operators() {
		return Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS);
	}

	public static Holder<Biome> uncachedBiome(ServerLevel level, int x, int y, int z) {
		return level.getUncachedBiome(x, y, z);
	}

	public static int surfaceHeight(ServerLevel level, int x, int z) {
		return level.getChunkSource().getGenerator().getFirstFreeHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, level.getChunkSource().randomState());
	}
}
