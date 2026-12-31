package tactcraft.archive;

import java.util.ArrayList;
import java.util.List;

/** REPO over the network: the same frames as on a cable, but bigger ones, and several programs at once. */
public final class RepoServer {
    /** Git has the same number. */
    private static final int PORT = 9418, MOST = 12, BLOCK = 1000, SILENCE = 60 * 20;

    private final List<Session> sessions = new ArrayList<>();

    /** @param catalog null without GitHub */
    public RepoServer(IpHost host, Library library, Shelf catalog, Publisher publisher) {
        host.listen(PORT, connection -> {
            if (sessions.size() >= MOST) {
                return null;
            }
            Session session = new Session(host, connection, library, catalog, publisher);
            sessions.add(session);
            return session;
        });
    }

    public int callers() { return sessions.size(); }

    /** After {@link IpHost#tick}. */
    public void tick() { List.copyOf(sessions).forEach(Session::tick); }

    private final class Session implements IpHost.Peer {
        private final IpHost.Connection connection;
        private final IpHost host;
        private final Library library;
        private final Shelf catalog;
        private final Publisher publisher;
        private final Frames frames = new Frames();
        private RepoSession repo;
        private int silence;

        Session(IpHost host, IpHost.Connection connection, Library library, Shelf catalog, Publisher publisher) {
            this.host = host;
            this.library = library;
            this.connection = connection;
            this.catalog = catalog;
            this.publisher = publisher;
        }

        @Override
        public void received(byte[] data) {
            for (byte b : data) {
                byte[] frame = frames.take(b & 0xFF);
                Frames.Message message = frame == null ? null : Frames.read(frame);
                if (message == null) {
                    continue;
                }
                if (message.type() == 'G' && repo == null) {
                    repo = new RepoSession(connection::send, message.session(), BLOCK, RepoSession.command(message), "on the network, number " + host.number(), library, catalog, publisher);
                } else if (repo != null) {
                    repo.receive(message);
                }
            }
        }

        void tick() {
            if (repo == null ? ++silence > SILENCE : repo.isOver()) {
                connection.close();
            } else if (repo != null) {
                repo.tick(true);
            }
        }

        @Override
        public void finished() { connection.close(); }

        @Override
        public void closed() {
            sessions.remove(this);
            if (repo != null) {
                repo.stop();
            }
        }
    }
}
