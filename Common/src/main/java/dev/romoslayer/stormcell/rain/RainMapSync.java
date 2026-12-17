package dev.romoslayer.stormcell.rain;

import dev.romoslayer.stormcell.config.StormcellConfig;
import dev.romoslayer.stormcell.mc.Versioned;
import dev.romoslayer.stormcell.sim.LevelWeather;
import dev.romoslayer.stormcell.sync.PlayerWeatherSync;
import dev.romoslayer.stormcell.world.RegionalWeather;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * Server side: sends a {@link RainMap} of the area round them to every player whose game also has Stormcell, so it can
 * draw rain where it is falling. Players with a vanilla game never get one (the loader's channel is optional and
 * {@link Channel#canSend} is false for them); what they see is still driven by PlayerWeatherSync alone.
 */
public final class RainMapSync {
	public static final String NAMESPACE = "stormcell";
	public static final String PATH = "rain_map";
	/** Resend an unchanged map this often, well inside ClientRain's staleness limit. */
	private static final int KEEPALIVE_TICKS = 60;
	/** Moving this far from the centre of the last map sends a new one at once. */
	private static final int RECENTRE_BLOCKS = 3 * RainMap.SPACING;

	/** The loader's networking, installed at startup. */
	public interface Channel {
		boolean canSend(ServerPlayer player);

		void send(ServerPlayer player, RainMap map);
	}

	private record Sent(RainMap map, long tick, Object dimension) {
	}

	private static @Nullable Channel channel;
	private static final Map<UUID, Sent> SENT = new HashMap<>();
	private static long tick;

	private RainMapSync() {
	}

	public static void install(Channel loaderChannel) {
		channel = loaderChannel;
	}

	public static void reset() {
		SENT.clear();
		tick = 0;
	}

	public static void tick(MinecraftServer server) {
		tick++;
		Channel out = channel;
		StormcellConfig config = StormcellConfig.get();
		if (out == null) {
			return;
		}
		int refresh = Math.max(1, config.client.rainMapRefreshTicks);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Sent last = SENT.get(player.getUUID());
			ServerLevel level = Versioned.level(player);
			boolean due = (tick + player.getId()) % refresh == 0;
			boolean moved = last != null && (Math.abs(player.getBlockX() - last.map().centreX()) > RECENTRE_BLOCKS
					|| Math.abs(player.getBlockZ() - last.map().centreZ()) > RECENTRE_BLOCKS);
			boolean changedDimension = last != null && last.dimension() != level.dimension();
			if (!due && !moved && !changedDimension && last != null) {
				continue;
			}
			if (!out.canSend(player)) {
				continue;
			}
			LevelWeather weather = config.client.sendRainMaps ? RegionalWeather.weather(level) : null;
			RainMap map = weather == null ? RainMap.NONE
					: RainMap.around(player.getBlockX(), player.getBlockZ(), (x, z) -> PlayerWeatherSync.clientRain(config, weather.precipitationAt(x, z)));
			if (last != null && map.sameAs(last.map()) && tick - last.tick() < KEEPALIVE_TICKS && !changedDimension) {
				continue;
			}
			if (map.isEmpty() && last != null && last.map().isEmpty() && !changedDimension) {
				continue;
			}
			out.send(player, map);
			SENT.put(player.getUUID(), new Sent(map, tick, level.dimension()));
		}
		if (tick % 200 == 0) {
			Set<UUID> online = new HashSet<>();
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				online.add(player.getUUID());
			}
			SENT.keySet().retainAll(online);
		}
	}
}
