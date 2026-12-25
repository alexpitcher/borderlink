package io.github.alexpitcher.borderlink.core.board;

import java.text.Normalizer;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns one announcement into the caption on screen and the recorded pieces that say it. The phrases come from {@code assets/borderlink/pa/<language>.json}, the
 * same file the recordings are made from. A station name is spoken only when there is a recording of it; the caption always has it.
 */
public final class BoardPhrases {

    private static final Pattern PLATFORM = Pattern.compile("(\\d{1,2})?\\s?([A-Za-z])?");
    public static final int LAST_PLATFORM = 40;

    private BoardPhrases() {}

    private static String base(BoardSpeech.Kind k) {
        return switch (k) { case NEXT_TRAIN -> "next"; case AT_PLATFORM -> "now"; case DELAYED -> "delayed"; case CANCELLED -> "cancelled"; case NO_TRAINS -> "none"; };
    }

    private static boolean namesPlatform(BoardSpeech.Kind k) { return k == BoardSpeech.Kind.NEXT_TRAIN || k == BoardSpeech.Kind.AT_PLATFORM || k == BoardSpeech.Kind.NO_TRAINS; }

    private static String second(BoardSpeech.Line l) { return base(l.kind()) + "_b" + (l.from() && namesPlatform(l.kind()) ? "_arr" : ""); }

    public static String caption(BoardSpeech.Line l, Map<String, String> phrases, ZoneId zone) {
        String s = phrases.get(base(l.kind()) + "_a");
        if (namesPlatform(l.kind())) s += " " + BoardRules.track(l.platform(), 0);
        if (l.kind() == BoardSpeech.Kind.NO_TRAINS) return s + ".";
        ZonedDateTime t = Instant.ofEpochMilli(l.scheduled()).atZone(zone);
        String when = String.format(Locale.ROOT, "%02d:%02d", t.getHour(), t.getMinute()), end = phrases.get(second(l)), place = BoardRules.name(l.place(), 0);
        boolean german = l.language().equals("de");
        if (namesPlatform(l.kind())) s += (german && l.kind() == BoardSpeech.Kind.NEXT_TRAIN ? ". " : " ") + end;
        s += " " + when;
        if (!place.isEmpty()) s += " " + phrases.get(l.from() ? "from" : "to") + " " + place;
        if (!namesPlatform(l.kind())) s += (german ? ". " : " ") + end;
        if (l.lateMinutes() > 0) s += switch (l.language()) { case "fr" -> " (" + l.lateMinutes() + " min)"; case "de" -> " (etwa " + l.lateMinutes() + " min)"; default -> " (about " + l.lateMinutes() + " min)"; };
        return s.endsWith(".") || s.endsWith(")") ? s : s + ".";
    }

    /** The recordings in order; empty when it cannot be said properly (a platform called "Kiss and ride"): then there is only the chime and the caption. */
    public static List<String> clips(BoardSpeech.Line l, java.util.function.Predicate<String> recorded, ZoneId zone) {
        List<String> out = new ArrayList<>();
        out.add(base(l.kind()) + "_a");
        if (namesPlatform(l.kind())) {
            Matcher m = PLATFORM.matcher(BoardRules.track(l.platform(), 0));
            if (!m.matches() || m.group(1) == null && m.group(2) == null) return List.of();
            if (m.group(1) != null) out.add("n" + Integer.parseInt(m.group(1)));
            if (m.group(2) != null) out.add("letter_" + m.group(2).toLowerCase(Locale.ROOT));
        }
        if (l.kind() != BoardSpeech.Kind.NO_TRAINS) {
            if (namesPlatform(l.kind())) out.add(second(l));
            ZonedDateTime t = Instant.ofEpochMilli(l.scheduled()).atZone(zone);
            out.add("h" + t.getHour());
            if (t.getMinute() > 0 || l.language().equals("en")) out.add("m" + t.getMinute());
            for (int i = 0; i < 4; i++) {
                String p = "place_" + slug(BoardRules.name(l.place(), i));
                if (!recorded.test(p)) continue;
                out.add(l.from() ? "from" : "to");
                out.add(p);
                break;
            }
            if (!namesPlatform(l.kind())) out.add(second(l));
        }
        for (String c : out) if (!recorded.test(c)) return List.of();
        return out;
    }

    public static String slug(String name) {
        return Normalizer.normalize(name.replace("ß", "ss"), Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
    }
}
