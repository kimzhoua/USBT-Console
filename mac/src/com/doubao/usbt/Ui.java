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

    // ---------------- 配色 ----------------
    public static final Color BG = new Color(0x090C12);
    public static final Color BG_TOP = new Color(0x0D1420);
    public static final Color CARD = new Color(0x121A28);
    public static final Color CARD2 = new Color(0x18222F);
    public static final Color CARD3 = new Color(0x212D3F);
    public static final Color LINE = new Color(0x27344A);
    public static final Color LINE_SOFT = new Color(0x1C2738);
    public static final Color TEXT = new Color(0xE8EEF8);
    public static final Color SUB = new Color(0x96A4B9);
    public static final Color FAINT = new Color(0x66748A);
    public static final Color ACCENT = new Color(0x4C8DFF);
    public static final Color ACCENT_HOVER = new Color(0x6AA1FF);
    public static final Color ACCENT_DEEP = new Color(0x2F6BE0);
    public static final Color ACCENT_SOFT = new Color(0x1B2B45);
    public static final Color OK = new Color(0x2ED39A);
    public static final Color WARN = new Color(0xF0A33B);
    public static final Color DANGER = new Color(0xF05C65);
    public static final Color TERM_BG = new Color(0x05080E);
    public static final Color TERM_FG = new Color(0xDDE7F4);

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
                g2.setColor(new Color(0x1B2434));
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

    /** 安装深色外观：Metal 主题 + 全量 defaults，保证 Swing 自带的弹窗/文件框也是深色。 */
    public static void installTheme() {
        if (installed) return;
        installed = true;
        try {
            MetalLookAndFeel.setCurrentTheme(new DarkTheme());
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
        bar.setUI(new BasicScrollBarUI() {
            @Override
            protected void configureScrollBarColors() {
                this.thumbColor = new Color(0x33405A);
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
                g2.setColor(hot ? new Color(0x4A5C7F) : new Color(0x2C3950));
                double w = Math.max(4, r.width - 4);
                g2.fill(round(r.x + (r.width - w) / 2, r.y + 1, w, r.height - 2, w));
                g2.dispose();
            }
        });
    }
}
