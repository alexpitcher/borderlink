package io.github.alexpitcher.borderlink.core.booth;

import io.github.alexpitcher.borderlink.core.gate.OverheadInfo;

/**
 * What an administrator sets on one staffed booth, beside the gate's own setup (direction, the other country, authority, passport category):
 * the booth number on its sign, an optional sign title replacing "Passport control", whether the booth is staffed or closed, how long the
 * officer inspects a passport, and the officer's appearance. A plain, validated value: the client proposes it, the server checks it again.
 *
 * @param laneLabel      the booth number (1..3 letters or digits), "" for none; the same lane label every lane sign shows
 * @param title          the sign's title, "" for the default ("Passport control" in the country's languages)
 * @param open           false: the booth is closed (no officer at the desk; the lane is out of service as "unstaffed")
 * @param inspectSeconds how long the officer reads the passport, 0 for the server's default ({@code [booth]} in the server config)
 * @param appearance     which officer appearance, 0 .. {@link #APPEARANCES} - 1
 */
public record BoothSettings(String laneLabel, String title, boolean open, int inspectSeconds, int appearance) {

    /** Longest sign title as stored and sent (up to {@link SignTitle#MAX_WORDINGS} wordings separated by {@code |}). */
    public static final int MAX_TITLE = SignTitle.MAX_TOTAL;
    public static final int MAX_INSPECT_SECONDS = 30;
    public static final int APPEARANCES = 5;
    /** The choices the settings screen cycles through (0 = server default). */
    public static final int[] INSPECT_CHOICES = {0, 2, 3, 5, 8, 12, 20};

    public static final BoothSettings DEFAULT = new BoothSettings("", "", true, 0, 0);

    public BoothSettings {
        laneLabel = laneLabel == null ? "" : laneLabel;
        title = title == null ? "" : title.strip();
    }

    /** Null when every field is acceptable, else the lang key of the first problem. */
    public String problem() {
        if (!laneLabel.isEmpty() && OverheadInfo.cleanLabel(laneLabel) == null) return "borderlink.dash.err.booth_label";
        if (!SignTitle.acceptable(title)) return "borderlink.dash.err.booth_title";
        if (inspectSeconds < 0 || inspectSeconds > MAX_INSPECT_SECONDS) return "borderlink.dash.err.booth_inspect";
        if (appearance < 0 || appearance >= APPEARANCES) return "borderlink.dash.err.booth_appearance";
        return null;
    }

    /** The label in its stored form (upper case), or "" for none. */
    public String cleanLabel() {
        String c = OverheadInfo.cleanLabel(laneLabel);
        return c == null ? "" : c;
    }

    /** These settings' timings: the server's default with the inspection replaced when one is set. */
    public BoothTimings timings(BoothTimings serverDefault) {
        if (inspectSeconds <= 0) return serverDefault;
        return new BoothTimings(serverDefault.handoverTicks(), inspectSeconds * 20, serverDefault.stampTicks(), serverDefault.giveBackTicks());
    }
}
