package dev.romoslayer.stormcell.rain;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Minecraft 1.21.x: a rain map as a custom payload, sent to games that also have Stormcell (see RainMapSync). */
public record RainMapPayload(RainMap map) implements CustomPacketPayload {
	public static final Type<RainMapPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(RainMapSync.NAMESPACE, RainMapSync.PATH));
	public static final StreamCodec<FriendlyByteBuf, RainMapPayload> CODEC = StreamCodec.of((buf, payload) -> payload.map().write(buf),
			buf -> new RainMapPayload(RainMap.read(buf)));

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
