package com.doubao.usbt.ui;

import com.doubao.usbt.Ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/** 弹窗基类：统一标题区、内容区与底部按钮区，保持与主窗口同一套视觉。 */
public abstract class Sheet extends JDialog {

    protected final JPanel root;

    public Sheet(Window owner, String title, String subtitle, int width, int height) {
        this(owner, title, subtitle, width, height, false);
    }

    public Sheet(Window owner, String title, String subtitle, int width, int height, boolean modal) {
        super(owner, title, modal ? ModalityType.APPLICATION_MODAL : ModalityType.MODELESS);
        setSize(width, height);
        setLocationRelativeTo(owner);
        setBackground(Ui.BG);

        // 玻璃主题下弹窗也要透光：底用同一套 backdrop（渐变 + 柔光），卡片再叠在上面
        root = new JPanel(new BorderLayout(0, 14)) {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = Ui.quality(g0);
                Ui.paintSheetBackdrop(g, getWidth(), getHeight());
                g.dispose();
            }
        };
        root.setOpaque(false);
        root.setBorder(new EmptyBorder(20, 22, 16, 22));
        root.add(buildHeader(title, subtitle), BorderLayout.NORTH);
        setContentPane(root);
    }

    private JComponent buildHeader(String title, String subtitle) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        JLabel t = new JLabel(title);
        t.setFont(Ui.sansBold(17));
        t.setForeground(Ui.TEXT);
        t.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel s = new JLabel(subtitle);
        s.setFont(Ui.sans(12));
        s.setForeground(Ui.FAINT);
        s.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(t);
        p.add(Box.createVerticalStrut(4));
        p.add(s);
        return p;
    }

    protected void setBody(JComponent c) {
        root.add(c, BorderLayout.CENTER);
    }

    private JPanel footerBar;
    private JPanel footerRight;
    private JPanel footerLeft;

    /** 底部按钮区（右侧，返回可直接 add 按钮的面板）。 */
    protected JPanel footer() {
        footerBar = new JPanel(new BorderLayout());
        footerBar.setOpaque(false);
        footerBar.setBorder(new EmptyBorder(4, 0, 0, 0));
        footerLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        footerLeft.setOpaque(false);
        footerRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        footerRight.setOpaque(false);
        footerBar.add(footerLeft, BorderLayout.WEST);
        footerBar.add(footerRight, BorderLayout.EAST);
        root.add(footerBar, BorderLayout.SOUTH);
        return footerRight;
    }

    /** 底部按钮区左侧（说明文字、统计等）。 */
    protected JPanel footerLeft() {
        if (footerBar == null) footer();
        return footerLeft;
    }

    /** 分区标题（小号、偏灰，用于给一组行分组）。 */
    protected static JComponent sectionLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(Ui.sansBold(11));
        l.setForeground(Ui.FAINT);
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.add(l, BorderLayout.WEST);
        p.setBorder(new EmptyBorder(0, 2, 8, 0));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, l.getPreferredSize().height + 8));
        return p;
    }

    /** 行分隔线。 */
    protected static JComponent divider() {
        JPanel line = new JPanel();
        line.setOpaque(false);
        line.setPreferredSize(new Dimension(1, 1));
        line.setBorder(null);
        return new JComponent() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = Ui.quality(g);
                g2.setColor(Ui.CARD3);
                g2.fillRect(0, 0, getWidth(), 1);
                g2.dispose();
            }
        };
    }
}
