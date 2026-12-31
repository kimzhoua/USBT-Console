package com.doubao.usbt;

import com.doubao.usbt.ui.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;

/**
 * 单个在线会话的终端视图：拥有只读文本框、滚动条与空状态提示。
 * 多会话阶段一个标签页对应一个 TerminalView；渲染 / 输入逻辑暂由 Main 驱动，
 * 通过 {@link #term} 访问文本框。
 */
public final class TerminalView extends JPanel {

    public final JTextArea term;
    public final JScrollPane scroll;
    public final JPanel hint;

    /** 只有我们主动摆光标时才允许 caret 顺手滚动（对应 Main 里的同名标记）。 */
    public boolean allowCaretScroll;

    /** 该会话累计收发字节数（按会话独立）。 */
    public long rxBytes;
    public long txBytes;

    /** 串口字节流解码器：多字节字符被拆包时不会解成乱码 */
    public com.doubao.usbt.core.StreamText rxText;
    /** 收字节先攒着，批量上屏，免得每包都全量重排文本 */
    public final StringBuilder pendingOut = new StringBuilder();
    public javax.swing.Timer flushTimer;
    /** 时间戳模式下：当前是否处在行首 */
    public boolean lineStart = true;
    /** 是否跟随最底部：往上翻看历史就停住不动 */
    public boolean followTail = true;
    /** 自己把滚动条拉到底时先挂个标记，别让监听器当成用户在往上翻 */
    public boolean scrollingProgrammatically;

    /** 自动记录在 Logs 里对应的会话键（LiveSession）；null 表示不挂自动记录。 */
    public Object autoKey;

    // ---------- 本机回显 / ANSI 解析 / 光标 / 分页（按会话独立） ----------
    public final StringBuilder echoPending = new StringBuilder();
    public long echoPendingAt;
    public int bsEcho;
    public boolean moreSkipSpaces;
    public int caretBack;
    public boolean dragging;
    public long moreWait;
    public javax.swing.Timer moreTimer;
    public int arrowPending;
    public long arrowAt;
    public int ansiState;
    public final StringBuilder csi = new StringBuilder();
    public String lastFind = "";

    // ---------- 手动记录（按会话独立） ----------
    public boolean recArmed;
    public boolean recActive;
    public String recPendingName = "";
    public boolean recWantTs;
    public final StringBuilder recBuf = new StringBuilder();

    public TerminalView(int fontSize) {
        super(new BorderLayout());
        setOpaque(false);
        rxText = new com.doubao.usbt.core.StreamText(java.nio.charset.StandardCharsets.UTF_8);

        term = new JTextArea();
        term.setFont(Ui.mono(fontSize));
        term.setForeground(Ui.TERM_FG);
        term.setCaretColor(Ui.TERM_FG);
        term.setSelectionColor(Ui.SELECTION);
        term.setSelectedTextColor(Ui.TEXT);
        term.setOpaque(false);
        term.setEditable(false);
        term.setLineWrap(true);
        term.setWrapStyleWord(false);
        term.setBorder(new EmptyBorder(4, 12, 12, 10));
        // 关掉遍历键，Tab 才能老老实实变成 0x09 发给设备
        term.setFocusTraversalKeysEnabled(false);

        // 只跟「是否在底部」联动、插入不动光标的 caret，滚动全部由 Main 控制
        javax.swing.text.DefaultCaret dc = new javax.swing.text.DefaultCaret() {
            @Override
            protected void adjustVisibility(Rectangle nloc) {
                if (allowCaretScroll) super.adjustVisibility(nloc);
            }
            @Override
            public void focusGained(java.awt.event.FocusEvent e) {
                setVisible(true);
                setSelectionVisible(true);
            }
            @Override
            public void focusLost(java.awt.event.FocusEvent e) {
                setVisible(false);
            }
        };
        dc.setUpdatePolicy(javax.swing.text.DefaultCaret.NEVER_UPDATE);
        dc.setBlinkRate(500);
        term.setCaret(dc);
        if (term.isFocusOwner()) dc.setVisible(true);

        scroll = new JScrollPane(term);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setBorder(new EmptyBorder(0, 2, 8, 2));
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        Ui.slimScroll(scroll, new Color(0, 0, 0, 0));

        hint = buildHint();

        JPanel stack = new JPanel(new GridBagLayout());
        stack.setOpaque(false);
        GridBagConstraints fill = new GridBagConstraints();
        fill.gridx = 0; fill.gridy = 0; fill.gridwidth = 1; fill.gridheight = 1;
        fill.weightx = 1; fill.weighty = 1; fill.fill = GridBagConstraints.BOTH;
        stack.add(scroll, fill);
        GridBagConstraints center = new GridBagConstraints();
        center.gridx = 0; center.gridy = 0;
        center.anchor = GridBagConstraints.CENTER;
        center.insets = new Insets(0, 0, 18, 0);
        stack.add(hint, center);
        add(stack, BorderLayout.CENTER);
    }

    private JPanel buildHint() {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(new EmptyBorder(0, 0, 40, 0));

        JComponent glyph = new JComponent() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = Ui.quality(g);
                int w = getWidth(), h = getHeight();
                double s = 44;
                double x = (w - s) / 2.0, y = (h - s) / 2.0;
                g2.setColor(Ui.CARD2);
                g2.fill(new RoundRectangle2D.Double(x, y, s, s, 16, 16));
                Ui.stroke(g2, x, y, s, s, 16, Ui.CARD3, 1f);
                Icons.drawCenter(g2, Icons.Kind.TERM, w / 2, h / 2, 22, Ui.FAINT);
                g2.dispose();
            }
        };
        glyph.setOpaque(false);
        glyph.setPreferredSize(new Dimension(56, 56));
        glyph.setMinimumSize(new Dimension(56, 56));
        glyph.setMaximumSize(new Dimension(56, 56));
        glyph.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel t = new JLabel("还没有连接设备");
        t.setFont(Ui.sansBold(14));
        t.setForeground(Ui.SUB);
        t.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel s = new JLabel("在上方选择串口后点「连接」，或通过「BLE 设备」接入");
        s.setFont(Ui.sans(12));
        s.setForeground(Ui.FAINT);
        s.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel k = new JLabel("提示：点一下终端即可直接打字，Ctrl + 字母 发控制字符");
        k.setFont(Ui.sans(11));
        k.setForeground(Ui.FAINT);
        k.setAlignmentX(Component.CENTER_ALIGNMENT);

        p.add(glyph);
        p.add(Box.createVerticalStrut(12));
        p.add(t);
        p.add(Box.createVerticalStrut(6));
        p.add(s);
        p.add(Box.createVerticalStrut(14));
        p.add(k);
        return p;
    }
}
