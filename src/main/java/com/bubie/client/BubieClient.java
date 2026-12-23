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
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.BuiltinItemRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;

import java.util.function.BiConsumer;

/** Everything Bubie adds on the client. */
public final class BubieClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        BubieClientConfig.load();

        KeyBindingHelper.registerKeyBinding(ClientSetup.HIGHLIGHT);
        KeyBindingHelper.registerKeyBinding(ClientSetup.PET);
        KeyBindingHelper.registerKeyBinding(ClientSetup.CARRY);

        EntityModelLayerRegistry.registerModelLayer(BubieModel.LAYER, BubieModel::createLayer);
        EntityModelLayerRegistry.registerModelLayer(BubieOutfitModel.LAYER, BubieOutfitModel::createLayer);
        EntityModelLayerRegistry.registerModelLayer(BubieJobHatModel.LAYER, BubieJobHatModel::createLayer);
        EntityModelLayerRegistry.registerModelLayer(BubieHeadphonesModel.LAYER, BubieHeadphonesModel::createLayer);
        EntityRendererRegistry.register(Bubie.BUBIE_ENTITY.get(), BubieRenderer::new);
        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof PlayerRenderer player) {
                helper.register(new BackpackBubieLayer(player, context.getModelSet()));
            }
        });
        // the Bubie item draws the Bubie folded into it, in 3D
        BuiltinItemRendererRegistry.INSTANCE.register(Bubie.BUBIE_ITEM.get(),
                (BuiltinItemRendererRegistry.DynamicItemRenderer) (stack, mode, pose, buffers, light, overlay) ->
                        BubieItemRenderer.get().renderByItem(stack, mode, pose, buffers, light, overlay));

        MenuScreens.register(Bubie.BUBIE_MENU.get(), BubieScreen::new);
        MenuScreens.register(Bubie.STATION_MENU.get(), StationScreen::new);
        MenuScreens.register(Bubie.WIRELESS_FUEL_MENU.get(), WirelessFuelScreen::new);

        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            @Override
            public ResourceLocation getFabricId() {
                return Bubie.id("look_textures");
            }

            @Override
            public void onResourceManagerReload(ResourceManager manager) {
                LookTextures.clear();
            }
        });

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            HighlightKey.onTick(mc);
            OrbitCamera.onTick(mc);
            BuildGhosts.onTick(mc);
            DjClient.tick(mc);
        });
        // after particles, before clouds
        WorldRenderEvents.AFTER_TRANSLUCENT.register(context -> {
            AreaPreview.onRender(context);
            BuildGhosts.onRender(context);
        });
        HudRenderCallback.EVENT.register((graphics, delta) -> BuildGhosts.onHud(graphics));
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
