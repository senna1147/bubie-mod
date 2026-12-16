package com.bubie.client;

import com.bubie.Bubie;
import com.bubie.entity.BubieBackpack;
import com.bubie.entity.BubieEntity;
import com.bubie.network.CarryBubiePayload;
import com.bubie.network.PetBubiePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/** Client key handlers: Alt+B highlight, P pet Bubie, V carry/put down Bubie on back (MC 26.3). */
@EventBusSubscriber(modid = Bubie.MOD_ID, value = Dist.CLIENT)
public final class HighlightKey {
    private HighlightKey() {
    }

    @SubscribeEvent
    static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        BubieBackpack.clearClientViews();
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        boolean held = mc.player != null && mc.gui.screen() == null && ClientSetup.HIGHLIGHT.isDown();
        BubieEntity.highlightFor = held ? mc.player.getUUID() : null;

        while (ClientSetup.PET.consumeClick()) {
            if (mc.player == null || mc.level == null || mc.gui.screen() != null) continue;
            BubieEntity target = findLookedAtBubie(mc);
            if (target != null) {
                mc.player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
                ClientPacketDistributor.sendToServer(new PetBubiePayload(target.getId()));
            }
        }

        while (ClientSetup.CARRY.consumeClick()) {
            if (mc.player == null || mc.level == null || mc.gui.screen() != null) continue;
            if (BubieBackpack.clientView(mc.player.getId()) != null) {
                mc.player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
                ClientPacketDistributor.sendToServer(new CarryBubiePayload(-1));
            } else {
                BubieEntity target = findLookedAtBubie(mc);
                if (target != null) {
                    mc.player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
                    ClientPacketDistributor.sendToServer(new CarryBubiePayload(target.getId()));
                }
            }
        }
    }

    private static BubieEntity findLookedAtBubie(Minecraft mc) {
        if (mc.crosshairPickEntity instanceof BubieEntity direct && direct.distanceToSqr(mc.player) <= 4.5 * 4.5) {
            return direct;
        }
        Vec3 eye = mc.player.getEyePosition(1.0F);
        Vec3 look = mc.player.getViewVector(1.0F);
        Vec3 end = eye.add(look.scale(4.5));
        AABB box = mc.player.getBoundingBox().expandTowards(look.scale(4.5)).inflate(0.8);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(mc.player, eye, end, box,
                e -> e instanceof BubieEntity && !e.isSpectator() && e.isPickable(), 4.5 * 4.5);
        return hit != null && hit.getEntity() instanceof BubieEntity bubie ? bubie : null;
    }
}
