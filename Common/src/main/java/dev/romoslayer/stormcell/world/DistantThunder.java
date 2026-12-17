package dev.romoslayer.stormcell.world;

import dev.romoslayer.stormcell.Stormcell;
import dev.romoslayer.stormcell.config.StormcellConfig;
import dev.romoslayer.stormcell.mc.Versioned;
import dev.romoslayer.stormcell.sim.LevelWeather;
import dev.romoslayer.stormcell.sim.StormSystem;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * Thunder heard from afar, so a storm is heard before its rain arrives. A vanilla client only hears a strike it can
 * see (the bolt is sent to players within view of it); players further away, up to {@code distantThunderRange}, are
 * sent a rumble from the strike's direction, quieter and deeper the further off it is, and late by the time sound takes
 * to travel that far (343 blocks a second). Lightning only strikes in chunks near some player, so a thunderstorm far from
 * everyone never strikes at all: for those, strikes are rolled here at the rate the storm would have (same settings as
 * real lightning) and only heard. Works for every player, with or without Stormcell on their client.
 */
public final class DistantThunder {
	/** Speed of sound, blocks per tick. */
	static final double BLOCKS_PER_TICK = 343.0 / 20.0;
	/** How far from the listener the sound is placed: close enough never to be cut off, far enough to come from a side. */
	static final double SOURCE_DISTANCE = 2.0;

	private record Pending(UUID player, Object dimension, double x, double z, long dueTick, float volume, float pitch, long seed) {
	}

	private static final List<Pending> PENDING = new ArrayList<>();
	private static long tick;

	private DistantThunder() {
	}

	public static void reset() {
		PENDING.clear();
		tick = 0;
	}

	/** How loud (0-1) and how deep (pitch) a strike sounds at a distance, or null when it is out of hearing. */
	record Rumble(float volume, float pitch, int delayTicks) {
	}

	static Rumble rumble(double distance, double nearest, double range) {
		if (distance <= nearest || distance > range || range <= nearest) {
			return null;
		}
		double far = (distance - nearest) / (range - nearest);
		float volume = (float) (0.9 * Math.pow(1.0 - far, 1.5) + 0.06);
		float pitch = (float) (0.75 - 0.25 * far);
		return new Rumble(volume, pitch, (int) Math.round(distance / BLOCKS_PER_TICK));
	}

	/** A strike: queues the rumble for every player too far away to hear the bolt itself. */
	public static void struck(ServerLevel level, BlockPos pos) {
		StormcellConfig.Client config = StormcellConfig.get().client;
		if (!config.distantThunder) {
			return;
		}
		// Players this close are sent the bolt and hear vanilla's own thunder
		double nearest = Math.min(256, level.getServer().getPlayerList().getViewDistance() * 16);
		for (ServerPlayer player : level.players()) {
			double dx = pos.getX() + 0.5 - player.getX();
			double dz = pos.getZ() + 0.5 - player.getZ();
			Rumble rumble = rumble(Math.sqrt(dx * dx + dz * dz), nearest, config.distantThunderRange);
			if (rumble != null) {
				PENDING.add(new Pending(player.getUUID(), level.dimension(), pos.getX() + 0.5, pos.getZ() + 0.5, tick + rumble.delayTicks(),
						rumble.volume(), rumble.pitch(), level.getRandom().nextLong()));
			}
		}
	}

	/**
	 * Unheard storms: every second, thunderstorms out of everyone's view but within hearing roll for strikes at the rate
	 * real lightning would have under them, each heard only as a rumble by that player.
	 */
	private static void rollDistantStorms(MinecraftServer server) {
		StormcellConfig config = StormcellConfig.get();
		StormcellConfig.Lightning lightning = config.lightning;
		if (!config.client.distantThunder || !lightning.localizedLightning || lightning.lightningFrequencyMultiplier <= 0.0) {
			return;
		}
		double nearest = Math.min(256, server.getPlayerList().getViewDistance() * 16);
		double threshold = lightning.minimumLightningStormIntensity;
		for (ServerLevel level : server.getAllLevels()) {
			LevelWeather weather = RegionalWeather.weather(level);
			if (weather == null || level.players().isEmpty()) {
				continue;
			}
			for (StormSystem storm : weather.storms()) {
				double peak = storm.intensityAt(storm.x, storm.z);
				if (peak < threshold) {
					continue;
				}
				double core = 0.6 * storm.reach();
				double strength = threshold >= 1.0 ? 1.0 : Math.max(0.0, Math.min(1.0, (peak - threshold) / (1.0 - threshold)));
				double rate = lightning.lightningRateAtMinimum + (lightning.lightningRateAtMaximum - lightning.lightningRateAtMinimum) * strength;
				double chunks = Math.PI * core * core / 256.0;
				double chance = 1.0 - Math.exp(-chunks * Lightning.VANILLA_CHANCE * rate * lightning.lightningFrequencyMultiplier * 20.0);
				for (ServerPlayer player : level.players()) {
					double toCentre = Math.hypot(storm.x - player.getX(), storm.z - player.getZ());
					// Players under or near the storm hear its real strikes (their chunks tick); this is for the others
					if (toCentre - core <= nearest + 64 || toCentre - core > config.client.distantThunderRange
							|| level.getRandom().nextDouble() >= chance) {
						continue;
					}
					double angle = level.getRandom().nextDouble() * 2.0 * Math.PI;
					double along = Math.sqrt(level.getRandom().nextDouble()) * core;
					double x = storm.x + Math.cos(angle) * along;
					double z = storm.z + Math.sin(angle) * along;
					Rumble rumble = rumble(Math.hypot(x - player.getX(), z - player.getZ()), nearest, config.client.distantThunderRange);
					if (rumble != null) {
						PENDING.add(new Pending(player.getUUID(), level.dimension(), x, z, tick + rumble.delayTicks(), rumble.volume(), rumble.pitch(),
								level.getRandom().nextLong()));
					}
				}
			}
		}
	}

	public static void tick(MinecraftServer server) {
		tick++;
		if (tick % 20 == 0) {
			rollDistantStorms(server);
		}
		if (PENDING.isEmpty()) {
			return;
		}
		Iterator<Pending> it = PENDING.iterator();
		while (it.hasNext()) {
			Pending pending = it.next();
			if (pending.dueTick() > tick) {
				continue;
			}
			it.remove();
			ServerPlayer player = server.getPlayerList().getPlayer(pending.player());
			if (player == null || Versioned.level(player).dimension() != pending.dimension()) {
				continue;
			}
			double dx = pending.x() - player.getX();
			double dz = pending.z() - player.getZ();
			double length = Math.max(1.0E-6, Math.sqrt(dx * dx + dz * dz));
			double x = player.getX() + dx / length * SOURCE_DISTANCE;
			double z = player.getZ() + dz / length * SOURCE_DISTANCE;
			player.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.LIGHTNING_BOLT_THUNDER),
					SoundSource.WEATHER, x, player.getEyeY(), z, pending.volume(), pending.pitch(), pending.seed()));
			if (StormcellConfig.get().debug.logClientWeather) {
				Stormcell.LOGGER.info("[client weather] {} at {}, {}: distant thunder from {} blocks, volume {}, pitch {}", player.getScoreboardName(),
						player.getBlockX(), player.getBlockZ(), Math.round(length), String.format("%.2f", pending.volume()), String.format("%.2f", pending.pitch()));
			}
		}
	}
}
