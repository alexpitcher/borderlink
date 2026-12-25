package io.github.alexpitcher.borderlink.client.board;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.mojang.blaze3d.audio.OggAudioStream;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.core.board.BoardPhrases;
import io.github.alexpitcher.borderlink.net.BoardMessages;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import javax.sound.sampled.AudioFormat;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.ConstantFloat;
import org.lwjgl.BufferUtils;

/** Speaks a board's announcements: the recorded pieces are joined into one stream, so there are no gaps, and played from the board. The caption is always shown. */
public final class BoardVoice {

    private static final Map<String, Map<String, String>> PHRASES = new HashMap<>();
    public static final ResourceManagerReloadListener RELOAD = manager -> PHRASES.clear();
    /** The last caption, for the development log. */
    public static String last = "";

    private BoardVoice() {}

    private static ResourceLocation clip(String language, String id) { return new ResourceLocation(Init.MOD_ID, "sounds/pa/" + language + "/" + id + ".ogg"); }

    private static Map<String, String> phrases(String language) {
        return PHRASES.computeIfAbsent(language, l -> {
            try (InputStream in = Minecraft.getInstance().getResourceManager().open(new ResourceLocation(Init.MOD_ID, "pa/" + l + ".json"))) {
                return new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), new TypeToken<Map<String, String>>() {}.getType());
            } catch (IOException | RuntimeException e) {
                Init.LOGGER.warn("No announcement phrases for {}", l, e);
                return Map.of();
            }
        });
    }

    public static void speak(BoardMessages.Speak m) {
        Minecraft mc = Minecraft.getInstance();
        Map<String, String> phrases = phrases(m.line().language());
        if (phrases.isEmpty() || mc.player == null) return;
        last = BoardPhrases.caption(m.line(), phrases, ZoneId.systemDefault());
        mc.gui.setOverlayMessage(Component.literal(last), false);
        var resources = mc.getResourceManager();
        List<ResourceLocation> files = new ArrayList<>();
        files.add(clip(m.line().language(), "chime"));
        for (String c : BoardPhrases.clips(m.line(), c -> resources.getResource(clip(m.line().language(), c)).isPresent(), ZoneId.systemDefault())) files.add(clip(m.line().language(), c));
        files.removeIf(f -> resources.getResource(f).isEmpty());
        Init.LOGGER.debug("Station announcement ({} pieces): {}", files.size(), last);
        if (!files.isEmpty()) mc.getSoundManager().play(new Speech(files, m));
    }

    /** Sounds without a sounds.json entry of their own: the instance brings its stream with it. */
    private static final class Speech extends AbstractSoundInstance {
        private final List<ResourceLocation> files;

        Speech(List<ResourceLocation> files, BoardMessages.Speak m) {
            super(new ResourceLocation(Init.MOD_ID, "board_announcement"), SoundSource.VOICE, RandomSource.create());
            this.files = files;
            x = m.x();
            y = m.y();
            z = m.z();
            volume = m.volume() / 100F;
        }

        @Override
        public WeighedSoundEvents resolve(SoundManager manager) {
            sound = new Sound("borderlink:board_announcement", ConstantFloat.of(1), ConstantFloat.of(1), 1, Sound.Type.FILE, true, false, BoardMessages.EARSHOT);
            return new WeighedSoundEvents(location, null);
        }

        @Override
        public CompletableFuture<AudioStream> getStream(SoundBufferLibrary buffers, Sound sound, boolean looping) {
            return CompletableFuture.supplyAsync(() -> {
                try { return join(files); } catch (IOException e) { throw new CompletionException(e); }
            }, Util.backgroundExecutor());
        }
    }

    private static AudioStream join(List<ResourceLocation> files) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        AudioFormat format = null;
        for (ResourceLocation f : files) {
            try (OggAudioStream in = new OggAudioStream(Minecraft.getInstance().getResourceManager().open(f))) {
                if (format == null) format = in.getFormat();
                else if (!format.matches(in.getFormat())) continue;                     // a resource pack's piece in another format is left out, not played at the wrong speed
                ByteBuffer b = in.readAll();
                byte[] raw = new byte[b.remaining()];
                b.get(raw);
                all.write(raw);
            }
        }
        byte[] pcm = all.toByteArray();
        AudioFormat fmt = format;
        return new AudioStream() {
            private int at;

            @Override
            public AudioFormat getFormat() { return fmt; }

            @Override
            public ByteBuffer read(int size) {
                int n = Math.min(size, pcm.length - at);
                ByteBuffer out = BufferUtils.createByteBuffer(n);
                out.put(pcm, at, n).flip();
                at += n;
                return out;
            }

            @Override
            public void close() {}
        };
    }
}
