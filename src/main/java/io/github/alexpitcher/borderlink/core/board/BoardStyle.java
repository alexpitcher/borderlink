package io.github.alexpitcher.borderlink.core.board;

/**
 * The placeable station boards: what each one shows, its footprint in blocks and the size of the one picture it is painted into.
 * The designs were approved from docs/evidence/design-preview/realistic-boards; the housing from large-station-board.
 */
public enum BoardStyle {
    UK_CONCOURSE("uk_concourse", 8, 3, 1600, 600, false, false, 12, false),
    UK_LED("uk_led", 4, 2, 1200, 600, false, false, 14, true),
    IDF_RER("idf_rer", 4, 2, 1200, 600, false, true, 5, false),
    IDF_TRANSILIEN("idf_transilien", 4, 2, 1200, 600, false, false, 6, false),
    PARIS_METRO("paris_metro", 3, 1, 1080, 360, false, true, 2, false),
    SNCF_DEPARTURES("sncf_departures", 4, 2, 1200, 600, false, false, 6, false),
    SNCF_ARRIVALS("sncf_arrivals", 4, 2, 1200, 600, true, false, 6, false),
    SNCF_PLATFORM("sncf_platform", 3, 2, 900, 600, false, true, 1, true),
    SNCF_TOTEM("sncf_totem", 2, 4, 600, 1200, false, false, 7, false),
    DB_DEPARTURES("db_departures", 4, 2, 1200, 600, false, false, 6, false),
    DB_ARRIVALS("db_arrivals", 4, 2, 1200, 600, true, false, 6, false),
    DB_PLATFORM("db_platform", 3, 1, 1200, 400, false, true, 3, false),
    BERLIN_SBAHN("berlin_sbahn", 3, 1, 1200, 400, false, true, 3, false),
    BERLIN_UBAHN("berlin_ubahn", 3, 1, 1080, 360, false, true, 3, false);

    /** Its typeface, in assets/borderlink/font: the openly licensed one closest to the operator's own (the LED boards draw their own dots). */
    public String fontFile() {
        return id.startsWith("uk_") ? "board_uk.ttf" : id.startsWith("sncf_") ? "board_sncf.ttf" : id.startsWith("db_") || id.startsWith("berlin_") ? "board_de.ttf" : "board_paris.ttf";
    }

    /** The largest footprint of any style: every board block has the same cell properties. */
    public static final int MAX_WIDTH = 8, MAX_HEIGHT = 4;

    /** Housing, in units of 1/16 block: casing depth against the wall, the rim's width and depth in front of it, and the bezel around the screen. */
    public static final double CASE_DEPTH = 3, RIM = 1, BEZEL = 1.5;

    private final String id;
    public final int blocksWide, blocksHigh, pixelsWide, pixelsHigh, maxRows;
    /** Lists trains arriving (from where) rather than leaving (to where). */
    public final boolean arrivals;
    /** Serves one platform; the others list the whole station. */
    public final boolean onePlatform;
    /** Shows a clock with seconds, so its picture changes every second. */
    public final boolean seconds;

    BoardStyle(String id, int blocksWide, int blocksHigh, int pixelsWide, int pixelsHigh, boolean arrivals, boolean onePlatform, int maxRows, boolean seconds) {
        this.id = id;
        this.blocksWide = blocksWide;
        this.blocksHigh = blocksHigh;
        this.pixelsWide = pixelsWide;
        this.pixelsHigh = pixelsHigh;
        this.arrivals = arrivals;
        this.onePlatform = onePlatform;
        this.maxRows = maxRows;
        this.seconds = seconds;
    }

    public String id() { return id; }

    /** The language its announcements are spoken in. */
    public String language() { return id.startsWith("uk") ? "en" : id.startsWith("db") || id.startsWith("berlin") ? "de" : "fr"; }

    public String blockId() { return "board_" + id; }

    /** The screen {x0, y0, x1, y1} in units from the board's lower left corner: the largest area of the picture's own proportions inside the bezel, centred. */
    public double[] screen() {
        double aw = 16.0 * blocksWide - 2 * BEZEL, ah = 16.0 * blocksHigh - 2 * BEZEL, aspect = (double) pixelsWide / pixelsHigh;
        double h = Math.min(ah, aw / aspect), w = h * aspect;
        double x = (16.0 * blocksWide - w) / 2, y = (16.0 * blocksHigh - h) / 2;
        return new double[] {x, y, x + w, y + h};
    }
}
