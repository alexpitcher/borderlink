package io.github.alexpitcher.borderlink.client.booklet;

import io.github.alexpitcher.borderlink.core.booklet.Booklet;
import net.minecraft.client.Minecraft;

/** Client entry point: the server sent a booklet (only ever to its holder); show it. A malformed packet yields null and is ignored. */
public final class BookletClient {

    private BookletClient() {}

    public static void open(Booklet.Snapshot snapshot) { open(snapshot, 0); }

    /** @param page 0 identity, 1 visas, 2 travel (the dev showcase uses this to photograph each page) */
    public static void open(Booklet.Snapshot snapshot, int page) {
        if (snapshot == null) return;
        BookletScreen screen = new BookletScreen(snapshot);
        screen.showPage(page);
        Minecraft.getInstance().setScreen(screen);
    }
}
