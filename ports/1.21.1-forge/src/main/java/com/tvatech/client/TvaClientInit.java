package com.tvatech.client;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import com.tvatech.TVATech;

/**
 * Client-only event subscriber.
 *
 * <p>Kept separate from the mod's common classes so the dedicated server never
 * loads them: Forge only scans this class when {@code Dist.CLIENT} matches.
 * Registers the entity renderers and the dev menu preview tick; the payload
 * receivers live in the common {@code TvaNetwork} so the dedicated server's
 * channel table matches the client's.</p>
 */
@Mod.EventBusSubscriber(modid = TVATech.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class TvaClientInit {

    private TvaClientInit() {}

    @SubscribeEvent
    public static void onRegisterRenderers(
            net.minecraftforge.client.event.EntityRenderersEvent.RegisterRenderers event) {
        // Miss Minutes, the body.
        event.registerEntityRenderer(com.tvatech.ModContent.MINUTES.get(),
                com.tvatech.client.MinutesRenderer::new);
        event.registerEntityRenderer(com.tvatech.ModContent.TVA_PORTAL.get(),
                com.tvatech.client.TvaPortalRenderer::new);
        event.registerEntityRenderer(com.tvatech.ModContent.NOODLE.get(),
                com.tvatech.client.NoodleRenderer::new);
        event.registerEntityRenderer(com.tvatech.ModContent.LOOM.get(),
                com.tvatech.client.LoomRenderer::new);
        event.registerEntityRenderer(com.tvatech.ModContent.PERSON.get(),
                com.tvatech.client.PersonRenderer::new);
        event.registerEntityRenderer(com.tvatech.ModContent.BRANCH.get(),
                com.tvatech.client.BranchRenderer::new);
        event.registerEntityRenderer(com.tvatech.ModContent.ALIOTH.get(),
                com.tvatech.client.AliothRenderer::new);
    }

    @SubscribeEvent
    public static void onRegisterLayers(
            net.minecraftforge.client.event.EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(com.tvatech.client.MinutesModel.LAYER,
                com.tvatech.client.MinutesModel::createBodyLayer);
    }

    @Mod.EventBusSubscriber(modid = TVATech.MODID, value = Dist.CLIENT)
    public static final class Ticks {

        private Ticks() {}

        @SubscribeEvent
        public static void onClientTick(net.minecraftforge.event.TickEvent.ClientTickEvent event) {
            if (event.phase == net.minecraftforge.event.TickEvent.Phase.END) {
                TvaClient.debugOpenMenuIfRequested();
            }
        }
    }
}
