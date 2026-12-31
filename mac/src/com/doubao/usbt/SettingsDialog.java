package com.doubao.usbt;

import com.doubao.usbt.ui.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/** 设置：编码、结尾符、校验、字号与本机行为。 */
public class SettingsDialog extends Sheet {

    private final Main main;
    private Drop<String> encDrop;
    private Drop<String> eolDrop;
    private Drop<String> crcDrop;
    private int font;
    private JLabel fontValue;
    private Switch ownSw, moreSw, logSw, promptSw, keysSw, tsSw, connBarSw;
    private Drop<String> viewDrop;

    public SettingsDialog(Main main) {
        super(main, "设置", "终端解析方式与本机行为，保存后立即生效", 580, 640);
        this.main = main;
        setResizable(false);
        setMaximumSize(new Dimension(580, 640));
        this.font = main.fontSize();
        setBody(body());
        JPanel f = footer();
        Btn cancel = new Btn("取消", Btn.Variant.GHOST).height(34).padX(18);
        cancel.addActionListener(e -> dispose());
        Btn save = new Btn("保存", Btn.Variant.PRIMARY).height(34).padX(22).bold();
        save.addActionListener(e -> save());
        f.add(cancel);
        f.add(save);
    }

    private JComponent body() {
        JPanel body = new JPanel(new GridBagLayout());
        body.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.anchor = GridBagConstraints.WEST;

        gc.gridy = 0; gc.insets = new Insets(0, 0, 8, 0);
        body.add(sectionLabel("收发"), gc);
        Card io = new Card();
        io.setLayout(new BoxLayout(io, BoxLayout.Y_AXIS));
        io.add(row("编码", "串口字节按此编码解析与发送", encDrop = new Drop<String>("UTF-8")));
        io.add(line());
        io.add(row("结尾符", "回车发送时追加的换行符", eolDrop = new Drop<String>("LF")));
        io.add(line());
        io.add(row("校验", "发送命令时附加的 CRC 校验", crcDrop = new Drop<String>("无校验")));
        io.add(line());
        io.add(row("字号", "终端等宽字体大小", stepper()));
        io.add(line());
        viewDrop = new Drop<String>("文本");
        viewDrop.setPreferredSize(new Dimension(150, 34));
        io.add(row("显示", "收到的数据按文本还是十六进制显示", viewDrop));
        gc.gridy = 1; gc.insets = new Insets(0, 0, 20, 0);
        body.add(io, gc);

        encDrop.setItems(java.util.Arrays.asList("UTF-8", "GBK"));
        encDrop.setSelectedIndex(Math.min(1, Math.max(0, main.enc())));
        encDrop.setPreferredSize(new Dimension(150, 34));

        eolDrop.setItems(java.util.Arrays.asList("无", "CR", "LF", "CRLF"));
        eolDrop.setSelectedIndex(Math.min(3, Math.max(0, main.termMode())));
        eolDrop.setPreferredSize(new Dimension(150, 34));

        crcDrop.setItems(java.util.Arrays.asList("不加校验", "CRC16 Modbus（小端）", "CRC16 CCITT（大端）"));
        crcDrop.setSelectedIndex(Math.min(2, Math.max(0, main.crcMode())));
        crcDrop.setPreferredSize(new Dimension(200, 34));

        viewDrop.setItems(java.util.Arrays.asList("文本", "十六进制"));
        viewDrop.setSelectedIndex(main.hexView() ? 1 : 0);

        gc.gridy = 2; gc.insets = new Insets(0, 0, 8, 0);
        body.add(sectionLabel("行为"), gc);
        Card behave = new Card();
        behave.setLayout(new BoxLayout(behave, BoxLayout.Y_AXIS));
        ownSw = new Switch(main.own());
        connBarSw = new Switch(main.showConnBar());
        logSw = new Switch(main.autoLog());
        promptSw = new Switch(main.promptNoConn());
        keysSw = new Switch(!main.keysHidden());
        tsSw = new Switch(main.timestamps());
        moreSw = new Switch(main.cleanMore());
        behave.add(row("显示连接工具栏", "顶部端口、速率、连接、BLE 设备那一排，关掉后终端区域更大", connBarSw));
        behave.add(line());
        behave.add(row("接管本行（本地回显）", "发送的命令在终端里显示一行，便于对照设备回显", ownSw));
        behave.add(line());
        behave.add(row("按空格收掉分页提示", "H3C 的 ---- More ---- 在按空格翻页时从屏幕上抹掉；关掉则原样留着", moreSw));
        behave.add(line());
        behave.add(row("连接后自动记录会话", "断开时归档到「日志」的自动记录", logSw));
        behave.add(line());
        behave.add(row("未连接时弹出提示", "在未连接状态下点按键或发送时提醒", promptSw));
        behave.add(line());
        behave.add(row("显示底部工具栏", "Tab / Esc / 方向键那排软按键，关掉后终端更高", keysSw));
        behave.add(line());
        behave.add(row("每行加时间戳", "抓设备日志时按行标 [时:分:秒]，便于对时序", tsSw));
        gc.gridy = 3; gc.insets = new Insets(0, 0, 0, 0);
        body.add(behave, gc);
        gc.gridy = 4; gc.weighty = 1; gc.fill = GridBagConstraints.BOTH;
        JPanel filler = new JPanel();
        filler.setOpaque(false);
        body.add(filler, gc);

        // 行数变多后小屏幕上放不下，给内容区加滚动条
        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.add(body, BorderLayout.NORTH);
        JScrollPane sp = new JScrollPane(holder);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        sp.getVerticalScrollBar().setUnitIncrement(18);
        Ui.slimScroll(sp, new Color(0, 0, 0, 0));
        sp.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        return sp;
    }

