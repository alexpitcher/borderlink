package io.github.alexpitcher.borderlink.core.board;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Paints a whole board into one picture. One picture on one surface is what lets the game shrink it cleanly with mipmaps at a distance;
 * boards drawn as many stacked layers flicker there. No game types, so the pictures are checked by a plain unit test.
 */
public final class BoardPainter {

    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm"), HMS = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final long LANGUAGE_MS = 6000, PAGE_MS = 10_000;
    private static final FontRenderContext FRC = new FontRenderContext(null, true, true);
    private static final int DB = 0x0A2A8C, DB_DARK = 0x101F7A, SNCF = 0x0B2A6B, SNCF_LIGHT = 0x123A8C, SNCF_DARK = 0x071D4E, YELLOW = 0xFFD400;
    private static final int AMBER = 0xF2A900, WHITE = 0xFFFFFF, BLACK = 0x111111;

    private final Function<BoardStyle, Font> fonts;
    private final Font fallback = new Font(Font.SANS_SERIF, Font.BOLD, 1);     // scripts the board font does not have
    private final ZoneId zone;

    public BoardPainter(Function<BoardStyle, Font> fonts, ZoneId zone) { this.fonts = fonts; this.zone = zone; }

    public BufferedImage paint(BoardStyle style, BoardContent content, long now) { return new Job(style, content, now).run(); }

    private final class Job {
        final BoardStyle style;
        final BoardContent content;
        final long now;
        final int turn, w, h;
        final Font font;
        final List<BoardRow> rows;
        final BufferedImage image;
        final Graphics2D g;

        Job(BoardStyle style, BoardContent content, long now) {
            this.style = style;
            this.content = content;
            this.now = now;
            font = fonts.apply(style);
            turn = (int) (now / LANGUAGE_MS % 60);
            w = style.pixelsWide;
            h = style.pixelsHigh;
            rows = content.rows().stream().filter(r -> r.listed(now)).collect(Collectors.toList());
            image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            g = image.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        }

        BufferedImage run() {
            switch (style) {
                case UK_CONCOURSE -> ukConcourse();
                case UK_LED -> ukLed();
                case IDF_RER -> rer();
                case IDF_TRANSILIEN -> transilien();
                case PARIS_METRO -> metro();
                case SNCF_DEPARTURES, SNCF_ARRIVALS -> sncfList();
                case SNCF_PLATFORM -> sncfPlatform();
                case SNCF_TOTEM -> sncfTotem();
                case DB_DEPARTURES, DB_ARRIVALS -> dbList();
                case DB_PLATFORM -> dbPlatform();
                case BERLIN_SBAHN -> sbahn();
                case BERLIN_UBAHN -> ubahn();
            }
            g.dispose();
            return image;
        }

        // ---------------------------------------------------------------------------------- words and helpers

        String hm(long ms) { return HM.format(Instant.ofEpochMilli(ms).atZone(zone)); }

        String hms(long ms) { return HMS.format(Instant.ofEpochMilli(ms).atZone(zone)); }

        String name(String raw) { return BoardRules.name(raw, turn); }

        String track(String raw) { return BoardRules.track(raw, turn); }

        boolean late(BoardRow r) { return r.delayed(content.delayMs()); }

        /** Why a board has no trains, or "" when it has some. */
        String empty(String waiting, String noStation, String noData, String none) {
            if (!rows.isEmpty()) return "";
            return switch (content.state()) {
                case WAITING -> waiting;
                case NO_STATION -> noStation;
                case NO_LIVE_DATA -> noData;
                case OK -> none;
            };
        }

        String emptyEn() { return empty("Please wait", "No station nearby", "No live information", "No departures"); }

        String emptyFr() { return empty("Veuillez patienter", "Aucune gare à proximité", "Information indisponible", style.arrivals ? "Aucune arrivée" : "Aucun départ"); }

        String emptyDe() { return empty("Bitte warten", "Kein Bahnhof in der Nähe", "Keine Echtzeitdaten", style.arrivals ? "Keine Ankünfte" : "Keine Abfahrten"); }

