package com.tvatech.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import com.tvatech.TVATech;

/**
 * Client-only event subscriber.
 *
 * <p>Kept separate from the mod's common classes so the dedicated server never
 * loads them: NeoForge only scans this class when {@code Dist.CLIENT} matches.
 * Registers the entity renderers and the dev menu preview tick; the payload
 * receivers live in the common {@code TvaNetwork} so the dedicated server's
 * channel table matches the client's.</p>
 */
@EventBusSubscriber(modid = TVATech.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class TvaClientInit {

    private TvaClientInit() {}

    @SubscribeEvent
    public static void onRegisterRenderers(
            net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers event) {
        // Miss Minutes, the body.
        event.registerEntityRenderer(com.tvatech.ModContent.MINUTES.get(),
                com.tvatech.client.MinutesRenderer::new);
        event.registerEntityRenderer(com.tvatech.ModContent.TVA_PORTAL.get(),
                com.tvatech.client.TvaPortalRenderer::new);
        event.registerEntityRenderer(com.tvatech.ModContent.NOODLE.get(),
                com.tvatech.client.NoodleRenderer::new);
        event.registerEntityRenderer(com.tvatech.ModContent.PERSON.get(),
                com.tvatech.client.PersonRenderer::new);
        event.registerEntityRenderer(com.tvatech.ModContent.LOOM.get(),
                com.tvatech.client.LoomRenderer::new);
        event.registerEntityRenderer(com.tvatech.ModContent.BRANCH.get(),
                com.tvatech.client.BranchRenderer::new);
        event.registerEntityRenderer(com.tvatech.ModContent.ALIOTH.get(),
                com.tvatech.client.AliothRenderer::new);
    }

    @SubscribeEvent
    public static void onRegisterLayers(
            net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(com.tvatech.client.MinutesModel.LAYER,
                com.tvatech.client.MinutesModel::createBodyLayer);
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        // The client-bound payload receivers live in TvaNetwork's common
        // registration now: NeoForge requires every payload to be registered
        // on both sides, and a client-only registration broke the channel
        // negotiation with dedicated servers (multiplayer never connected).
        // This subscriber only keeps the dev-side menu preview alive; it
        // rides the game bus so a dedicated server never sees the class.
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (ClientTickEvent.Post tick) -> TvaClient.debugOpenMenuIfRequested());
    }
}
