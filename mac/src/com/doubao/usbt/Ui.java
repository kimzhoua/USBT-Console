package com.doubao.usbt;

import javax.swing.*;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.plaf.metal.MetalLookAndFeel;
import javax.swing.plaf.metal.MetalTheme;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** 配色、字体、外观主题与通用绘制工具（桌面端自绘界面，不依赖系统 LAF 的控件样式）。 */
public final class Ui {

    // ---------------- 配色（深浅两套，切主题时整体替换） ----------------
    public static Color BG = new Color(0x090C12);
    public static Color BG_TOP = new Color(0x0D1420);
    public static Color CARD = new Color(0x121A28);
    public static Color CARD2 = new Color(0x18222F);
    public static Color CARD3 = new Color(0x212D3F);
    public static Color LINE = new Color(0x27344A);
    public static Color LINE_SOFT = new Color(0x1C2738);
    public static Color TEXT = new Color(0xE8EEF8);
    public static Color SUB = new Color(0x96A4B9);
    public static Color FAINT = new Color(0x66748A);
    public static Color ACCENT = new Color(0x4C8DFF);
    public static Color ACCENT_HOVER = new Color(0x6AA1FF);
    public static Color ACCENT_DEEP = new Color(0x2F6BE0);
    public static Color ACCENT_SOFT = new Color(0x1B2B45);
    public static Color OK = new Color(0x2ED39A);
    public static Color WARN = new Color(0xF0A33B);
    public static Color DANGER = new Color(0xF05C65);
    public static Color TERM_BG = new Color(0x05080E);
    public static Color TERM_FG = new Color(0xDDE7F4);
    public static Color SELECTION = new Color(0x2C4B80);
    public static Color HAIRLINE = new Color(0x1B2434);
    public static Color SCROLL_THUMB = new Color(0x2C3950);
    public static Color SCROLL_THUMB_HOT = new Color(0x4A5C7F);
    public static Color TRACK_OFF = new Color(0x303C50);
    public static Color GLOW = new Color(76, 141, 255, 40);
    public static Color FIELD_BG = new Color(0x121A26);

    // 0=深色 1=浅色 2=玻璃（iOS 27 透明玻璃）
    private static int mode;
    private static boolean light;

    /** 换主题（0 深色 / 1 浅色 / 2 玻璃）：只改调色板，界面由调用方重建。 */
    public static void setTheme(int m) {
        mode = (m < 0 || m > 2) ? 0 : m;
        light = mode == 1;
        if (mode == 2) glassPalette();
        else if (mode == 1) lightPalette();
        else darkPalette();
    }

    /** 兼容旧调用：true=浅色，false=深色。 */
    public static void setLight(boolean on) {
        setTheme(on ? 1 : 0);
    }

    /** 玻璃主题：冷调浅色打底；卡片由 Card 叠半透明白 + 高光，做出毛玻璃的透光感。 */
    private static void glassPalette() {
        BG = new Color(0xEDF2FA);
        BG_TOP = new Color(0xFBFDFF);
        CARD = new Color(0xF7FAFF);
        CARD2 = new Color(0xFFFFFF);
        CARD3 = new Color(0xEBF2FD);
        LINE = new Color(0xD2E0F2);
        LINE_SOFT = new Color(0xE5EEF9);
        TEXT = new Color(0x0D1726);
        SUB = new Color(0x495A70);
        FAINT = new Color(0x7A899E);
        ACCENT = new Color(0x0A84FF);
        ACCENT_HOVER = new Color(0x3F9BFF);
        ACCENT_DEEP = new Color(0x0068D6);
        ACCENT_SOFT = new Color(10, 132, 255, 34);
        OK = new Color(0x18A87A);
        WARN = new Color(0xDE8A00);
        DANGER = new Color(0xE23B41);
        TERM_BG = new Color(255, 255, 255, 152);
        TERM_FG = new Color(0x121C2B);
        SELECTION = new Color(10, 132, 255, 58);
        HAIRLINE = new Color(0xD9E3F1);
        SCROLL_THUMB = new Color(120, 145, 180, 110);
        SCROLL_THUMB_HOT = new Color(86, 118, 164, 170);
        TRACK_OFF = new Color(255, 255, 255, 110);
        GLOW = new Color(118, 168, 255, 96);
        FIELD_BG = new Color(255, 255, 255, 132);
    }

