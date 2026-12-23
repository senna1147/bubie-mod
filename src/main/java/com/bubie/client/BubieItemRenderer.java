package com.bubie.client;

import com.bubie.Bubie;
import com.bubie.data.Nbt;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.JobType;
import com.bubie.entity.Look;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The Bubie item's icon is the Bubie folded into it, in 3D: its face colours, its outfit, its job's hat and the tool
 * in its hand, the way Easy Villagers shows the villager it holds, so each one can be told apart in the inventory. A
 * new Bubie (nothing folded in yet) shows the plain one. A special item model ({@code bubie:bubie} in
 * {@code items/bubie.json}); the display transforms come from {@code models/item/bubie_3d.json}.
 * <p>
 * Each look is drawn by a Bubie made on the client and never added to the world, kept in a small cache.
 */
public final class BubieItemRenderer implements SpecialModelRenderer<BubieItemRenderer.Data> {
    private static final int CACHE = 64;
    /** The entity id of Bubies that are only drawn (in items and menus): real ones are above 0. */
    static final int DISPLAY_ID = -1147;
    private static final CameraRenderState CAMERA = new CameraRenderState();

    /** What an item holds: its saved look, job and tool (any may be missing on a new Bubie). */
    public record Data(String key, @Nullable CompoundTag look, JobType job, @Nullable CompoundTag tool) {
    }

    private final Map<String, BubieEntity> models = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, BubieEntity> eldest) {
            return size() > CACHE;
        }
    };
    @Nullable
    private ClientLevel cachedFor;

    @Override
    public void submit(@Nullable Data data, PoseStack pose, SubmitNodeCollector collector, int light, int overlay,
                       boolean hasFoil, int outlineColor) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        BubieEntity bubie = model(level, data == null ? new Data("-", null, JobType.NONE, null) : data);
        if (bubie == null) return;
        @SuppressWarnings("unchecked")
        EntityRenderer<BubieEntity, EntityRenderState> renderer =
                (EntityRenderer<BubieEntity, EntityRenderState>) mc.getEntityRenderDispatcher().getRenderer(bubie);
        EntityRenderState state = renderer.createRenderState(bubie, 0.0F);
        state.lightCoords = light;
        state.outlineColor = outlineColor;
        state.shadowPieces.clear();
        state.nameTag = null;
        if (state instanceof LivingEntityRenderState living) {
            living.bodyRot = 0.0F;
            living.yRot = 0.0F;
            living.xRot = 0.0F;
        }
        pose.pushPose();
        pose.translate(0.5F, 0.02F, 0.5F);
        renderer.submit(state, pose, collector, CAMERA);
        pose.popPose();
    }

    @Override
    public void getExtents(Consumer<Vector3fc> output) {
        // a block-sized box around the little robot (it is a block tall, a bit wider than half a block)
        for (float x : new float[]{0.1F, 0.9F}) {
            for (float y : new float[]{0.0F, 1.0F}) {
                for (float z : new float[]{0.2F, 0.8F}) output.accept(new Vector3f(x, y, z));
            }
        }
    }

    @Nullable
    @Override
    public Data extractArgument(ItemStack stack) {
        CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
        if (custom == null) return null;
        CompoundTag root = custom.copyTag();
        if (!root.contains("Bubie")) return null;
        CompoundTag data = root.getCompoundOrEmpty("Bubie");
        CompoundTag look = data.contains("Look") ? data.getCompoundOrEmpty("Look") : null;
        JobType job = data.contains("Job") ? JobType.byId(data.getByteOr("Job", (byte) 0)) : JobType.NONE;
        CompoundTag tool = data.contains("Tool") ? data.getCompoundOrEmpty("Tool") : null;
        String key = (look == null ? "-" : look.toString()) + "|" + job.ordinal() + "|"
                + (tool == null ? "-" : tool.getStringOr("id", ""));
        return new Data(key, look, job, tool);
    }

    /** The Bubie that shows this data: its saved look, job and tool, or a plain new one. */
    @Nullable
    private BubieEntity model(ClientLevel level, Data data) {
        if (level != cachedFor) {
            models.clear();
            cachedFor = level;
        }
        BubieEntity cached = models.get(data.key());
        if (cached != null) return cached;
        BubieEntity bubie = Bubie.BUBIE_ENTITY.get().create(level, EntitySpawnReason.LOAD);
        if (bubie == null) return null;
        bubie.setId(DISPLAY_ID); // never added to a level, which would give it one; the renderers ask for it
        Look look = data.look() != null ? Look.load(data.look()) : Look.DEFAULT;
        ItemStack tool = data.tool() != null ? Nbt.parseStack(level.registryAccess(), data.tool()) : ItemStack.EMPTY;
        bubie.showAsItem(look, data.job(), tool);
        bubie.setYRot(0F);
        bubie.yBodyRot = 0F;
        bubie.yHeadRot = 0F;
        models.put(data.key(), bubie);
        return bubie;
    }

    /** The JSON side: {@code "type": "bubie:bubie"} with no options. */
    public record Unbaked() implements SpecialModelRenderer.Unbaked<Data> {
        public static final MapCodec<Unbaked> MAP_CODEC = MapCodec.unit(new Unbaked());

        @Override
        public SpecialModelRenderer<Data> bake(SpecialModelRenderer.BakingContext context) {
            return new BubieItemRenderer();
        }

        @Override
        public MapCodec<Unbaked> type() {
            return MAP_CODEC;
        }
    }
}
