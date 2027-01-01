package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.CaseBack.Card;
import tactcraft.mod.block.SocketLayout;

/** Models of things that are not blocks: card brackets, plugs, the second drive. */
final class PartModels {
    /** What goes into a rack, standing on the floor of the block. */
    static final ModelResourceLocation RACK_SERVER = model("rack_server"), RACK_HUB = model("rack_hub"), RACK_SWITCH = model("rack_switch"), RACK_KVM = model("rack_kvm");
    static final ModelResourceLocation GAMEPAD = model("console_gamepad");
    static final ModelResourceLocation DRIVE_B = model("floppy_drive_b"), DRIVE_B_LOADED = model("floppy_drive_b_loaded");

    private static final ModelResourceLocation SOCKET_DB25 = model("socket_db25"), SOCKET_RJ45 = model("socket_rj45");

    /** A socket on a block of another mod. */
    static void socket(SocketLayout.Kind kind, Level level, BlockPos origin, PoseStack pose, MultiBufferSource buffers, Vec3 at, Direction back) {
        turned(kind == SocketLayout.Kind.DB25 ? SOCKET_DB25 : SOCKET_RJ45, level, origin, pose, buffers, at, back, false, 0);
    }

    /** Drawn upright, with the middle of the mating face in the middle of the block and the cable to the south. */
    enum Plug {
        DE9, DB25, DE15, DIN5, PS2, BNC, RJ11, RJ45, CENTRONICS, RCA, RCA_WHITE, RCA_RED, JACK, TV_AERIAL,
        /** Not a plug, but it sits in its slot like one. */
        MEMORY_CARD;

        private final ModelResourceLocation model = model("plug_" + name().toLowerCase(Locale.ROOT));
    }

    private PartModels() { }

    private static ModelResourceLocation model(String name) {
        return ModelResourceLocation.standalone(TactCraft.id("block/" + name));
    }

    private static final ModelResourceLocation BLANK = model("bracket_blank"), MDA = model("bracket_mda"), CGA = model("bracket_cga"),
            SERIAL = model("bracket_serial"), PLAIN = model("bracket_plain"),
            PARALLEL = model("bracket_parallel"), ETHERNET = model("bracket_ne1000"),
            EGA = model("bracket_ega"), VGA = model("bracket_vga"), SERIAL_AT = model("bracket_serial_at"),
            NE2000 = model("bracket_ne2000"), WAVELAN = model("bracket_wavelan"), READER = model("bracket_card_reader"), SCSI = model("bracket_scsi"), MULTI_SERIAL = model("bracket_multi_serial"), SOUND = model("bracket_sound"),
            LAMP = model("network_lamp"), TEE = model("bnc_tee_plugged"), TERMINATOR = model("bnc_terminator_plugged");

    static void register(ModelEvent.RegisterAdditional event) {
        List.of(SOCKET_DB25, SOCKET_RJ45, GAMEPAD, RACK_SERVER, RACK_HUB, RACK_SWITCH, RACK_KVM, DRIVE_B, DRIVE_B_LOADED, BLANK, MDA, CGA, SERIAL, PLAIN, PARALLEL, ETHERNET, EGA, VGA, SERIAL_AT, NE2000, WAVELAN, READER, SCSI, MULTI_SERIAL, SOUND, LAMP, TEE, TERMINATOR).forEach(event::register);
        for (Plug plug : Plug.values()) {
            event.register(plug.model);
        }
    }

    static ModelResourceLocation bracket(Card card) {
        return switch (card) {
            case NONE -> BLANK;
            case MDA -> MDA;
            case CGA -> CGA;
            case SERIAL -> SERIAL;
            case FLOPPY, DISK, DISK_AT, IDE -> PLAIN;  // their cables stay inside
            case EGA -> EGA;
            case VGA -> VGA;
            case SERIAL_AT -> SERIAL_AT;
            case PARALLEL -> PARALLEL;
            case ETHERNET -> ETHERNET;
            case NE2000 -> NE2000;
            case WAVELAN -> WAVELAN;
            case READER -> READER;
            case SCSI -> SCSI;
            case MULTI_SERIAL -> MULTI_SERIAL;
            case SOUND -> SOUND;
        };
    }

    static void draw(ModelResourceLocation id, PoseStack pose, MultiBufferSource buffers, int light) {
        Minecraft mc = Minecraft.getInstance();
        mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffers.getBuffer(Sheets.solidBlockSheet()), null,
                mc.getModelManager().getModel(id), 1, 1, 1, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, RenderType.solid());
    }

    /** Draws a plug in a socket that faces the floor. */
    static void plugFromBelow(Plug plug, Level level, BlockPos origin, PoseStack pose, MultiBufferSource buffers, Vec3 at, Direction back) {
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.mulPose(Axis.YP.rotationDegrees(-back.toYRot()));
        pose.mulPose(Axis.XP.rotationDegrees(90));
        pose.translate(-0.5, -0.5, -0.5);
        draw(plug.model, pose, buffers, LevelRenderer.getLightColor(level, origin));
        pose.popPose();
    }

    /** A lamp that is on. */
    static void lamp(PoseStack pose, MultiBufferSource buffers, Vec3 at, Direction front) {
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.mulPose(Axis.YP.rotationDegrees(-front.toYRot()));
        pose.translate(-0.5, -0.5, -0.5);
        draw(LAMP, pose, buffers, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }

    static void tee(Level level, BlockPos origin, PoseStack pose, MultiBufferSource buffers, Vec3 at, Direction back, boolean lying) {
        turned(TEE, level, origin, pose, buffers, at, back, lying, 0);
    }

    /** Draws what is on the upper or lower side of a T-piece. */
    static void onTee(boolean terminator, boolean up, Level level, BlockPos origin, PoseStack pose, MultiBufferSource buffers, Vec3 at,
                      Direction back, boolean lying) {
        turned(terminator ? TERMINATOR : Plug.BNC.model, level, origin, pose, buffers, at, back, lying, up ? -90 : 90);
    }

    /** @param pitch 90 when the cable leaves downwards */
    private static void turned(ModelResourceLocation model, Level level, BlockPos origin, PoseStack pose, MultiBufferSource buffers,
                               Vec3 at, Direction back, boolean lying, float pitch) {
        int light = LevelRenderer.getLightColor(level, origin.offset(BlockPos.containing(at.add(CableRenderer.step(back, 0.1)))));
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.mulPose(Axis.YP.rotationDegrees(-back.toYRot()));
        if (lying) {
            pose.mulPose(Axis.ZP.rotationDegrees(90));
        }
        pose.mulPose(Axis.XP.rotationDegrees(pitch));
        pose.translate(-0.5, -0.5, -0.5);
        draw(model, pose, buffers, light);
        pose.popPose();
    }

    /**
     * Draws a plug in a socket.
     *
     * @param at middle of the face of the socket, relative to the origin
     * @param back where the cable leaves
     * @param lying whether the socket is wider than high
     */
    static void plug(Plug plug, Level level, BlockPos origin, PoseStack pose, MultiBufferSource buffers, Vec3 at, Direction back,
                     boolean lying) {
        int light = LevelRenderer.getLightColor(level, origin.offset(BlockPos.containing(at.add(CableRenderer.step(back, 0.1)))));
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.mulPose(Axis.YP.rotationDegrees(-back.toYRot()));
        if (lying) {
            pose.mulPose(Axis.ZP.rotationDegrees(90));
        }
        pose.translate(-0.5, -0.5, -0.5);
        draw(plug.model, pose, buffers, light);
        pose.popPose();
    }
}
