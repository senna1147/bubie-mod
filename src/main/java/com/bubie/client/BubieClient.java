package com.bubie.client;

import com.bubie.Bubie;
import com.bubie.BubieClientConfig;
import com.bubie.BubieConfig;
import com.bubie.client.dj.DjClient;
import com.bubie.entity.BubieBackpack;
import com.bubie.fabric.IPayloadContext;
import com.bubie.network.BackpackSyncPayload;
import com.bubie.network.BubieInfoPayload;
import com.bubie.network.ConfigSyncPayload;
import com.bubie.network.DummyLogPayload;
import com.bubie.network.StationBubiesPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.special.SpecialModelRenderers;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

import java.util.function.BiConsumer;

/** Everything Bubie adds on the client. */
public final class BubieClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        BubieClientConfig.load();

        KeyMappingHelper.registerKeyMapping(ClientSetup.HIGHLIGHT);
        KeyMappingHelper.registerKeyMapping(ClientSetup.PET);
        KeyMappingHelper.registerKeyMapping(ClientSetup.CARRY);

        ModelLayerRegistry.registerModelLayer(BubieModel.LAYER, BubieModel::createLayer);
        ModelLayerRegistry.registerModelLayer(BubieOutfitModel.LAYER, BubieOutfitModel::createLayer);
        ModelLayerRegistry.registerModelLayer(BubieJobHatModel.LAYER, BubieJobHatModel::createLayer);
        ModelLayerRegistry.registerModelLayer(BubieHeadphonesModel.LAYER, BubieHeadphonesModel::createLayer);
        EntityRendererRegistry.register(Bubie.BUBIE_ENTITY.get(), BubieRenderer::new);
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof AvatarRenderer player) {
                helper.register(new BackpackBubieLayer(player, context.getModelSet()));
            }
        });
        // the Bubie item draws the Bubie folded into it, in 3D (items/bubie.json)
        SpecialModelRenderers.ID_MAPPER.put(Bubie.id("bubie"), BubieItemRenderer.Unbaked.MAP_CODEC);

        MenuScreens.register(Bubie.BUBIE_MENU.get(), BubieScreen::new);
        MenuScreens.register(Bubie.STATION_MENU.get(), StationScreen::new);
        MenuScreens.register(Bubie.WIRELESS_FUEL_MENU.get(), WirelessFuelScreen::new);

        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(Bubie.id("look_textures"),
                (ResourceManagerReloadListener) manager -> LookTextures.clear());

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            HighlightKey.onTick(mc);
            OrbitCamera.onTick(mc);
            AreaPreview.onTick(mc);
            BuildGhosts.onTick(mc);
            DjClient.tick(mc);
        });
        HudElementRegistry.addLast(Bubie.id("build_ghosts"), (graphics, delta) -> BuildGhosts.onHud(graphics));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> mc.execute(() -> {
            BubieBackpack.clearClientViews();
            OrbitCamera.stop();
            BubieConfig.SPEC.restoreOwn();
        }));

        receive(StationBubiesPayload.TYPE, StationBubiesPayload::handle);
        receive(BubieInfoPayload.TYPE, BubieInfoPayload::handle);
        receive(DummyLogPayload.TYPE, DummyLogPayload::handle);
        receive(BackpackSyncPayload.TYPE, BackpackSyncPayload::handle);
        ClientPlayNetworking.registerGlobalReceiver(ConfigSyncPayload.TYPE, (payload, context) -> {
            // in your own world the server is this same game, reading the same values
            if (!context.client().hasSingleplayerServer()) BubieConfig.SPEC.useRemote(payload.values());
        });
    }

    private static <T extends CustomPacketPayload> void receive(CustomPacketPayload.Type<T> type,
                                                                BiConsumer<T, IPayloadContext> handler) {
        ClientPlayNetworking.registerGlobalReceiver(type,
                (payload, context) -> handler.accept(payload, new IPayloadContext(context.player())));
    }
}
