package io.github.alexpitcher.borderlink.core.board;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.text.Normalizer;

/** An LED panel: text in the classic 5x7 matrix, every dot drawn as a dot, unlit ones faintly visible. */
final class DotMatrix {

    /** Five columns per character, bit 0 at the top, ASCII 32..122. */
    private static final String FONT = "000000000000005f00000007000700147f147f14242a7f2a12231308646236495522500005030000001c2241000041221c0014083e081408083e080800503000000808080808006060000020100804023e5149453e00427f400042615149462141454b311814127f1027454545393c4a49493001710905033649494936064949291e003636000000563600000814224100141414141400412214080201510906324979413e7e1111117e7f494949363e414141227f4141221c7f494949417f090909013e4149497a7f0808087f00417f41002040413f017f081422417f404040407f020c027f7f0408107f3e4141413e7f090909063e4151215e7f09192946464949493101017f01013f4040403f1f2040201f3f4038403f631408146307087008076151494543007f41410002040810200041417f0004020102044040404040000102040020545454787f484444383844444420384444487f3854545418087e0901020c5252523e7f0804047800447d40002040443d007f1028440000417f40007c041804787c0804047838444444387c14141408081414187c7c080404084854545420043f4440203c4040207c1c2040201c3c4030403c44281028440c5050503c4464544c44";

    private final int w, h;
    private final boolean[] lit;

    DotMatrix(int w, int h) { this.w = w; this.h = h; lit = new boolean[w * h]; }

    static int width(String s, int zoom) { return s.isEmpty() ? 0 : (s.length() * 6 - 1) * zoom; }

    /** The text cut to {@code max} dots. */
    static String fit(String s, int max) {
        s = Normalizer.normalize(s, Normalizer.Form.NFC);
        return width(s, 1) <= max ? s : s.substring(0, Math.max(0, (max + 1) / 6)).strip();
    }

    void left(String s, int x, int y) { put(s, x, y, 1); }

    void right(String s, int xRight, int y) { put(s, xRight - width(Normalizer.normalize(s, Normalizer.Form.NFC), 1), y, 1); }

    void put(String text, int x, int y, int zoom) {
        for (char c : Normalizer.normalize(text, Normalizer.Form.NFC).toCharArray()) {
            String d = Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD);
            char base = c == 'ß' ? 's' : c == '–' || c == '—' ? '-' : c == '’' ? '\'' : d.charAt(0);
            int i = base >= 32 && base <= 122 ? (base - 32) * 10 : ('?' - 32) * 10;
            for (int col = 0; col < 5; col++) {
                int bits = Integer.parseInt(FONT.substring(i + col * 2, i + col * 2 + 2), 16);
                if (d.length() > 1 && base >= 'a') bits |= mark(d.charAt(1), col);        // capitals fill all seven rows, so they lose their accent
                for (int row = 0; row < 7; row++) if ((bits >> row & 1) != 0) block(x + col * zoom, y + row * zoom, zoom);
            }
            x += 6 * zoom;
        }
    }

    private static int mark(char accent, int col) {
        return switch (accent) {
            case '\u0301' -> col == 3 ? 1 : col == 2 ? 2 : 0;
            case '\u0300' -> col == 1 ? 1 : col == 2 ? 2 : 0;
            case '\u0302' -> col == 2 ? 1 : col == 1 || col == 3 ? 2 : 0;
            case '\u0308' -> col == 1 || col == 3 ? 1 : 0;
            default -> 0;
        };
    }

    private void block(int x, int y, int zoom) {
        for (int i = x; i < x + zoom; i++) for (int j = y; j < y + zoom; j++) if (i >= 0 && j >= 0 && i < w && j < h) lit[j * w + i] = true;
    }

    void paint(BufferedImage out) {
        int k = out.getWidth() / w;
        int[] on = dot(k, new Color(0xFFB000), 0.3), off = dot(k, new Color(0x1C1A14), 1.3);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) out.setRGB(x * k, y * k, k, k, lit[y * w + x] ? on : off, 0, k);
    }

    private static int[] dot(int k, Color c, double inset) {
        BufferedImage im = new BufferedImage(k, k, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = im.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setColor(new Color(0x0A0A09));
        g.fillRect(0, 0, k, k);
        g.setColor(c);
        g.fill(new java.awt.geom.Ellipse2D.Double(inset, inset, k - 2 * inset, k - 2 * inset));
        g.dispose();
        return im.getRGB(0, 0, k, k, null, 0, k);
    }
}
