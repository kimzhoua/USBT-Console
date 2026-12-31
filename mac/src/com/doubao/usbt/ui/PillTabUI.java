package com.doubao.usbt.ui;

import com.doubao.usbt.Ui;

import javax.swing.*;
import javax.swing.plaf.basic.BasicTabbedPaneUI;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;

/**
 * 胶囊式会话标签：上下是直线、左右两端做弧形，底色为半透明蓝。
 * 同时把系统自带的分隔线、标签外框、内容区边框全部去掉，跟自绘卡片融在一起。
 */
public class PillTabUI extends BasicTabbedPaneUI {

    /** 选中态：底色更浓 + 一圈更实的蓝边 */
    private static final int ALPHA_SELECTED = 58;
    private static final int ALPHA_NORMAL = 24;
    private static final int ALPHA_STROKE = 130;

    /** 玻璃主题底色是近白卡片，同样的透明度会糊掉，整体加一档。 */
    private static int selectedAlpha() { return Ui.isGlass() ? 72 : ALPHA_SELECTED; }
    private static int normalAlpha() { return Ui.isGlass() ? 40 : ALPHA_NORMAL; }
    private static int strokeAlpha() { return Ui.isGlass() ? 190 : ALPHA_STROKE; }

    @Override
    protected void installDefaults() {
        super.installDefaults();
        tabInsets = new Insets(2, 12, 2, 10);
        selectedTabPadInsets = new Insets(0, 0, 0, 0);
        tabAreaInsets = new Insets(6, 10, 7, 10);
        contentBorderInsets = new Insets(0, 0, 0, 0);
    }

    @Override
    protected int calculateTabHeight(int tabPlacement, int tabIndex, int fontHeight) {
        return Math.max(26, fontHeight + 10);
    }

    /** 只画标签底色，不画系统那套描边。 */
    @Override
    protected void paintTabBackground(Graphics g0, int tabPlacement, int tabIndex,
                                      int x, int y, int w, int h, boolean isSelected) {
        Graphics2D g = Ui.quality(g0);
        Color base = Ui.ACCENT;

        // 圆角半径取高度的一半：左右两端成弧形，上下留出直线
        RoundRectangle2D body = new RoundRectangle2D.Float(x + 1f, y + 1f, w - 2f, h - 2f, h - 2f, h - 2f);
        g.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(),
                isSelected ? selectedAlpha() : normalAlpha()));
        g.fill(body);

        if (isSelected) {
            g.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), strokeAlpha()));
            g.setStroke(new BasicStroke(1f));
            g.draw(new RoundRectangle2D.Float(x + 1.5f, y + 1.5f, w - 3f, h - 3f, h - 3f, h - 3f));
        }
        g.dispose();
    }

    @Override
    protected void paintTabBorder(Graphics g, int tabPlacement, int tabIndex,
                                  int x, int y, int w, int h, boolean isSelected) {
        // 边框交给 paintTabBackground 统一画
    }

    /** 去掉内容区外面那圈框：内容自己就是一张卡片。 */
    @Override
    protected void paintContentBorder(Graphics g, int tabPlacement, int selectedIndex) {
    }

    @Override
    protected void paintContentBorderTopEdge(Graphics g, int tabPlacement, int selectedIndex,
                                             int x, int y, int w, int h) {
    }

    @Override
    protected void paintContentBorderLeftEdge(Graphics g, int tabPlacement, int selectedIndex,
                                              int x, int y, int w, int h) {
    }

    @Override
    protected void paintContentBorderRightEdge(Graphics g, int tabPlacement, int selectedIndex,
                                               int x, int y, int w, int h) {
    }

    @Override
    protected void paintFocusIndicator(Graphics g, int tabPlacement, Rectangle[] rects,
                                       int tabIndex, Rectangle iconRect, Rectangle textRect,
                                       boolean isSelected) {
        // 不需要系统焦点虚线框
    }

    /** 只画标签条本身，不铺任何底色。 */
    @Override
    public void paint(Graphics g, JComponent c) {
        JTabbedPane pane = (JTabbedPane) c;
        paintTabArea(g, pane.getTabPlacement(), pane.getSelectedIndex());
    }
}
