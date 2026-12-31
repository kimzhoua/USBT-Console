package com.doubao.usbt;

import java.util.UUID;

/**
 * 一条在线会话：档案 {@link Session} + 已建立的 {@link Link} + 该会话独占的终端视图。
 * 多会话阶段，每个在线会话各持一个本对象与一个 {@link TerminalView}，互不干扰。
 */
public final class LiveSession {

    /** 本在线会话的临时标识（与可保存档案的 id 不是一回事）。 */
    public final String uid = UUID.randomUUID().toString();

    /** 对应的可保存档案。 */
    public final Session profile;

    /** 当前链路；未连接为 null。 */
    public volatile Link link;

    /** 标签 / 列表上展示的描述（如 cu.xxx @ 9600）。 */
    public String displayName = "";

    /** 还在握手中（BLE 等），尚未判成已连接。 */
    public boolean connecting;

    /** 该会话独占的终端视图（文本框 / 解码器 / 缓冲 / 回显记录状态都在里面）。 */
    public TerminalView view;

    public LiveSession(Session profile) {
        this.profile = profile;
    }

    public boolean isConnected() {
        return link != null && link.isConnected();
    }
}