    private JComponent stepper() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        p.setOpaque(false);
        Btn minus = new Btn("－", Btn.Variant.GHOST).height(30).padX(10).mono();
        Btn plus = new Btn("＋", Btn.Variant.GHOST).height(30).padX(10).mono();
        fontValue = new JLabel(String.valueOf(font));
        fontValue.setFont(Ui.monoBold(14));
        fontValue.setForeground(Ui.TEXT);
        fontValue.setPreferredSize(new Dimension(28, 30));
        fontValue.setHorizontalAlignment(SwingConstants.CENTER);

        minus.addActionListener(e -> {
            font = Math.max(10, font - 1);
            fontValue.setText(String.valueOf(font));
        });
        plus.addActionListener(e -> {
            font = Math.min(22, font + 1);
            fontValue.setText(String.valueOf(font));
        });
        p.add(minus);
        p.add(fontValue);
        p.add(plus);
        return p;
    }

    private JComponent row(String title, String desc, JComponent control) {
        JPanel p = new JPanel(new BorderLayout(14, 0));
        p.setOpaque(false);
        p.setBorder(new EmptyBorder(11, 14, 11, 12));

        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));
        JLabel t = new JLabel(title);
        t.setFont(Ui.sans(13));
        t.setForeground(Ui.TEXT);
        t.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel d = new JLabel(desc);
        d.setFont(Ui.sans(11));
        d.setForeground(Ui.FAINT);
        d.setAlignmentX(Component.LEFT_ALIGNMENT);
        left.add(t);
        left.add(Box.createVerticalStrut(3));
        left.add(d);

        p.add(left, BorderLayout.CENTER);
        JPanel holder = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        holder.setOpaque(false);
        holder.add(control);
        p.add(holder, BorderLayout.EAST);
        return p;
    }

    private JComponent line() {
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setOpaque(false);
        wrap.setBorder(new EmptyBorder(0, 14, 0, 14));
        JComponent l = new JComponent() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = Ui.quality(g);
                g2.setColor(Ui.CARD3);
                g2.fillRect(0, 0, getWidth(), 1);
                g2.dispose();
            }
        };
        l.setPreferredSize(new Dimension(1, 1));
        l.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        wrap.add(l, BorderLayout.CENTER);
        wrap.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        return wrap;
    }

    private void save() {
        Prefs.setInt("enc", Math.max(0, encDrop.getSelectedIndex()));
        Prefs.setInt("term", Math.max(0, eolDrop.getSelectedIndex()));
        Prefs.setInt("crc", Math.max(0, crcDrop.getSelectedIndex()));
        Prefs.setInt("font", font);
        Prefs.setBool("own", ownSw.isSelected());
        Prefs.setBool("showConnBar", connBarSw.isSelected());
        Prefs.setBool("moreClean", moreSw.isSelected());
        Prefs.setBool("autolog", logSw.isSelected());
        Prefs.setBool("promptNoConn", promptSw.isSelected());
        Prefs.setBool("hideKeys", !keysSw.isSelected());
        Prefs.setBool("ts", tsSw.isSelected());
        Prefs.setInt("hexView", Math.max(0, viewDrop.getSelectedIndex()));
        main.applySettings();
        dispose();
    }
}
