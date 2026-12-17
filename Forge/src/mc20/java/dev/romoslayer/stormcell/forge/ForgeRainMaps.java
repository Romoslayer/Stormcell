package dev.romoslayer.stormcell.forge;

import dev.romoslayer.stormcell.rain.ClientRain;
import dev.romoslayer.stormcell.rain.RainMap;
import dev.romoslayer.stormcell.rain.RainMapSync;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * Forge 47 and NeoForge 47.1 (Minecraft 1.20.x): rain maps for players whose game also has Stormcell (see RainMapSync).
 * The channel accepts a missing or vanilla other side, so vanilla games and servers without Stormcell still connect.
 */
final class ForgeRainMaps {
	private static final String VERSION = "1";

	private ForgeRainMaps() {
	}

	static void init() {
		SimpleChannel channel = NetworkRegistry.newSimpleChannel(new ResourceLocation(RainMapSync.NAMESPACE, RainMapSync.PATH), () -> VERSION,
				NetworkRegistry.acceptMissingOr(VERSION), NetworkRegistry.acceptMissingOr(VERSION));
		channel.messageBuilder(RainMap.class, 0, NetworkDirection.PLAY_TO_CLIENT)
				.encoder((map, buf) -> map.write(buf))
				.decoder(RainMap::read)
				.consumerMainThread((map, context) -> ClientRain.received(map))
				.add();
		RainMapSync.install(new RainMapSync.Channel() {
			@Override
			public boolean canSend(ServerPlayer player) {
				return channel.isRemotePresent(player.connection.connection);
			}

			@Override
			public void send(ServerPlayer player, RainMap map) {
				channel.send(PacketDistributor.PLAYER.with(() -> player), map);
			}
		});
	}
}