    private static void lightPalette() {
        BG = new Color(0xF2F5FA);
        BG_TOP = new Color(0xFFFFFF);
        CARD = new Color(0xFFFFFF);
        CARD2 = new Color(0xF6F8FC);
        CARD3 = new Color(0xEDF1F7);
        LINE = new Color(0xD6DEEA);
        LINE_SOFT = new Color(0xE6EBF3);
        TEXT = new Color(0x1B2430);
        SUB = new Color(0x5C6A7D);
        FAINT = new Color(0x8A97A8);
        ACCENT = new Color(0x2F6BE0);
        ACCENT_HOVER = new Color(0x4C8DFF);
        ACCENT_DEEP = new Color(0x2459C4);
        ACCENT_SOFT = new Color(0xDCE8FF);
        OK = new Color(0x11A277);
        WARN = new Color(0xC47C15);
        DANGER = new Color(0xD9454F);
        TERM_BG = new Color(0xFBFCFE);
        TERM_FG = new Color(0x1B2430);
        SELECTION = new Color(0xCFE0FF);
        HAIRLINE = new Color(0xE3E8F0);
        SCROLL_THUMB = new Color(0xC3CCDA);
        SCROLL_THUMB_HOT = new Color(0x9FADC2);
        TRACK_OFF = new Color(0xCBD5E3);
        GLOW = new Color(76, 141, 255, 22);
        FIELD_BG = new Color(0xF4F6FA);
    }

    private static void darkPalette() {
        BG = new Color(0x090C12);
        BG_TOP = new Color(0x0D1420);
        CARD = new Color(0x121A28);
        CARD2 = new Color(0x18222F);
        CARD3 = new Color(0x212D3F);
        LINE = new Color(0x27344A);
        LINE_SOFT = new Color(0x1C2738);
        TEXT = new Color(0xE8EEF8);
        SUB = new Color(0x96A4B9);
        FAINT = new Color(0x66748A);
        ACCENT = new Color(0x4C8DFF);
        ACCENT_HOVER = new Color(0x6AA1FF);
        ACCENT_DEEP = new Color(0x2F6BE0);
        ACCENT_SOFT = new Color(0x1B2B45);
        OK = new Color(0x2ED39A);
        WARN = new Color(0xF0A33B);
        DANGER = new Color(0xF05C65);
        TERM_BG = new Color(0x05080E);
        TERM_FG = new Color(0xDDE7F4);
        SELECTION = new Color(0x2C4B80);
        HAIRLINE = new Color(0x1B2434);
        SCROLL_THUMB = new Color(0x2C3950);
        SCROLL_THUMB_HOT = new Color(0x4A5C7F);
        TRACK_OFF = new Color(0x303C50);
        GLOW = new Color(76, 141, 255, 40);
        FIELD_BG = new Color(0x121A26);
    }

    public static boolean isLight() {
        return mode == 1;
    }

    /** 是否玻璃主题（iOS 27 透明玻璃）。 */
    public static boolean isGlass() {
        return mode == 2;
    }

    public static int themeMode() {
        return mode;
    }

    private Ui() {}

    // ---------------- 字体 ----------------
    private static final Set<String> FAMILIES = new HashSet<>(Arrays.asList(
            GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));

    private static final String[] SANS = {
            "PingFang SC", "SF Pro Text", "Helvetica Neue", "Hiragino Sans GB",
            "Noto Sans CJK SC", "Noto Sans SC", "Microsoft YaHei", "Segoe UI", "Inter",
            "DejaVu Sans", Font.DIALOG
    };
    private static final String[] MONO = {
            "SF Mono", "Menlo", "JetBrains Mono", "Cascadia Mono", "Consolas",
            "Noto Sans Mono CJK SC", "DejaVu Sans Mono", Font.MONOSPACED
    };

    private static String pick(String[] candidates) {
        for (String n : candidates) {
            if (n == null) continue;
            if (FAMILIES.contains(n)) return n;
        }
        return candidates[candidates.length - 1];
    }

    private static final String SANS_FAMILY = pick(SANS);
    private static final String MONO_FAMILY = pick(MONO);

    public static Font sans(int size) {
        return new Font(SANS_FAMILY, Font.PLAIN, size);
    }

    public static Font sansBold(int size) {
        return new Font(SANS_FAMILY, Font.BOLD, size);
    }

    public static Font mono(int size) {
        return new Font(MONO_FAMILY, Font.PLAIN, size);
    }

