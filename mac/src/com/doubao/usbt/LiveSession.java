package com.doubao.usbt;

import javax.swing.*;
import com.doubao.usbt.core.StreamText;
import java.nio.charset.Charset;
import java.util.UUID;

/**
 * 一条在线会话：档案 {@link Session} + 已建立的 {@link Link} + 该会话独占的终端状态。
 * 多会话阶段，每个在线会话各持一个本对象，互不干扰。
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

    // ---- 终端解码器 / 缓冲（按会话独立） ----
    public StreamText rxText;
    public final StringBuilder pendingOut = new StringBuilder();
    public Timer flushTimer;

    public boolean lineStart = true;
    public boolean followTail = true;
    public boolean scrollingProgrammatically;
    public boolean allowCaretScroll;

    public long rxBytes;
    public long txBytes;

    // ---- 本机回显 / 分页 / 光标 / ANSI 解析状态（按会话独立） ----
    public final StringBuilder echoPending = new StringBuilder();
    public long echoPendingAt;
    public int bsEcho;
    public boolean moreSkipSpaces;
    public int caretBack;
    public boolean dragging;
    public long moreWait;
    public Timer moreTimer;
    public int arrowPending;
    public long arrowAt;
    public int ansiState;
    public final StringBuilder csi = new StringBuilder();
    public String lastFind = "";

    // ---- 手动记录状态（按会话独立） ----
    public boolean recArmed;
    public boolean recActive;
    public String recPendingName = "";
    public boolean recWantTs;
    public final StringBuilder recBuf = new StringBuilder();

    public LiveSession(Session profile) {
        this.profile = profile;
    }

    public boolean isConnected() {
        return link != null && link.isConnected();
    }

    public void resetDecoder(Charset charset) {
        if (rxText == null) {
            rxText = new StreamText(charset);
        } else {
            rxText.reset(charset);
        }
    }
}
