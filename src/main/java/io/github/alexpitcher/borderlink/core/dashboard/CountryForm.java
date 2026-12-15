package io.github.alexpitcher.borderlink.core.dashboard;

import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.model.Flag;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The country editor's draft: everything an administrator can type or click, as text and toggles, with the same checks the
 * server applies so the form can say what is wrong before anything is sent. The server still re-checks every field.
 */
public final class CountryForm {

    public static final int MAX_NAME = 32, MAX_DEMONYM = 32, MIN_VALIDITY = 1, MAX_VALIDITY = 3650, MAX_LANGUAGES = 4, MAX_FLAG_COLOURS = 4;
    private static final Pattern CODE = Pattern.compile("[A-Z0-9]{2,4}");
    private static final Pattern LANGUAGE = Pattern.compile("[a-z]{2,3}");

    /** Reasons a draft cannot be saved; each is also the suffix of the lang key {@code borderlink.dash.form.err.<name>}. */
    public enum Problem { NAME_EMPTY, NAME_LONG, DEMONYM_EMPTY, DEMONYM_LONG, CODE_BAD, VALIDITY_BAD, LANGUAGE_NONE, LANGUAGE_BAD }

    public record Checked(Country country, List<Problem> problems) {
        public boolean ok() { return problems.isEmpty(); }
    }

    private final String existingId;
    public String name = "", demonym = "", code = "", validityText = "365";
    public int colour = 0x4FA3FF;
    public Flag.Pattern flagPattern = Flag.Pattern.HORIZONTAL;
    public final List<Integer> flagColours = new ArrayList<>(List.of(0x4FA3FF));
    public final List<String> languages = new ArrayList<>(List.of("en"));
    public boolean selfService = true;
    public int passportCover = io.github.alexpitcher.borderlink.core.model.PassportDesign.INHERIT_COLOUR;
    public String passportHeader = "", passportTitle = "", passportWord = "";
    public io.github.alexpitcher.borderlink.core.model.PassportDesign.Emblem passportEmblem = io.github.alexpitcher.borderlink.core.model.PassportDesign.Emblem.FLAG;
    public boolean passportBiometric = false;
    public EntryPolicy.Mode mode = EntryPolicy.Mode.OPEN;
    public final Set<String> visaFreeFrom = new LinkedHashSet<>();
    private boolean allowOwnNationals = true;
    private int minValidityDays;

    private CountryForm(String existingId) { this.existingId = existingId; }

    /** A blank form for a new custom country. */
    public static CountryForm blank() { return new CountryForm(""); }

    /** A form pre-filled from an existing country. */
    public static CountryForm of(Country c) {
        CountryForm f = new CountryForm(c.id());
        f.name = c.displayName();
        f.demonym = c.demonym();
        f.code = c.code();
        f.validityText = Integer.toString(c.passportValidityDays());
        f.colour = c.colour();
        f.flagPattern = c.flag().pattern();
        f.flagColours.clear();
        f.flagColours.addAll(c.flag().colours());
        f.languages.clear();
        f.languages.addAll(c.languages());
        f.selfService = c.selfServiceIssuance();
        var pd = c.passportDesign();
        f.passportCover = pd.coverColour();
        f.passportHeader = pd.headerLine();
        f.passportTitle = pd.titleLine();
        f.passportWord = pd.documentWord();
        f.passportEmblem = pd.emblem();
        f.passportBiometric = pd.biometricSymbol();
        f.mode = c.entry().mode();
        f.visaFreeFrom.addAll(c.entry().visaFreeFrom());
        f.allowOwnNationals = c.entry().allowOwnNationals();
        f.minValidityDays = c.entry().minValidityDays();
        return f;
    }

    public boolean creating() { return existingId.isEmpty(); }

    public String existingId() { return existingId; }

    // ------------------------------------------------------------------ editing helpers (all pure, so they are testable)

    public void setCode(String text) { code = text == null ? "" : text.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", ""); if (code.length() > 4) code = code.substring(0, 4); }

    public void toggleLanguage(String lang) {
        if (languages.remove(lang)) return;
        if (languages.size() < MAX_LANGUAGES) languages.add(lang);
    }

    /** Moves a language one place earlier (toward primary); the first stays first. */
    public void moveLanguageUp(String lang) {
        int i = languages.indexOf(lang);
        if (i > 0) { languages.remove(i); languages.add(i - 1, lang); }
    }

    public void moveLanguageDown(String lang) {
        int i = languages.indexOf(lang);
        if (i >= 0 && i < languages.size() - 1) { languages.remove(i); languages.add(i + 1, lang); }
    }

    public void addFlagColour(int rgb) { if (flagColours.size() < MAX_FLAG_COLOURS) flagColours.add(rgb & 0xFFFFFF); }

    public void removeFlagColour(int index) { if (flagColours.size() > 1 && index >= 0 && index < flagColours.size()) flagColours.remove(index); }

    public void setFlagColour(int index, int rgb) { if (index >= 0 && index < flagColours.size()) flagColours.set(index, rgb & 0xFFFFFF); }

    public void cycleFlagPattern() {
        Flag.Pattern[] all = Flag.Pattern.values();
        flagPattern = all[(flagPattern.ordinal() + 1) % all.length];
        padFlagColours(flagColours);
    }

    /** Gives the pattern the colours it needs (a cross needs two, a union three) so a half-edited flag still draws. */
    private void padFlagColours(List<Integer> c) {
        if (flagPattern == Flag.Pattern.CROSS) while (c.size() < 2) c.add(0xFFFFFF);
        if (flagPattern == Flag.Pattern.CANTON) while (c.size() < 2) c.add(0xFFD700);
        if (flagPattern == Flag.Pattern.UNION) while (c.size() < 3) c.add(c.size() == 1 ? 0xFFFFFF : 0xC8102E);
    }

    public void toggleVisaFree(String countryId) { if (!visaFreeFrom.remove(countryId)) visaFreeFrom.add(countryId); }

    /** The flag as currently drawn, never throwing: a cross with one colour is shown with a white cross. */
    public Flag flagPreview() {
        List<Integer> c = new ArrayList<>(flagColours);
        padFlagColours(c);
        return new Flag(flagPattern, c);
    }

    // ------------------------------------------------------------------ checking

    /** Parses a hex colour typed as {@code #RRGGBB}, {@code RRGGBB} or {@code RGB}; -1 if it is not one. */
    public static int parseColour(String text) {
        if (text == null) return -1;
        String t = text.trim();
        if (t.startsWith("#")) t = t.substring(1);
        if (t.length() == 3) t = "" + t.charAt(0) + t.charAt(0) + t.charAt(1) + t.charAt(1) + t.charAt(2) + t.charAt(2);
        if (t.length() != 6) return -1;
        try { return Integer.parseInt(t, 16); } catch (NumberFormatException e) { return -1; }
    }

    public static String hex(int rgb) { return String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF); }

