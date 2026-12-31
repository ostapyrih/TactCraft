package tactcraft.archive;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Reads from the real internet. Blocks, so never call it from the thread of the game. */
public interface Web extends AutoCloseable {
    /** @param headers names in lower case */
    record Reply(int status, Map<String, String> headers, byte[] body) { }

    /** Fails when the answer is longer than allowed. */
    Reply get(URI address, int longest) throws IOException, InterruptedException;

    @Override
    default void close() { }

    /** The real one. It follows no redirects, so it never talks to a host that nobody has named. */
    static Web real() {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        return new Web() {
            @Override
            public Reply get(URI address, int longest) throws IOException, InterruptedException {
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                HttpRequest request = HttpRequest.newBuilder(address).timeout(Duration.ofSeconds(20))
                        .header("User-Agent", "TactCraft-mod").header("Accept", "*/*").build();
                CompletableFuture<HttpResponse<Void>> answer = client.sendAsync(request, HttpResponse.BodyHandlers.ofByteArrayConsumer((Optional<byte[]> part) -> {
                    if (part.isPresent()) {
                        if (body.size() + part.get().length > longest) {
                            throw new IllegalStateException("too long");
                        }
                        body.writeBytes(part.get());
                    }
                }));
                try {
                    HttpResponse<Void> response = answer.get(40, TimeUnit.SECONDS);
                    Map<String, String> headers = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
                    response.headers().map().forEach((name, values) -> headers.put(name, values.getFirst()));
                    return new Reply(response.statusCode(), headers, body.toByteArray());
                } catch (ExecutionException e) {
                    throw new IOException("cannot read " + address, e.getCause());
                } catch (TimeoutException e) {
                    answer.cancel(true);
                    throw new IOException("no answer from " + address, e);
                } catch (InterruptedException e) {
                    answer.cancel(true);
                    throw e;
                }
            }

            @Override
            public void close() { client.shutdownNow(); }
        };
    }
}
