package com.bubie.network;

import com.bubie.Bubie;
import com.bubie.block.StationBlockEntity;
import com.bubie.fabric.IPayloadContext;
import com.bubie.fabric.Menus;
import com.bubie.item.WirelessStationItem;
import com.bubie.menu.WirelessChunks;
import com.bubie.menu.WirelessFuelMenu;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;

/**
 * Client to server, from the Fuel button on the Wireless Station's screen: open the linked Station's fuel slot,
 * however far away it is.
 */
public record WirelessFuelPayload() implements CustomPacketPayload {
    public static final Type<WirelessFuelPayload> TYPE = new Type<>(Bubie.id("wireless_fuel"));
    public static final StreamCodec<ByteBuf, WirelessFuelPayload> STREAM_CODEC = StreamCodec.unit(new WirelessFuelPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(WirelessFuelPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) open(player);
        });
    }

    /** Opens the fuel slot of the Station the handheld in the player's hand is linked to; false if there is none. */
    public static boolean open(ServerPlayer player) {
        WirelessStationItem.Link link = WirelessStationItem.held(player);
        if (link == null) return false;
        ServerLevel level = player.level().getServer().getLevel(link.dimension());
        BlockPos pos = link.pos();
        if (level == null || !level.isInWorldBounds(pos)) return notThere(player);
        // a fuel menu already open lets go of its chunk as it closes: close it before holding this one
        if (player.containerMenu instanceof WirelessFuelMenu) player.closeContainer();
        WirelessChunks.hold(player, level, pos);
        if (!(level.getBlockEntity(pos) instanceof StationBlockEntity station)) {
            WirelessChunks.release(player);
            return notThere(player);
        }
        Menus.open(player, new SimpleMenuProvider((id, inventory, p) -> new WirelessFuelMenu(id, inventory, level, station),
                Component.translatable("bubie.ui.wireless_fuel")), buf -> buf.writeBlockPos(pos));
        return true;
    }

    private static boolean notThere(ServerPlayer player) {
        player.sendOverlayMessage(Component.translatable("bubie.wireless.no_station").withStyle(ChatFormatting.RED));
        return false;
    }
}