        void rect(double x, double y, double rw, double rh, int c) { g.setColor(new Color(c)); g.fill(new Rectangle2D.Double(x, y, rw, rh)); }

        void round(double x, double y, double rw, double rh, int c, double r) { g.setColor(new Color(c)); g.fill(new RoundRectangle2D.Double(x, y, rw, rh, 2 * r, 2 * r)); }

        void frame(double x, double y, double rw, double rh, int c, double t, double r) {
            g.setColor(new Color(c));
            g.setStroke(new BasicStroke((float) t));
            g.draw(new RoundRectangle2D.Double(x + t / 2, y + t / 2, rw - t, rh - t, 2 * r, 2 * r));
        }

        double width(String s, double size) { return face(s, size).getStringBounds(s, FRC).getWidth(); }

        Font face(String s, double size) { return (font.canDisplayUpTo(s) < 0 ? font : fallback).deriveFont((float) size); }

        void left(String s, double x, double y, double size, int c, double max) { text(s, x, y, size, c, 0, max); }

        void right(String s, double x, double y, double size, int c, double max) { text(s, x, y, size, c, 1, max); }

        void mid(String s, double x, double y, double size, int c, double max) { text(s, x, y, size, c, 0.5, max); }

        /** Text on a baseline, made smaller (to two thirds at most) and then cut with an ellipsis so that it never leaves its {@code max} width. */
        double text(String s, double x, double y, double size, int c, double align, double max) {
            if (s.isEmpty()) return 0;
            double least = size * 2 / 3;
            while (width(s, size) > max && size - 1 >= least) size--;
            if (width(s, size) > max) {
                while (s.length() > 1 && width(s + "…", size) > max) s = s.substring(0, s.length() - 1);
                s = s.strip() + "…";
            }
            double tw = width(s, size);
            g.setColor(new Color(c));
            g.setFont(face(s, size));
            g.drawString(s, (float) (x - align * tw), (float) y);
            return tw;
        }

        int ink(int colour) { return 0.299 * (colour >> 16 & 255) + 0.587 * (colour >> 8 & 255) + 0.114 * (colour & 255) > 150 ? BLACK : WHITE; }

        /** The line's badge: its number on the route's own colour; a plain coloured disc when MTR has no number for it. */
        void badge(double x, double y, double bw, double bh, BoardRow r, double size) {
            round(x, y, bw, bh, r.colour(), Math.min(bw, bh) / 2);
            String n = name(r.number());
            if (n.length() <= 4) mid(n, x + bw / 2, y + bh / 2 + size * 0.35, size, ink(r.colour()), bw * 0.8);
        }

        /** The train number, or the route's name when it has none. */
        String train(BoardRow r) { String n = name(r.number()); return n.isEmpty() ? name(r.route()) : n; }

        /** The stops between here and the end of the line, as many as fit. */
        String via(BoardRow r, String sep, double size, double max) {
            List<String> s = r.stops();
            List<String> between = s.isEmpty() ? s : style.arrivals ? s.subList(1, s.size()) : s.subList(0, s.size() - 1);
            String out = "";
            for (String stop : between) {
                String next = out.isEmpty() ? name(stop) : out + sep + name(stop);
                if (width(next, size) > max) break;
                out = next;
            }
            return out;
        }

        String lateBy(BoardRow r, String minutes, String secs) {
            long s = Math.round((r.expected() - r.scheduled()) / 1000.0);
            return s < 60 ? s + " " + secs : Math.round(s / 60.0) + " " + minutes;
        }

        // ---------------------------------------------------------------------------------- United Kingdom

