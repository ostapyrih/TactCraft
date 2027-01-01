package tactcraft.archive;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Tasks of a {@link Publisher} on their way from a server to a player. */
public final class Tasks {
    /** With all names and texts. */
    public static final int LONGEST = Library.LARGEST_PROGRAM + 50_000;
    private static final int MOST = 2 * Library.MOST_FILES;

    private Tasks() { }

    public static byte[] write(Publisher.Task task) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            switch (task) {
                case Publisher.Login x -> out.writeByte(0);
                case Publisher.Logout x -> out.writeByte(1);
                case Publisher.Create create -> {
                    out.writeByte(2);
                    for (String text : List.of(create.repository(), create.name(), create.title(), create.needs(), create.kind())) {
                        out.writeUTF(text);
                    }
                }
                case Publisher.Commit commit -> {
                    out.writeByte(3);
                    for (String text : List.of(commit.address(), commit.base(), commit.message())) {
                        out.writeUTF(text);
                    }
                    out.writeByte(commit.files().size());
                    for (var file : commit.files().entrySet()) {
                        out.writeUTF(file.getKey());
                        out.writeInt(file.getValue().length);
                        out.write(file.getValue());
                    }
                    out.writeByte(commit.deleted().size());
                    for (String path : commit.deleted()) {
                        out.writeUTF(path);
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    /** What it says is checked by {@link GitHub} only when it is done. */
    public static Publisher.Task read(byte[] bytes) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
        return switch (in.readByte()) {
            case 0 -> new Publisher.Login();
            case 1 -> new Publisher.Logout();
            case 2 -> new Publisher.Create(in.readUTF(), in.readUTF(), in.readUTF(), in.readUTF(), in.readUTF());
            case 3 -> {
                String address = in.readUTF(), base = in.readUTF(), message = in.readUTF();
                Map<String, byte[]> files = new TreeMap<>();
                for (int count = count(in); count > 0; count--) {
                    String path = in.readUTF();
                    int size = in.readInt();
                    if (size < 0 || size > in.available()) {
                        throw new IOException("a file of " + size);
                    }
                    files.put(path, in.readNBytes(size));
                }
                List<String> deleted = new ArrayList<>();
                for (int count = count(in); count > 0; count--) {
                    deleted.add(in.readUTF());
                }
                yield new Publisher.Commit(address, base, message, files, deleted);
            }
            default -> throw new IOException("an unknown task");
        };
    }

    private static int count(DataInputStream in) throws IOException {
        int count = in.readUnsignedByte();
        if (count > MOST) {
            throw new IOException(count + " files");
        }
        return count;
    }
}
