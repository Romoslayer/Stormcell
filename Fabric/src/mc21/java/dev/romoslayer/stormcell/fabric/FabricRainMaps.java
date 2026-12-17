package dev.romoslayer.stormcell.fabric;

import dev.romoslayer.stormcell.rain.ClientRain;
import dev.romoslayer.stormcell.rain.RainMap;
import dev.romoslayer.stormcell.rain.RainMapPayload;
import dev.romoslayer.stormcell.rain.RainMapSync;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

/** Minecraft 1.21.x: rain maps over Fabric's networking, only to games that registered the channel (see RainMapSync). */
final class FabricRainMaps {
	private FabricRainMaps() {
	}

	static void init() {
		PayloadTypeRegistry.playS2C().register(RainMapPayload.TYPE, RainMapPayload.CODEC);
		RainMapSync.install(new RainMapSync.Channel() {
			@Override
			public boolean canSend(ServerPlayer player) {
				return ServerPlayNetworking.canSend(player, RainMapPayload.TYPE);
			}

			@Override
			public void send(ServerPlayer player, RainMap map) {
				ServerPlayNetworking.send(player, new RainMapPayload(map));
			}
		});
	}

	static void initClient() {
		ClientPlayNetworking.registerGlobalReceiver(RainMapPayload.TYPE, (payload, context) -> ClientRain.received(payload.map()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ClientRain.reset());
	}
}