        void ukConcourse() {
            rect(0, 0, w, h, 0x07090C);
            int panels = 4, pw = 267, gap = 8;
            for (int i = 0; i < panels; i++) {
                double x = gap + i * (pw + gap);
                rect(x, 10, pw, h - 20, 0x11151B);
                if (i < rows.size()) ukPanel(rows.get(i), x, pw);
            }
            double x = gap + panels * (pw + gap), rw = w - x - gap;
            if (rows.isEmpty()) { rect(gap, 10, x - 2 * gap, h - 20, 0x11151B); mid(emptyEn(), x / 2, h / 2.0 + 16, 60, WHITE, 1000); }
            rect(x, 10, rw, h - 20, 0x11151B);
            rect(x, 10, rw, 112, 0x1B222B);
            mid(hm(now), x + rw / 2, 96, 90, WHITE, rw);
            left("Further departures", x + 16, 166, 34, WHITE, rw - 32);
            double size = one(rows.stream().skip(panels).limit(6).map(r -> name(r.place())).toList(), 32, rw - 246);
            for (int k = 0; k < 6; k++) {
                double y = 184 + k * 67;
                rect(x, y, rw, 65, k % 2 == 0 ? 0x1B222B : 0x11151B);
                if (k + panels >= rows.size()) continue;
                BoardRow r = rows.get(k + panels);
                left(hm(r.scheduled()), x + 14, y + 44, 33, WHITE, 90);
                left(name(r.place()), x + 112, y + 44, size, WHITE, rw - 246);
                right(ukExpected(r, "Exp "), x + rw - 12, y + 43, 27, r.cancelled() ? 0xFF6B7D : late(r) || r.held() ? AMBER : 0xD5DBE3, 116);
            }
        }

        /** One type size for a whole list: the largest that fits its longest name, but never below three quarters (longer names are cut short). */
        double one(List<String> names, double size, double max) {
            double least = size * 3 / 4, s = size;
            for (String n : names) while (s - 1 >= least && width(n, s) > max) s--;
            return s;
        }

        /** "On time" is only claimed for a train that is running live. */
        String ukExpected(BoardRow r, String prefix) { return r.cancelled() ? "Cancelled" : r.held() ? "Delayed" : late(r) ? prefix + hm(r.expected()) : r.realtime() ? "On time" : ""; }

        void ukPanel(BoardRow r, double x, int pw) {
            boolean at = r.atPlatform(now), plat = !r.platform().isEmpty() && (at || r.soon(now));
            int lamp = r.cancelled() ? 0xC8102E : at ? 0x0A8A3C : late(r) || r.held() ? AMBER : plat ? 0x1257C4 : 0x2A333F, in = pw - 28;
            rect(x, 10, pw, 112, lamp);                                     // the lamp: colour AND words, never colour alone
            if (r.cancelled()) mid("Cancelled", x + pw / 2.0, 83, 48, WHITE, in);
            else if (r.held()) {                                            // held back: late for certain, but nobody can say until when
                left("Delayed", x + 14, r.platform().isEmpty() ? 83 : 64, 54, BLACK, in);
                if (!r.platform().isEmpty()) left("Platform " + track(r.platform()), x + 14, 108, 32, BLACK, in);
            } else if (late(r) && !at) { left("Delayed", x + 14, 52, 32, BLACK, in); left("Exp " + hm(r.expected()), x + 14, 109, 54, BLACK, in); }
            else if (plat || at) {
                left("Platform", x + 14, 48, 28, WHITE, in);
                left(track(r.platform()), x + 14, 113, 72, WHITE, 90);
                right(at ? "Board now" : "Get ready", x + pw - 14, 110, 30, WHITE, 145);
            } else mid(r.realtime() ? "On time" : "Scheduled", x + pw / 2.0, 81, 42, WHITE, in);
            left(hm(r.scheduled()), x + 14, 184, 64, WHITE, in);
            List<String> lines = new ArrayList<>();
            for (String word : name(r.place()).split(" ")) {
                int last = lines.size() - 1;
                if (last < 0 || last < 1 && width(lines.get(last) + " " + word, 39) > in) lines.add(word);
                else lines.set(last, lines.get(last) + " " + word);
            }
            for (int k = 0; k < lines.size(); k++) left(lines.get(k), x + 14, 230 + k * 40, 39, WHITE, in);
            rect(x + 14, 288, in, 2, 0x4A5563);
            if (r.cancelled()) {
                left("This train will", x + 14, 330, 30, 0xD5DBE3, in);
                left("not run today", x + 14, 366, 30, 0xD5DBE3, in);
            } else if (!r.stops().isEmpty()) {                              // a long list turns its pages: it is never printed smaller to fit
                int n = r.stops().size(), per = 6, pages = (n + per - 1) / per, page = (int) (now / PAGE_MS % pages);
                left("Calling at", x + 14, 318, 24, 0x9FB0C3, in);
                if (pages > 1) right((page + 1) + " of " + pages, x + pw - 14, 318, 24, 0x9FB0C3, 90);
                List<String> shown = r.stops().subList(page * per, Math.min(n, page * per + per)).stream().map(this::name).toList();
                double size = one(shown, 30, in);
                for (int k = 0; k < shown.size(); k++) left(shown.get(k), x + 14, 354 + k * 36, size, WHITE, in);
            }
            left(name(r.route()), x + 14, h - 20, 24, 0x9FB0C3, in);
        }

