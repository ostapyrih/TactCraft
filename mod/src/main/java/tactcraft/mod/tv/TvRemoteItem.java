package tactcraft.mod.tv;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.block.FacingBlock;
import tactcraft.mod.client.ClientAccess;

/** An infrared remote control. It works for every colour television in front of it: they all listen to the same code. */
public class TvRemoteItem extends Item {
    private static final double REACH = 10;
    /** Cosine of how far beside the television one may point. */
    private static final double AIM = Math.cos(Math.toRadians(35));
    /** The window of the receiver, in pixels. */
    private static final Vec3 EYE = new Vec3(10, 2.2, 0.9);
    /** While a key is down; it is only a moment. */
    protected static final double WATTS = 0.05;
    private static final int PRESS_TICKS = 4;

    public TvRemoteItem() { super(new Properties().stacksTo(1)); }

    // Without VoltCraft there are no cells and it just works.

    public boolean hasCells() { return false; }

    public boolean hasPower(ItemStack stack) { return true; }

    protected void drain(ItemStack stack, double watts, int ticks) { }

    protected void openCells(Player player, InteractionHand hand) { }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isSecondaryUseActive() && hasCells()) {
            if (!level.isClientSide) {
                openCells(player, hand);
            }
        } else if (level.isClientSide) {
            ClientAccess.openTvRemote(hand == InteractionHand.OFF_HAND);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /** Server only. */
    public void press(Player player, ItemStack stack, TvKey key) {
        if (!hasPower(stack)) {
            player.displayClientMessage(Component.translatable("message.tactcraft.remote_empty"), true);
            return;
        }
        drain(stack, WATTS, PRESS_TICKS);
        List<TvBlockEntity> sets = inFront(player);
        if (sets.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.tactcraft.remote_no_tv"), true);
        }
        sets.forEach(tv -> tv.press(key, player));
    }

    private static List<TvBlockEntity> inFront(Player player) {
        List<TvBlockEntity> found = new ArrayList<>();
        BlockPos middle = player.blockPosition();
        for (int x = SectionPos.blockToSectionCoord(middle.getX() - REACH - 1); x <= SectionPos.blockToSectionCoord(middle.getX() + REACH + 1); x++) {
            for (int z = SectionPos.blockToSectionCoord(middle.getZ() - REACH - 1); z <= SectionPos.blockToSectionCoord(middle.getZ() + REACH + 1); z++) {
                if (player.level().hasChunk(x, z)) {
                    for (BlockEntity entity : player.level().getChunk(x, z).getBlockEntities().values()) {
                        if (entity instanceof TvBlockEntity tv && tv.model().hasRemote() && sees(player, tv)) {
                            found.add(tv);
                        }
                    }
                }
            }
        }
        return found;
    }

    /** Light goes through glass, but not through walls or into the back of a set. */
    private static boolean sees(Player player, TvBlockEntity tv) {
        Direction facing = tv.getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        Vec3 from = player.getEyePosition(), to = Vec3.atLowerCornerOf(tv.getBlockPos()).add(FacingBlock.turned(facing, EYE));
        Vec3 way = to.subtract(from);
        if (way.length() > REACH || way.dot(Vec3.atLowerCornerOf(facing.getNormal())) >= 0 || way.normalize().dot(player.getLookAngle()) < AIM) {
            return false;
        }
        BlockHitResult hit = player.level().clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(tv.getBlockPos());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.tactcraft.tv_remote").withStyle(ChatFormatting.GRAY));
        if (hasCells()) {
            if (!hasPower(stack)) {
                lines.add(Component.translatable("tooltip.tactcraft.no_cells").withStyle(ChatFormatting.GRAY));
            }
            lines.add(Component.translatable("tooltip.tactcraft.remote_cells").withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
