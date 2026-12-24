package tactcraft.mod.software;

import com.mojang.serialization.MapCodec;
import net.neoforged.neoforge.common.conditions.ICondition;
import tactcraft.mod.CommonConfig;

/** Condition of recipes for software. Usually it is only sold, but not every world has villages. */
public record CraftableSoftware() implements ICondition {
    public static final MapCodec<CraftableSoftware> CODEC = MapCodec.unit(new CraftableSoftware());

    @Override
    public boolean test(IContext context) { return CommonConfig.CRAFTABLE_SOFTWARE.get(); }

    @Override
    public MapCodec<? extends ICondition> codec() { return CODEC; }
}
