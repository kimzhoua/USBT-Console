package com.doubao.usbt;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/** 设置面板：编码、结尾符、校验、本地回显、自动记录、提示与字号。 */
public class SettingsDialog extends JDialog {

    private final Main main;

    public SettingsDialog(Main main) {
        super(main, "设置", false);
        this.main = main;
        setSize(520, 480);
        setLocationRelativeTo(main);
        Ui.styleDialog(this);
        build();
    }

    private void build() {
        JPanel root = new JPanel(new GridBagLayout());
        root.setBackground(Ui.BG);
        root.setBorder(new EmptyBorder(18, 20, 18, 20));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(8, 8, 8, 8);
        c.fill = GridBagConstraints.HORIZONTAL;
        c.gridx = 0;
        c.weightx = 1;

        c.gridy = 0;
        root.add(Ui.label("编码", 14, Ui.TEXT), c);
        String[] enc = {"UTF-8", "GBK"};
        JComboBox<String> encBox = new JComboBox<>(enc);
        encBox.setSelectedIndex(main.enc());
        encBox.setBackground(Ui.CARD);
        encBox.setForeground(Ui.TEXT);
        c.gridy = 1;
        root.add(encBox, c);

        c.gridy = 2;
        root.add(Ui.label("结尾符", 14, Ui.TEXT), c);
        String[] terms = {"无", "CR", "LF", "CRLF"};
        JComboBox<String> termBox = new JComboBox<>(terms);
        termBox.setSelectedIndex(main.termMode());
        termBox.setBackground(Ui.CARD);
        termBox.setForeground(Ui.TEXT);
        c.gridy = 3;
        root.add(termBox, c);

        c.gridy = 4;
        root.add(Ui.label("校验模式", 14, Ui.TEXT), c);
        String[] crcs = {"不加校验", "CRC16 Modbus（小端）", "CRC16 CCITT（大端）"};
        JComboBox<String> crcBox = new JComboBox<>(crcs);
        crcBox.setSelectedIndex(main.crcMode());
        crcBox.setBackground(Ui.CARD);
        crcBox.setForeground(Ui.TEXT);
        c.gridy = 5;
        root.add(crcBox, c);

        c.gridy = 6;
        root.add(Ui.label("字号", 14, Ui.TEXT), c);
        JSpinner font = new JSpinner(new SpinnerNumberModel(main.fontSize(), 10, 22, 1));
        font.setBackground(Ui.CARD);
        font.setForeground(Ui.TEXT);
        c.gridy = 7;
        root.add(font, c);

        c.gridy = 8;
        root.add(check("接管本行（本地回显）", main.own(), v -> Prefs.setBool("own", v)), c);
        c.gridy = 9;
        root.add(check("连接后自动记录会话", main.autoLog(), v -> Prefs.setBool("autolog", v)), c);
        c.gridy = 10;
        root.add(check("未连接时弹出提示", main.promptNoConn(), v -> Prefs.setBool("promptNoConn", v)), c);

        JButton save = Ui.accentButton("保存");
        save.addActionListener(e -> {
            Prefs.setInt("enc", encBox.getSelectedIndex());
            Prefs.setInt("term", termBox.getSelectedIndex());
            Prefs.setInt("crc", crcBox.getSelectedIndex());
            Prefs.setInt("font", (Integer) font.getValue());
            JOptionPane.showMessageDialog(this, "设置已保存，重开终端后字号生效", "保存", JOptionPane.INFORMATION_MESSAGE);
            dispose();
        });
        c.gridy = 11;
        root.add(save, c);

        setContentPane(root);
    }

    private JCheckBox check(String text, boolean val, java.util.function.Consumer<Boolean> on) {
        JCheckBox box = new JCheckBox(text, val);
        box.setForeground(Ui.TEXT);
        box.setBackground(Ui.BG);
        box.setFocusPainted(false);
        box.addActionListener(e -> on.accept(box.isSelected()));
        return box;
    }
}
