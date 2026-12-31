package tactcraft.archive;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/** Writes to GitHub, for the player at the real computer. Blocks. */
public interface Http {
    /** @param body text, or null for none */
    record Request(String method, URI address, Map<String, String> headers, String body) { }

    record Answer(int status, String body) { }

    Answer send(Request request) throws IOException, InterruptedException;

    /** The real one, for GitHub only. */
    static Http real() {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        return request -> {
            String host = request.address.getHost();
            if (!"https".equals(request.address.getScheme()) || !"api.github.com".equals(host) && !"github.com".equals(host)) {
                throw new IOException("not GitHub: " + host);
            }
            HttpRequest.Builder builder = HttpRequest.newBuilder(request.address).timeout(Duration.ofSeconds(60)).header("User-Agent", "TactCraft-mod")
                    .method(request.method, request.body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(request.body));
            request.headers.forEach(builder::header);
            HttpResponse<String> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new Answer(response.statusCode(), response.body());
        };
    }
}
