package tactcraft.mod.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;

/** Where a programmer works and sells software. */
public final class SoftwareCounterBlock extends FacingBlock {
    private static final MapCodec<SoftwareCounterBlock> CODEC = simpleCodec(SoftwareCounterBlock::new);

    public SoftwareCounterBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
}
