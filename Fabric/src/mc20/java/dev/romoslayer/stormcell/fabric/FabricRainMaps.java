package dev.romoslayer.stormcell.fabric;

import dev.romoslayer.stormcell.rain.ClientRain;
import dev.romoslayer.stormcell.rain.RainMap;
import dev.romoslayer.stormcell.rain.RainMapSync;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** Minecraft 1.20.x: rain maps over Fabric's networking, only to games that registered the channel (see RainMapSync). */
final class FabricRainMaps {
	private static final ResourceLocation CHANNEL = new ResourceLocation(RainMapSync.NAMESPACE, RainMapSync.PATH);

	private FabricRainMaps() {
	}

	static void init() {
		RainMapSync.install(new RainMapSync.Channel() {
			@Override
			public boolean canSend(ServerPlayer player) {
				return ServerPlayNetworking.canSend(player, CHANNEL);
			}

			@Override
			public void send(ServerPlayer player, RainMap map) {
				FriendlyByteBuf buf = PacketByteBufs.create();
				map.write(buf);
				ServerPlayNetworking.send(player, CHANNEL, buf);
			}
		});
	}

	static void initClient() {
		ClientPlayNetworking.registerGlobalReceiver(CHANNEL, (client, handler, buf, responseSender) -> ClientRain.received(RainMap.read(buf)));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ClientRain.reset());
	}
}
