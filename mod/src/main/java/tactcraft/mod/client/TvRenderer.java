package tactcraft.mod.client;

import tactcraft.mod.console.ConsoleBlock;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import tactcraft.emulator.VideoCard;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.CaseBack;
import tactcraft.mod.block.FacingBlock;
import tactcraft.mod.block.PcCaseBlock;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.tv.TvBlock;
import tactcraft.mod.tv.TvBlockEntity;
import tactcraft.mod.tv.TvInput;

/** The picture of a television, what it writes over it, and its cables. */
final class TvRenderer implements BlockEntityRenderer<TvBlockEntity> {
    private static final int YELLOW = 0xFFB89A28, WHITE = 0xFFC8C8C0, SNOW_SIZE = 128, MESSAGE_MILLIS = 2500, GREEN = 0xFF50F060;
    /** From the middle of a bracket of a CGA down to its round socket, in pixels. */
    private static final double RCA_UP = -1.15;
    /** Textures are blended with their other side at the rim; this keeps it out. */
    private static final float EDGE = 0.003F;
    private static final Random RANDOM = new Random();
    private static ResourceLocation snow;

    /** A glass that faces north, in pixels. */
    private record Glass(float left, float right, float top, float bottom) { }

    private static final Glass WOODEN = new Glass(14.5F, 4.5F, 11.5F, 4), COLOUR = new Glass(14, 2, 13.4F, 4.4F);

