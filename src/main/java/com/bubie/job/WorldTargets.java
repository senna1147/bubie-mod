package com.bubie.job;

import com.bubie.Bubie;
import com.bubie.BubieSounds;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.Face;
import com.bubie.entity.Mode;
import com.bubie.entity.WorkArea;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.Capabilities;

import javax.annotation.Nullable;

/**
 * Picking a Bubie's chest, home or work area in the 3D "Show in world" view. The same rules as the Clipboard
 * (a Bubie Station is a home, any block with an item handler is a chest) and as the menu (only who may command it,
 * from at most 12 blocks away). The client's choice of kind is checked again here.
 */
public final class WorldTargets {
    public static final int CHEST = 0, HOME = 1;
    /** How far the clicked block may be from the Bubie, at least (a bigger allowed area raises it). */
    private static final int MIN_REACH = 48;

    public enum Result { CHEST_SET, HOME_SET, AREA_SET, NOT_ALLOWED, OTHER_DIMENSION, TOO_FAR, TOO_BIG, NOT_CONTAINER, NOT_STATION }

    private WorldTargets() {
    }

    public static Result apply(ServerPlayer player, BubieEntity bubie, int kind, BlockPos pos) {
        if (!bubie.canCommand(player) || bubie.distanceToSqr(player) > 12 * 12) return Result.NOT_ALLOWED;
        Level level = bubie.level();
        if (player.level() != level) return Result.OTHER_DIMENSION;
        int reach = Math.max(MIN_REACH, bubie.maxAreaSide());
        if (!level.isLoaded(pos) || pos.distToCenterSqr(bubie.position()) > (double) reach * reach) return Result.TOO_FAR;
        Result result;
        if (kind == HOME) {
            if (!level.getBlockState(pos).is(Bubie.STATION.get())) return Result.NOT_STATION;
            bubie.setHome(pos);
            result = Result.HOME_SET;
        } else if (kind == CHEST) {
            if (level.getCapability(Capabilities.ItemHandler.BLOCK, pos, null) == null) return Result.NOT_CONTAINER;
            bubie.setChest(pos);
            result = Result.CHEST_SET;
        } else {
            return Result.NOT_CONTAINER;
        }
        cheer(bubie);
        return result;
    }

    /**
     * A work area drawn in the view (Shift + drag, plus its depth). Like handing over a Clipboard with an area: it must
     * fit the Bubie's largest side (Range Chips raise it), and the Bubie starts working there.
     */
    public static Result applyArea(ServerPlayer player, BubieEntity bubie, BlockPos a, BlockPos b) {
        return applyArea(player, bubie, a, b, null);
    }

    /** The same, with the way a Miner's tunnel goes (the direction of the drag), or null. */
    public static Result applyArea(ServerPlayer player, BubieEntity bubie, BlockPos a, BlockPos b, @Nullable Direction tunnel) {
        if (!bubie.canCommand(player) || bubie.distanceToSqr(player) > 12 * 12) return Result.NOT_ALLOWED;
        Level level = bubie.level();
        if (player.level() != level) return Result.OTHER_DIMENSION;
        WorkArea area = WorkArea.of(a, b);
        if (area.largestSide() > bubie.maxAreaSide()) return Result.TOO_BIG;
        int reach = Math.max(MIN_REACH, bubie.maxAreaSide()) + bubie.maxAreaSide();
        if (!level.isLoaded(area.min()) || !level.isLoaded(area.max())
                || area.center().distToCenterSqr(bubie.position()) > (double) reach * reach) return Result.TOO_FAR;
        bubie.setArea(area);
        bubie.setTunnelDir(tunnel);
        if (bubie.getJob().works()) bubie.setMode(Mode.WORK);
        cheer(bubie);
        return Result.AREA_SET;
    }

    private static void cheer(BubieEntity bubie) {
        bubie.showMood(Face.HAPPY, 40);
        bubie.playSound(BubieSounds.CHIRP_HAPPY.get(), 0.7F, 1.0F);
    }
}
