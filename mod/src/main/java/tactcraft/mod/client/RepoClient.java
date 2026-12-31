package tactcraft.mod.client;

import com.mojang.logging.LogUtils;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.network.PacketDistributor;
import tactcraft.archive.GitHub;
import tactcraft.archive.Http;
import tactcraft.archive.Publisher;
import tactcraft.archive.Tasks;
import tactcraft.mod.network.RepoAnswerPayload;
import tactcraft.mod.network.RepoTaskPayload;

/**
 * What REPO does on GitHub happens here, in the game of the player, and only after they have said yes in a {@link RepoScreen}.
 * Their key is in .tactcraft/github.json of their home directory, outside of worlds and mod packs, and never goes to the server.
 */
final class RepoClient {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(work -> {
        Thread thread = new Thread(work, "TactCraft GitHub");
        thread.setDaemon(true);
        return thread;
    });
    private static GitHub gitHub;
    /** What has come of a task whose last part is still on its way. */
    private static ByteArrayOutputStream coming;
    private static int comingId, comingPart;
    private static RepoScreen screen;

    private RepoClient() { }

    static GitHub gitHub() {
        if (gitHub == null) {
            gitHub = new GitHub(Http.real(), Path.of(System.getProperty("user.home"), ".tactcraft", "github.json"), System::currentTimeMillis, Thread::sleep);
        }
        return gitHub;
    }

    static void receive(RepoTaskPayload payload) {
        if (payload.parts() == 0) {
            coming = null;
            if (screen != null && screen.id() == payload.id()) {
                screen.withdraw();
            }
            return;
        }
        if (payload.part() == 0) {
            coming = new ByteArrayOutputStream();
            comingId = payload.id();
            comingPart = 0;
        }
        if (coming == null || payload.id() != comingId || payload.part() != comingPart++ || coming.size() + payload.data().length > Tasks.LONGEST) {
            coming = null;
            answer(payload.id(), false, "The game did not understand that.");
            return;
        }
        coming.writeBytes(payload.data());
        if (payload.part() + 1 < payload.parts()) {
            return;
        }
        byte[] all = coming.toByteArray();
        coming = null;
        try {
            show(payload.id(), Tasks.read(all));
        } catch (IOException e) {
            answer(payload.id(), false, "The game did not understand that.");
        }
    }

    /** Only over the picture of a computer: nobody should click yes while they do something else. */
    private static void show(int id, Publisher.Task task) {
        if (!(Minecraft.getInstance().screen instanceof TerminalScreen terminal)) {
            answer(id, false, "Sit down at the computer yourself, then the game can ask you.");
            return;
        }
        screen = new RepoScreen(id, task);
        terminal.coverWith(screen);
    }

    static void answer(int id, boolean good, String text) {
        if (Minecraft.getInstance().getConnection() != null) {
            PacketDistributor.sendToServer(new RepoAnswerPayload(id, good, text.substring(0, Math.min(text.length(), RepoAnswerPayload.LONGEST))));
        }
    }

    interface Work {
        String run(GitHub gitHub) throws Exception;
    }

    interface Result {
        void take(String answer, Throwable problem);
    }

    /** One after the other, and not in the thread of the game. The result comes back there. */
    static void work(Work work, Result result) {
        WORKER.execute(() -> {
            String answer = null;
            Throwable problem = null;
            try {
                answer = work.run(gitHub());
            } catch (Publisher.Problem | GitHub.NotInstalled e) {
                problem = e;
            } catch (Exception e) {
                LogUtils.getLogger().warn("GitHub did not work", e);
                problem = new Publisher.Problem("GitHub cannot be reached from your computer now.");
            }
            String text = answer;
            Throwable why = problem;
            Minecraft.getInstance().execute(() -> result.take(text, why));
        });
    }
}
