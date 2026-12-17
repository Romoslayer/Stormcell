package dev.romoslayer.stormcell.forge;

import dev.romoslayer.stormcell.rain.ClientRain;
import dev.romoslayer.stormcell.rain.RainMap;
import dev.romoslayer.stormcell.rain.RainMapSync;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.SimpleChannel;

/**
 * Forge 52 (Minecraft 1.21.x): rain maps for players whose game also has Stormcell (see RainMapSync). The channel is
 * optional both ways, so vanilla games and servers without Stormcell still connect.
 */
final class ForgeRainMaps {
	private ForgeRainMaps() {
	}

	static void init() {
		SimpleChannel channel = ChannelBuilder.named(ResourceLocation.fromNamespaceAndPath(RainMapSync.NAMESPACE, RainMapSync.PATH))
				.networkProtocolVersion(1)
				.optional()
				.simpleChannel()
				.messageBuilder(RainMap.class)
				.encoder((map, buf) -> map.write(buf))
				.decoder(RainMap::read)
				.consumerMainThread((map, context) -> ClientRain.received(map))
				.add()
				.build();
		RainMapSync.install(new RainMapSync.Channel() {
			@Override
			public boolean canSend(ServerPlayer player) {
				return channel.isRemotePresent(player.connection.getConnection());
			}

			@Override
			public void send(ServerPlayer player, RainMap map) {
				channel.send(map, PacketDistributor.PLAYER.with(player));
			}
		});
	}
}