        void ukLed() {
            DotMatrix p = new DotMatrix(240, 120);
            p.left("Time  Destination", 3, 3);
            p.right("Plat", 184, 3);
            p.right("Expected", 237, 3);
            int per = 7, pages = Math.max(1, (rows.size() + per - 1) / per), page = (int) (now / PAGE_MS % pages);
            for (int k = 0; k < per && page * per + k < rows.size(); k++) {
                BoardRow r = rows.get(page * per + k);
                int y = 17 + k * 12;
                String plat = r.cancelled() ? "" : DotMatrix.fit(track(r.platform()), 23);
                p.left(hm(r.scheduled()), 3, y);
                p.left(DotMatrix.fit(name(r.place()), (r.cancelled() ? 178 : 180 - DotMatrix.width(plat, 1)) - 39), 39, y);
                p.right(plat, 184, y);
                p.right(ukExpected(r, ""), 237, y);
            }
            p.left(emptyEn(), 3, 53);
            if (pages > 1) p.left("Page " + (page + 1) + " of " + pages, 3, 109);
            p.right(hms(now), 237, 109);
            p.paint(image);
        }

        // ---------------------------------------------------------------------------------- Paris

        void rer() {
            int navy = 0x1B2A57;
            rect(0, 0, w, h, 0xF4F5F7);
            rect(0, 0, w, 74, navy);
            BoardRow first = rows.isEmpty() ? null : rows.get(0);
            if (first != null) badge(20, 10, 54, 54, first, 34);
            left("Prochains trains", first == null ? 24 : 92, 51, 36, WHITE, 700);
            right(hm(now), w - 24, 53, 42, WHITE, 200);
            rect(0, 74, 760, h - 74, WHITE);
            left(emptyFr(), 28, 138, 44, navy, 700);
            if (first != null) {
                left(name(first.place()), 28, 138, 50, first.cancelled() ? 0x8A93A6 : navy, 530);
                rerWhen(first, 740, 150, 84, navy);
                int n = first.stops().size(), fit = Math.min(n, 12), per = 6;
                for (int k = 0; k < fit; k++) {
                    double x = 44 + k / per * 370, y = 196 + k % per * 66;
                    if (k % per < per - 1 && k < fit - 1) rect(x - 3, y, 6, 66, first.colour());
                    round(x - 11, y - 11, 22, 22, first.colour(), 11);
                    round(x - 6, y - 6, 12, 12, WHITE, 6);
                    left(name(first.stops().get(k)), x + 28, y + 10, 28, navy, 300);
                }
            }
            if (!content.platform().isEmpty()) left("Voie " + track(content.platform()), 28, h - 12, 24, 0x5B6782, 700);
            for (int k = 0; k < 4; k++) {
                double y = 74 + k * 131.5;
                rect(764, y + (k > 0 ? 4 : 0), w - 764, 127.5, 0xE6E9F0);
                if (k + 1 >= rows.size()) continue;
                BoardRow r = rows.get(k + 1);
                left(name(r.place()), 790, y + 78, 32, r.cancelled() ? 0x8A93A6 : navy, 250);
                rerWhen(r, w - 20, y + 88, 54, navy);
            }
        }

