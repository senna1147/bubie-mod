package com.bubie.network;

import com.bubie.Bubie;
import com.bubie.block.StationBlockEntity;
import com.bubie.item.WirelessStationItem;
import com.bubie.menu.WirelessChunks;
import com.bubie.menu.WirelessFuelMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import com.bubie.fabric.NetworkEvent;
import com.bubie.fabric.Menus;

import java.util.function.Supplier;

/**
 * Client to server, from the Fuel button on the Wireless Station's screen: open the linked Station's fuel slot,
 * however far away it is.
 */
public record WirelessFuelPayload() {
    public void write(FriendlyByteBuf buf) {
    }

    public static WirelessFuelPayload read(FriendlyByteBuf buf) {
        return new WirelessFuelPayload();
    }

    public void send() {
        Bubie.CHANNEL.sendToServer(this);
    }

    public static void handle(WirelessFuelPayload payload, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.setPacketHandled(true);
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player != null) open(player);
        });
    }

    /** Opens the fuel slot of the Station the handheld in the player's hand is linked to; false if there is none. */
    public static boolean open(ServerPlayer player) {
        WirelessStationItem.Link link = WirelessStationItem.held(player);
        if (link == null) return false;
        ServerLevel level = player.server.getLevel(link.dimension());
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
        player.displayClientMessage(Component.translatable("bubie.wireless.no_station").withStyle(ChatFormatting.RED), true);
        return false;
    }
}
