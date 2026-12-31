package tactcraft.mod.archive;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import tactcraft.archive.Publisher;
import tactcraft.archive.Tasks;
import tactcraft.mod.network.RepoAnswerPayload;
import tactcraft.mod.network.RepoTaskPayload;

/** Sends the tasks of REPO to the game of the player whom they are about. Only that game knows their key for GitHub. */
public final class Publishing implements Publisher {
    public static final Publishing INSTANCE = new Publishing();

    private record Asked(int id, CompletableFuture<String> answer) { }

    private final Map<UUID, Asked> asked = new HashMap<>();
    private int last;

    private Publishing() { }

    static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            Asked left = INSTANCE.asked.remove(event.getEntity().getUUID());
            if (left != null) {
                left.answer.completeExceptionally(new Problem("The player has left."));
            }
        });
    }

    @Override
    public CompletableFuture<String> ask(String name, Task task) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        ServerPlayer player = server == null ? null : server.getPlayerList().getPlayerByName(name);
        return player == null ? CompletableFuture.failedFuture(new Problem(name + " is not in this world now. Another name: REPO LOGIN")) : ask(player, task);
    }

    public CompletableFuture<String> ask(ServerPlayer player, Task task) {
        UUID who = player.getUUID();
        if (asked.containsKey(who)) {
            return CompletableFuture.failedFuture(new Problem("The game is asking already. Answer there first."));
        }
        byte[] all = Tasks.write(task);
        int id = ++last, parts = (all.length + RepoTaskPayload.LONGEST - 1) / RepoTaskPayload.LONGEST;
        Asked now = new Asked(id, new CompletableFuture<>());
        asked.put(who, now);
        for (int part = 0; part < parts; part++) {
            int from = part * RepoTaskPayload.LONGEST;
            send(player, new RepoTaskPayload(id, part, parts, Arrays.copyOfRange(all, from, Math.min(all.length, from + RepoTaskPayload.LONGEST))));
        }
        now.answer.whenComplete((text, problem) -> {
            asked.remove(who, now);
            if (now.answer.isCancelled() && !player.hasDisconnected()) {
                send(player, new RepoTaskPayload(id, 0, 0, new byte[0]));
            }
        });
        return now.answer;
    }

    private static void send(ServerPlayer player, RepoTaskPayload payload) {
        if (player.connection.hasChannel(RepoTaskPayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    /** Only from the player who was asked. */
    public void answer(ServerPlayer player, RepoAnswerPayload payload) {
        Asked now = asked.get(player.getUUID());
        if (now == null || now.id != payload.id()) {
            return;
        }
        String text = payload.text().replaceAll("[^ -~]", "?");
        if (payload.good()) {
            now.answer.complete(text);
        } else {
            now.answer.completeExceptionally(new Problem(text));
        }
    }
}
