package com.bubie.client;

import com.bubie.Bubie;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = Bubie.MOD_ID, value = Dist.CLIENT)
public final class ClientSetup {
    /**
     * Hold to see your Bubies through walls (an amber outline), up to 128 blocks away. Alt+B: B alone is often a
     * minimap's key, and Ctrl+B is the game's narrator.
     */
    public static final KeyMapping HIGHLIGHT = new KeyMapping("key.bubie.highlight",
            KeyConflictContext.IN_GAME, KeyModifier.ALT,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, "key.categories.bubie");

    /** Press while looking at your Bubie to pet it (works empty-handed, without opening its menu). */
    public static final KeyMapping PET = new KeyMapping("key.bubie.pet",
            KeyConflictContext.IN_GAME, KeyModifier.NONE,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_P, "key.categories.bubie");

    /** Press while looking at your Bubie to carry it on your back, or press again to set it down. */
    public static final KeyMapping CARRY = new KeyMapping("key.bubie.carry",
            KeyConflictContext.IN_GAME, KeyModifier.NONE,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, "key.categories.bubie");

    private ClientSetup() {
    }

    /** The Bubie item draws the Bubie folded into it, in 3D (see {@link BubieItemRenderer}). */
    @SubscribeEvent
    static void itemRenderers(RegisterClientExtensionsEvent event) {
        event.registerItem(new IClientItemExtensions() {
            @Override
            public net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return BubieItemRenderer.get();
            }
        }, Bubie.BUBIE_ITEM.get());
    }

    @SubscribeEvent
    static void keys(RegisterKeyMappingsEvent event) {
        event.register(HIGHLIGHT);
        event.register(PET);
        event.register(CARRY);
    }

    @SubscribeEvent
    static void layers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(BubieModel.LAYER, BubieModel::createLayer);
        event.registerLayerDefinition(BubieOutfitModel.LAYER, BubieOutfitModel::createLayer);
        event.registerLayerDefinition(BubieJobHatModel.LAYER, BubieJobHatModel::createLayer);
        event.registerLayerDefinition(BubieHeadphonesModel.LAYER, BubieHeadphonesModel::createLayer);
    }

    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(Bubie.BUBIE_ENTITY.get(), BubieRenderer::new);
    }

    @SubscribeEvent
    static void addPlayerLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer renderer) {
                renderer.addLayer(new BackpackBubieLayer(renderer, event.getEntityModels()));
            }
        }
    }

    @SubscribeEvent
    static void reload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) manager -> LookTextures.clear());
    }

    @SubscribeEvent
    static void screens(RegisterMenuScreensEvent event) {
        event.register(Bubie.BUBIE_MENU.get(), BubieScreen::new);
        event.register(Bubie.STATION_MENU.get(), StationScreen::new);
        event.register(Bubie.WIRELESS_FUEL_MENU.get(), WirelessFuelScreen::new);
    }
}
