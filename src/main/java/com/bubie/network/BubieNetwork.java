package com.bubie.network;

import com.bubie.fabric.IPayloadContext;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.function.BiConsumer;

/** Every Bubie packet. The client's side of the server-to-client ones is in BubieClient. */
public final class BubieNetwork {
    private BubieNetwork() {
    }

    public static void register() {
        toServer(BubieCommandPayload.TYPE, BubieCommandPayload.STREAM_CODEC, BubieCommandPayload::handle);
        toServer(RenamePayload.TYPE, RenamePayload.STREAM_CODEC, RenamePayload::handle);
        toServer(TrackerRequestPayload.TYPE, TrackerRequestPayload.STREAM_CODEC, TrackerRequestPayload::handle);
        toServer(BubieInfoRequestPayload.TYPE, BubieInfoRequestPayload.STREAM_CODEC, BubieInfoRequestPayload::handle);
        toServer(WirelessFuelPayload.TYPE, WirelessFuelPayload.STREAM_CODEC, WirelessFuelPayload::handle);
        toServer(PickTargetPayload.TYPE, PickTargetPayload.STREAM_CODEC, PickTargetPayload::handle);
        toServer(PickAreaPayload.TYPE, PickAreaPayload.STREAM_CODEC, PickAreaPayload::handle);
        toServer(PetBubiePayload.TYPE, PetBubiePayload.STREAM_CODEC, PetBubiePayload::handle);
        toServer(CarryBubiePayload.TYPE, CarryBubiePayload.STREAM_CODEC, CarryBubiePayload::handle);

        PayloadTypeRegistry.clientboundPlay().register(StationBubiesPayload.TYPE, StationBubiesPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(BubieInfoPayload.TYPE, BubieInfoPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(DummyLogPayload.TYPE, DummyLogPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(BackpackSyncPayload.TYPE, BackpackSyncPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ConfigSyncPayload.TYPE, ConfigSyncPayload.STREAM_CODEC);
    }

    private static <T extends CustomPacketPayload> void toServer(CustomPacketPayload.Type<T> type,
                                                                 StreamCodec<? super RegistryFriendlyByteBuf, T> codec,
                                                                 BiConsumer<T, IPayloadContext> handler) {
        PayloadTypeRegistry.serverboundPlay().register(type, codec);
        ServerPlayNetworking.registerGlobalReceiver(type,
                (payload, context) -> handler.accept(payload, new IPayloadContext(context.player())));
    }
}
