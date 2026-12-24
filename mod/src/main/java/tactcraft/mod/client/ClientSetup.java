package tactcraft.mod.client;

import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import tactcraft.mod.Registry;

public final class ClientSetup {
    private ClientSetup() { }

    public static void register(IEventBus bus) {
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
                event.registerBlockEntityRenderer(Registry.MONITOR_ENTITY.get(), context -> new MonitorRenderer()));
        bus.addListener((RegisterMenuScreensEvent event) -> event.register(Registry.CASE_MENU.get(), CaseScreen::new));
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> {
            if (event.getLevel().isClientSide()) {
                RemoteScreens.clear();
                RemoteSounds.clear();
            }
        });
        bus.addListener((RegisterClientReloadListenersEvent event) ->
                event.registerReloadListener((ResourceManagerReloadListener) resources -> RemoteSounds.reload()));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> RemoteSounds.tick());
    }
}
