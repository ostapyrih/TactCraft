package tactcraft.mod.computer;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.item.ItemStack;
import tactcraft.emulator.Disk;
import tactcraft.emulator.DiskGeometry;
import tactcraft.emulator.FileDisk;
import tactcraft.emulator.FloppyType;
import tactcraft.emulator.MemoryDisk;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;

/** Disk images of one world: a file per disk, outside the chunk data. Thread-safe. */
public final class DiskStore {
    private static final String INSTALLER = "/tactcraft/freedos/fdsetup.img";

    private final Path folder;
    private final Set<UUID> open = ConcurrentHashMap.newKeySet();

    DiskStore(Path folder) throws IOException {
        this.folder = Files.createDirectories(folder);
    }

    /** Gives a disk item its identity the first time it is used. Call on the server thread. */
    public static void identify(ItemStack stack) {
        boolean storesData = stack.is(Registry.HARD_DRIVE_20MB.get()) || stack.is(Registry.FLOPPY_BLANK.get());
        if (storesData && !stack.has(Registry.DISK_ID.get())) {
            stack.set(Registry.DISK_ID.get(), UUID.randomUUID());
        }
    }

    /**
     * Opens the medium of an identified floppy or hard disk item.
     *
     * @return null if there is none, or a copy of the item is already in use elsewhere
     */
    public Disk open(ItemStack stack) throws IOException {
        if (stack.getItem() instanceof FloppyItem floppy) {
            return floppy.isInstaller() ? installer() : open(stack, floppy.type().geometry());
        }
        return stack.isEmpty() ? null : open(stack, DiskGeometry.HARD_DISK_20MB);
    }

    private Disk open(ItemStack stack, DiskGeometry geometry) throws IOException {
        UUID id = stack.get(Registry.DISK_ID.get());
        if (id == null) {
            return null;
        }
        if (!open.add(id)) {
            TactCraft.LOG.warn("Disk {} is already in use, probably a creative-mode copy", id);
            return null;
        }
        try {
            return new Tracked(new FileDisk(geometry, folder.resolve(id + ".img")), id);
        } catch (IOException e) {
            open.remove(id);
            throw e;
        }
    }

    private static Disk installer() throws IOException {
        try (InputStream in = DiskStore.class.getResourceAsStream(INSTALLER)) {
            if (in == null) {
                TactCraft.LOG.error("This build has no FreeDOS image; run gradle :emulator:freedosFloppy before building");
                return null;
            }
            return new MemoryDisk(FloppyType.F360K.geometry(), in.readAllBytes(), true);
        }
    }

    public static void close(Disk disk) throws IOException {
        if (disk instanceof Closeable closeable) {
            closeable.close();
        }
    }

    /** Releases the identity when the file is closed. */
    private final class Tracked implements Disk, Closeable {
        private final FileDisk file;
        private final UUID id;

        Tracked(FileDisk file, UUID id) {
            this.file = file;
            this.id = id;
        }

        @Override public DiskGeometry geometry() { return file.geometry(); }

        @Override public boolean isReadOnly() { return file.isReadOnly(); }

        @Override public void read(int sector, byte[] buffer) throws IOException { file.read(sector, buffer); }

        @Override public void write(int sector, byte[] buffer) throws IOException { file.write(sector, buffer); }

        @Override
        public void close() throws IOException {
            try {
                file.close();
            } finally {
                open.remove(id);
            }
        }
    }
}
