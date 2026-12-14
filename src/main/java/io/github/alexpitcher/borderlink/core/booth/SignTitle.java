package io.github.alexpitcher.borderlink.core.booth;

import java.util.ArrayList;
import java.util.List;

/**
 * A booth sign's own title as an administrator writes it: one wording, or several separated by {@code |} (for a border where the sign
 * should read "Border Control | Contrôle aux frontières"). The sign shows the first wording and the other wordings in turn on its second row. Empty means "use the default in the governing country's languages".
 */
public final class SignTitle {

    /** Most wordings on one sign. */
    public static final int MAX_WORDINGS = 3;
    /** Longest single wording, in characters. */
    public static final int MAX_WORDING = 24;
    /** Longest whole title as stored and sent: every wording and its separators. */
    public static final int MAX_TOTAL = MAX_WORDINGS * MAX_WORDING + (MAX_WORDINGS - 1) * 3;

    private SignTitle() {}

    /** The wordings: trimmed, empty ones dropped. Empty list for an empty or blank title. */
    public static List<String> wordings(String title) {
        List<String> out = new ArrayList<>();
        if (title == null) return out;
        for (String part : title.split("\\|", -1)) {
            String p = part.strip();
            if (!p.isEmpty()) out.add(p);
        }
        return out;
    }

    /** False for a title with control characters, too many wordings or a wording that is too long. */
    public static boolean acceptable(String title) {
        if (title == null) return true;
        if (title.length() > MAX_TOTAL) return false;
        for (int i = 0; i < title.length(); i++) if (Character.isISOControl(title.charAt(i))) return false;
        List<String> w = wordings(title);
        if (w.size() > MAX_WORDINGS) return false;
        for (String s : w) if (s.length() > MAX_WORDING) return false;
        return true;
    }
}
