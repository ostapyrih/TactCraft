package tactcraft.mod.printer;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.block.FacingBlock;

public final class PrinterBlock extends FacingBlock implements EntityBlock {
    static final BooleanProperty PAPER = BooleanProperty.create("paper");
    private static final VoxelShape[] SHAPES = shapes(0.5, 0, 1, 15.5, 6.3, 14.5);
    private static final MapCodec<PrinterBlock> CODEC = simpleCodec(PrinterBlock::new);

    public PrinterBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(PAPER, false));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(PAPER);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(FACING).get2DDataValue()];
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new PrinterBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : (l, p, s, entity) -> ((PrinterBlockEntity) entity).serverTick();
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof PrinterBlockEntity printer) {
            printer.dismantle();
        }
        super.onRemove(state, level, pos, next, moved);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        boolean cable = stack.is(Registry.PARALLEL_CABLE.get()), paper = stack.is(Registry.PRINTER_PAPER.get());
        boolean labels = stack.is(Registry.LABEL_BLANK.get()), ribbon = stack.is(Registry.PRINTER_RIBBON_COLOUR.get());
        if (!cable && !paper && !labels && !ribbon && !stack.is(Registry.SCREWDRIVER.get())) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof PrinterBlockEntity printer) {
            if (cable) {
                Cables.useParallelCable(player, stack, printer, -1);
            } else if (ribbon) {
                if (printer.setColourRibbon(true)) {
                    Cables.click(level, pos, 1);
                    stack.consume(1, player);
                }
                Cables.say(player, "printer_ribbon");
            } else if (labels) {
                Cables.say(player, printer.addLabels(stack, player) ? "printer_labels" : "printer_full");
            } else if (paper && printer.isOnLabels()) {
                printer.removeLabels().forEach(player.getInventory()::placeItemBackInInventory);
                if (printer.addPaper()) {
                    stack.consume(1, player);
                }
            } else if (!paper) {
                if (printer.parallelEnd().disconnect()) {
                    Cables.click(level, pos, 0.8F);
                    player.getInventory().placeItemBackInInventory(Registry.PARALLEL_CABLE.toStack());
                } else if (printer.setColourRibbon(false)) {
                    Cables.click(level, pos, 0.8F);
                    player.getInventory().placeItemBackInInventory(Registry.PRINTER_RIBBON_COLOUR.toStack());
                }
            } else if (printer.addPaper()) {
                stack.consume(1, player);
            } else {
                Cables.say(player, "printer_full");
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Tears off the printed sheets. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof PrinterBlockEntity printer) {
            printer.press(player);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
