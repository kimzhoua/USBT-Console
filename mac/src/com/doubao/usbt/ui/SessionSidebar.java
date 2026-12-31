package com.doubao.usbt.ui;

import com.doubao.usbt.Main;
import com.doubao.usbt.Session;
import com.doubao.usbt.SessionStore;
import com.doubao.usbt.Ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.dnd.*;
import java.awt.event.MouseEvent;
import java.awt.geom.Line2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 左侧会话列表：按文件夹分组展示串口 / BLE / SSH / Telnet 档案。
 * 双击连接；右键属性 / 复制 / 粘贴 / 移动到文件夹 / 删除；支持拖到文件夹或根目录；文件夹可折叠、新建、重命名、删除。
 */
public class SessionSidebar extends JPanel {

    private final Main main;
    private final SessionStore store;
    private final JPanel content;
    private final DragSource dragSource = DragSource.getDefaultDragSource();
    private final Set<String> collapsedSet = new HashSet<>();
    private Session clipboard;
    private String selectedId;
    private String hoverFolder;

    public SessionSidebar(Main main, SessionStore store) {
        this.main = main;
        this.store = store;
        setOpaque(false);
        setLayout(new BorderLayout(0, 8));
        setBorder(new EmptyBorder(12, 12, 12, 10));
        setPreferredSize(new Dimension(220, 100));

        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        JLabel title = new JLabel("会话");
        title.setFont(Ui.sansBold(14));
        title.setForeground(Ui.TEXT);
        head.add(title, BorderLayout.WEST);
        Btn plus = new Btn("", Icons.Kind.PLUS, Btn.Variant.GHOST).height(30).padX(8);
        plus.setToolTipText("新建连接");
        plus.addActionListener(e -> main.openNewSessionMenu(plus));
        head.add(plus, BorderLayout.EAST);
        add(head, BorderLayout.NORTH);

        content = new JPanel();
        content.setOpaque(false);
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));

        JScrollPane sp = new JScrollPane(content);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        Ui.slimScroll(sp, Ui.CARD);
        add(sp, BorderLayout.CENTER);

        installDnD();
        refresh();
    }

    /** 重新从持久化层加载并重建分组。 */
    public void refresh() {
        List<Session> all = store.list();
        content.removeAll();

        // 根目录分组
        List<Session> root = new ArrayList<>();
        for (Session s : all) if (s.folder == null || s.folder.isEmpty()) root.add(s);
        addGroup("", "全部会话", root);

        for (String folder : store.folders()) {
            List<Session> in = new ArrayList<>();
            for (Session s : all) if (folder.equals(s.folder)) in.add(s);
            addGroup(folder, folder, in);
        }
        if (all.isEmpty()) {
            JLabel empty = new JLabel("还没有会话，点右上角 + 新建");
            empty.setFont(Ui.sans(12));
            empty.setForeground(Ui.FAINT);
            empty.setAlignmentX(Component.LEFT_ALIGNMENT);
            content.add(empty);
        }

        content.revalidate();
        content.repaint();
    }

    private void addGroup(String folder, String label, List<Session> sessions) {
        boolean collapsed = collapsedSet.contains(folder);
        FolderHeader header = new FolderHeader(folder, label, sessions.size(), collapsed);
        content.add(header);
        if (collapsed) return;
        for (Session s : sessions) content.add(new SessionRow(s));
        content.add(Box.createVerticalStrut(4));
    }

    // ---------------- 操作 ----------------

    private void select(String id) {
        selectedId = id;
        content.repaint();
    }

    /** 由标签页切换回写：高亮对应档案行；传 null 清除高亮。 */
    public void selectById(String id) {
        selectedId = id;
        content.repaint();
    }

    private void moveSession(Session s, String folder) {
        if (s == null) return;
        if (folder == null) folder = "";
        s.folder = folder;
        store.upsert(s);
        refresh();
    }

    private void copy(Session s) {
        clipboard = s.copy();
        Toast.show(win(), "已复制「" + s.title() + "」");
    }

    private void pasteInto(String folder) {
        if (clipboard == null) { Toast.show(win(), "剪贴板为空，先复制一条会话"); return; }
        Session n = clipboard.dup();
        n.folder = folder == null ? "" : folder;
        n.name = clipboard.name.isEmpty() ? clipboard.title() + " 副本" : clipboard.name + " 副本";
        store.upsert(n);
        refresh();
    }

    private void chooseFolder(Session s) {
        List<String> folders = store.folders();
        List<String> opts = new ArrayList<>();
        opts.add("根目录");
        opts.addAll(folders);
        String[] arr = opts.toArray(new String[0]);
        int i = ConfirmDialog.choose(win(), "移动到", "选择要移动到的位置", arr, -1);
        if (i < 0) return;
        String folder = i == 0 ? "" : folders.get(i - 1);
        moveSession(s, folder);
    }

    private void newFolder() {
        String name = PromptDialog.show(win(), "新建文件夹", "例如 核心交换机", null);
        if (name == null) return;
        store.addFolder(name);
        refresh();
    }

    private void renameFolder(String oldName) {
        String name = PromptDialog.show(win(), "重命名文件夹", "新名称", oldName);
        if (name == null || name.equals(oldName)) return;
        store.renameFolder(oldName, name);
        refresh();
    }

    private void deleteFolder(String folder) {
        boolean ok = ConfirmDialog.confirm(win(), "删除文件夹",
                "删除「" + folder + "」？里面的会话会移回根目录。", "删除", true);
        if (ok) { store.removeFolder(folder); refresh(); }
    }

    private Window win() {
        return SwingUtilities.getWindowAncestor(this);
    }

    // ---------------- 右键菜单 ----------------

    private void showSessionMenu(MouseEvent e, Session s) {
        StyledMenu m = new StyledMenu();
        m.add(new StyledMenu.Item("连接", Icons.Kind.POWER, "", () -> main.connectProfile(s)));
        m.add(new StyledMenu.Item("属性…", Icons.Kind.SLIDERS, "", () -> main.editSession(s)));
        m.separatorAfter();
        m.add(new StyledMenu.Item("复制", Icons.Kind.COPY, "", () -> copy(s)));
        m.add(new StyledMenu.Item("粘贴", Icons.Kind.PASTE, "", () -> pasteInto(s.folder)));
        m.add(new StyledMenu.Item("移动到…", Icons.Kind.FOLDER, "", () -> chooseFolder(s)));
        m.separatorAfter();
        m.add(new StyledMenu.Item("删除", Icons.Kind.TRASH, "", true, () -> main.deleteSession(s)));
        m.build().show(content, e.getX(), e.getY());
    }

    private void showFolderMenu(MouseEvent e, String folder) {
        StyledMenu m = new StyledMenu();
        m.add(new StyledMenu.Item("新建文件夹…", Icons.Kind.PLUS, "", this::newFolder));
        m.add(new StyledMenu.Item("粘贴到这里", Icons.Kind.PASTE, "", () -> pasteInto(folder)));
        if (!folder.isEmpty()) {
            m.separatorAfter();
            m.add(new StyledMenu.Item("重命名…", Icons.Kind.SLIDERS, "", () -> renameFolder(folder)));
            m.add(new StyledMenu.Item("删除文件夹", Icons.Kind.TRASH, "", true, () -> deleteFolder(folder)));
        }
        m.build().show(content, e.getX(), e.getY());
    }

    // ---------------- 拖拽 ----------------

    private void installDnD() {
        // 空白处（根目录）作为拖放落点兜底
        installDrop(content, "");
    }

    /** 把一条会话行设为拖拽源：行内容渲染成图片跟随鼠标，不再用默认灰框。 */
    private void attachDrag(SessionRow row) {
        dragSource.createDefaultDragGestureRecognizer(row, DnDConstants.ACTION_COPY_OR_MOVE, ev -> {
            BufferedImage img = capture(row);
            Point origin = ev.getDragOrigin();
            ev.startDrag(DragSource.DefaultMoveDrop, img, origin,
                    new StringSelection("session:" + row.session.id), new DragSourceAdapter() {});
        });
    }

    /** 把组件当前画面截成一张透明底图片，作为拖拽时跟随光标的虚影。 */
    private static BufferedImage capture(Component c) {
        int w = Math.max(1, c.getWidth());
        int h = Math.max(1, c.getHeight());
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setComposite(AlphaComposite.SrcOver);
        c.paint(g);
        g.dispose();
        return img;
    }

    /** 给组件挂一个拖放落点，松开时把拖到的会话放进指定文件夹。 */
    private void installDrop(Component c, String folder) {
        new DropTarget(c, DnDConstants.ACTION_COPY_OR_MOVE, new DropTargetAdapter() {
            @Override public void dragEnter(DropTargetDragEvent ev) { setHover(folder); }
            @Override public void dragOver(DropTargetDragEvent ev) {
                ev.acceptDrag(DnDConstants.ACTION_MOVE);
                setHover(folder);
            }
            @Override public void dragExit(DropTargetEvent ev) { setHover(null); }
            @Override public void drop(DropTargetDropEvent ev) {
                setHover(null);
                try {
                    if (!ev.isDataFlavorSupported(DataFlavor.stringFlavor)) { ev.rejectDrop(); return; }
                    String data = (String) ev.getTransferable().getTransferData(DataFlavor.stringFlavor);
                    if (data == null || !data.startsWith("session:")) { ev.rejectDrop(); return; }
                    Session s = store.get(data.substring("session:".length()));
                    moveSession(s, folder);
                    ev.dropComplete(true);
                } catch (Throwable t) {
                    ev.rejectDrop();
                }
            }
        });
    }

    private void setHover(String folder) {
        if (java.util.Objects.equals(hoverFolder, folder)) return;
        hoverFolder = folder;
        content.repaint();
    }

    private static Icons.Kind iconOf(Session s) {
        switch (s.type) {
            case Session.BLE: return Icons.Kind.BT;
            case Session.SSH: return Icons.Kind.TERM;
            case Session.TELNET: return Icons.Kind.SEND;
            default: return Icons.Kind.REFRESH;
        }
    }

    // ---------------- 文件夹头行 ----------------

    private class FolderHeader extends JComponent {
        final String folder;
        final String label;
        final int count;
        boolean collapsed;

        FolderHeader(String folder, String label, int count, boolean collapsed) {
            this.folder = folder;
            this.label = label;
            this.count = count;
            this.collapsed = collapsed;
            setPreferredSize(new Dimension(200, 38));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
            setOpaque(false);
            installDrop(this, folder);
            addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) {
                    if (e.isPopupTrigger()) { showFolderMenu(e, folder); return; }
                }
                @Override public void mouseReleased(MouseEvent e) {
                    if (e.isPopupTrigger()) { showFolderMenu(e, folder); return; }
                }
                @Override public void mouseClicked(MouseEvent e) {
                    if (e.isPopupTrigger() || !javax.swing.SwingUtilities.isLeftMouseButton(e)) return;
                    if (collapsed) { collapsedSet.remove(folder); }
                    else { collapsedSet.add(folder); }
                    refresh();
                }
            });
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = Ui.quality(g0);
            int w = getWidth(), h = getHeight();
            if (java.util.Objects.equals(folder, hoverFolder)) {
                g.setColor(Ui.ACCENT);
                g.fillRect(2, 7, 3, h - 14);
            }
            // 折叠三角
            int cx = 16, cy = h / 2;
            g.setColor(Ui.SUB);
            g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            if (collapsed) {
                g.draw(new Line2D.Double(cx - 3, cy - 4, cx + 2, cy));
                g.draw(new Line2D.Double(cx + 2, cy, cx - 3, cy + 4));
            } else {
                g.draw(new Line2D.Double(cx - 3, cy - 3, cx, cy + 2));
                g.draw(new Line2D.Double(cx, cy + 2, cx + 3, cy - 3));
            }
            Icons.draw(g, Icons.Kind.FOLDER, 26, cy - 8, 16, Ui.SUB);

            g.setFont(Ui.sansBold(13));
            FontMetrics fm = g.getFontMetrics();
            g.setColor(Ui.TEXT);
            g.drawString(Ui.ellipsize(label, fm, w - 90), 48, cy + (fm.getAscent() - fm.getDescent()) / 2.0f);

            g.setFont(Ui.sans(11));
            g.setColor(Ui.FAINT);
            g.drawString(String.valueOf(count), w - 24, cy + (g.getFontMetrics().getAscent() - g.getFontMetrics().getDescent()) / 2.0f);
            g.dispose();
        }
    }

    // ---------------- 会话行 ----------------

    private class SessionRow extends JComponent {
        final Session session;

        SessionRow(Session s) {
            this.session = s;
            setPreferredSize(new Dimension(200, 56));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 56));
            setOpaque(false);
            attachDrag(this);
            installDrop(this, session.folder);
            addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) {
                    if (e.isPopupTrigger()) { select(session.id); showSessionMenu(e, session); return; }
                }
                @Override public void mouseReleased(MouseEvent e) {
                    if (e.isPopupTrigger()) { select(session.id); showSessionMenu(e, session); }
                }
                @Override public void mouseClicked(MouseEvent e) {
                    if (e.isPopupTrigger() || !javax.swing.SwingUtilities.isLeftMouseButton(e)) return;
                    select(session.id);
                    main.activateProfile(session);
                    if (e.getClickCount() == 2) main.connectProfile(session);
                }
            });
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = Ui.quality(g0);
            int w = getWidth(), h = getHeight();
            boolean sel = session.id.equals(selectedId);
            boolean hover = java.util.Objects.equals(session.folder, hoverFolder);
            if (sel) Ui.fill(g, 2, 3, w - 4, h - 6, 10, Ui.ACCENT_SOFT);
            else if (hover) {
                // 拖放悬停：左侧一条细指示条，不画整块边框
                g.setColor(Ui.ACCENT);
                g.fillRect(2, 6, 3, h - 12);
            }

            int pad = 22;
            Icons.draw(g, iconOf(session), pad + 2, h / 2.0 - 10, 20, sel ? Ui.ACCENT : Ui.SUB);

            g.setFont(Ui.sansBold(13));
            FontMetrics fm = g.getFontMetrics();
            g.setColor(Ui.TEXT);
            g.drawString(Ui.ellipsize(session.title(), fm, w - pad - 30), pad + 28, (float) (h / 2.0 - 2));

            g.setFont(Ui.sans(11));
            FontMetrics sm = g.getFontMetrics();
            g.setColor(Ui.FAINT);
            g.drawString(Ui.ellipsize(session.describe(), sm, w - pad - 30), pad + 28, (float) (h / 2.0 + 15));

            // 行间分割线：清晰区分每条会话
            g.setColor(Ui.LINE_SOFT);
            g.fillRect(pad, h - 1, w - pad - 10, 1);
            g.dispose();
        }
    }
}
