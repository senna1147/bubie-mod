package com.bubie.mixin;

import com.bubie.job.BlockBreaker;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** What a block a Bubie breaks drops goes into its storage; only what does not fit falls to the ground. */
@Mixin(Block.class)
public abstract class BlockMixin {
    @Unique
    private static boolean bubie$leftover;

    @Inject(method = "popResource(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/item/ItemStack;)V",
            at = @At("HEAD"), cancellable = true)
    private static void bubie$capture(Level level, BlockPos pos, ItemStack stack, CallbackInfo ci) {
        if (level.isClientSide() || bubie$leftover) return;
        ItemStack rest = BlockBreaker.capture(level, stack);
        if (rest == null) return;
        ci.cancel();
        if (rest.isEmpty()) return;
        bubie$leftover = true;
        try {
            Block.popResource(level, pos, rest);
        } finally {
            bubie$leftover = false;
        }
    }
}
