package io.github.alexpitcher.borderlink.client.booklet;

import io.github.alexpitcher.borderlink.core.booklet.Booklet;
import net.minecraft.client.Minecraft;

/** Client entry point: the server sent a booklet (only ever to its holder); show it. A malformed packet yields null and is ignored. */
public final class BookletClient {

    private BookletClient() {}

    public static void open(Booklet.Snapshot snapshot) {
        if (snapshot == null) return;
        Minecraft.getInstance().setScreen(new BookletScreen(snapshot));
    }
}
