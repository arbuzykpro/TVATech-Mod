package com.tvatech.client;

import com.tvatech.ModContent;
import net.minecraftforge.client.event.EntityRenderersEvent;

/**
 * Client-only renderer wiring for the 26.3 Forge build.
 *
 * <p>Loaded only when {@code FMLEnvironment.dist.isClient()} holds in the mod
 * constructor, so a dedicated server never touches a client class.</p>
 */
public final class TvaClientInit {

    private TvaClientInit() {}

    public static void register() {
        EntityRenderersEvent.RegisterRenderers.BUS.addListener(event -> {
            event.registerEntityRenderer(ModContent.TVA_PORTAL.get(), TvaPortalRenderer::new);
            event.registerEntityRenderer(ModContent.NOODLE.get(), NoodleRenderer::new);
            event.registerEntityRenderer(ModContent.LOOM.get(), LoomRenderer::new);
            event.registerEntityRenderer(ModContent.PERSON.get(), PersonRenderer::new);
            event.registerEntityRenderer(ModContent.BRANCH.get(), BranchRenderer::new);
            event.registerEntityRenderer(ModContent.ALIOTH.get(), AliothRenderer::new);
            event.registerEntityRenderer(ModContent.MINUTES.get(), MinutesRenderer::new);
        });
    }
}
