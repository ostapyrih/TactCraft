package tactcraft.archive;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;

/** As much of GitHub as REPO and the catalogue need. The player is Ivan with the key KEY1, KEY2 and so on. */
public final class FakeGitHub implements Http, Web {
    private static final Gson GSON = new Gson();

    private record Commit(String sha, String tree, String parent, String message) { }

    private static final class Repository {
        final List<Commit> commits = new ArrayList<>();
        final List<String> topics = new ArrayList<>();

        String head() { return commits.getLast().sha; }
    }

    private final Map<String, Repository> repositories = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private final Map<String, Map<String, byte[]>> trees = new TreeMap<>();
    private final Map<String, byte[]> blobs = new TreeMap<>();
    private final Map<String, Commit> loose = new TreeMap<>();
    /** Everything that came, without bodies. */
    public final List<String> asked = java.util.Collections.synchronizedList(new ArrayList<>());
    /** Answers "wait" to the login so many times. */
    public int hesitates;
    public boolean installed = true;
    private int key, numbers;
    private boolean stopped;

    /** Whether there is no internet for the readers. */
    public synchronized void stop(boolean stop) { stopped = stop; }

    private String number() { return RepoSession.blob(("number " + ++numbers).getBytes(StandardCharsets.US_ASCII)); }

    /** The files of the newest version. */
    public synchronized Map<String, byte[]> files(String address) { return trees.get(repositories.get(address).commits.getLast().tree); }

    public synchronized List<String> messages(String address) { return repositories.get(address).commits.stream().map(Commit::message).toList(); }

    public synchronized List<String> topics(String address) { return repositories.get(address).topics; }

    /** Somebody works on it with a real computer. A null deletes. */
    public synchronized void push(String address, String message, String path, byte[] content) {
        Repository r = repositories.computeIfAbsent(address, a -> {
            Repository fresh = new Repository();
            fresh.topics.add("tactcraft-software");
            return fresh;
        });
        Map<String, byte[]> files = new TreeMap<>(r.commits.isEmpty() ? Map.of() : trees.get(r.commits.getLast().tree));
        if (content == null) {
            files.remove(path);
        } else {
            files.put(path, content);
        }
        String tree = number();
        trees.put(tree, files);
        r.commits.add(new Commit(number(), tree, r.commits.isEmpty() ? null : r.head(), message));
    }

    // ---- For readers ----

    @Override
    public synchronized Reply get(URI address, int longest) throws java.io.IOException {
        if (stopped) {
            throw new java.io.IOException("no internet");
        }
        asked.add("GET " + address);
        if (address.getHost().equals("raw.githubusercontent.com")) {
            String[] parts = address.getPath().substring(1).split("/", 4);
            Repository r = repositories.get(parts[0] + "/" + parts[1]);
            Commit commit = r == null ? null : parts[2].equals("HEAD") ? r.commits.getLast() : r.commits.stream().filter(c -> c.sha.equals(parts[2])).findFirst().orElse(null);
            byte[] content = commit == null ? null : trees.get(commit.tree).get(parts[3]);
            return new Reply(content == null ? 404 : 200, Map.of(), content == null ? new byte[0] : content);
        }
        if (address.getPath().equals("/search/repositories")) {
            StringBuilder items = new StringBuilder();
            repositories.forEach((name, r) -> items.append(items.isEmpty() ? "" : ",").append("{\"full_name\":\"" + name + "\",\"pushed_at\":\"2026-05-01T10:00:00Z\",\"stargazers_count\":1}"));
            return new Reply(200, Map.of(), ("{\"items\":[" + items + "]}").getBytes(StandardCharsets.UTF_8));
        }
        Answer answer = api("GET", address.getPath() + (address.getQuery() == null ? "" : "?" + address.getQuery()), null);
        return new Reply(answer.status(), Map.of(), answer.body().getBytes(StandardCharsets.UTF_8));
    }

    // ---- For the player ----

    private static Answer ok(String body) { return new Answer(200, body.replace('\'', '"')); }

    @Override
    public synchronized Answer send(Request request) {
        asked.add(request.method() + " " + request.address());
        String path = request.address().getPath();
        if (request.address().getHost().equals("github.com")) {
            if (path.equals("/login/device/code")) {
                return ok("{'device_code':'DEVICE','user_code':'ABCD-1234','verification_uri':'https://github.com/login/device','expires_in':900,'interval':5}");
            }
            if (hesitates-- > 0) {
                return ok("{'error':'authorization_pending'}");
            }
            boolean good = request.body().contains("device_code=DEVICE") || request.body().contains("refresh_token=AGAIN" + key);
            return !good ? ok("{'error':'bad_refresh_token'}")
                    : ok("{'access_token':'KEY" + ++key + "','refresh_token':'AGAIN" + key + "','expires_in':28800}");
        }
        if (!("Bearer KEY" + key).equals(request.headers().get("Authorization"))) {
            return new Answer(401, "{}");
        }
        String query = request.address().getQuery();
        return api(request.method(), path + (query == null ? "" : "?" + query), request.body() == null ? null : GSON.fromJson(request.body(), JsonObject.class));
    }

