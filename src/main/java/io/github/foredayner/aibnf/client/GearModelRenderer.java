package io.github.foredayner.aibnf.client;

import io.github.foredayner.aibnf.AiBuildAssistantMod;
import io.github.foredayner.aibnf.ai.build.BuildPlan;
import io.github.foredayner.aibnf.ai.build.GearItems;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Draws an AI equipment item as its 3D model: every part is a small box with its block's
 * texture. The model's grip point (0, 0, 0) sits where a vanilla sword's handle is and the
 * model, which points up (+Y), is tilted like a sword sprite, so the game's hand-held
 * positions (first and third person) work for it. In inventories it is scaled to fit a slot.
 */
public final class GearModelRenderer implements SpecialModelRenderer<GearModelRenderer.Model> {

    public static final ResourceLocation TYPE_ID = ResourceLocation.fromNamespaceAndPath(AiBuildAssistantMod.MOD_ID, "gear_model");

    /** A decoded model: parts with their textures, and its outline after the sword tilt. */
    public record Model(List<BuildPlan.Part> parts, List<TextureAtlasSprite> sprites, float[] tilted, boolean worn,
                        Map<Integer, List<BuildPlan.Anim>> anims, BuildPlan.Aura aura, float reach, boolean bow, Model arrow,
                        float length, int[] colors, boolean[] clear, List<Model> arrows, Object[] cache) {

        public Model(List<BuildPlan.Part> parts, List<TextureAtlasSprite> sprites, float[] tilted, boolean worn,
                     Map<Integer, List<BuildPlan.Anim>> anims, BuildPlan.Aura aura, float reach, boolean bow, Model arrow,
                     float length, int[] colors, boolean[] clear, List<Model> arrows) {
            this(parts, sprites, tilted, worn, anims, aura, reach, bow, arrow, length, colors, clear, arrows, new Object[2]);
        }

        /** Its still pieces' faces, worked out once (GearBaked). */
        GearBaked baked() {
            synchronized (cache) {
                if (cache[0] == null) {
                    cache[0] = GearBaked.of(this, waves());
                }
                return (GearBaked) cache[0];
            }
        }

        /** Its colour waves (worked out once), or null when it has none. */
        Waves waves() {
            synchronized (cache) {
                if (cache[1] == null) {
                    Waves w = Waves.of(this);
                    cache[1] = w == null ? Boolean.FALSE : w;
                }
                return cache[1] instanceof Waves w ? w : null;
            }
        }

        /** A bow's arrow shape number i (shapes shot in turn or at random); the first if there is no such one. */
        public Model arrow(int i) {
            if (arrows == null || arrows.isEmpty()) {
                return arrow;
            }
            Model m = arrows.get(Math.floorMod(i, arrows.size()));
            return m != null ? m : arrow;
        }
    }

    /** First person, long weapons: extra tilt (degrees) and how far up the shaft it looks held (per block). */
    static final float FIRST_PERSON_LONG_TILT = 30.0F;
    static final float FIRST_PERSON_LONG_SLIDE = 0.5F;

    /** Hand-held models at least this long (blocks) are held with both hands in third person. */
    public static final float TWO_HANDED_LENGTH = 2.0F;

    /**
     * Scale of a hand-held model. Up to vanilla size it is drawn like before (a 1.45 sword about as
     * big as a vanilla one); longer ones grow toward their real size in third person (a 3-block
     * greatsword is 3 blocks), and in first person they are kept short enough to fit the view.
     */
    static float handScale(float length, boolean firstPerson) {
        if (firstPerson) {
            return HAND_SCALE * Math.min(1.0F, 1.8F / Math.max(0.1F, length));
        }
        float t = Math.max(0, Math.min(1, (length - 1.6F) / 1.4F));
        return HAND_SCALE + t * (1.0F / 0.85F - HAND_SCALE);
    }

    /** True when the main-hand stack is a long AI weapon (held with both hands in third person). */
    public static boolean twoHanded(ItemStack stack) {
        if (!(stack.getItem() instanceof io.github.foredayner.aibnf.content.GearItem gear) || gear.kind().worn()
            || gear.kind() == io.github.foredayner.aibnf.content.GearKind.BOW) {
            return false;
        }
        Model model = modelFor(stack);
        return model != null && model.length() >= TWO_HANDED_LENGTH;
    }

