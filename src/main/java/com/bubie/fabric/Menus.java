package com.bubie.fabric;

import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerType;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;

import java.util.function.Consumer;

/** Menus that carry a few bytes to the client as they open (which Bubie, which Station). */
public final class Menus {
    public interface Factory<T extends AbstractContainerMenu> {
        T create(int id, Inventory inventory, FriendlyByteBuf buf);
    }

    private Menus() {
    }

    public static <T extends AbstractContainerMenu> MenuType<T> create(Factory<T> factory) {
        return new ExtendedScreenHandlerType<>(factory::create);
    }

    public static void open(ServerPlayer player, MenuProvider provider, Consumer<FriendlyByteBuf> extra) {
        player.openMenu(new ExtendedScreenHandlerFactory() {
            @Override
            public void writeScreenOpeningData(ServerPlayer viewer, FriendlyByteBuf buf) {
                extra.accept(buf);
            }

            @Override
            public Component getDisplayName() {
                return provider.getDisplayName();
            }

            @Override
            public AbstractContainerMenu createMenu(int id, Inventory inventory, Player viewer) {
                return provider.createMenu(id, inventory, viewer);
            }
        });
    }
}
