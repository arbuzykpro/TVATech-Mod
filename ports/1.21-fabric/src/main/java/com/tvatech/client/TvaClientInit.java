package com.tvatech.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import com.tvatech.network.TvaNetwork;

/**
 * Client-only entrypoint.
 *
 * <p>Kept separate from the common entrypoint so the dedicated server never
 * loads client classes. Registers the server-to-client payload receivers and
 * the dev menu preview.</p>
 */
public final class TvaClientInit implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry.registerModelLayer(
                com.tvatech.client.MinutesModel.LAYER,
                com.tvatech.client.MinutesModel::createBodyLayer);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(
                com.tvatech.ModContent.MINUTES.get(),
                com.tvatech.client.MinutesRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(
                com.tvatech.ModContent.TVA_PORTAL.get(),
                com.tvatech.client.TvaPortalRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(
                com.tvatech.ModContent.NOODLE.get(),
                com.tvatech.client.NoodleRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(
                com.tvatech.ModContent.LOOM.get(),
                com.tvatech.client.LoomRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(
                com.tvatech.ModContent.PERSON.get(),
                com.tvatech.client.PersonRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(
                com.tvatech.ModContent.BRANCH.get(),
                com.tvatech.client.BranchRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(
                com.tvatech.ModContent.ALIOTH.get(),
                com.tvatech.client.AliothRenderer::new);
        TvaNetwork.initClient();
        ClientTickEvents.END_CLIENT_TICK.register(client -> TvaClient.debugOpenMenuIfRequested());
    }
}
