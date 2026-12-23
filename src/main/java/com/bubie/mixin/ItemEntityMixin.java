package com.bubie.mixin;

import com.bubie.BubieEvents;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** With a full inventory, the Bubie on the player's back takes what they walk over. */
@Mixin(ItemEntity.class)
public abstract class ItemEntityMixin {
    @Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
    private void bubie$overflow(Player player, CallbackInfo ci) {
        if (BubieEvents.onItemPickup((ItemEntity) (Object) this, player)) ci.cancel();
    }
}
