package tactcraft.archive;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Writes to GitHub in the name of a player. The game of that player does it after asking them, so their key never comes to
 * the server. Everything fails with a {@link Problem} when it does not work out.
 */
public interface Publisher {
    /** Why something was not done, in words for the player. */
    final class Problem extends RuntimeException {
        public Problem(String reason) { super(reason); }
    }

    /** What to do. Texts are printable ASCII. */
    sealed interface Task {
        /** Whose repository it is about, for people. */
        String describe();
    }

    /** The answer is their name on GitHub. */
    record Login() implements Task {
        @Override
        public String describe() { return "github.com"; }
    }

    record Logout() implements Task {
        @Override
        public String describe() { return "github.com"; }
    }

    /** Makes a public repository, with a kind as in {@link Remote}. The answer is OWNER/NAME and its commit, with a space between them. */
    record Create(String repository, String name, String title, String needs, String kind) implements Task {
        @Override
        public String describe() { return repository; }
    }

    /**
     * One commit. The answer is its number.
     *
     * @param base the commit that the changes are for; nothing happens when there is a newer one
     * @param files new contents with their paths
     * @param deleted paths
     */
    record Commit(String address, String base, String message, Map<String, byte[]> files, List<String> deleted) implements Task {
        @Override
        public String describe() { return address; }
    }

    /** @param player name in the game */
    CompletableFuture<String> ask(String player, Task task);
}
