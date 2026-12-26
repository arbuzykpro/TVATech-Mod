package com.tvatech;

import com.mojang.logging.LogUtils;
import com.tvatech.ModContent;
import com.tvatech.network.TvaNetwork;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

/**
 * TVA Tech - Marvel's Loki (TVA) technology for Minecraft.
 *
 * <p>Adds the TemPad, the Mobius Mobile, variant scanning, pruning,
 * chrono-freeze and the glowing Time Door blocks.</p>
 *
 * <p>NeoForge has no initializer interfaces: the constructor runs at mod
 * loading time with the mod bus in hand. Gameplay events (ticks, loads,
 * commands) live on the GAME bus, so {@link TvaEvents} subscribes itself
 * through its own {@code @EventBusSubscriber}; this constructor only
 * registers content and network payloads on the mod bus.</p>
 */
@Mod(TVATech.MODID)
public final class TVATech {

    public static final String MODID = "tvatech";

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Shared logger, also used by the client-only helpers. */
    public static final Logger LOG = LOGGER;

    public TVATech(IEventBus modBus) {
        // Registries first: everything below assumes the items exist.
        ModContent.init(modBus);
        TvaConfig.load();

        TvaNetwork.init(modBus);

        LOGGER.info("TVA Tech initialised - mind the reset button.");
    }
}