    private Answer api(String method, String path, JsonObject body) {
        if (path.equals("/user")) {
            return ok("{'login':'Ivan'}");
        }
        if (path.equals("/user/repos")) {
            String address = "Ivan/" + body.get("name").getAsString();
            if (!installed) {
                return new Answer(403, "{}");
            }
            if (repositories.containsKey(address)) {
                return new Answer(422, "{}");
            }
            push(address, "Initial commit", "README.md", "# Hello".getBytes(StandardCharsets.UTF_8));
            repositories.get(address).topics.clear();
            return ok("{'full_name':'" + address + "'}");
        }
        String[] parts = path.split("[/?]", 5);
        Repository r = repositories.get(parts[2] + "/" + parts[3]);
        if (r == null) {
            return new Answer(404, "{}");
        }
        if (parts.length < 5) {
            String name = repositories.keySet().stream().filter((parts[2] + "/" + parts[3])::equalsIgnoreCase).findFirst().orElseThrow();
            return ok("{'full_name':'" + name + "','default_branch':'main','topics':" + GSON.toJson(r.topics) + "}");
        }
        String rest = parts[4];
        if (!method.equals("GET") && !parts[2].equals("Ivan")) {
            return new Answer(403, "{}");
        }
        if (rest.equals("topics")) {
            r.topics.clear();
            body.getAsJsonArray("names").forEach(n -> r.topics.add(n.getAsString()));
            return ok("{}");
        }
        if (rest.equals("contents/tactcraft.json")) {
            push(parts[2] + "/" + parts[3], body.get("message").getAsString(), "tactcraft.json", Base64.getDecoder().decode(body.get("content").getAsString()));
            return ok("{'commit':{'sha':'" + r.head() + "'}}");
        }
        if (rest.startsWith("contents/tactcraft.json?ref=")) {
            byte[] content = trees.get(r.commits.stream().filter(c -> rest.endsWith(c.sha)).findFirst().orElseThrow().tree).get("tactcraft.json");
            return content == null ? new Answer(404, "{}") : ok("{'content':'" + Base64.getEncoder().encodeToString(content) + "'}");
        }
        if (rest.equals("git/ref/heads/main")) {
            return ok("{'object':{'sha':'" + r.head() + "'}}");
        }
        if (rest.equals("commits/HEAD")) {
            return ok("{'sha':'" + r.head() + "','commit':{'tree':{'sha':'" + r.commits.getLast().tree + "'}}}");
        }
        if (rest.startsWith("commits?")) {
            JsonArray list = new JsonArray();
            r.commits.reversed().forEach(c -> {
                JsonObject commit = GSON.fromJson("{\"commit\":{\"author\":{\"name\":\"Іван\",\"date\":\"2026-05-01T10:00:00Z\"}}}", JsonObject.class);
                commit.getAsJsonObject("commit").addProperty("message", c.message);
                list.add(commit);
            });
            return new Answer(200, list.toString());
        }
        if (method.equals("GET") && rest.startsWith("git/commits/")) {
            Commit c = r.commits.stream().filter(each -> rest.endsWith(each.sha)).findFirst().orElseThrow();
            return ok("{'tree':{'sha':'" + c.tree + "'}}");
        }
        if (method.equals("GET") && rest.startsWith("git/trees/")) {
            String wanted = rest.substring(10, 50);
            Map<String, byte[]> files = trees.getOrDefault(wanted, null);
            if (files == null) {
                files = trees.get(r.commits.stream().filter(c -> c.sha.equals(wanted)).findFirst().orElseThrow().tree);
            }
            StringBuilder entries = new StringBuilder();
            files.forEach((name, content) -> entries.append(entries.isEmpty() ? "" : ",").append("{'type':'blob','path':'" + name + "','size':" + content.length + ",'sha':'"
                    + RepoSession.blob(content) + "'}"));
            return ok("{'tree':[" + entries + "]}");
        }
        switch (rest) {
            case "git/blobs" -> {
                byte[] content = Base64.getDecoder().decode(body.get("content").getAsString());
                blobs.put(RepoSession.blob(content), content);
                return ok("{'sha':'" + RepoSession.blob(content) + "'}");
            }
            case "git/trees" -> {
                Map<String, byte[]> files = new TreeMap<>(trees.get(body.get("base_tree").getAsString()));
                for (JsonElement each : body.getAsJsonArray("tree")) {
                    JsonObject entry = each.getAsJsonObject();
                    if (entry.get("sha").isJsonNull()) {
                        files.remove(entry.get("path").getAsString());
                    } else {
                        files.put(entry.get("path").getAsString(), blobs.get(entry.get("sha").getAsString()));
                    }
                }
                String tree = number();
                trees.put(tree, files);
                return ok("{'sha':'" + tree + "'}");
            }
            case "git/commits" -> {
                Commit made = new Commit(number(), body.get("tree").getAsString(), body.getAsJsonArray("parents").get(0).getAsString(), body.get("message").getAsString());
                loose.put(made.sha, made);
                return ok("{'sha':'" + made.sha + "'}");
            }
            case "git/refs/heads/main" -> {
                Commit made = loose.get(body.get("sha").getAsString());
                if (!made.parent.equals(r.head())) {
                    return new Answer(422, "{}");
                }
                r.commits.add(made);
                return ok("{}");
            }
            default -> throw new IllegalStateException(method + " " + path);
        }
    }

    /** A player who says yes to everything, in a thread of their own. */
    public Publisher yes(GitHub game, List<Publisher.Task> seen) {
        return (player, task) -> CompletableFuture.supplyAsync(() -> {
            seen.add(task);
            try {
                return switch (task) {
                    case Publisher.Login x -> game.login(code -> asked.add("CODE " + code.code()), () -> false);
                    case Publisher.Logout x -> {
                        game.logout();
                        yield "";
                    }
                    case Publisher.Create create -> game.create(create);
                    case Publisher.Commit commit -> game.commit(commit);
                };
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        });
    }
}
