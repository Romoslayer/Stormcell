package dev.romoslayer.stormcell.fabric;

import net.fabricmc.api.ClientModInitializer;

/**
 * Fabric client entry point. Stormcell works without it (servers and vanilla clients); with it, a game that plays on a
 * Stormcell server receives rain maps and draws rain where it is falling.
 */
public final class StormcellFabricClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		FabricRainMaps.initClient();
	}
}