    @Override
    public void render(TvBlockEntity tv, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = tv.getBlockState();
        Direction facing = state.getValue(HorizontalDirectionalBlock.FACING);
        cable(tv, facing, pose, buffers);
        consoleCables(tv, facing, pose, buffers);
        AudioCableRenderer.toTelevision(tv, facing, pose, buffers);
        if (!state.getValue(TvBlock.LIT)) {
            return;
        }
        Glass glass = tv.model() == TvBlock.Model.WOODEN ? WOODEN : COLOUR;
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));
        pose.translate(-0.5, 0, -0.5);
        ResourceLocation game = tv.shownSource() == null ? null : ConsoleGames.picture(tv.shownSource());
        if (game != null) {
            quad(game, pose, buffers, glass, 0, 0, 1);
        } else if (tv.input() == TvInput.ANTENNA) {
            // Another part of the same noise in every picture looks like new noise.
            quad(snow(), pose, buffers, glass, RANDOM.nextFloat() / 2, RANDOM.nextFloat() / 2, 0.5F);
        } else {
            RemoteScreens.RemoteScreen screen = screen(tv);
            if (screen != null) {
                quad(screen.composite(), pose, buffers, glass, 0, 0, 1);
            }
        }
        if (tv.model() == TvBlock.Model.COLOUR && tv.millisSinceChange() < MESSAGE_MILLIS) {
            write(tv, pose, buffers, glass);
        }
        pose.popPose();
    }

    /** What the computer at the yellow socket shows, or null. */
    static RemoteScreens.RemoteScreen screen(TvBlockEntity tv) {
        BlockPos source = tv.input() == TvInput.RCA ? tv.source(TvInput.RCA) : null;
        RemoteScreens.RemoteScreen screen = source == null ? null : RemoteScreens.get(source);
        return screen != null && screen.frame().card() == VideoCard.CGA ? screen : null;
    }

    private static void write(TvBlockEntity tv, PoseStack pose, MultiBufferSource buffers, Glass glass) {
        String text = tv.volumeChanged() ? "VOL " + "|".repeat(tv.volume()) + ".".repeat(TvBlockEntity.LOUDEST - tv.volume()) : switch (tv.input()) {
            case ANTENNA -> "CH " + tv.channel();
            case RCA -> "AV";
            case SCART -> "SCART";
        };
        pose.pushPose();
        pose.translate((glass.left - 0.6F) / 16, (glass.top - 0.6F) / 16, 0.92F / 16);
        float scale = 0.12F / 16;
        pose.scale(-scale, -scale, scale);
        Minecraft.getInstance().font.drawInBatch(text, 0, 0, GREEN, false, pose.last().pose(), buffers, Font.DisplayMode.POLYGON_OFFSET, 0, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }

    private static void quad(ResourceLocation texture, PoseStack pose, MultiBufferSource buffers, Glass glass, float u, float v, float size) {
        VertexConsumer out = buffers.getBuffer(ScreenRenderType.of(texture));
        Matrix4f matrix = pose.last().pose();
        float z = 0.93F / 16;
        for (int i = 0; i < 4; i++) {
            boolean right = i == 2 || i == 3, down = i == 1 || i == 2;
            out.addVertex(matrix, (right ? glass.right : glass.left) / 16, (down ? glass.bottom : glass.top) / 16, z).setColor(-1)
                    .setUv(u + (right ? size - EDGE : EDGE), v + (down ? size - EDGE : EDGE)).setLight(LightTexture.FULL_BRIGHT);
        }
    }

    private static ResourceLocation snow() {
        if (snow == null) {
            DynamicTexture texture = new DynamicTexture(SNOW_SIZE, SNOW_SIZE, false);
            NativeImage image = texture.getPixels();
            for (int y = 0; y < SNOW_SIZE; y++) {
                for (int x = 0; x < SNOW_SIZE; x++) {
                    int grey = (int) Math.clamp(110 + 70 * RANDOM.nextGaussian(), 10, 240);
                    image.setPixelRGBA(x, y, 0xFF000000 | grey << 16 | grey << 8 | grey);
                }
            }
            texture.upload();
            snow = TactCraft.id("tv_snow");
            Minecraft.getInstance().getTextureManager().register(snow, texture);
        }
        return snow;
    }

    private static void cable(TvBlockEntity tv, Direction facing, PoseStack pose, MultiBufferSource buffers) {
        BlockPos pos = tv.getBlockPos(), source = tv.source(TvInput.RCA);
        if (source == null || !(tv.getLevel().getBlockState(source).getBlock() instanceof PcCaseBlock block)
                || !(tv.getLevel().getBlockEntity(source) instanceof PcCaseBlockEntity computer) || computer.videoCard() < 0) {
            return;
        }
        Direction back = facing.getOpposite();
        BlockState pcCase = tv.getLevel().getBlockState(source);
        Direction caseBack = pcCase.getValue(HorizontalDirectionalBlock.FACING).getOpposite();
        Vec3 from = FacingBlock.turned(facing, TvInput.VIDEO_SOCKET);
        Vec3 to = Vec3.atLowerCornerOf(source.subtract(pos)).add(CaseBack.socket(pcCase, computer.videoCard(), RCA_UP));
        CableRenderer.hang(tv.getLevel(), pos, pose, buffers, from, back, to, caseBack, 0.014, YELLOW);
        PartModels.plug(PartModels.Plug.RCA, tv.getLevel(), pos, pose, buffers, from, back, false);
        PartModels.plug(PartModels.Plug.RCA, tv.getLevel(), pos, pose, buffers, to, caseBack, CaseBack.isLying(block.type()));
    }

    /** Those of a console: one with an aerial plug, or a pair with a yellow and a white plug. */
    private static void consoleCables(TvBlockEntity tv, Direction facing, PoseStack pose, MultiBufferSource buffers) {
        BlockPos aerial = tv.source(TvInput.ANTENNA), video = tv.source(TvInput.RCA);
        if (aerial != null) {
            console(tv, facing, aerial, tv.model().antennaSocket(), ConsoleBlock.ANTENNA_SOCKET, PartModels.Plug.TV_AERIAL, 0.018, WHITE, pose, buffers);
        }
        if (video != null) {
            console(tv, facing, video, TvInput.VIDEO_SOCKET, ConsoleBlock.VIDEO_SOCKET, PartModels.Plug.RCA, 0.014, YELLOW, pose, buffers);
            console(tv, facing, video, TvInput.LEFT_SOCKET, ConsoleBlock.SOUND_SOCKET, PartModels.Plug.RCA_WHITE, 0.014, WHITE, pose, buffers);
        }
    }

    private static void console(TvBlockEntity tv, Direction facing, BlockPos source, Vec3 socket, Vec3 there, PartModels.Plug plug, double thickness, int color,
                                PoseStack pose, MultiBufferSource buffers) {
        BlockState console = tv.getLevel().getBlockState(source);
        if (!(console.getBlock() instanceof ConsoleBlock)) {
            return;
        }
        BlockPos pos = tv.getBlockPos();
        Direction back = facing.getOpposite(), consoleBack = console.getValue(HorizontalDirectionalBlock.FACING).getOpposite();
        Vec3 from = FacingBlock.turned(facing, socket), to = Vec3.atLowerCornerOf(source.subtract(pos)).add(FacingBlock.turned(consoleBack.getOpposite(), there));
        CableRenderer.hang(tv.getLevel(), pos, pose, buffers, from, back, to, consoleBack, thickness, color);
        PartModels.plug(plug, tv.getLevel(), pos, pose, buffers, from, back, false);
        PartModels.plug(plug, tv.getLevel(), pos, pose, buffers, to, consoleBack, false);
    }

    @Override
    public AABB getRenderBoundingBox(TvBlockEntity tv) {
        AABB box = new AABB(tv.getBlockPos());
        for (TvInput socket : TvInput.values()) {
            if (tv.source(socket) != null) {
                box = box.minmax(new AABB(tv.source(socket)));
            }
        }
        return box.inflate(0.5);
    }

    @Override
    public int getViewDistance() { return 32; }
}