        void rerWhen(BoardRow r, double x, double y, double size, int navy) {
            if (r.cancelled()) { right("Supprimé", x, y - 8, 30, 0xC8102E, 140); return; }
            if (r.held()) { right("Retardé", x, y - 8, 30, 0xB85A00, 140); return; }
            if (r.atPlatform(now)) { right("À quai", x, y - 8, 34, 0x0A8A3C, 140); return; }
            right("min", x, y, 24, navy, 60);
            right(String.valueOf(r.minutes(now)), x - 50, y, size, navy, 110);
        }

        void transilien() {
            rect(0, 0, w, h, SNCF);
            rect(0, 0, w, 74, SNCF_DARK);
            left("Trains Île-de-France", 24, 52, 40, WHITE, 900);
            right(hm(now), w - 24, 53, 42, WHITE, 200);
            double rh = (h - 74) / 6.0;
            for (int k = 0; k < 6; k++) {
                double y = 74 + k * rh;
                rect(0, y, w, rh, k % 2 == 0 ? SNCF_LIGHT : SNCF);
                if (k >= rows.size()) continue;
                BoardRow r = rows.get(k);
                badge(24, y + 17, 54, 54, r, 34);
                String code = name(r.route());
                if (code.length() <= 5) left(code, 96, y + 58, 34, WHITE, 96);
                left(hm(r.scheduled()), 200, y + 59, 44, YELLOW, 130);
                frenchPlace(r, 336, y, 45, 74, 36, 0xA9C3F5);
                frenchEnd(r, y, rh);
            }
            left(emptyFr(), 24, 74 + rh * 0.65, 40, WHITE, 900);
        }

        void frenchPlace(BoardRow r, double x, double y, double base, double viaBase, double size, int soft) {
            String via = via(r, " · ", 27, 820 - x);
            left(name(r.place()), x, y + (via.isEmpty() ? base + 13 : base), size, WHITE, 820 - x);
            left(via, x, y + viaBase + 3, 27, soft, 820 - x);
        }

        void frenchChip(BoardRow r, double x, double y, double cw, double ch, double size) {
            if (!r.cancelled() && !r.held() && !late(r)) return;
            round(x, y, cw, ch, r.cancelled() ? 0xE4002B : 0xFF8A00, 5);
            mid(r.cancelled() ? "Supprimé" : r.held() ? "Retardé" : "Retard " + lateBy(r, "min", "s"), x + cw / 2, y + ch / 2 + size * 0.35, size, r.cancelled() ? WHITE : BLACK, cw - 12);
        }

        /** The status chip, and the track in its box (blank until the train is near, as in a large French station; not for a cancelled one). */
        void frenchEnd(BoardRow r, double y, double rh) {
            frenchChip(r, 836, y + 24, 214, 40, 26);
            if (r.cancelled() || r.platform().isEmpty()) return;
            frame(w - 112, y + 11, 88, rh - 22, WHITE, 4, 8);
            mid(track(r.platform()), w - 68, y + rh / 2 + 16, 44, WHITE, 74);
        }

        void metro() {
            DotMatrix p = new DotMatrix(180, 60);
            p.left(rows.isEmpty() ? DotMatrix.fit(emptyFr(), 140) : DotMatrix.fit(name(rows.get(0).place()), 140), 4, 4);
            p.right(hm(now), 176, 4);
            if (rows.size() > 0) { p.left("1er train", 4, 22); metroWhen(p, rows.get(0), 4); }
            if (rows.size() > 1) { p.right("2e train", 176, 22); metroWhen(p, rows.get(1), 125); }
            p.paint(image);
        }

