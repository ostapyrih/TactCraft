package tactcraft.archive;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** The programs from GitHub as one archive has them: all share the list, but each keeps the files that it was asked for itself. */
public final class Shelf {
    private final Catalog catalog;
    private final Path directory;

    Shelf(Catalog catalog, Path directory) {
        this.catalog = catalog;
        this.directory = directory;
    }

    public List<Remote> programs() { return catalog.programs(); }

    void refresh() { catalog.refresh(); }

    /** Done when the list is as new as it gets now. */
    CompletableFuture<Void> refreshed() { return catalog.refreshed(); }

    String problem(String address) { return catalog.problem(address); }

    /** Fetches a program, or takes it from the shelf. Fails without either. */
    public CompletableFuture<Catalog.Fetched> fetch(Remote program) { return catalog.fetch(program, directory); }

    CompletableFuture<Catalog.Snapshot> snapshot(String address) { return catalog.snapshot(address); }

    CompletableFuture<byte[]> content(Catalog.Snapshot from, Catalog.Source file) { return catalog.content(from, file, directory); }

    CompletableFuture<List<String>> history(String address) { return catalog.history(address); }

    /** The archive is gone, and what it kept with it. */
    public void clear() { catalog.clear(directory); }
}
