package tactcraft.mod;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tactcraft.mod.client.ClientSetup;
import tactcraft.mod.computer.ComputerManager;
import tactcraft.mod.computer.Seats;
import tactcraft.mod.mobile.Mobiles;
import tactcraft.mod.ethernet.TwistedPairs;
import tactcraft.mod.mobile.Towers;
import tactcraft.mod.network.Network;
import tactcraft.mod.power.MainsPower;
import tactcraft.mod.radio.Airwaves;
import tactcraft.mod.radio.Repeaters;
import tactcraft.mod.software.Programmer;
import tactcraft.mod.walkie.Walkies;

@Mod(TactCraft.ID)
public final class TactCraft {
    public static final String ID = "tactcraft";
    public static final Logger LOG = LoggerFactory.getLogger("TactCraft");

    public TactCraft(IEventBus bus, ModContainer container) {
        Registry.register(bus);
        bus.addListener(Network::register);
        MainsPower.register(bus);
        ComputerManager.register();
        tactcraft.mod.archive.Archive.register();
        Seats.register();
        Airwaves.register();
        Repeaters.register();
        Walkies.register();
        Towers.register();
        TwistedPairs.register();
        Mobiles.register();
        Programmer.register();
        tactcraft.mod.console.Cartridges.register();
        tactcraft.mod.pocket.Pockets.register();
        container.registerConfig(ModConfig.Type.SERVER, Config.SPEC);
        container.registerConfig(ModConfig.Type.COMMON, CommonConfig.SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            ClientSetup.register(bus);
        }
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ID, path);
    }
}