        void metroWhen(DotMatrix p, BoardRow r, int x) {
            if (r.cancelled()) { p.left("Supprimé", x, 40); return; }
            if (r.held()) { p.left("Retardé", x, 40); return; }
            int m = Math.min(99, r.minutes(now));
            p.put((m < 10 ? "0" : "") + m, x, 34, 3);
            p.left("mn", x + 38, 48);
        }

        // ---------------------------------------------------------------------------------- SNCF

        void sncfList() {
            boolean arr = style.arrivals;
            int dark = arr ? 0x073520 : SNCF_DARK, base = arr ? 0x0C4A2C : SNCF, light = arr ? 0x13683F : SNCF_LIGHT, soft = arr ? 0xB5E0C6 : 0xA9C3F5;
            rect(0, 0, w, h, base);
            rect(0, 0, w, 78, dark);
            double tw = text(arr ? "Arrivées" : "Départs", 24, 56, 46, WHITE, 0, 400);
            left(arr ? "Arrivals" : "Departures", 24 + tw + 28, 55, 32, soft, 300);
            frame(w - 158, 14, 136, 50, WHITE, 3, 6);
            mid(hm(now), w - 90, 54, 40, WHITE, 120);
            double rh = (h - 78) / 6.0;
            for (int k = 0; k < 6; k++) {
                double y = 78 + k * rh;
                rect(0, y, w, rh, k % 2 == 0 ? light : base);
                if (k >= rows.size()) continue;
                BoardRow r = rows.get(k);
                left(train(r), 24, y + 57, 36, WHITE, 122);
                left(hm(r.scheduled()), 156, y + 58, 46, YELLOW, 140);
                frenchPlace(r, 306, y, 44, 73, 38, soft);
                frenchEnd(r, y, rh);
            }
            left(emptyFr(), 24, 78 + rh * 0.65, 40, WHITE, 900);
        }

        void sncfPlatform() {
            rect(0, 0, w, h, SNCF);
            rect(0, 0, w, 150, SNCF_DARK);
            String track = track(content.platform());
            if (!track.isEmpty()) {
                right("Voie", w - 176, 92, 34, WHITE, 120);
                frame(w - 158, 20, 130, 110, WHITE, 5, 10);
                mid(track, w - 93, 105, 84, WHITE, 112);
            }
            rect(0, h - 60, w, 60, SNCF_LIGHT);
            right(hms(now), w - 28, h - 19, 32, WHITE, 200);
            if (rows.isEmpty()) { left(emptyFr(), 28, 230, 54, WHITE, w - 56); return; }
            BoardRow r = rows.get(0);
            left(hm(r.scheduled()), 28, 104, 84, YELLOW, 240);
            left(train(r), 290, 100, 44, WHITE, 290);
            left(name(r.place()), 28, 230, 72, WHITE, w - 56);
            int n = r.stops().size(), fit = Math.min(n, 5);
            double step = fit <= 3 ? 100 : 212.0 / (fit - 1);
            if (fit > 1) rect(50, 296, 6, step * (fit - 1), 0xA9C3F5);
            for (int k = 0; k < fit; k++) {
                double y = 296 + k * step;
                round(39, y - 14, 28, 28, k < fit - 1 ? 0xA9C3F5 : YELLOW, 14);
                round(47, y - 6, 12, 12, SNCF, 6);
                left(name(r.stops().get(k == fit - 1 ? n - 1 : k)), 92, y + 14, fit <= 3 ? 42 : 34, WHITE, w - 120);
            }
            String note = r.cancelled() ? "Supprimé" : r.held() ? "Retardé" : late(r) ? "Retard " + lateBy(r, "min", "s") : r.atPlatform(now) ? "À quai" : r.realtime() ? "À l'heure" : "";
            if (r.cancelled() || r.held() || late(r)) rect(0, h - 60, 420, 60, r.cancelled() ? 0xE4002B : 0xFF8A00);
            left(note, 28, h - 19, 32, late(r) || r.held() ? BLACK : WHITE, 380);
        }

