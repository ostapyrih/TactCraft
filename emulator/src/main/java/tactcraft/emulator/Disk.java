package tactcraft.emulator;

import java.io.IOException;

/** A medium: a floppy or the platters of a hard disk. Sector numbers are always in range. */
public interface Disk {
    DiskGeometry geometry();

    boolean isReadOnly();

    /** Reads one 512-byte sector into the buffer. */
    void read(int sector, byte[] buffer) throws IOException;

    void write(int sector, byte[] buffer) throws IOException;
}