    /**
     * How far (blocks) the biggest AI equipment this entity holds or wears reaches from it, or 0.
     * Used to keep big equipment (a balloon above the head) from vanishing when the wearer's own
     * outline is off screen.
     */
    public static float reachOf(net.minecraft.world.entity.LivingEntity entity) {
        float reach = 0;
        for (net.minecraft.world.entity.EquipmentSlot slot : REACH_SLOTS) {
            reach = Math.max(reach, reachOf(entity.getItemBySlot(slot)));
        }
        for (WornGear.Piece piece : WornGear.of(entity)) {
            reach = Math.max(reach, reachOf(piece.stack()));
        }
        return reach;
    }

    private static float reachOf(ItemStack stack) {
        if (stack.getItem() instanceof io.github.foredayner.aibnf.content.GearItem) {
            Model model = modelFor(stack);
            if (model != null) {
                return model.reach();
            }
        }
        return 0;
    }

    private static final net.minecraft.world.entity.EquipmentSlot[] REACH_SLOTS = {
        net.minecraft.world.entity.EquipmentSlot.MAINHAND, net.minecraft.world.entity.EquipmentSlot.OFFHAND };


    private static final float GRIP_X = 0.2F;
    private static final float GRIP_Y = 0.2F;
    private static final float TILT = (float) Math.toRadians(-45);
    private static final float HAND_SCALE = 0.8F;
    /** The grip of the vanilla bow sprite (its limbs run along the same diagonal as a sword's blade). */
    private static final float BOW_GRIP_X = 0.31F;
    private static final float BOW_GRIP_Y = 0.69F;

