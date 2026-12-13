package dev.romoslayer.stormcell.mc;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import java.util.function.Predicate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;

/** The calls that differ between 26.x releases (here 26.3, before the 26.4 rework); see Versioned for the rest. */
public final class Release {
	private Release() {
	}

	/** A decimal command argument between min and max. */
	public static ArgumentType<Double> doubleArg(double min, double max) {
		return DoubleArgumentType.doubleArg(min, max);
	}

	public static Predicate<CommandSourceStack> operators() {
		return Commands.hasPermission(Commands.LEVEL_GAMEMASTERS);
	}

	public static Holder<Biome> uncachedBiome(ServerLevel level, int x, int y, int z) {
		return level.getUncachedNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z));
	}

	public static int surfaceHeight(ServerLevel level, int x, int z) {
		return level.getChunkSource().getGenerator().getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, level.getChunkSource().randomState());
	}
}
