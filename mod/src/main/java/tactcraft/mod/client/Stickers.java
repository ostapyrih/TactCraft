package tactcraft.mod.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import org.joml.Matrix4f;
import tactcraft.emulator.PrintedPage;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.console.CartridgeItem;
import tactcraft.mod.pocket.PocketCartridgeItem;
import tactcraft.mod.printer.Sticker;
import tactcraft.mod.printer.StickerItem;

/** Draws what players have printed on their labels: on the item itself, in hands and slots, and on a cartridge in a console. */
final class Stickers {
    /** As an image wants them: alpha, blue, green, red. The number is the ink, see {@link PrintedPage}; nothing is paper. */
    private static final int[] INKS = {0xFFEAF2F4, 0xFF5A28D0, 0xFFC88028, 0xFF963C5A, 0xFF1ED2F4, 0xFF1E48E0, 0xFF46963C, 0xFF2A2424};
    private static final int SIZE = PrintedPage.LABEL, MOST = 256;
    /** In hands each dot is a clear square, small in a slot they blend. */
    private static final int LARGE = 4;
    /** Where the front of a flat item is, and a little before it. */
    private static final float FRONT = 8.5F / 16 + 0.001F, BACK = 7.5F / 16 - 0.001F;

    private record Key(String picture, int scale) { }

    private static final Map<Key, ResourceLocation> TEXTURES = new LinkedHashMap<>(16, 0.75F, true);
    private static int made;

    private Stickers() { }

    static int ink(int number) { return INKS[number & PrintedPage.BLACK]; }

    private static ResourceLocation texture(Sticker sticker, int scale) {
        return TEXTURES.computeIfAbsent(new Key(sticker.picture(), scale), key -> {
            byte[] dots = sticker.dots();
            NativeImage image = new NativeImage(SIZE * scale, SIZE * scale, false);
            for (int y = 0; y < SIZE * scale; y++) {
                for (int x = 0; x < SIZE * scale; x++) {
                    image.setPixelRGBA(x, y, ink(dots[y / scale * SIZE + x / scale]));
                }
            }
            ResourceLocation id = TactCraft.id("sticker/" + made++);
            Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image));
            return id;
        });
    }

    /** Called between frames, so that nothing that is still to be drawn goes away. */
    static void tick() {
        var oldest = TEXTURES.values().iterator();
        while (TEXTURES.size() > MOST && oldest.hasNext()) {
            Minecraft.getInstance().getTextureManager().release(oldest.next());
            oldest.remove();
        }
    }

    /** A square that faces south, or north. @param left in blocks, as seen from the south */
    static void draw(Sticker sticker, boolean small, boolean south, PoseStack pose, MultiBufferSource buffers, float left, float top, float side, float z, int light) {
        VertexConsumer out = buffers.getBuffer(ScreenRenderType.of(texture(sticker, small ? 1 : LARGE)));
        Matrix4f at = pose.last().pose();
        float right = left + side, bottom = top - side;
        float west = south ? 0 : 1, east = 1 - west;
        float[][] corners = south ? new float[][] {{left, top, 0}, {left, bottom, 1}, {right, bottom, 1}, {right, top, 0}}
                : new float[][] {{right, top, 0}, {right, bottom, 1}, {left, bottom, 1}, {left, top, 0}};
        for (float[] corner : corners) {
            out.addVertex(at, corner[0], corner[1], z).setColor(-1).setUv(corner[0] == left ? west : east, corner[2]).setLight(light);
        }
    }

    // ---- On items ----

    private static List<Item> items() {
        return BuiltInRegistries.ITEM.stream().filter(item -> item instanceof CartridgeItem || item instanceof PocketCartridgeItem || item instanceof StickerItem).toList();
    }

    static void wrap(ModelEvent.ModifyBakingResult event) {
        for (Item item : items()) {
            event.getModels().computeIfPresent(ModelResourceLocation.inventory(BuiltInRegistries.ITEM.getKey(item)), (id, model) -> new Plain(model));
        }
    }

    static void register(RegisterClientExtensionsEvent event) {
        event.registerItem(new IClientItemExtensions() {
            private Renderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) {
                    renderer = new Renderer();
                }
                return renderer;
            }
        }, items().toArray(Item[]::new));
    }

    /** The model of the item, which turns into another one when there is a sticker on it. */
    private static final class Plain extends BakedModelWrapper<BakedModel> {
        private final ItemOverrides overrides;

        Plain(BakedModel model) {
            super(model);
            BakedModel withSticker = new WithSticker(model);
            overrides = new ItemOverrides() {
                @Override
                public BakedModel resolve(BakedModel self, ItemStack stack, ClientLevel level, LivingEntity entity, int seed) {
                    return Sticker.of(stack) == null ? self : withSticker;
                }
            };
        }

        @Override
        public ItemOverrides getOverrides() { return overrides; }
    }

    private static final class WithSticker extends BakedModelWrapper<BakedModel> {
        WithSticker(BakedModel model) { super(model); }

        BakedModel plain() { return originalModel; }

        @Override
        public boolean isCustomRenderer() { return true; }

        @Override
        public BakedModel applyTransform(ItemDisplayContext context, PoseStack pose, boolean left) {
            super.applyTransform(context, pose, left);
            return this;
        }
    }

    private static final class Renderer extends BlockEntityWithoutLevelRenderer {
        Renderer() { super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels()); }

        @Override
        public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
            ItemRenderer items = Minecraft.getInstance().getItemRenderer();
            Sticker sticker = Sticker.of(stack);
            if (sticker == null || !(items.getModel(stack, null, null, 0) instanceof WithSticker model)) {
                return;
            }
            items.renderModelLists(model.plain(), stack, light, overlay, pose,
                    ItemRenderer.getFoilBufferDirect(buffers, Sheets.cutoutBlockSheet(), true, stack.hasFoil()));
            // In pixels of the picture of the item
            float left = 4, top = 3, side = 8;
            if (stack.getItem() instanceof PocketCartridgeItem) {
                left = 4.5F;
                top = 4.5F;
                side = 7;
            } else if (stack.is(Registry.LABEL_PRINTED.get())) {
                left = 3;
                top = 3;
                side = 10;
            }
            boolean small = context == ItemDisplayContext.GUI;
            draw(sticker, small, true, pose, buffers, left / 16, 1 - top / 16, side / 16, FRONT, light);
            if (!small) {
                draw(sticker, false, false, pose, buffers, left / 16, 1 - top / 16, side / 16, BACK, light);
            }
        }
    }
}