    /** Decoded models by item data, so the gzip and JSON are read once per stack, not every frame. */
    private static final Map<Integer, Map.Entry<WeakReference<CustomData>, Model>> CACHE = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, Map.Entry<WeakReference<CustomData>, Model>> eldest) {
            return size() > 64;
        }
    };

    @Override
    public Model extractArgument(ItemStack stack) {
        return modelFor(stack);
    }

    /** The decoded model on a gear stack (cached), or null. */
    public static Model modelFor(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return null;
        }
        int key = System.identityHashCode(data);
        Map.Entry<WeakReference<CustomData>, Model> hit = CACHE.get(key);
        if (hit != null && hit.getKey().get() == data) {
            return hit.getValue();
        }
        BuildPlan plan = GearItems.modelOf(stack);
        boolean worn = stack.getItem() instanceof io.github.foredayner.aibnf.content.GearItem gear && gear.kind().worn();
        boolean bow = stack.getItem() instanceof io.github.foredayner.aibnf.content.GearItem gear2 && gear2.kind() == io.github.foredayner.aibnf.content.GearKind.BOW;
        Model model = plan == null || plan.parts.isEmpty() ? null : decode(plan, worn, bow);
        CACHE.put(key, Map.entry(new WeakReference<>(data), model == null ? EMPTY : model));
        return model;
    }

    private static final Model EMPTY = new Model(List.of(), List.of(), new float[4], false, Map.of(), null, 0, false, null, 0,
        new int[0], new boolean[0], List.of());

    /** A plan's pieces (an object, equipment, a library prop) as they stand, in the current matrix: for the 3D pictures. */
    public static void drawPlan(PoseStack matrices, MultiBufferSource vertexConsumers, BuildPlan plan, int light, int overlay) {
        Model model;
        synchronized (OBJECT_MODELS) {
            model = OBJECT_MODELS.computeIfAbsent(plan, p -> decode(p, true, false));
        }
        draw(matrices, vertexConsumers, Sheets.cutoutBlockSheet(), model, light, overlay);
    }

    private static final Map<BuildPlan, Model> OBJECT_MODELS = new java.util.WeakHashMap<>();

    private static Model decode(BuildPlan plan, boolean worn, boolean bow) {
        // A bow's arrow pieces are not part of the bow: they are the shape of the arrows it shoots.
        // Several shapes are shot in turn or at random (ai.arrowStart(1..8)).
        List<BuildPlan.Part> arrowParts = new ArrayList<>();
        List<List<BuildPlan.Part>> shapes = new ArrayList<>();
        List<BuildPlan.Part> own = new ArrayList<>();
        for (BuildPlan.Part p : plan.parts) {
            if (BuildPlan.isArrow(p.group)) {
                arrowParts.add(p);
                int i = p.group - BuildPlan.ARROW_GROUP;
                while (shapes.size() <= i) {
                    shapes.add(new ArrayList<>());
                }
                shapes.get(i).add(p);
            } else {
                own.add(p);
            }
        }
        Model arrow = null;
        List<Model> arrows = new ArrayList<>();
        if (!worn && !arrowParts.isEmpty()) {
            // Bows' arrows, and what melee weapons send with a swing.
            for (List<BuildPlan.Part> shape : shapes) {
                arrows.add(shape.isEmpty() ? null : arrowModel(shape));
            }
            for (Model m : arrows) {
                if (m != null) {
                    arrow = m;
                    break;
                }
            }
        }
        if (own.isEmpty()) {
            own = arrowParts; // only an arrow: show it
        }
        plan = copyWithParts(plan, own);
        List<TextureAtlasSprite> sprites = new ArrayList<>();
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        float tilt = worn ? 0 : TILT;
        float c = (float) Math.cos(tilt), s = (float) Math.sin(tilt);
        float reach = 0;
        float lowY = Float.MAX_VALUE, highY = -Float.MAX_VALUE;
        for (BuildPlan.Part p : plan.parts) {
            lowY = (float) Math.min(lowY, p.y - p.sy / 2);
            highY = (float) Math.max(highY, p.y + p.sy / 2);
            sprites.add(spriteOf(p.block));
            double r = Math.sqrt(p.sx * p.sx + p.sy * p.sy + p.sz * p.sz) / 2;
            reach = (float) Math.max(reach, Math.sqrt(p.x * p.x + p.y * p.y + p.z * p.z) + r);
            for (int i = 0; i < 4; i++) {
                float x = (float) (p.x + ((i & 1) == 0 ? -r : r));
                float y = (float) (p.y + ((i & 2) == 0 ? -r : r));
                float tx = x * c - y * s, ty = x * s + y * c;
                minX = Math.min(minX, tx); maxX = Math.max(maxX, tx);
                minY = Math.min(minY, ty); maxY = Math.max(maxY, ty);
            }
        }
        Map<Integer, List<BuildPlan.Anim>> anims = new java.util.HashMap<>();
        if (plan.anims != null) {
            for (BuildPlan.Anim a : plan.anims) {
                anims.computeIfAbsent(a.group, k -> new ArrayList<>()).add(a);
            }
        }
        return new Model(plan.parts, sprites, new float[] { minX, minY, maxX, maxY }, worn, anims, plan.aura, reach, bow, arrow,
            plan.parts.isEmpty() ? 0 : highY - lowY, colorsOf(plan.parts), clearOf(plan.parts), arrows);
    }

    private static Model arrowModel(List<BuildPlan.Part> parts) {
        List<TextureAtlasSprite> sprites = new ArrayList<>();
        float reach = 0;
        for (BuildPlan.Part p : parts) {
            sprites.add(spriteOf(p.block));
            reach = (float) Math.max(reach, p.y + p.sy / 2);
        }
        return new Model(parts, sprites, new float[4], false, Map.of(), null, reach, false, null, reach,
            colorsOf(parts), clearOf(parts), List.of());
    }

    private static BuildPlan copyWithParts(BuildPlan plan, List<BuildPlan.Part> parts) {
        BuildPlan copy = new BuildPlan();
        copy.parts = parts;
        copy.anims = plan.anims;
        copy.aura = plan.aura;
        return copy;
    }

    /** Painted pieces: their colour (with opacity); block pieces draw their texture as it is. */
    private static int[] colorsOf(List<BuildPlan.Part> parts) {
        int[] out = new int[parts.size()];
        for (int i = 0; i < out.length; i++) {
            String b = parts.get(i).block;
            out[i] = io.github.foredayner.aibnf.ai.build.Paint.valid(b) ? io.github.foredayner.aibnf.ai.build.Paint.argb(b) : 0xFFFFFFFF;
        }
        return out;
    }

    /** See-through pieces (a colour below full opacity, or glass, ice, slime, honey...): drawn translucent. */
    private static boolean[] clearOf(List<BuildPlan.Part> parts) {
        boolean[] out = new boolean[parts.size()];
        for (int i = 0; i < out.length; i++) {
            String b = parts.get(i).block;
            if (io.github.foredayner.aibnf.ai.build.Paint.valid(b)) {
                out[i] = io.github.foredayner.aibnf.ai.build.Paint.opacity(b) < 100;
                continue;
            }
            try {
                String id = b.contains("[") ? b.substring(0, b.indexOf('[')) : b;
                ResourceLocation parsed = ResourceLocation.tryParse(id);
                Block block = parsed == null ? null : BuiltInRegistries.BLOCK.get(parsed);
                out[i] = block != null && net.minecraft.client.renderer.ItemBlockRenderTypes.getChunkRenderType(block.defaultBlockState())
                    == net.minecraft.client.renderer.RenderType.translucent();
            } catch (RuntimeException exception) {
                out[i] = false;
            }
        }
        return out;
    }

    /** The white texture painted pieces are tinted from. */
    private static final ResourceLocation PAINT_SPRITE = ResourceLocation.fromNamespaceAndPath(AiBuildAssistantMod.MOD_ID, "block/paint");

    private static TextureAtlasSprite spriteOf(String block) {
        if (io.github.foredayner.aibnf.ai.build.Paint.valid(block)) {
            return Minecraft.getInstance().getTextureAtlas(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS)
                .apply(PAINT_SPRITE);
        }
        String id = block.contains("[") ? block.substring(0, block.indexOf('[')) : block;
        ResourceLocation parsed = ResourceLocation.tryParse(id);
        Block b = BuiltInRegistries.BLOCK.get(parsed == null ? ResourceLocation.withDefaultNamespace("stone") : parsed);
        BlockState state = b.defaultBlockState();
        return Minecraft.getInstance().getModelManager().getBlockModelShaper().getParticleIcon(state);
    }

    @Override
    public void render(Model model, ItemDisplayContext mode, PoseStack matrices, MultiBufferSource vertexConsumers,
                       int light, int overlay, boolean glint) {
        if (model == null || model.parts().isEmpty() || mode == ItemDisplayContext.HEAD) {
            return; // worn equipment on the head is drawn by WearRenderer
        }
        matrices.pushPose();
        if (model.worn()) {
            // Helmets, armour and back items as an item: upright, fitted (a little smaller in the hand).
            float[] t = model.tilted();
            float size = Math.max(t[2] - t[0], t[3] - t[1]);
            boolean slot = mode == ItemDisplayContext.GUI || mode == ItemDisplayContext.FIXED;
            float scale = (slot ? 0.95F : 0.6F) / Math.max(0.2F, size);
            matrices.translate(0.5F, 0.5F, 0.5F);
            matrices.scale(scale, scale, scale);
            matrices.translate(-(t[0] + t[2]) / 2, -(t[1] + t[3]) / 2, 0);
            draw(matrices, vertexConsumers, Sheets.cutoutBlockSheet(), model, light, overlay,
                mode != ItemDisplayContext.GUI && mode != ItemDisplayContext.FIXED);
            matrices.popPose();
            return;
        }
        if (mode == ItemDisplayContext.GUI || mode == ItemDisplayContext.FIXED) {
            // Fit the tilted model into the slot, centred.
            float[] t = model.tilted();
            float size = Math.max(t[2] - t[0], t[3] - t[1]);
            float scale = 0.95F / Math.max(0.2F, size);
            matrices.translate(0.5F, 0.5F, 0.5F);
            matrices.scale(scale, scale, scale);
            matrices.translate(-(t[0] + t[2]) / 2, -(t[1] + t[3]) / 2, 0);
        } else if (model.bow()) {
            // A bow: its grip where the vanilla bow sprite's grip is, so the bow poses (drawing too) fit it.
            matrices.translate(BOW_GRIP_X, BOW_GRIP_Y, 0.5F);
        } else {
            // In the hand: a 1.45-block AI sword shows about as big as a vanilla sword; big ones grow.
            float scale = handScale(model.length(), mode.firstPerson());
            matrices.translate(GRIP_X, GRIP_Y, 0.5F);
            matrices.scale(scale, scale, scale);
        }
        matrices.mulPose(new Quaternionf().rotateZ(TILT));
        if (mode.firstPerson() && !model.bow() && !model.worn() && model.length() >= TWO_HANDED_LENGTH) {
            // A long weapon in first person: laid a little lower and held further up the shaft (in look only),
            // so its head or blade is in view instead of above the screen.
            matrices.mulPose(new Quaternionf().rotateZ((float) Math.toRadians(FIRST_PERSON_LONG_TILT)));
            matrices.translate(0, -(model.length() - 1.6F) * FIRST_PERSON_LONG_SLIDE, 0);
        }
        draw(matrices, vertexConsumers, Sheets.cutoutBlockSheet(), model, light, overlay,
                mode != ItemDisplayContext.GUI && mode != ItemDisplayContext.FIXED);
        if (mode != ItemDisplayContext.GUI && mode != ItemDisplayContext.FIXED) {
            drawAura(matrices, vertexConsumers, model, overlay);
        }
        matrices.popPose();
    }

    private static final ResourceLocation WHITE = ResourceLocation.fromNamespaceAndPath(AiBuildAssistantMod.MOD_ID, "textures/misc/white.png");

    /**
     * The aura: two see-through, shining shells around every piece (a small and a wider one),
     * slowly breathing, in the aura's colour. Moving parts carry their shell with them.
     */
    static void drawAura(PoseStack matrices, MultiBufferSource vertexConsumers, Model model, int overlay) {
        BuildPlan.Aura aura = model.aura();
        if (aura == null || model.parts().isEmpty() || far(matrices)) {
            return; // far away the halo is not drawn
        }
        VertexConsumer buffer = vertexConsumers.getBuffer(net.minecraft.client.renderer.RenderType.entityTranslucentEmissive(WHITE));
        double seconds = seconds();
        double breathe = 0.8 + 0.2 * Math.sin(2 * Math.PI * 0.6 * seconds);
        double[][] shells = { { 0.025, 0.30 }, { 0.07, 0.13 } };
        for (double[] shell : shells) {
            int alpha = (int) Math.round(255 * Math.min(0.6, shell[1] * aura.strength * breathe));
            int argb = (alpha << 24) | (aura.color & 0xFFFFFF);
            for (BuildPlan.Part part : model.parts()) {
                List<BuildPlan.Anim> anims = part.group == 0 ? null : model.anims().get(part.group);
                matrices.pushPose();
                if (anims != null) {
                    for (BuildPlan.Anim a : anims) {
                        animate(matrices, a, seconds, 0);
                    }
                }
                shellBox(matrices, buffer, part, (float) shell[0], argb, overlay);
                matrices.popPose();
            }
        }
    }

    private static void shellBox(PoseStack matrices, VertexConsumer buffer, BuildPlan.Part p, float margin, int argb, int overlay) {
        matrices.pushPose();
        matrices.translate((float) p.x, (float) p.y, (float) p.z);
        matrices.mulPose(new Quaternionf()
            .rotateY((float) Math.toRadians(p.yaw))
            .rotateX((float) Math.toRadians(p.pitch))
            .rotateZ((float) Math.toRadians(p.roll)));
        PoseStack.Pose e = matrices.last();
        float hx = (float) p.sx / 2 + margin, hy = (float) p.sy / 2 + margin, hz = (float) p.sz / 2 + margin;
        Vector3f[] corner = new Vector3f[8];
        for (int i = 0; i < 8; i++) {
            corner[i] = new Vector3f((i & 1) == 0 ? -hx : hx, (i & 2) == 0 ? -hy : hy, (i & 4) == 0 ? -hz : hz);
        }
        for (int[] f : FACES) {
            for (int k = 0; k < 4; k++) {
                buffer.addVertex(e, corner[f[k]]).setColor(argb).setUv(0.5F, 0.5F).setOverlay(overlay).setLight(0xF000F0)
                    .setNormal(e, f[4], f[5], f[6]);
            }
        }
        matrices.popPose();
    }

    /**
     * Every part of the model as a textured box, in the current matrix, moving parts at this
     * moment: solid pieces in {@code solid}, see-through ones (pale colours, glass, ice...) after
     * them in a translucent layer.
     */
    static void draw(PoseStack matrices, MultiBufferSource vertexConsumers, net.minecraft.client.renderer.RenderType solid,
                     Model model, int light, int overlay) {
        draw(matrices, vertexConsumers, solid, model, light, overlay, false);
    }

    /** lod: in the world (not a slot or a picture): far away, the small details are left out. */
    static void draw(PoseStack matrices, MultiBufferSource vertexConsumers, net.minecraft.client.renderer.RenderType solid,
                     Model model, int light, int overlay, boolean lod) {
        boolean far = lod && far(matrices);
        draw(matrices, vertexConsumers.getBuffer(solid), model, light, overlay, false, far);
        if (hasClear(model)) {
            draw(matrices, vertexConsumers.getBuffer(net.minecraft.client.renderer.RenderType.entityTranslucent(
                net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS)), model, light, overlay, true, far);
        }
    }

    /** Beyond this many blocks from the camera, small details of worn and held equipment are not drawn. */
    static final float FAR = 20.0F;

    /** Whether the current matrix (camera-relative in the world) is far from the camera. */
    static boolean far(PoseStack matrices) {
        org.joml.Vector3f at = matrices.last().pose().getTranslation(new org.joml.Vector3f());
        return at.lengthSquared() > FAR * FAR;
    }

    private static boolean hasClear(Model model) {
        for (boolean c : model.clear()) {
            if (c) {
                return true;
            }
        }
        return false;
    }

    private static void draw(PoseStack matrices, VertexConsumer buffer, Model model, int light, int overlay, boolean clear,
                             boolean far) {
        double seconds = seconds();
        Waves waves = model.waves();
        GearBaked baked = model.baked();
        // Still pieces: their faces were worked out once (hidden ones left out); only drawn here.
        baked.draw(matrices.last(), buffer, light, overlay, clear, far);
        for (int i = 0; i < model.parts().size(); i++) {
            if (model.clear()[i] != clear || !baked.moving[i] || far && baked.small[i]) {
                continue;
            }
            BuildPlan.Part part = model.parts().get(i);
            BuildPlan.Anim wave = waves == null ? null : waves.of(part.group);
            List<BuildPlan.Anim> anims = part.group == 0 ? null : model.anims().get(part.group);
            if (anims == null) {
                box(matrices, buffer, part, model.sprites().get(i), model.colors()[i], wave == null ? light : 0xF000F0, overlay,
                    wave, waves, seconds);
                continue;
            }
            matrices.pushPose();
            int partLight = light;
            for (BuildPlan.Anim a : anims) {
                partLight = animate(matrices, a, seconds, partLight);
            }
            box(matrices, buffer, part, model.sprites().get(i), model.colors()[i], wave == null ? partLight : 0xF000F0, overlay,
                wave, waves, seconds);
            matrices.popPose();
        }
    }

    /** Colour waves (ai.colorWave) of a model: which group runs through which colours, over what height. */
    static final class Waves {
        final Map<Integer, BuildPlan.Anim> byGroup = new java.util.HashMap<>();
        final Map<Integer, float[]> range = new java.util.HashMap<>();

        /** Null when the model has none (the usual case: nothing more to do). */
        static Waves of(Model model) {
            Waves w = null;
            for (List<BuildPlan.Anim> list : model.anims().values()) {
                for (BuildPlan.Anim a : list) {
                    if ("color".equals(a.type) && a.colors != null && a.colors.length >= 2) {
                        if (w == null) {
                            w = new Waves();
                        }
                        w.byGroup.put(a.group, a);
                    }
                }
            }
            if (w == null) {
                return null;
            }
            // How high each waving group (and the whole item) reaches: its colours run over that.
            for (BuildPlan.Part p : model.parts()) {
                float low = (float) (p.y - p.sy / 2), high = (float) (p.y + p.sy / 2);
                for (int g : new int[] { p.group, BuildPlan.Anim.ALL }) {
                    if (w.byGroup.containsKey(g)) {
                        float[] r = w.range.computeIfAbsent(g, k -> new float[] { Float.MAX_VALUE, -Float.MAX_VALUE });
                        r[0] = Math.min(r[0], low);
                        r[1] = Math.max(r[1], high);
                    }
                }
            }
            return w;
        }

        BuildPlan.Anim of(int group) {
            BuildPlan.Anim a = group == 0 ? null : byGroup.get(group);
            return a != null ? a : byGroup.get(BuildPlan.Anim.ALL);
        }

        /** The wave's colour at a height of the item at this time. */
        int colorAt(BuildPlan.Anim a, float y, double seconds) {
            float[] r = range.get(byGroup.get(a.group) == a ? a.group : BuildPlan.Anim.ALL);
            double pos = r == null || r[1] - r[0] < 1e-4 ? 0 : (y - r[0]) / (r[1] - r[0]); // 0 bottom - 1 top
            return waveColor(a, pos, seconds);
        }
    }

    /** A colour wave's colour at a place (0 = bottom, 1 = top) and time: the colours pour down, up, or all change together. */
    static int waveColor(BuildPlan.Anim a, double pos, double seconds) {
        double along = switch (a.flow == null ? "down" : a.flow) {
            case "up" -> -pos * a.amount;
            case "all" -> 0;
            default -> pos * a.amount;
        };
        double x = a.speed * seconds + along;
        x -= Math.floor(x);
        int n = a.colors.length;
        double f = x * n;
        int i = (int) Math.floor(f) % n;
        double k = f - Math.floor(f);
        int c0 = a.colors[i], c1 = a.colors[(i + 1) % n];
        int r = (int) Math.round(((c0 >> 16) & 255) * (1 - k) + ((c1 >> 16) & 255) * k);
        int g = (int) Math.round(((c0 >> 8) & 255) * (1 - k) + ((c1 >> 8) & 255) * k);
        int b = (int) Math.round((c0 & 255) * (1 - k) + (c1 & 255) * k);
        return (r << 16) | (g << 8) | b;
    }

    /** A piece's colour (with its opacity) tinted by a wave colour. */
    private static int tint(int argb, int rgb) {
        int r = ((argb >> 16) & 255) * ((rgb >> 16) & 255) / 255;
        int g = ((argb >> 8) & 255) * ((rgb >> 8) & 255) / 255;
        int b = (argb & 255) * (rgb & 255) / 255;
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    /** Game time in seconds (smooth between ticks), so every player sees the same movement. */
    private static double seconds() {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null) {
            return System.currentTimeMillis() / 1000.0;
        }
        return (client.level.getGameTime() + client.getTimer().getGameTimeDeltaPartialTick(true)) / 20.0;
    }

    /** Apply one movement to the matrix; returns the light to use (glow = full brightness). */
    private static int animate(PoseStack m, BuildPlan.Anim a, double t, int light) {
        if ("glow".equals(a.type)) {
            return 0xF000F0;
        }
        double wave = Math.sin(2 * Math.PI * a.speed * t);
        org.joml.Vector3f axis = switch (a.axis == null ? "y" : a.axis) {
            case "x" -> new org.joml.Vector3f(1, 0, 0);
            case "z" -> new org.joml.Vector3f(0, 0, 1);
            default -> new org.joml.Vector3f(0, 1, 0);
        };
        float px = (float) a.px, py = (float) a.py, pz = (float) a.pz;
        switch (a.type) {
            case "spin" -> {
                double turns = (a.speed * t) % 1.0;
                m.translate(px, py, pz);
                m.mulPose(new Quaternionf().rotateAxis((float) (turns * 2 * Math.PI), axis));
                m.translate(-px, -py, -pz);
            }
            case "swing" -> {
                m.translate(px, py, pz);
                m.mulPose(new Quaternionf().rotateAxis((float) Math.toRadians(a.amount * wave), axis));
                m.translate(-px, -py, -pz);
            }
            case "bob" -> m.translate(axis.x * (float) (a.amount * wave), axis.y * (float) (a.amount * wave),
                axis.z * (float) (a.amount * wave));
            case "pulse" -> {
                float s = (float) (1 + a.amount * wave);
                m.translate(px, py, pz);
                m.scale(s, s, s);
                m.translate(-px, -py, -pz);
            }
            default -> {
            }
        }
        return light;
    }

    private static final int[][] FACES = {
        // corner indices (bit 0 = +x, bit 1 = +y, bit 2 = +z) for each face, counter-clockwise from outside, and the normal
        { 4, 5, 7, 6, 0, 0, 1 },   // +z
        { 1, 0, 2, 3, 0, 0, -1 },  // -z
        { 5, 1, 3, 7, 1, 0, 0 },   // +x
        { 0, 4, 6, 2, -1, 0, 0 },  // -x
        { 6, 7, 3, 2, 0, 1, 0 },   // +y
        { 0, 1, 5, 4, 0, -1, 0 },  // -y
    };

    private static void box(PoseStack matrices, VertexConsumer buffer, BuildPlan.Part p, TextureAtlasSprite sprite, int color, int light,
                            int overlay) {
        box(matrices, buffer, p, sprite, color, light, overlay, null, null, 0);
    }

    private static void box(PoseStack matrices, VertexConsumer buffer, BuildPlan.Part p, TextureAtlasSprite sprite, int color, int light,
                            int overlay, BuildPlan.Anim wave, Waves waves, double seconds) {
        matrices.pushPose();
        matrices.translate((float) p.x, (float) p.y, (float) p.z);
        Quaternionf turn = new Quaternionf()
            .rotateY((float) Math.toRadians(p.yaw))
            .rotateX((float) Math.toRadians(p.pitch))
            .rotateZ((float) Math.toRadians(p.roll));
        matrices.mulPose(turn);
        PoseStack.Pose e = matrices.last();
        if (p.shape != null) {
            // A smooth round piece: the mesh instead of a box.
            SmoothShapes.draw(e, buffer, p.shape, (float) p.taper, (float) p.sx, (float) p.sy, (float) p.sz, color, light, overlay);
            matrices.popPose();
            return;
        }
        float hx = (float) p.sx / 2, hy = (float) p.sy / 2, hz = (float) p.sz / 2;
        Vector3f[] corner = new Vector3f[8];
        for (int i = 0; i < 8; i++) {
            corner[i] = new Vector3f((i & 1) == 0 ? -hx : hx, (i & 2) == 0 ? -hy : hy, (i & 4) == 0 ? -hz : hz);
        }
        // A colour wave: each corner takes the colour at its height, so a long blade shows the gradient.
        int[] cornerColor = new int[8];
        for (int i = 0; i < 8; i++) {
            cornerColor[i] = wave == null ? color
                : tint(color, waves.colorAt(wave, (float) p.y + turn.transform(new Vector3f(corner[i])).y, seconds));
        }
        for (int[] f : FACES) {
            // Texture: one block's texture per block of size, cut to the face (bigger faces stretch).
            float w, h;
            if (f[6] != 0) { w = (float) p.sx; h = (float) p.sy; }
            else if (f[4] != 0) { w = (float) p.sz; h = (float) p.sy; }
            else { w = (float) p.sx; h = (float) p.sz; }
            float u0 = sprite.getU0(), v0 = sprite.getV0();
            float u1 = u0 + (sprite.getU1() - u0) * Math.min(1, w);
            float v1 = v0 + (sprite.getV1() - v0) * Math.min(1, h);
            float[][] uv = { { u0, v1 }, { u1, v1 }, { u1, v0 }, { u0, v0 } };
            for (int k = 0; k < 4; k++) {
                buffer.addVertex(e, corner[f[k]]).setColor(cornerColor[f[k]]).setUv(uv[k][0], uv[k][1]).setOverlay(overlay).setLight(light)
                    .setNormal(e, f[4], f[5], f[6]);
            }
        }
        matrices.popPose();
    }
}
