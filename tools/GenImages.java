import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Draws the mod icon and the README banner. Run from the project folder: java tools/GenImages.java */
public class GenImages {
    static final Color BACK = new Color(0x242833), PAPER = new Color(0xF4F1E8), INK = new Color(0x2B2F3A),
        RED = new Color(0xE5484D), GREEN = new Color(0x46B65A), DIM = new Color(0x9BA1B0);

    public static void main(String[] args) throws Exception {
        BufferedImage icon = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = icon.createGraphics();
        drawIcon(g);
        save(icon, 4, "src/main/resources/assets/chatautocorrect/icon.png");

        BufferedImage banner = new BufferedImage(320, 96, BufferedImage.TYPE_INT_ARGB);
        g = banner.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        g.setColor(BACK);
        g.fillRect(0, 0, 320, 96);
        g.drawImage(icon, 16, 16, 64, 64, null);
        g.setFont(new Font(Font.MONOSPACED, Font.BOLD, 20));
        g.setColor(PAPER);
        g.drawString("Chat Autocorrect", 96, 34);
        g.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        line(g, "wher is teh vilage", 58, DIM, RED, "wher", "teh", "vilage");
        line(g, "where is the village", 76, PAPER, GREEN, "where", "the", "village");
        save(banner, 4, "docs/banner.png");
    }

    /** A chat bubble: a red wavy line under the mistake, and a green tick once it is fixed. */
    static void drawIcon(Graphics2D g) {
        g.setColor(BACK);
        g.fillRect(0, 0, 32, 32);
        g.setColor(PAPER);
        g.fillRect(4, 5, 24, 17);
        g.fillRect(3, 6, 26, 15);
        g.fillPolygon(new int[] {7, 13, 7}, new int[] {22, 22, 28}, 3);
        g.setColor(INK);
        g.fillRect(7, 9, 12, 2);
        g.fillRect(21, 9, 4, 2);
        g.fillRect(7, 13, 6, 2);
        g.setColor(RED);
        for (int x = 7; x < 15; x++) g.fillRect(x, 17 + (x / 2 % 2), 1, 1);
        g.setColor(GREEN);
        for (int i = 0; i < 4; i++) g.fillRect(17 + i, 19 + i, 3, 3);
        for (int i = 0; i < 9; i++) g.fillRect(20 + i, 22 - i, 3, 3);
    }

    /** One line of chat, with the given words underlined. */
    static void line(Graphics2D g, String text, int y, Color ink, Color mark, String... marked) {
        g.setColor(ink);
        g.drawString(text, 96, y);
        g.setColor(mark);
        FontMetrics font = g.getFontMetrics();
        for (String word : marked) {
            int at = text.indexOf(word);
            g.fillRect(96 + font.stringWidth(text.substring(0, at)), y + 3, font.stringWidth(word), 1);
        }
    }

    /** Scaled up without smoothing, to keep the pixels square. */
    static void save(BufferedImage small, int scale, String path) throws Exception {
        BufferedImage big = new BufferedImage(small.getWidth() * scale, small.getHeight() * scale, BufferedImage.TYPE_INT_ARGB);
        big.createGraphics().drawImage(small, 0, 0, big.getWidth(), big.getHeight(), null);
        ImageIO.write(big, "png", new File(path));
    }
}
