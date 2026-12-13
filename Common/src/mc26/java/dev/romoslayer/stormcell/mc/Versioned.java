package dev.romoslayer.stormcell.mc;

import com.google.gson.JsonObject;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.serialization.JsonOps;
import java.util.function.Predicate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.animal.equine.SkeletonHorse;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The few Minecraft calls whose names or shapes differ between the Minecraft versions Stormcell supports. Each version
 * folder (Common/src/mc20, mc21, mc26) has its own copy of this class with the same methods; this one is for 26.x.
 */
public final class Versioned {
	private Versioned() {
	}

	/** A registry key as "namespace:path". */
	public static String id(ResourceKey<?> key) {
		return key.identifier().toString();
	}

	/** A dimension key from "namespace:path". */
	public static ResourceKey<Level> dimension(String id) {
		return ResourceKey.create(Registries.DIMENSION, Identifier.parse(id));
	}

	/** An entity type's registry path, such as "fox". */
	public static String entityTypePath(EntityType<?> type) {
		return type.builtInRegistryHolder().key().identifier().getPath();
	}

	/** A biome tag from "namespace:path", or null if the text is not a valid id. */
	public static @Nullable TagKey<Biome> biomeTag(String id) {
		Identifier tag = Identifier.tryParse(id);
		return tag == null ? null : TagKey.create(Registries.BIOME, tag);
	}

	/** The advance_weather game rule (doWeatherCycle before 26.x). */
	public static boolean advancesWeather(ServerLevel level) {
		return level.getGameRules().get(GameRules.ADVANCE_WEATHER);
	}

	/** The spawn_mobs game rule (doMobSpawning before 26.x). */
	public static boolean spawnsMobs(ServerLevel level) {
		return level.getGameRules().get(GameRules.SPAWN_MOBS);
	}

	public static int minY(LevelHeightAccessor level) {
		return level.getMinY();
	}

	public static int maxY(LevelHeightAccessor level) {
		return level.getMaxY();
	}

	/** What a biome lets fall at a spot (rain, snow or nothing). */
	public static Biome.Precipitation precipitationAt(Biome biome, BlockPos pos, int seaLevel) {
		return biome.getPrecipitationAt(pos, seaLevel);
	}

	public static boolean warmEnoughToRain(Biome biome, BlockPos pos, int seaLevel) {
		return biome.warmEnoughToRain(pos, seaLevel);
	}

	public static boolean coldEnoughToSnow(Biome biome, BlockPos pos, int seaLevel) {
		return biome.coldEnoughToSnow(pos, seaLevel);
	}

	/** Whether this dimension has weather at all (skylight; not the Nether or the End). */
	public static boolean canHaveWeather(ServerLevel level) {
		return level.canHaveWeather();
	}

	/** The time of day that drives the day/night cycle, in ticks. */
	public static long dayTime(ServerLevel level) {
		return level.getOverworldClockTime();
	}

	/** The level a player is in. */
	public static ServerLevel level(ServerPlayer player) {
		return player.level();
	}

	/** The dimension a player joins in. */
	public static ResourceKey<Level> dimension(ClientboundLoginPacket packet) {
		return packet.commonPlayerSpawnInfo().dimension();
	}

	/** The dimension a player respawns or travels into. */
	public static ResourceKey<Level> dimension(ClientboundRespawnPacket packet) {
		return packet.commonPlayerSpawnInfo().dimension();
	}

	/** Whether the game runs at its normal pace (not frozen or stepped with /tick). */
	public static boolean ticksNormally(MinecraftServer server) {
		return server.tickRateManager().runsNormally();
	}

	/** A biome as the server sends it to clients (its data-pack climate, before any mod shifts it), as JSON. */
	public static JsonObject encodeForNetwork(Biome biome, RegistryAccess registries) {
		return Biome.NETWORK_CODEC.encodeStart(registries.createSerializationContext(JsonOps.INSTANCE), biome).getOrThrow().getAsJsonObject();
	}

	/** A decimal command argument between min and max. */
	public static ArgumentType<Double> doubleArg(double min, double max) {
		return Release.doubleArg(min, max);
	}

	/** Who may use /stormcell: operators at the game-master level. */
	public static Predicate<CommandSourceStack> operators() {
		return Release.operators();
	}

	/** The stop-sound packet that cuts a dust storm's wind (the elytra sound, weather category) off. */
	public static ClientboundStopSoundPacket stopDustWind() {
		return new ClientboundStopSoundPacket(SoundEvents.ELYTRA_FLYING.location(), SoundSource.WEATHER);
	}

	/** Whether a stop-sound packet is the one that cuts the dust storm wind off. */
	public static boolean isDustWindStop(ClientboundStopSoundPacket packet) {
		return packet.getSource() == SoundSource.WEATHER && SoundEvents.ELYTRA_FLYING.location().equals(packet.getName());
	}

	/** Whether a block is a lightning rod. */
	public static boolean isLightningRod(BlockState state) {
		return state.is(BlockTags.LIGHTNING_RODS);
	}

	/** Spawns a skeleton horse trap at a spot, as vanilla's thunder tick does. */
	public static void spawnSkeletonTrap(ServerLevel level, BlockPos pos) {
		SkeletonHorse horse = EntityTypes.SKELETON_HORSE.create(level, EntitySpawnReason.EVENT);
		if (horse != null) {
			horse.setTrap(true);
			horse.setAge(0);
			horse.setPos(pos.getX(), pos.getY(), pos.getZ());
			level.addFreshEntity(horse);
		}
	}

	/** Strikes lightning at a spot. A visual-only bolt starts no fires and hurts nothing. */
	public static void strikeLightning(ServerLevel level, BlockPos pos, boolean visualOnly) {
		LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.EVENT);
		if (bolt != null) {
			bolt.snapTo(Vec3.atBottomCenterOf(pos));
			bolt.setVisualOnly(visualOnly);
			level.addFreshEntity(bolt);
		}
	}

	/**
	 * The biome the world generator puts at a block (never loads chunks). Above the terrain it is always the surface
	 * biome, never a cave biome.
	 */
	public static Holder<Biome> uncachedBiome(ServerLevel level, int x, int y, int z) {
		return Release.uncachedBiome(level, x, y, z);
	}

	/** Terrain height at a block column from the world generator (the first free block above the ground). */
	public static int surfaceHeight(ServerLevel level, int x, int z) {
		return Release.surfaceHeight(level, x, z);
	}
}
