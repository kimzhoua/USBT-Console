package com.doubao.usbt.ui;

import java.awt.*;
import java.awt.geom.*;

/** 矢量小图标：全部按 24×24 网格手绘，任意尺寸都清晰，不依赖字体里的符号。 */
public final class Icons {

    public enum Kind {
        REFRESH, BT, BOLT, USER, DOC, SLIDERS, CHEVRON, SEND, TERM,
        PLUS, TRASH, PLAY, STOP, SEARCH, INFO, CHECK, X, COPY, POWER, DOT, SUN, EYE, EYE_OFF, HIST,
        PASTE, SELECT, CLEAR, FOLDER, CHEVRON_UP, SERVER, SERIAL, GLOBE, ENTER, BACK
    }

    private Icons() {}

    /** 在 (x,y) 处画一个 size×size 的图标。 */
    public static void draw(Graphics2D g0, Kind k, double x, double y, double size, Color color) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.translate(x, y);
        g.scale(size / 24.0, size / 24.0);
        g.setColor(color);
        g.setStroke(new BasicStroke(1.9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

        switch (k) {
            case ENTER: {
                // ↵：右边竖直下来，拐向左边，箭头朝左
                Path2D p = new Path2D.Double();
                p.moveTo(18.8, 5.2);
                p.lineTo(18.8, 10.4);
                p.quadTo(18.8, 13.4, 15.8, 13.4);
                p.lineTo(7.4, 13.4);
                g.draw(p);
                Path2D head = new Path2D.Double();
                head.moveTo(10.4, 10.4);
                head.lineTo(7.4, 13.4);
                head.lineTo(10.4, 16.4);
                g.draw(head);
                break;
            }
            case BACK: {
                Path2D p = new Path2D.Double();
                p.moveTo(8.8, 5.0);
                p.lineTo(20.6, 5.0);
                p.lineTo(20.6, 19.0);
                p.lineTo(8.8, 19.0);
                p.lineTo(3.0, 12.0);
                p.closePath();
                g.draw(p);
                g.draw(new Line2D.Double(11.9, 9.4, 16.5, 14.6));
                g.draw(new Line2D.Double(16.5, 9.4, 11.9, 14.6));
                break;
            }
            case SUN: {
                g.draw(new Ellipse2D.Double(8.2, 8.2, 7.6, 7.6));
                for (int i = 0; i < 8; i++) {
                    double a = Math.toRadians(i * 45);
                    double cx = 12, cy = 12;
                    g.draw(new Line2D.Double(cx + 6.0 * Math.cos(a), cy + 6.0 * Math.sin(a),
                            cx + 8.6 * Math.cos(a), cy + 8.6 * Math.sin(a)));
                }
                break;
            }
            case HIST: {
                g.draw(new Ellipse2D.Double(4.6, 4.6, 14.8, 14.8));
                g.draw(new Line2D.Double(12, 8.0, 12, 12.4));
                g.draw(new Line2D.Double(12, 12.4, 15.2, 14.2));
                break;
            }
            case REFRESH: {
                g.draw(new Arc2D.Double(4.6, 4.6, 14.8, 14.8, 55, 285, Arc2D.OPEN));
                // 箭头：在 55° 处的切线方向画一个小 V
                double a = Math.toRadians(55);
                double px = 12 + 7.4 * Math.cos(a), py = 12 - 7.4 * Math.sin(a);
                Path2D p = new Path2D.Double();
                p.moveTo(px - 3.4, py - 2.2);
                p.lineTo(px, py);
                p.lineTo(px - 0.4, py + 3.4);
                g.draw(p);
                break;
            }
            case BT: {
                Path2D p = new Path2D.Double();
                p.moveTo(6.6, 7.0);
                p.lineTo(17.4, 17.0);
                p.lineTo(12, 22);
                p.lineTo(12, 2);
                p.lineTo(17.4, 7.0);
                p.lineTo(6.6, 17.0);
                g.draw(p);
                break;
            }
            case BOLT: {
                Path2D p = new Path2D.Double();
                p.moveTo(13.2, 1.8);
                p.lineTo(4.6, 14.0);
                p.lineTo(11.0, 14.0);
                p.lineTo(10.2, 22.2);
                p.lineTo(19.4, 10.0);
                p.lineTo(13.0, 10.0);
                p.closePath();
                g.fill(p);
                break;
            }
            case USER: {
                g.draw(new Ellipse2D.Double(8.1, 4.4, 7.8, 7.8));
                Path2D p = new Path2D.Double();
                p.moveTo(4.6, 20.0);
                p.curveTo(6.1, 15.6, 9.0, 13.9, 12, 13.9);
                p.curveTo(15.0, 13.9, 17.9, 15.6, 19.4, 20.0);
                g.draw(p);
                break;
            }
            case DOC: {
                g.draw(new RoundRectangle2D.Double(5.4, 3.2, 13.2, 17.6, 3.2, 3.2));
                g.draw(new Line2D.Double(9.0, 8.6, 15.0, 8.6));
                g.draw(new Line2D.Double(9.0, 12.2, 15.0, 12.2));
                g.draw(new Line2D.Double(9.0, 15.8, 13.0, 15.8));
                break;
            }
            case SLIDERS: {
                g.draw(new Line2D.Double(3.6, 7.0, 7.4, 7.0));
                g.draw(new Line2D.Double(10.6, 7.0, 20.4, 7.0));
                g.fill(new Ellipse2D.Double(7.2, 5.2, 3.6, 3.6));
                g.draw(new Line2D.Double(3.6, 12.0, 12.4, 12.0));
                g.draw(new Line2D.Double(15.6, 12.0, 20.4, 12.0));
                g.fill(new Ellipse2D.Double(12.2, 10.2, 3.6, 3.6));
                g.draw(new Line2D.Double(3.6, 17.0, 5.4, 17.0));
                g.draw(new Line2D.Double(8.6, 17.0, 20.4, 17.0));
                g.fill(new Ellipse2D.Double(5.2, 15.2, 3.6, 3.6));
                break;
            }
            case CHEVRON: {
                Path2D p = new Path2D.Double();
                p.moveTo(7.6, 9.8);
                p.lineTo(12, 14.2);
                p.lineTo(16.4, 9.8);
                g.draw(p);
                break;
            }
            case CHEVRON_UP: {
                Path2D p = new Path2D.Double();
                p.moveTo(7.6, 14.2);
                p.lineTo(12, 9.8);
                p.lineTo(16.4, 14.2);
                g.draw(p);
                break;
            }
            case SEND: {
                Path2D p = new Path2D.Double();
                p.moveTo(20.6, 3.4);
                p.lineTo(3.2, 10.4);
                p.lineTo(10.0, 13.0);
                p.lineTo(13.2, 20.6);
                p.closePath();
                g.fill(p);
                g.draw(new Line2D.Double(10.0, 13.0, 20.6, 3.4));
                break;
            }
            case TERM: {
                // 终端窗口：圆角外框 + 顶部分隔 + 命令箭头与光标
                g.draw(new RoundRectangle2D.Double(3.6, 4.6, 16.8, 14.8, 2.4, 2.4));
                g.draw(new Line2D.Double(3.6, 8.8, 20.4, 8.8));
                Path2D p = new Path2D.Double();
                p.moveTo(6.6, 11.8);
                p.lineTo(10.4, 14.8);
                p.lineTo(6.6, 17.8);
                g.draw(p);
                g.draw(new Line2D.Double(11.6, 17.6, 16.4, 17.6));
                break;
            }
            case SERIAL: {
                // 串口插头：本体 + 两脚 + 引线
                g.draw(new RoundRectangle2D.Double(8.5, 9.0, 7.0, 7.0, 1.6, 1.6));
                g.draw(new Line2D.Double(10.6, 9.0, 10.6, 6.2));
                g.draw(new Line2D.Double(13.4, 9.0, 13.4, 6.2));
                g.draw(new Line2D.Double(12.0, 16.0, 12.0, 20.4));
                break;
            }
            case GLOBE: {
                // 地球：外圆 + 经线椭圆 + 赤道
                g.draw(new Ellipse2D.Double(4.0, 4.0, 16.0, 16.0));
                g.draw(new Ellipse2D.Double(7.4, 4.0, 9.2, 16.0));
                g.draw(new Line2D.Double(4.0, 12.0, 20.0, 12.0));
                break;
            }
            case PLUS: {
                g.draw(new Line2D.Double(12, 5, 12, 19));
                g.draw(new Line2D.Double(5, 12, 19, 12));
                break;
            }
            case TRASH: {
                g.draw(new Line2D.Double(4.2, 6.8, 19.8, 6.8));
                Path2D p = new Path2D.Double();
                p.moveTo(9.4, 6.8);
                p.lineTo(9.4, 4.2);
                p.lineTo(14.6, 4.2);
                p.lineTo(14.6, 6.8);
                g.draw(p);
                g.draw(new RoundRectangle2D.Double(6.4, 8.8, 11.2, 11.0, 2.4, 2.4));
                g.draw(new Line2D.Double(10.2, 11.4, 10.2, 17.2));
                g.draw(new Line2D.Double(13.8, 11.4, 13.8, 17.2));
                break;
            }
            case PLAY: {
                Path2D p = new Path2D.Double();
                p.moveTo(7.6, 4.4);
                p.lineTo(19.4, 12);
                p.lineTo(7.6, 19.6);
                p.closePath();
                g.fill(p);
                break;
            }
            case STOP: {
                g.fill(new RoundRectangle2D.Double(6, 6, 12, 12, 2.6, 2.6));
                break;
            }
            case SEARCH: {
                g.draw(new Ellipse2D.Double(4.6, 4.6, 11.2, 11.2));
                g.draw(new Line2D.Double(14.6, 14.6, 19.4, 19.4));
                break;
            }
            case INFO: {
                g.draw(new Ellipse2D.Double(3.6, 3.6, 16.8, 16.8));
                g.draw(new Line2D.Double(12, 10.8, 12, 16.6));
                g.fill(new Ellipse2D.Double(10.9, 7.2, 2.2, 2.2));
                break;
            }
            case CHECK: {
                Path2D p = new Path2D.Double();
                p.moveTo(5.0, 12.4);
                p.lineTo(10.0, 17.4);
                p.lineTo(19.2, 6.4);
                g.draw(p);
                break;
            }
            case X: {
                g.draw(new Line2D.Double(6.4, 6.4, 17.6, 17.6));
                g.draw(new Line2D.Double(17.6, 6.4, 6.4, 17.6));
                break;
            }
            case COPY: {
                g.draw(new RoundRectangle2D.Double(8.4, 3.6, 11.0, 13.0, 2.6, 2.6));
                g.draw(new RoundRectangle2D.Double(4.6, 7.4, 11.0, 13.0, 2.6, 2.6));
                break;
            }
            case PASTE: {
                // 剪贴板 + 内部三行
                g.draw(new RoundRectangle2D.Double(6.0, 5.0, 12.0, 14.0, 2.4, 2.4));
                g.draw(new RoundRectangle2D.Double(9.4, 3.0, 5.2, 3.0, 1.4, 1.4));
                g.draw(new Line2D.Double(9.2, 10.2, 14.8, 10.2));
                g.draw(new Line2D.Double(9.2, 13.6, 14.8, 13.6));
                break;
            }
            case SELECT: {
                // 方框 + 四角选中标记
                g.draw(new RoundRectangle2D.Double(5.0, 5.0, 14.0, 14.0, 2.0, 2.0));
                g.draw(new Line2D.Double(12.0, 9.6, 12.0, 12.6));
                g.draw(new Line2D.Double(9.6, 12.6, 14.4, 12.6));
                break;
            }
            case CLEAR: {
                // 橡皮擦
                g.translate(0, 0);
                Path2D eraser = new Path2D.Double();
                eraser.moveTo(6.4, 15.6);
                eraser.lineTo(13.6, 8.4);
                eraser.lineTo(17.6, 12.4);
                eraser.lineTo(10.4, 19.6);
                eraser.closePath();
                g.fill(eraser);
                g.draw(new Line2D.Double(15.6, 6.4, 19.6, 10.4));
                break;
            }
            case FOLDER: {
                g.draw(new RoundRectangle2D.Double(3.2, 7.4, 17.6, 11.2, 2.0, 2.0));
                Path2D tab = new Path2D.Double();
                tab.moveTo(3.2, 8.4);
                tab.lineTo(8.2, 8.4);
                tab.lineTo(10.2, 10.6);
                tab.lineTo(20.8, 10.6);
                g.draw(tab);
                break;
            }
            case SERVER: {
                g.draw(new RoundRectangle2D.Double(4, 3.6, 16, 5.6, 1.6, 1.6));
                g.draw(new RoundRectangle2D.Double(4, 10.8, 16, 5.6, 1.6, 1.6));
                g.fill(new Ellipse2D.Double(6.4, 5.6, 1.8, 1.8));
                g.fill(new Ellipse2D.Double(6.4, 12.8, 1.8, 1.8));
                break;
            }
            case POWER: {
                g.draw(new Arc2D.Double(4.6, 5.4, 14.8, 14.8, 70, 320, Arc2D.OPEN));
                g.draw(new Line2D.Double(12, 2.6, 12, 10.4));
                break;
            }
            case DOT: {
                g.fill(new Ellipse2D.Double(8, 8, 8, 8));
                break;
            }
            case EYE:
            case EYE_OFF: {
                Path2D eye = new Path2D.Double();
                eye.moveTo(2.6, 12);
                eye.quadTo(12, 3.6, 21.4, 12);
                eye.quadTo(12, 20.4, 2.6, 12);
                eye.closePath();
                g.draw(eye);
                g.draw(new Ellipse2D.Double(9.0, 9.0, 6.0, 6.0));
                if (k == Kind.EYE_OFF) g.draw(new Line2D.Double(3.4, 3.4, 20.6, 20.6));
                break;
            }
            default:
                break;
        }
        g.dispose();
    }

    /** 画在组件的正中。 */
    public static void drawCenter(Graphics2D g, Kind k, int cx, int cy, int size, Color color) {
        draw(g, k, cx - size / 2.0, cy - size / 2.0, size, color);
    }
}
