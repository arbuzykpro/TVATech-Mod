package com.tvatech;

import com.mojang.logging.LogUtils;
import com.tvatech.ModContent;
import com.tvatech.network.TvaNetwork;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

/**
 * TVA Tech - Marvel's Loki (TVA) technology for Minecraft.
 *
 * <p>Adds the TemPad, the Mobius Mobile, variant scanning, pruning,
 * chrono-freeze and the glowing Time Door blocks.</p>
 *
 */
@Mod(TVATech.MODID)
public final class TVATech {

    public static final String MODID = "tvatech";

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Shared logger, also used by the client-only helpers. */
    public static final Logger LOG = LOGGER;

    public TVATech() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        // Registries first: everything below assumes the items exist.
        ModContent.init(modBus);
        TvaConfig.load();

        TvaNetwork.init();

        LOGGER.info("TVA Tech initialised - mind the reset button.");
    }
}
