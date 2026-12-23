package com.bubie.client;

import com.bubie.entity.BubieBackpack;
import com.bubie.entity.BubieEntity;
import com.bubie.fabric.PacketDistributor;
import com.bubie.network.CarryBubiePayload;
import com.bubie.network.PetBubiePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Client key handlers:
 * - Hold Alt+B ("show my Bubies") to outline your Bubies through walls.
 * - Press P ("pet Bubie") while looking at a nearby Bubie to pet it with an empty hand.
 */
public final class HighlightKey {
    private HighlightKey() {
    }

    static void onTick(Minecraft mc) {
        boolean held = mc.player != null && mc.screen == null && Keys.isDown(ClientSetup.HIGHLIGHT);
        BubieEntity.highlightFor = held ? mc.player.getUUID() : null;

        if (Keys.consumeClick(ClientSetup.PET) && mc.player != null && mc.level != null) {
            BubieEntity target = findLookedAtBubie(mc);
            if (target != null) {
                mc.player.swing(InteractionHand.MAIN_HAND);
                PacketDistributor.sendToServer(new PetBubiePayload(target.getId()));
            }
        }

        if (Keys.consumeClick(ClientSetup.CARRY) && mc.player != null && mc.level != null) {
            if (BubieBackpack.clientView(mc.player.getId()) != null) {
                mc.player.swing(InteractionHand.MAIN_HAND);
                PacketDistributor.sendToServer(new CarryBubiePayload(-1));
            } else {
                BubieEntity target = findLookedAtBubie(mc);
                if (target != null) {
                    mc.player.swing(InteractionHand.MAIN_HAND);
                    PacketDistributor.sendToServer(new CarryBubiePayload(target.getId()));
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
