package tactcraft.emulator;

import java.io.Closeable;
import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;

/** A disk image in a file that grows as it is written. Suits hard disks. */
public final class FileDisk implements Disk, Closeable {
    private final DiskGeometry geometry;
    private final FileChannel file;

    public FileDisk(DiskGeometry geometry, Path path) throws IOException {
        this.geometry = geometry;
        this.file = FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE);
    }

    @Override public DiskGeometry geometry() { return geometry; }

    @Override public boolean isReadOnly() { return false; }

    @Override
    public void read(int sector, byte[] buffer) throws IOException {
        long start = (long) sector * DiskGeometry.SECTOR_SIZE;
        ByteBuffer target = ByteBuffer.wrap(buffer, 0, DiskGeometry.SECTOR_SIZE);
        if (start >= file.size()) {
            Arrays.fill(buffer, 0, DiskGeometry.SECTOR_SIZE, (byte) 0);  // never written
            return;
        }
        while (target.hasRemaining()) {
            if (file.read(target, start + target.position()) < 0) {
                throw new EOFException("truncated disk image");
            }
        }
    }

    @Override
    public void write(int sector, byte[] buffer) throws IOException {
        long start = (long) sector * DiskGeometry.SECTOR_SIZE;
        ByteBuffer source = ByteBuffer.wrap(buffer, 0, DiskGeometry.SECTOR_SIZE);
        while (source.hasRemaining()) {
            file.write(source, start + source.position());
        }
    }

    @Override
    public void close() throws IOException {
        file.close();
    }
}
