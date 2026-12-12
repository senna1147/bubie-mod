package com.bubie.network;

import com.bubie.Bubie;
import com.bubie.compat.BlueprintCompat;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.CourierMode;
import com.bubie.entity.DigFilter;
import com.bubie.entity.Face;
import com.bubie.entity.JobType;
import com.bubie.entity.Look;
import com.bubie.entity.Mode;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** A button in the Bubie's menu, sent to the server. */
public record BubieCommandPayload(int entityId, int command, int value) implements CustomPacketPayload {
    // 3 was the Miner's Vein/Tunnel mode, gone with its Work mode
    public static final int SET_MODE = 0, SET_JOB = 1, TOGGLE_FILTER = 2,
            CLEAR_AREA = 4, CLEAR_CHEST = 5, CLEAR_HOME = 6, SET_LOOK = 7,
            DJ_TOGGLE = 8, DJ_VOLUME = 11, SET_RADIUS = 14, SET_COURIER_MODE = 15, DELIVER_HOME = 16,
            CLEAR_DUMMY_LOG = 17;

    public static final Type<BubieCommandPayload> TYPE = new Type<>(Bubie.id("command"));
    public static final StreamCodec<ByteBuf, BubieCommandPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, BubieCommandPayload::entityId,
            ByteBufCodecs.VAR_INT, BubieCommandPayload::command,
            ByteBufCodecs.VAR_INT, BubieCommandPayload::value,
            BubieCommandPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(BubieCommandPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            Player player = context.player();
            if (!(player.level().getEntity(payload.entityId()) instanceof BubieEntity bubie)) return;
            int v = payload.value();
            if (!bubie.canCommand(player) || bubie.distanceToSqr(player) > 12 * 12) return;
            switch (payload.command()) {
                case SET_MODE -> bubie.setMode(Mode.byId(v));
                case SET_JOB -> {
                    // without Base Blueprint the Builder is skipped, in whichever direction the player was going
                    JobType job = JobType.byId(v);
                    if (job == JobType.BUILDER && !BlueprintCompat.loaded()) {
                        job = job.step(bubie.getJob().step(1) == JobType.BUILDER ? 1 : -1);
                    }
                    bubie.setJob(job);
                    // a staying Bubie given a job with somewhere to do it starts at once; a following one keeps following
                    if (bubie.getMode() == Mode.STAY && job.works()
                            && (bubie.getMarkedArea() != null || bubie.getChest() != null || bubie.getHome() != null)) {
                        bubie.setMode(Mode.WORK);
                    }
                }
                case TOGGLE_FILTER -> {
                    if (v >= 0 && v < DigFilter.values().length) bubie.setDigFilter(DigFilter.click(bubie.getDigFilter(), DigFilter.values()[v]));
                }
                case SET_COURIER_MODE -> bubie.setCourierMode(CourierMode.byId(v));
                case DELIVER_HOME -> bubie.deliverLootHome(player);
                case CLEAR_AREA -> bubie.setArea(null);
                case CLEAR_CHEST -> bubie.setChest(null);
                case CLEAR_HOME -> bubie.setHome(null);
                case CLEAR_DUMMY_LOG -> bubie.damageLog().clear();
                case SET_LOOK -> {
                    bubie.setLook(Look.unpack(v));
                    bubie.showMood(Face.HAPPY, 60);
                    bubie.playSound(SoundEvents.NOTE_BLOCK_CHIME.value(), 0.8F, 1.6F);
                }
                case SET_RADIUS -> bubie.setWorkRadius(v);
                case DJ_TOGGLE -> bubie.dj().toggle();
                case DJ_VOLUME -> bubie.setDjVolume(v);
                default -> {
                }
            }
        });
    }
}
