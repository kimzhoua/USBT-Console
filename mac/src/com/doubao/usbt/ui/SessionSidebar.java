package com.doubao.usbt.ui;

import com.doubao.usbt.Main;
import com.doubao.usbt.Session;
import com.doubao.usbt.SessionStore;
import com.doubao.usbt.Ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.geom.Line2D;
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
    private final Set<String> collapsedSet = new HashSet<>();
    private Session clipboard;
    private String selectedId;
    private String hoverFolder;

    // ---- 手动拖拽：浮层跟随鼠标，原行留空槽，不再生成截图虚影 ----
    private SessionRow dragRow;
    private Session dragSession;
    private JPanel dragLayer;
    private Point dragOffset;
    private Point dragPress;
    private boolean dragActive;
    private boolean dragJustEnded;
    private static final int DRAG_THRESHOLD = 5;
    /** 单条会话行高度（px）。 */
    private static final int ROW_H = 48;

    // ---- 重排预览：目标位置插入等高占位槽，把后面的行挤开 ----
    private JPanel dragGap;
    private String targetFolder;
    private SessionRow anchorRow;
    private boolean gapBefore;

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

        refresh();
    }

    /** 重新从持久化层加载并重建分组。 */
    public void refresh() {
        cleanupDrag();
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
        content.add(Box.createVerticalStrut(6));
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

    // ---------------- 手动拖拽 ----------------

    /** 按下记录起点；拖动超过阈值后正式开始拖拽。 */
    private void pressRow(SessionRow row, Session s, MouseEvent e) {
        dragRow = row;
        dragSession = s;
        dragPress = e.getPoint();
        dragActive = false;
    }

    private void dragRowMoved(SessionRow row, MouseEvent e) {
        if (dragRow != row || dragSession == null) return;
        if (!dragActive) {
            if (dragPress == null) return;
            int dx = Math.abs(e.getPoint().x - dragPress.x);
            int dy = Math.abs(e.getPoint().y - dragPress.y);
            if (dx < DRAG_THRESHOLD && dy < DRAG_THRESHOLD) return;
            beginDrag();
        }
        updateDrag(e);
    }

    private void beginDrag() {
        JRootPane rp = SwingUtilities.getRootPane(this);
        if (rp == null) return;
        JLayeredPane lp = rp.getLayeredPane();
        Dimension size = dragRow.getSize();
        dragLayer = new JPanel() {
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = Ui.quality(g0);
                paintRow(g, dragSession, getWidth(), getHeight(), false, false);
                g.dispose();
            }
        };
        dragLayer.setSize(size);
        dragLayer.setOpaque(false);
        dragLayer.setEnabled(false);
        lp.add(dragLayer, JLayeredPane.DRAG_LAYER);
        // 原行在原位收拢到 0 高，不再留一个空槽；下方行自动上移，只在目标位置显示插入槽
        dragRow.setPreferredSize(new Dimension(200, 0));
        dragRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 0));
        content.revalidate();
        content.repaint();
        Point row0 = SwingUtilities.convertPoint(dragRow, new Point(0, 0), lp);
        Point cur = SwingUtilities.convertPoint(dragRow, dragPress, lp);
        dragOffset = new Point(cur.x - row0.x, cur.y - row0.y);
        dragActive = true;
    }

    private void updateDrag(MouseEvent e) {
        JRootPane rp = SwingUtilities.getRootPane(this);
        if (rp == null || dragLayer == null) return;
        JLayeredPane lp = rp.getLayeredPane();
        Point cur = SwingUtilities.convertPoint(dragRow, e.getPoint(), lp);
        dragLayer.setLocation(cur.x - dragOffset.x, cur.y - dragOffset.y);

        Point cp = SwingUtilities.convertPoint(dragRow, e.getPoint(), content);
        Component hit = hitAt(cp);
        anchorRow = null;
        gapBefore = false;
        if (hit instanceof FolderHeader h) {
            targetFolder = h.folder;
            setHover(targetFolder);
            placeGap(targetFolder, null, false);
        } else if (hit instanceof SessionRow r) {
            targetFolder = r.session.folder;
            setHover(targetFolder);
            if (r == dragRow) {
                removeGap();
            } else {
                gapBefore = cp.y - r.getBounds().y < r.getHeight() / 2.0;
                anchorRow = r;
                placeGap(targetFolder, r, gapBefore);
            }
        } else {
            targetFolder = "";
            setHover("");
            placeGap("", null, false);
        }
    }

    private Component hitAt(Point cp) {
        for (Component c : content.getComponents())
            if (c.getBounds().contains(cp)) return c;
        return null;
    }

    /** 在目标位置插入占位槽；锚点行之前/之后，或插到某文件夹末尾。槽已存在时原位移动，避免反复 remove/add。 */
    private void placeGap(String folder, SessionRow anchor, boolean before) {
        ensureGap();
        int index;
        if (anchor != null) {
            index = content.getComponentZOrder(anchor);
            if (!before) index++;
        } else {
            index = endOfFolderIndex(folder);
        }
        if (index < 0) index = content.getComponentCount();
        int current = dragGap.getParent() == null ? -1 : content.getComponentZOrder(dragGap);
        if (current == index) { content.repaint(); return; }
        if (dragGap.getParent() == null) {
            content.add(dragGap, index);
        } else {
            content.setComponentZOrder(dragGap, Math.min(index, content.getComponentCount() - 1));
        }
        content.revalidate();
        content.repaint();
    }

    private int endOfFolderIndex(String folder) {
        Component[] c = content.getComponents();
        int h = -1;
        for (int i = 0; i < c.length; i++)
            if (c[i] instanceof FolderHeader fh && fh.folder.equals(folder)) { h = i; break; }
        if (h < 0) return content.getComponentCount();
        int last = h;
        for (int i = h + 1; i < c.length; i++) {
            if (c[i] instanceof FolderHeader) break;
            if (c[i] instanceof SessionRow) last = i;
        }
        return last + 1;
    }

    private void ensureGap() {
        if (dragGap != null) return;
        dragGap = new JPanel() {
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = Ui.quality(g0);
                int w = getWidth(), h = getHeight();
                Ui.fill(g, 2, 3, w - 4, h - 6, 10, Ui.ACCENT_SOFT);
                g.setColor(Ui.ACCENT);
                g.fillRect(2, 6, 3, h - 12);
                g.dispose();
            }
        };
        dragGap.setPreferredSize(new Dimension(200, ROW_H));
        dragGap.setMaximumSize(new Dimension(Integer.MAX_VALUE, ROW_H));
        dragGap.setOpaque(false);
    }

    private void removeGap() {
        if (dragGap != null && dragGap.getParent() != null) content.remove(dragGap);
    }

    private void releaseRow(MouseEvent e) {
        if (dragActive && dragSession != null) {
            Session s = dragSession;
            String folder = targetFolder == null ? "" : targetFolder;
            String anchorId = anchorRow == null || anchorRow == dragRow ? null : anchorRow.session.id;
            boolean folderChanged = !java.util.Objects.equals(s.folder, folder);
            boolean reorder = anchorId != null;
            cleanupDrag();
            if (folderChanged || reorder) store.moveTo(s, folder, anchorId, gapBefore);
            refresh();
            dragJustEnded = true;
            SwingUtilities.invokeLater(() -> dragJustEnded = false);
            return;
        }
        cleanupDrag();
    }

    private void cleanupDrag() {
        if (dragLayer != null) {
            JRootPane rp = SwingUtilities.getRootPane(this);
            if (rp != null) rp.getLayeredPane().remove(dragLayer);
            dragLayer = null;
        }
        removeGap();
        if (dragRow != null) {
            dragRow.setPreferredSize(new Dimension(200, ROW_H));
            dragRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, ROW_H));
        }
        dragRow = null;
        dragSession = null;
        dragPress = null;
        dragActive = false;
        targetFolder = null;
        anchorRow = null;
        gapBefore = false;
        setHover(null);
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
            case Session.TELNET: return Icons.Kind.GLOBE;
            default: return Icons.Kind.SERIAL;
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
            setPreferredSize(new Dimension(200, ROW_H));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, ROW_H));
            setOpaque(false);
            addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) {
                    if (e.isPopupTrigger()) { select(session.id); showSessionMenu(e, session); return; }
                    pressRow(SessionRow.this, session, e);
                }
                @Override public void mouseReleased(MouseEvent e) {
                    if (e.isPopupTrigger()) { select(session.id); showSessionMenu(e, session); return; }
                    releaseRow(e);
                }
                @Override public void mouseClicked(MouseEvent e) {
                    if (dragJustEnded) return;
                    if (e.isPopupTrigger() || !javax.swing.SwingUtilities.isLeftMouseButton(e)) return;
                    select(session.id);
                    main.activateProfile(session);
                    if (e.getClickCount() == 2) main.connectProfile(session);
                }
            });
            addMouseMotionListener(new java.awt.event.MouseMotionAdapter() {
                @Override public void mouseDragged(MouseEvent e) {
                    dragRowMoved(SessionRow.this, e);
                }
            });
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = Ui.quality(g0);
            int w = getWidth(), h = getHeight();
            if (dragRow == SessionRow.this) {
                // 被拖走的原行已收拢到 0 高，原位不画空槽，透明即可
                g.dispose();
                return;
            }
            boolean sel = session.id.equals(selectedId);
            boolean hover = java.util.Objects.equals(session.folder, hoverFolder);
            paintRow(g, session, w, h, sel, hover);
            g.dispose();
        }
    }

    /** 会话行外观：原行与拖拽浮层共用同一套绘制。 */
    private static void paintRow(Graphics2D g, Session s, int w, int h, boolean sel, boolean hover) {
        if (sel) Ui.fill(g, 2, 3, w - 4, h - 6, 10, Ui.ACCENT_SOFT);
        else if (hover) {
            // 拖放悬停：左侧一条细指示条，不画整块边框
            g.setColor(Ui.ACCENT);
            g.fillRect(2, 6, 3, h - 12);
        }

        int pad = 18;
        Icons.draw(g, iconOf(s), pad + 2, h / 2.0 - 10, 20, sel ? Ui.ACCENT : Ui.SUB);

        g.setFont(Ui.sansBold(13));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(Ui.TEXT);
        g.drawString(Ui.ellipsize(s.title(), fm, w - pad - 30), pad + 28, (float) (h / 2.0 - 3));

        g.setFont(Ui.sans(11));
        FontMetrics sm = g.getFontMetrics();
        g.setColor(Ui.FAINT);
        g.drawString(Ui.ellipsize(s.describe(), sm, w - pad - 30), pad + 28, (float) (h / 2.0 + 13));

        // 行间分割线：颜色加深、接近整行宽，清晰区分每条会话
        g.setColor(Ui.LINE);
        g.fillRect(12, h - 1, w - 24, 1);
    }
}