    public static Font monoBold(int size) {
        return new Font(MONO_FAMILY, Font.BOLD, size);
    }

    // ---------------- 绘制工具 ----------------

    /** 抗锯齿的 Graphics2D（调用方负责 dispose）。 */
    /** 1px 分隔线（深色主题专用的极细描边）。 */
    public static javax.swing.JComponent hairline() {
        javax.swing.JComponent c = new javax.swing.JComponent() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = quality(g);
                g2.setColor(HAIRLINE);
                g2.fillRect(0, 0, getWidth(), 1);
                g2.dispose();
            }
        };
        c.setOpaque(false);
        c.setPreferredSize(new Dimension(1, 1));
        c.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        return c;
    }

    public static Graphics2D quality(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        return g2;
    }

    public static Shape round(double x, double y, double w, double h, double r) {
        return new RoundRectangle2D.Double(x, y, w, h, r, r);
    }

    public static void fill(Graphics2D g, double x, double y, double w, double h, double r, Color fill) {
        Graphics2D g2 = quality(g);
        g2.setColor(fill);
        g2.fill(round(x, y, w, h, r));
        g2.dispose();
    }

    public static void stroke(Graphics2D g, double x, double y, double w, double h, double r,
                              Color color, float width) {
        Graphics2D g2 = quality(g);
        g2.setColor(color);
        g2.setStroke(new BasicStroke(width));
        g2.draw(round(x + width / 2.0, y + width / 2.0, w - width, h - width, r));
        g2.dispose();
    }

    public static void fillGradient(Graphics2D g, double x, double y, double w, double h, double r,
                                    Color from, Color to, boolean vertical) {
        Graphics2D g2 = quality(g);
        g2.setPaint(new GradientPaint(
                (float) x, (float) y, from,
                (float) (vertical ? x : x + w), (float) (vertical ? y + h : y), to));
        g2.fill(round(x, y, w, h, r));
        g2.dispose();
    }

    /** 窗口底：深/浅两套是纵向渐变 + 一圈蓝色柔光；玻璃主题再多铺几团彩色柔光，让上层卡片透出「景深」。 */
    public static void paintBackdrop(Graphics2D g, int w, int h) {
        if (w <= 0 || h <= 0) return;
        g.setPaint(new GradientPaint(0, 0, BG_TOP, 0, h, BG));
        g.fillRect(0, 0, w, h);
        blob(g, w * 0.22, -h * 0.18, w * 0.85, GLOW);
        if (mode == 2) {
            blob(g, -w * 0.08, h * 0.00, w * 0.56, new Color(88, 148, 255, 96));
            blob(g, w * 1.08, h * -0.06, w * 0.50, new Color(176, 134, 255, 82));
            blob(g, w * 0.44, h * 1.14, w * 0.66, new Color(80, 212, 226, 76));
        }
    }

    /** 弹窗用的底：没有窗口那么大，不放多团柔光，只留一道顶部柔光，避免小窗被染成花布。 */
    public static void paintSheetBackdrop(Graphics2D g, int w, int h) {
        if (w <= 0 || h <= 0) return;
        if (mode == 2) {
            // 玻璃弹窗：底比卡片更沉一点，白色玻璃卡片才浮得起来
            g.setPaint(new GradientPaint(0, 0, new Color(0xEAF1FC), 0, h, new Color(0xD5E2F4)));
            g.fillRect(0, 0, w, h);
            blob(g, w * 0.10, -h * 0.25, w * 0.80, new Color(96, 152, 255, 92));
            blob(g, w * 1.00, h * 0.35, w * 0.62, new Color(176, 136, 255, 62));
            return;
        }
        g.setPaint(new GradientPaint(0, 0, BG_TOP, 0, h, BG));
        g.fillRect(0, 0, w, h);
        blob(g, w * 0.22, -h * 0.05, w * 0.85, GLOW);
    }

    private static void blob(Graphics2D g, double cx, double cy, double r, Color c) {
        if (c.getAlpha() == 0 || r <= 0) return;
        Graphics2D g2 = quality(g);
        g2.setPaint(new RadialGradientPaint(new Point((int) cx, (int) cy), (float) r,
                new float[]{0f, 1f}, new Color[]{c, new Color(c.getRed(), c.getGreen(), c.getBlue(), 0)}));
        java.awt.geom.Rectangle2D clip = g2.getClipBounds();
        if (clip != null) g2.fill(clip);
        else g2.fillRect(-100000, -100000, 300000, 300000);
        g2.dispose();
    }

    public static void text(Graphics2D g, String s, Font f, Color c, double x, double y) {
        Graphics2D g2 = quality(g);
        g2.setFont(f);
        g2.setColor(c);
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(s, (float) x, (float) (y + fm.getAscent()));
        g2.dispose();
    }

    /** 把字符串裁到指定宽度，超出加省略号。 */
    public static String ellipsize(String s, FontMetrics fm, int max) {
        if (s == null) return "";
        if (fm.stringWidth(s) <= max) return s;
        int lo = 0, hi = s.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (fm.stringWidth(s.substring(0, mid) + "…") <= max) lo = mid;
            else hi = mid - 1;
        }
        return s.substring(0, Math.max(0, lo)) + "…";
    }

    // ---------------- 外观主题 ----------------

    private static boolean installed;

    /** 换主题后允许重新安装一次 defaults。 */
    public static void resetTheme() {
        installed = false;
    }

    /** 安装外观：Metal 主题 + 全量 defaults，保证 Swing 自带的弹窗/文件框也跟着主题走。 */
    public static void installTheme() {
        if (installed) return;
        installed = true;
        try {
            MetalLookAndFeel.setCurrentTheme(mode == 0 ? new DarkTheme() : new LightTheme());
            UIManager.setLookAndFeel(new MetalLookAndFeel());
        } catch (Throwable ignored) {
        }

        Font ui = sans(13);
        Font small = sans(12);
        String[] fontKeys = {
                "Label.font", "Button.font", "ToggleButton.font", "CheckBox.font", "RadioButton.font",
                "ComboBox.font", "List.font", "Menu.font", "MenuBar.font", "MenuItem.font",
                "CheckBoxMenuItem.font", "RadioButtonMenuItem.font", "PopupMenu.font",
                "TextArea.font", "TextField.font", "PasswordField.font", "TextPane.font",
                "EditorPane.font", "OptionPane.font", "Panel.font", "ToolTip.font",
                "Spinner.font", "Table.font", "TableHeader.font", "Tree.font",
                "FileChooser.font", "FormattedTextField.font", "ScrollPane.font",
                "InternalFrame.font", "TitledBorder.font"
        };
        for (String k : fontKeys) UIManager.put(k, ui);

        // 面板 / 弹窗
        UIManager.put("Panel.background", BG);
        UIManager.put("OptionPane.background", BG);
        UIManager.put("OptionPane.messageForeground", TEXT);
        UIManager.put("OptionPane.buttonFont", small);
        UIManager.put("OptionPane.messageFont", ui);
        UIManager.put("OptionPane.border", BorderFactory.createEmptyBorder(18, 20, 14, 20));
        UIManager.put("OptionPane.messageAreaBorder", BorderFactory.createEmptyBorder(0, 0, 12, 0));
        UIManager.put("RootPane.background", BG);
        UIManager.put("ScrollPane.background", CARD);
        UIManager.put("Viewport.background", CARD);

        // 文本
        UIManager.put("Label.foreground", TEXT);
        UIManager.put("TextArea.background", CARD);
        UIManager.put("TextArea.foreground", TEXT);
        UIManager.put("TextArea.caretForeground", TEXT);
        UIManager.put("TextArea.selectionBackground", ACCENT_SOFT);
        UIManager.put("TextArea.selectionForeground", TEXT);
        UIManager.put("TextField.background", CARD2);
        UIManager.put("TextField.foreground", TEXT);
        UIManager.put("TextField.caretForeground", ACCENT);
        UIManager.put("TextField.selectionBackground", ACCENT_SOFT);
        UIManager.put("TextField.selectionForeground", TEXT);
        UIManager.put("PasswordField.background", CARD2);
        UIManager.put("PasswordField.foreground", TEXT);
        UIManager.put("PasswordField.caretForeground", ACCENT);
        UIManager.put("PasswordField.selectionBackground", ACCENT_SOFT);

        // 列表
        UIManager.put("List.background", CARD);
        UIManager.put("List.foreground", TEXT);
        UIManager.put("List.selectionBackground", ACCENT_SOFT);
        UIManager.put("List.selectionForeground", TEXT);
        UIManager.put("List.focusCellHighlightBorder", BorderFactory.createEmptyBorder());

        // 菜单
        UIManager.put("Menu.background", CARD2);
        UIManager.put("Menu.foreground", TEXT);
        UIManager.put("Menu.selectionBackground", ACCENT_SOFT);
        UIManager.put("Menu.selectionForeground", TEXT);
        UIManager.put("MenuItem.background", CARD2);
        UIManager.put("MenuItem.foreground", TEXT);
        UIManager.put("MenuItem.selectionBackground", ACCENT_SOFT);
        UIManager.put("MenuItem.selectionForeground", TEXT);
        UIManager.put("MenuItem.acceleratorForeground", FAINT);
        UIManager.put("PopupMenu.background", CARD2);
        UIManager.put("PopupMenu.border", BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(LINE, 1),
                BorderFactory.createEmptyBorder(5, 5, 5, 5)));
        UIManager.put("PopupMenu.foreground", TEXT);

        // 提示
        UIManager.put("ToolTip.background", CARD3);
        UIManager.put("ToolTip.foreground", TEXT);
        UIManager.put("ToolTip.font", small);
        UIManager.put("ToolTip.border", BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(LINE, 1), BorderFactory.createEmptyBorder(6, 9, 6, 9)));

        // 滚动条
        UIManager.put("ScrollBar.width", 10);
        UIManager.put("ScrollBar.background", BG);
        UIManager.put("ScrollBar.thumb", CARD3);
        UIManager.put("ScrollBar.track", BG);
        UIManager.put("ScrollBar.thumbDarkShadow", CARD3);
        UIManager.put("ScrollBar.thumbHighlight", CARD3);
        UIManager.put("ScrollBar.thumbShadow", CARD3);
        UIManager.put("ScrollBar.trackHighlight", BG);

        // 弹窗按钮
        UIManager.put("Button.background", CARD2);
        UIManager.put("Button.foreground", TEXT);
        UIManager.put("Button.select", ACCENT_SOFT);
        UIManager.put("Button.focus", new ColorUIResource(new Color(0, 0, 0, 0)));

        // 文件框
        UIManager.put("FileChooser.background", BG);
        UIManager.put("FileChooser.foreground", TEXT);
        UIManager.put("FileChooser.listFont", ui);
        UIManager.put("FileChooser.listViewBackground", CARD);
        UIManager.put("FileChooser.listViewForeground", TEXT);
        UIManager.put("FileChooser.listViewBorder", BorderFactory.createEmptyBorder());
        UIManager.put("FileChooser.usesSingleFilePane", Boolean.TRUE);

        // 分割线
        UIManager.put("Separator.foreground", LINE);
        UIManager.put("Separator.background", BG);
    }

    /** 深色 Metal 主题：让 OptionPane / FileChooser 等系统控件也统一成暗色。 */
    private static final class DarkTheme extends MetalTheme {
        private final ColorUIResource prim1 = c(0x28344A);
        private final ColorUIResource prim2 = c(0x35435C);
        private final ColorUIResource prim3 = c(0x4C8DFF);
        private final ColorUIResource sec1 = c(0x111826);
        private final ColorUIResource sec2 = c(0x1A2434);
        private final ColorUIResource sec3 = c(0x243044);

        private static ColorUIResource c(int rgb) {
            return new ColorUIResource(new Color(rgb));
        }

        @Override protected ColorUIResource getPrimary1() { return prim1; }
        @Override protected ColorUIResource getPrimary2() { return prim2; }
        @Override protected ColorUIResource getPrimary3() { return prim3; }
        @Override protected ColorUIResource getSecondary1() { return sec1; }
        @Override protected ColorUIResource getSecondary2() { return sec2; }
        @Override protected ColorUIResource getSecondary3() { return sec3; }
        @Override public ColorUIResource getWhite() { return new ColorUIResource(0xF4F8FF); }
        @Override public ColorUIResource getBlack() { return new ColorUIResource(0x05070A); }
        @Override public ColorUIResource getControl() { return sec2; }
        @Override public ColorUIResource getControlHighlight() { return c(0x2B374A); }
        @Override public ColorUIResource getControlShadow() { return c(0x0E141F); }
        @Override public ColorUIResource getControlDarkShadow() { return c(0x080C13); }
        @Override public ColorUIResource getControlInfo() { return new ColorUIResource(TEXT); }
        @Override public ColorUIResource getControlTextColor() { return new ColorUIResource(TEXT); }
        @Override public ColorUIResource getInactiveControlTextColor() { return new ColorUIResource(FAINT); }
        @Override public ColorUIResource getMenuBackground() { return new ColorUIResource(CARD2); }
        @Override public ColorUIResource getMenuForeground() { return new ColorUIResource(TEXT); }
        @Override public ColorUIResource getMenuSelectedBackground() { return new ColorUIResource(ACCENT_SOFT); }
        @Override public ColorUIResource getMenuSelectedForeground() { return new ColorUIResource(TEXT); }
        @Override public ColorUIResource getMenuDisabledForeground() { return new ColorUIResource(FAINT); }
        @Override public ColorUIResource getAcceleratorForeground() { return new ColorUIResource(FAINT); }
        @Override public ColorUIResource getAcceleratorSelectedForeground() { return new ColorUIResource(TEXT); }
        @Override public ColorUIResource getFocusColor() { return new ColorUIResource(ACCENT); }
        @Override public ColorUIResource getTextHighlightColor() { return new ColorUIResource(ACCENT_SOFT); }
        @Override public ColorUIResource getHighlightedTextColor() { return new ColorUIResource(TEXT); }
        @Override public ColorUIResource getSystemTextColor() { return new ColorUIResource(TEXT); }
        @Override public ColorUIResource getInactiveSystemTextColor() { return new ColorUIResource(FAINT); }
        @Override public ColorUIResource getUserTextColor() { return new ColorUIResource(TEXT); }
        @Override public ColorUIResource getSeparatorBackground() { return new ColorUIResource(LINE); }
        @Override public ColorUIResource getSeparatorForeground() { return new ColorUIResource(LINE); }
        @Override public FontUIResource getControlTextFont() { return new FontUIResource(sans(13)); }
        @Override public FontUIResource getSystemTextFont() { return new FontUIResource(sans(13)); }
        @Override public FontUIResource getUserTextFont() { return new FontUIResource(sans(13)); }
        @Override public FontUIResource getMenuTextFont() { return new FontUIResource(sans(13)); }
        @Override public FontUIResource getWindowTitleFont() { return new FontUIResource(sansBold(13)); }
        @Override public FontUIResource getSubTextFont() { return new FontUIResource(sans(11)); }
        @Override public String getName() { return "USBT Dark"; }
    }

    /** 浅色 Metal 主题：弹窗、文件框、下拉一律白底深字。 */
    private static final class LightTheme extends MetalTheme {
        private final ColorUIResource prim1 = c(0xC9DAF7);
        private final ColorUIResource prim2 = c(0xDCE8FF);
        private final ColorUIResource prim3 = c(0x2F6BE0);
        private final ColorUIResource sec1 = c(0xE6EBF3);
        private final ColorUIResource sec2 = c(0xF6F8FC);
        private final ColorUIResource sec3 = c(0xFFFFFF);

        private static ColorUIResource c(int rgb) {
            return new ColorUIResource(new Color(rgb));
        }

        @Override protected ColorUIResource getPrimary1() { return prim1; }
        @Override protected ColorUIResource getPrimary2() { return prim2; }
        @Override protected ColorUIResource getPrimary3() { return prim3; }
        @Override protected ColorUIResource getSecondary1() { return sec1; }
        @Override protected ColorUIResource getSecondary2() { return sec2; }
        @Override protected ColorUIResource getSecondary3() { return sec3; }
        @Override public ColorUIResource getWhite() { return new ColorUIResource(0xFFFFFF); }
        @Override public ColorUIResource getBlack() { return new ColorUIResource(0x0E1725); }
        @Override public ColorUIResource getControl() { return sec2; }
        @Override public ColorUIResource getControlHighlight() { return c(0xFFFFFF); }
        @Override public ColorUIResource getControlShadow() { return c(0xD6DEEA); }
        @Override public ColorUIResource getControlDarkShadow() { return c(0xC0CAD8); }
        @Override public ColorUIResource getControlInfo() { return new ColorUIResource(TEXT); }
        @Override public ColorUIResource getControlTextColor() { return new ColorUIResource(TEXT); }
        @Override public ColorUIResource getInactiveControlTextColor() { return new ColorUIResource(FAINT); }
        @Override public ColorUIResource getMenuBackground() { return new ColorUIResource(CARD2); }
        @Override public ColorUIResource getMenuForeground() { return new ColorUIResource(TEXT); }
        @Override public ColorUIResource getMenuSelectedBackground() { return new ColorUIResource(ACCENT_SOFT); }
        @Override public ColorUIResource getMenuSelectedForeground() { return new ColorUIResource(TEXT); }
        @Override public ColorUIResource getMenuDisabledForeground() { return new ColorUIResource(FAINT); }
        @Override public ColorUIResource getAcceleratorForeground() { return new ColorUIResource(FAINT); }
        @Override public ColorUIResource getAcceleratorSelectedForeground() { return new ColorUIResource(TEXT); }
        @Override public ColorUIResource getFocusColor() { return new ColorUIResource(ACCENT); }
        @Override public ColorUIResource getTextHighlightColor() { return new ColorUIResource(ACCENT_SOFT); }
        @Override public ColorUIResource getHighlightedTextColor() { return new ColorUIResource(TEXT); }
        @Override public ColorUIResource getSystemTextColor() { return new ColorUIResource(TEXT); }
        @Override public ColorUIResource getInactiveSystemTextColor() { return new ColorUIResource(FAINT); }
        @Override public ColorUIResource getUserTextColor() { return new ColorUIResource(TEXT); }
        @Override public ColorUIResource getSeparatorBackground() { return new ColorUIResource(LINE); }
        @Override public ColorUIResource getSeparatorForeground() { return new ColorUIResource(LINE); }
        @Override public FontUIResource getControlTextFont() { return new FontUIResource(sans(13)); }
        @Override public FontUIResource getSystemTextFont() { return new FontUIResource(sans(13)); }
        @Override public FontUIResource getUserTextFont() { return new FontUIResource(sans(13)); }
        @Override public FontUIResource getMenuTextFont() { return new FontUIResource(sans(13)); }
        @Override public FontUIResource getWindowTitleFont() { return new FontUIResource(sansBold(13)); }
        @Override public FontUIResource getSubTextFont() { return new FontUIResource(sans(11)); }
        @Override public String getName() { return "USBT Light"; }
    }

    // ---------------- 列表 ----------------

    /** 统一列表观感：深底、无边框、40px 行高、圆角选中。 */
    public static void styleList(JList<?> list) {
        list.setBackground(CARD);
        list.setForeground(TEXT);
        list.setSelectionBackground(ACCENT_SOFT);
        list.setSelectionForeground(TEXT);
        list.setOpaque(true);
        list.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        list.setFixedCellHeight(40);
        list.setFocusable(false);
    }

    // ---------------- 滚动条 ----------------

    /** 细描边滚动条：无箭头、圆角滑块。 */
    public static void slimScroll(JScrollPane sp, final Color track) {
        JScrollBar bar = sp.getVerticalScrollBar();
        bar.setPreferredSize(new Dimension(10, 0));
        bar.setUnitIncrement(18);
        bar.setOpaque(false);
        bar.setUI(new BasicScrollBarUI() {
            @Override
            protected void configureScrollBarColors() {
                this.thumbColor = SCROLL_THUMB;
                this.trackColor = track;
            }

            @Override
            protected JButton createDecreaseButton(int orientation) { return zeroButton(); }

            @Override
            protected JButton createIncreaseButton(int orientation) { return zeroButton(); }

            private JButton zeroButton() {
                JButton b = new JButton();
                b.setPreferredSize(new Dimension(0, 0));
                b.setMinimumSize(new Dimension(0, 0));
                b.setMaximumSize(new Dimension(0, 0));
                b.setBorder(BorderFactory.createEmptyBorder());
                b.setOpaque(false);
                return b;
            }

            @Override
            protected void paintTrack(Graphics g, JComponent c, Rectangle r) {
                Graphics2D g2 = quality(g);
                g2.setColor(track);
                g2.fillRect(r.x, r.y, r.width, r.height);
                g2.dispose();
            }

            @Override
            protected void paintThumb(Graphics g, JComponent c, Rectangle r) {
                if (r.height <= 0) return;
                Graphics2D g2 = quality(g);
                boolean hot = isThumbRollover();
                g2.setColor(hot ? SCROLL_THUMB_HOT : SCROLL_THUMB);
                double w = Math.max(4, r.width - 4);
                g2.fill(round(r.x + (r.width - w) / 2, r.y + 1, w, r.height - 2, w));
                g2.dispose();
            }
        });
    }
}
