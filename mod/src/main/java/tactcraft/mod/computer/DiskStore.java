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
import tactcraft.emulator.MemoryCards;
import tactcraft.emulator.MemoryDisk;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;

/** Disk images of one world: a file per disk, outside the chunk data. Thread-safe. */
public final class DiskStore {
    private final Path folder;
    private final Set<UUID> open = ConcurrentHashMap.newKeySet();

    DiskStore(Path folder) throws IOException {
        this.folder = Files.createDirectories(folder);
    }

    /** Gives a disk item its identity the first time it is used. Call on the server thread. */
    public static void identify(ItemStack stack) {
        boolean storesData = hardDisk(stack) != null || stack.getItem() instanceof FloppyItem floppy && floppy.image() == null
                || stack.is(Registry.PALMTOP_ITEM.get()) || stack.getItem() instanceof MemoryCardItem card && card.image() == null
                || stack.is(Registry.TAPE_CASSETTE.get());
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
            return floppy.image() != null ? software(floppy.type().geometry(), floppy.image()) : open(stack, floppy.type().geometry());
        }
        if (stack.is(Registry.PALMTOP_ITEM.get())) {
            fillNew(stack, DiskStore::palmtopSystem);
            return open(stack, DiskGeometry.PALMTOP_2MB);
        }
        if (stack.getItem() instanceof MemoryCardItem card) {
            if (card.image() != null) {
                return software(card.geometry(), card.image());
            }
            fillNew(stack, () -> MemoryCards.formatted(card.geometry()));
            return open(stack, card.geometry());
        }
        if (stack.is(Registry.TAPE_CASSETTE.get())) {
            return open(stack, DiskGeometry.TAPE_150MB);
        }
        DiskGeometry geometry = hardDisk(stack);
        return geometry == null ? null : open(stack, geometry);
    }

    private static DiskGeometry hardDisk(ItemStack stack) {
        return stack.is(Registry.HARD_DRIVE_20MB.get()) ? DiskGeometry.HARD_DISK_20MB
                : stack.is(Registry.HARD_DRIVE_40MB.get()) ? DiskGeometry.HARD_DISK_40MB
                : stack.is(Registry.HARD_DRIVE_100MB.get()) ? DiskGeometry.HARD_DISK_100MB
                : stack.is(Registry.HARD_DRIVE_300MB.get()) ? DiskGeometry.HARD_DISK_300MB : null;
    }

    private interface Contents {
        byte[] get() throws IOException;
    }

    /** Some media are not empty when they are new. */
    private void fillNew(ItemStack stack, Contents contents) throws IOException {
        UUID id = stack.get(Registry.DISK_ID.get());
        Path image = id == null ? null : folder.resolve(id + ".img");
        if (image != null && !Files.exists(image)) {
            Path temporary = folder.resolve(id + ".tmp");
            Files.write(temporary, contents.get());
            Files.move(temporary, image);
        }
    }

    /** A new palmtop comes with DOS. */
    private static byte[] palmtopSystem() throws IOException {
        try (InputStream in = DiskStore.class.getResourceAsStream("/tactcraft/freedos/palmtop.img")) {
            if (in == null) {
                throw new IOException("this build has no disk image for the palmtop");
            }
            return in.readAllBytes();
        }
    }

    /** Whether some computer uses this medium now. */
    boolean isOpen(ItemStack stack) {
        UUID id = stack.get(Registry.DISK_ID.get());
        return id != null && open.contains(id);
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

    private static Disk software(DiskGeometry geometry, String image) throws IOException {
        try (InputStream in = DiskStore.class.getResourceAsStream(image)) {
            if (in == null) {
                TactCraft.LOG.error("This build has no disk image {}", image);
                return null;
            }
            return new MemoryDisk(geometry, in.readAllBytes(), true);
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