        void sncfTotem() {
            rect(0, 0, w, h, SNCF);
            rect(0, 0, w, 110, SNCF_DARK);
            left("Départs", 24, 74, 56, WHITE, 340);
            right(hm(now), w - 24, 74, 56, WHITE, 180);
            double rh = (h - 110) / 7.0;
            for (int k = 0; k < 7; k++) {
                double y = 110 + k * rh;
                rect(0, y, w, rh, k % 2 == 0 ? SNCF_LIGHT : SNCF);
                if (k >= rows.size()) continue;
                BoardRow r = rows.get(k);
                boolean chip = r.cancelled() || r.held() || late(r), box = !chip && !r.platform().isEmpty();
                left(hm(r.scheduled()), 24, y + 66, 56, YELLOW, 160);
                left(train(r), 196, y + 64, 28, 0xA9C3F5, chip ? 124 : 250);
                left(name(r.place()), 24, y + 126, 48, WHITE, chip && !r.cancelled() ? w - 150 : box ? 440 : w - 48);
                if (chip) frenchChip(r, 330, y + 24, 246, 48, 30);
                if (chip && !r.cancelled() && !r.platform().isEmpty()) right("Voie " + track(r.platform()), w - 24, y + 124, 34, WHITE, 100);
                if (box) { frame(w - 126, y + 28, 100, 100, WHITE, 5, 10); mid(track(r.platform()), w - 76, y + 98, 60, WHITE, 84); }
            }
            left(emptyFr(), 24, 110 + rh * 0.6, 44, WHITE, w - 48);
        }

        // ---------------------------------------------------------------------------------- Germany and Berlin

        String dbNote(BoardRow r) {
            if (r.cancelled()) return "Fahrt fällt aus";
            if (r.held()) return style.arrivals ? "Ankunft verspätet sich" : "Abfahrt verspätet sich";
            if (!late(r)) return "";
            long m = Math.round((r.expected() - r.scheduled()) / 60_000.0);
            return m < 1 ? "wenige Sekunden später" : m == 1 ? "etwa 1 Minute später" : "etwa " + m + " Minuten später";
        }

        void note(String s, double x, double y, double nw, double nh, double size, int blue) {
            if (s.isEmpty()) return;
            rect(x, y, nw, nh, WHITE);
            left(s, x + 10, y + nh / 2 + size * 0.35, size, blue, nw - 20);
        }

        void dbList() {
            boolean arr = style.arrivals;
            rect(0, 0, w, h, DB);
            double tw = text(arr ? "Ankunft" : "Abfahrt", 24, 54, 46, WHITE, 0, 400);
            left(arr ? "Arrival" : "Departure", 24 + tw + 26, 54, 32, 0xC9D4F7, 300);
            right(hm(now), w - 24, 54, 46, WHITE, 200);
            int soft = 0xC9D4F7;
            left("Zeit", 24, 93, 25, soft, 100);
            left("Zug", 150, 93, 25, soft, 100);
            left(arr ? "Aus" : "Über", 290, 93, 25, soft, 100);
            if (!arr) left("Ziel", 670, 93, 25, soft, 100);
            right("Gleis", w - 24, 93, 25, soft, 100);
            rect(0, 102, w, 3, WHITE);
            double rh = (h - 105) / 6.0;
            for (int k = 0; k < Math.min(6, rows.size()); k++) {
                BoardRow r = rows.get(k);
                double y = 105 + k * rh;
                if (k > 0) rect(0, y, w, 2, 0x5672C9);
                left(hm(r.scheduled()), 24, y + 54, 36, WHITE, 110);
                left(train(r), 150, y + 54, 33, WHITE, 126);
                String note = dbNote(r);
                double placeX = arr ? 290 : 670, placeW = arr ? 410 : 400;
                left(name(r.place()), placeX, y + 54, 38, WHITE, placeW);
                if (arr) note(note, 720, y + 23, 330, 38, 27, DB);
                else {
                    left(via(r, " – ", 29, 365), 290, y + (note.isEmpty() ? 53 : 36), 29, WHITE, 365);
                    note(note, 286, y + 47, 320, 30, 21, DB);
                }
                if (r.cancelled()) { rect(22, y + 41, width(hm(r.scheduled()), 36) + 4, 3, WHITE); rect(placeX, y + 41, Math.min(placeW, width(name(r.place()), 38)), 3, WHITE); }
                right(track(r.platform()), w - 24, y + 54, 40, WHITE, 100);
            }
            left(emptyDe(), 24, 105 + rh * 0.65, 38, WHITE, 900);
        }