    public void cyclePassportEmblem() {
        var all = io.github.alexpitcher.borderlink.core.model.PassportDesign.Emblem.values();
        passportEmblem = all[(passportEmblem.ordinal() + 1) % all.length];
    }

    public int effectivePassportCover() {
        return passportCover < 0 ? (colour & 0xFFFFFF) : (passportCover & 0xFFFFFF);
    }

    public io.github.alexpitcher.borderlink.core.model.PassportDesign passportDesign() {
        String h = passportHeader == null ? "" : passportHeader.trim();
        String t = passportTitle == null ? "" : passportTitle.trim();
        String w = passportWord == null ? "" : passportWord.trim();
        if (h.length() > io.github.alexpitcher.borderlink.core.model.PassportDesign.MAX_HEADER) h = h.substring(0, io.github.alexpitcher.borderlink.core.model.PassportDesign.MAX_HEADER);
        if (t.length() > io.github.alexpitcher.borderlink.core.model.PassportDesign.MAX_TITLE) t = t.substring(0, io.github.alexpitcher.borderlink.core.model.PassportDesign.MAX_TITLE);
        if (w.length() > io.github.alexpitcher.borderlink.core.model.PassportDesign.MAX_WORD) w = w.substring(0, io.github.alexpitcher.borderlink.core.model.PassportDesign.MAX_WORD);
        return new io.github.alexpitcher.borderlink.core.model.PassportDesign(
                passportCover < 0 ? io.github.alexpitcher.borderlink.core.model.PassportDesign.INHERIT_COLOUR : (passportCover & 0xFFFFFF),
                h, t, w, passportEmblem, passportBiometric);
    }

    /** The country this draft describes (with a placeholder id for a new one; the server chooses the real id), or what is wrong. */
    public Checked check() {
        List<Problem> p = new ArrayList<>();
        String n = name.trim(), d = demonym.trim();
        if (n.isEmpty()) p.add(Problem.NAME_EMPTY); else if (n.length() > MAX_NAME) p.add(Problem.NAME_LONG);
        if (d.isEmpty()) p.add(Problem.DEMONYM_EMPTY); else if (d.length() > MAX_DEMONYM) p.add(Problem.DEMONYM_LONG);
        if (!CODE.matcher(code).matches()) p.add(Problem.CODE_BAD);
        int validity = -1;
        try { validity = Integer.parseInt(validityText.trim()); } catch (NumberFormatException ignored) { }
        if (validity < MIN_VALIDITY || validity > MAX_VALIDITY) p.add(Problem.VALIDITY_BAD);
        if (languages.isEmpty()) p.add(Problem.LANGUAGE_NONE);
        for (String l : languages) if (!LANGUAGE.matcher(l).matches()) { p.add(Problem.LANGUAGE_BAD); break; }
        if (!p.isEmpty()) return new Checked(null, p);
        EntryPolicy policy = new EntryPolicy(mode, mode == EntryPolicy.Mode.AGREEMENTS ? visaFreeFrom : Set.of(), allowOwnNationals, minValidityDays);
        String id = existingId.isEmpty() ? "borderlink_custom:pending" : existingId;
        return new Checked(new Country(id, n, d, code, validity, selfService, policy, colour, languages, flagPreview(), passportDesign()), List.of());
    }

    /** Whether the draft differs from {@code original} (so Save is meaningful). */
    public boolean differsFrom(Country original) {
        Checked c = check();
        return c.country() == null || !c.country().equals(original);
    }

    /** Suggests a code from a name: its first letters, upper-case ("New Meridia" gives "NM"; one word gives its first three). */
    public static String suggestCode(String name) {
        String[] words = name.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        if (words.length >= 2) {
            for (String w : words) if (!w.isEmpty() && Character.isLetterOrDigit(w.charAt(0)) && sb.length() < 4) sb.append(Character.toUpperCase(w.charAt(0)));
        } else if (words.length == 1) {
            for (char ch : words[0].toCharArray()) if (Character.isLetterOrDigit(ch) && sb.length() < 3) sb.append(Character.toUpperCase(ch));
        }
        String s = sb.toString().replaceAll("[^A-Z0-9]", "");
        return s.length() >= 2 ? s : "";
    }
}