        void dbPlatform() {
            rect(0, 0, w, h, DB_DARK);
            rect(776, 0, 4, h, WHITE);
            rect(780, 198, w - 780, 4, WHITE);
            if (rows.isEmpty()) { left(emptyDe(), 24, 220, 56, WHITE, 720); return; }
            BoardRow r = rows.get(0);
            left(hm(r.scheduled()), 24, 82, 66, WHITE, 200);
            left(train(r), 24, 146, 42, WHITE, 720);
            left(via(r, " – ", 32, 720), 24, 218, 32, WHITE, 720);
            left(name(r.place()), 24, 312, 92, WHITE, 720);
            note(dbNote(r), 236, 24, 520, 60, 40, DB_DARK);
            for (int k = 0; k < 2 && k + 1 < rows.size(); k++) {
                BoardRow n = rows.get(k + 1);
                double y = k * 202;
                left(hm(n.scheduled()), 800, y + 58, 42, WHITE, 150);
                right(train(n), w - 24, y + 56, 32, WHITE, 220);
                left(name(n.place()), 800, y + 116, 46, WHITE, 376);
                note(dbNote(n), 800, y + 138, 376, 42, 30, DB_DARK);
            }
        }

        void sbahn() {
            rect(0, 0, w, h, DB_DARK);
            left(emptyDe(), 24, 112, 56, WHITE, 1100);
            double y = 0;
            for (int k = 0; k < 3; k++) {
                double rh = k == 0 ? 184 : 108, r = k == 0 ? 40 : 30, cy = y + rh / 2;
                if (k > 0) rect(0, y, w, 3, 0x7F8FE0);
                if (k < rows.size()) {
                    BoardRow row = rows.get(k);
                    badge(24, cy - r, 3 * r, 2 * r, row, r * 1.2);
                    String via = k == 0 ? via(row, " – ", 32, 760) : "";
                    double size = k == 0 ? 82 : 54;
                    left(name(row.place()), 176, k == 0 && !via.isEmpty() ? y + 100 : cy + size * 0.35, size, WHITE, 730);
                    left(via, 176, y + 150, 32, 0xC9D4F7, 760);
                    double big = k == 0 ? 92 : 58;
                    if (row.cancelled()) note("Fällt aus", w - 224, cy - 28, 200, 56, 38, DB_DARK);
                    else if (row.held()) note("verspätet", w - 224, cy - 28, 200, 56, 38, DB_DARK);
                    else { right(String.valueOf(row.minutes(now)), w - 108, cy + big * 0.36, big, WHITE, 140); right("min", w - 24, cy + big * 0.36, 34, WHITE, 80); }
                }
                y += rh;
            }
        }

        void ubahn() {
            DotMatrix p = new DotMatrix(180, 60);
            p.left(DotMatrix.fit(emptyDe(), 172), 4, 21);
            for (int k = 0; k < Math.min(3, rows.size()); k++) {
                BoardRow r = rows.get(k);
                int y = 6 + k * 15;
                String line = DotMatrix.fit(name(r.number()), 23), when = r.cancelled() ? "entf." : r.held() ? "versp." : Math.min(99, r.minutes(now)) + " min";
                int x = line.isEmpty() ? 4 : 10 + Math.max(14, DotMatrix.width(line, 1));
                p.left(line, 4, y);
                p.left(DotMatrix.fit(name(r.place()), 170 - DotMatrix.width(when, 1) - x), x, y);
                p.right(when, 176, y);
            }
            p.paint(image);
        }
    }
}
