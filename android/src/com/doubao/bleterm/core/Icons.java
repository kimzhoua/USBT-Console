package com.doubao.bleterm.core;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * 一套自绘的线性图标，统一 24×24 坐标系、圆头线帽。
 * 全部用 Canvas 画，不依赖字体里的符号，避免不同 ROM 把 ⚙ ⎘ ✎ 渲染成别的东西。
 */
public final class Icons {

    private Icons() {
    }

    public static void draw(Canvas c, String n, Paint pt) {
        pt.setStrokeCap(Paint.Cap.ROUND);
        pt.setStrokeJoin(Paint.Join.ROUND);
        pt.setStyle(Paint.Style.STROKE);
        pt.setStrokeWidth(1.9f);
        Path q = new Path();
        String k = n == null ? "" : n;

        if ("back".equals(k)) {
            q.moveTo(14.6f, 5.6f);
            q.lineTo(8.4f, 12f);
            q.lineTo(14.6f, 18.4f);
            c.drawPath(q, pt);
        } else if ("chev".equals(k)) {
            q.moveTo(9.6f, 5.8f);
            q.lineTo(15.6f, 12f);
            q.lineTo(9.6f, 18.2f);
            c.drawPath(q, pt);
        } else if ("chev-down".equals(k)) {
            q.moveTo(6f, 9.6f);
            q.lineTo(12f, 15.6f);
            q.lineTo(18f, 9.6f);
            c.drawPath(q, pt);
        } else if ("close".equals(k)) {
            q.moveTo(7f, 7f);
            q.lineTo(17f, 17f);
            q.moveTo(17f, 7f);
            q.lineTo(7f, 17f);
            c.drawPath(q, pt);
        } else if ("check".equals(k)) {
            q.moveTo(5.4f, 12.6f);
            q.lineTo(10f, 17.2f);
            q.lineTo(18.8f, 6.8f);
            c.drawPath(q, pt);
        } else if ("plus".equals(k)) {
            q.moveTo(12f, 5.6f);
            q.lineTo(12f, 18.4f);
            q.moveTo(5.6f, 12f);
            q.lineTo(18.4f, 12f);
            c.drawPath(q, pt);
        } else if ("minus".equals(k)) {
            q.moveTo(5.6f, 12f);
            q.lineTo(18.4f, 12f);
            c.drawPath(q, pt);
        } else if ("gear".equals(k)) {
            c.drawCircle(12f, 12f, 3.1f, pt);
            c.drawCircle(12f, 12f, 6.1f, pt);
            for (int i = 0; i < 8; i++) {
                double a = Math.PI * i / 4.0;
                float x1 = (float) (12 + Math.cos(a) * 6.1);
                float y1 = (float) (12 + Math.sin(a) * 6.1);
                float x2 = (float) (12 + Math.cos(a) * 8.4);
                float y2 = (float) (12 + Math.sin(a) * 8.4);
                q.moveTo(x1, y1);
                q.lineTo(x2, y2);
            }
            c.drawPath(q, pt);
        } else if ("bolt".equals(k)) {
            pt.setStyle(Paint.Style.FILL);
            pt.setStrokeWidth(0f);
            q.moveTo(13.2f, 2.6f);
            q.lineTo(6.2f, 13.6f);
            q.lineTo(11.1f, 13.6f);
            q.lineTo(10.2f, 21.4f);
            q.lineTo(17.8f, 10.1f);
            q.lineTo(12.7f, 10.1f);
            q.close();
            c.drawPath(q, pt);
        } else if ("moon".equals(k)) {
            pt.setStyle(Paint.Style.FILL);
            pt.setStrokeWidth(0f);
            Path a = new Path();
            a.addCircle(12f, 12f, 7.4f, Path.Direction.CW);
            Path b = new Path();
            b.addCircle(16.2f, 8.6f, 7.1f, Path.Direction.CW);
            a.op(b, Path.Op.DIFFERENCE);
            c.drawPath(a, pt);
        } else if ("sun".equals(k)) {
            c.drawCircle(12f, 12f, 4.3f, pt);
            for (int i = 0; i < 8; i++) {
                double a = Math.PI * i / 4.0;
                q.moveTo((float) (12 + Math.cos(a) * 6.4), (float) (12 + Math.sin(a) * 6.4));
                q.lineTo((float) (12 + Math.cos(a) * 8.6), (float) (12 + Math.sin(a) * 8.6));
            }
            c.drawPath(q, pt);
        } else if ("play".equals(k)) {
            pt.setStyle(Paint.Style.FILL);
            pt.setStrokeWidth(0f);
            q.moveTo(9.2f, 6.4f);
            q.lineTo(18.2f, 12f);
            q.lineTo(9.2f, 17.6f);
            q.close();
            c.drawPath(q, pt);
        } else if ("pencil".equals(k)) {
            q.moveTo(4.6f, 19.4f);
            q.lineTo(5.6f, 15.4f);
            q.lineTo(15.9f, 5.1f);
            q.lineTo(18.9f, 8.1f);
            q.lineTo(8.6f, 18.4f);
            q.close();
            q.moveTo(14.2f, 6.8f);
            q.lineTo(17.2f, 9.8f);
            c.drawPath(q, pt);
        } else if ("swap".equals(k)) {
            q.moveTo(4.4f, 9f);
            q.lineTo(17.4f, 9f);
            q.moveTo(14.6f, 6.2f);
            q.lineTo(17.6f, 9f);
            q.lineTo(14.6f, 11.8f);
            q.moveTo(19.6f, 15f);
            q.lineTo(6.6f, 15f);
            q.moveTo(9.4f, 12.2f);
            q.lineTo(6.4f, 15f);
            q.lineTo(9.4f, 17.8f);
            c.drawPath(q, pt);
        } else if ("trash".equals(k)) {
            q.moveTo(4.6f, 6.9f);
            q.lineTo(19.4f, 6.9f);
            q.moveTo(9.4f, 6.9f);
            q.lineTo(9.4f, 4.4f);
            q.lineTo(14.6f, 4.4f);
            q.lineTo(14.6f, 6.9f);
            q.moveTo(6.6f, 6.9f);
            q.lineTo(7.7f, 19.6f);
            q.lineTo(16.3f, 19.6f);
            q.lineTo(17.4f, 6.9f);
            q.moveTo(10.4f, 10.4f);
            q.lineTo(10.8f, 16f);
            q.moveTo(13.6f, 10.4f);
            q.lineTo(13.2f, 16f);
            c.drawPath(q, pt);
        } else if ("share".equals(k)) {
            q.moveTo(5.4f, 13.2f);
            q.lineTo(5.4f, 19.4f);
            q.lineTo(18.6f, 19.4f);
            q.lineTo(18.6f, 13.2f);
            q.moveTo(12f, 15f);
            q.lineTo(12f, 3.8f);
            q.moveTo(8.4f, 7.4f);
            q.lineTo(12f, 3.8f);
            q.lineTo(15.6f, 7.4f);
            c.drawPath(q, pt);
        } else if ("doc".equals(k)) {
            q.addRoundRect(new RectF(5.8f, 3.4f, 18.2f, 20.6f), 2.2f, 2.2f, Path.Direction.CW);
            q.moveTo(9.4f, 8.8f);
            q.lineTo(14.6f, 8.8f);
            q.moveTo(9.4f, 12.6f);
            q.lineTo(14.6f, 12.6f);
            q.moveTo(9.4f, 16.4f);
            q.lineTo(12.6f, 16.4f);
            c.drawPath(q, pt);
        } else if ("clock".equals(k)) {
            c.drawCircle(12f, 12f, 7.6f, pt);
            q.moveTo(12f, 7.4f);
            q.lineTo(12f, 12.3f);
            q.lineTo(15.2f, 14.2f);
            c.drawPath(q, pt);
        } else if ("screen".equals(k)) {
            q.addRoundRect(new RectF(3.2f, 4.6f, 20.8f, 16.4f), 2.2f, 2.2f, Path.Direction.CW);
            q.moveTo(12f, 16.4f);
            q.lineTo(12f, 19.8f);
            q.moveTo(8.6f, 19.8f);
            q.lineTo(15.4f, 19.8f);
            c.drawPath(q, pt);
        } else if ("enter".equals(k)) {
            q.moveTo(19f, 6.6f);
            q.lineTo(19f, 12.4f);
            q.lineTo(6.4f, 12.4f);
            q.moveTo(9.4f, 9.4f);
            q.lineTo(6.4f, 12.4f);
            q.lineTo(9.4f, 15.4f);
            c.drawPath(q, pt);
        } else if ("backspace".equals(k)) {
            q.moveTo(8.8f, 4.6f);
            q.lineTo(20.6f, 4.6f);
            q.lineTo(20.6f, 19.4f);
            q.lineTo(8.8f, 19.4f);
            q.lineTo(3.2f, 12f);
            q.close();
            q.moveTo(11.4f, 9.4f);
            q.lineTo(15.8f, 14.6f);
            q.moveTo(15.8f, 9.4f);
            q.lineTo(11.4f, 14.6f);
            c.drawPath(q, pt);
        } else if ("up".equals(k)) {
            q.moveTo(12f, 19.4f);
            q.lineTo(12f, 5f);
            q.moveTo(6.8f, 10.2f);
            q.lineTo(12f, 5f);
            q.lineTo(17.2f, 10.2f);
            c.drawPath(q, pt);
        } else if ("down".equals(k)) {
            q.moveTo(12f, 4.6f);
            q.lineTo(12f, 19f);
            q.moveTo(6.8f, 13.8f);
            q.lineTo(12f, 19f);
            q.lineTo(17.2f, 13.8f);
            c.drawPath(q, pt);
        } else if ("left".equals(k)) {
            q.moveTo(19.4f, 12f);
            q.lineTo(5f, 12f);
            q.moveTo(10.2f, 6.8f);
            q.lineTo(5f, 12f);
            q.lineTo(10.2f, 17.2f);
            c.drawPath(q, pt);
        } else if ("right".equals(k)) {
            q.moveTo(4.6f, 12f);
            q.lineTo(19f, 12f);
            q.moveTo(13.8f, 6.8f);
            q.lineTo(19f, 12f);
            q.lineTo(13.8f, 17.2f);
            c.drawPath(q, pt);
        } else if ("copy".equals(k)) {
            q.addRoundRect(new RectF(8.8f, 8.8f, 20f, 20f), 2.2f, 2.2f, Path.Direction.CW);
            q.moveTo(15.4f, 8.8f);
            q.lineTo(15.4f, 4f);
            q.lineTo(4f, 4f);
            q.lineTo(4f, 15.4f);
            q.lineTo(8.8f, 15.4f);
            c.drawPath(q, pt);
        } else if ("paste".equals(k)) {
            q.addRoundRect(new RectF(5.4f, 5.2f, 18.6f, 20.6f), 2.2f, 2.2f, Path.Direction.CW);
            q.addRoundRect(new RectF(9f, 3f, 15f, 7.4f), 1.6f, 1.6f, Path.Direction.CW);
            c.drawPath(q, pt);
        } else if ("keyboard".equals(k)) {
            q.addRoundRect(new RectF(2.6f, 6.6f, 21.4f, 17.4f), 2.6f, 2.6f, Path.Direction.CW);
            q.moveTo(6.4f, 10.4f);
            q.lineTo(6.5f, 10.4f);
            q.moveTo(9.8f, 10.4f);
            q.lineTo(9.9f, 10.4f);
            q.moveTo(13.2f, 10.4f);
            q.lineTo(13.3f, 10.4f);
            q.moveTo(16.6f, 10.4f);
            q.lineTo(16.7f, 10.4f);
            q.moveTo(7.8f, 13.8f);
            q.lineTo(16.2f, 13.8f);
            c.drawPath(q, pt);
        } else if ("search".equals(k)) {
            c.drawCircle(10.6f, 10.6f, 6.2f, pt);
            q.moveTo(15.2f, 15.2f);
            q.lineTo(20.2f, 20.2f);
            c.drawPath(q, pt);
        } else if ("list".equals(k)) {
            q.moveTo(9f, 6.6f);
            q.lineTo(20f, 6.6f);
            q.moveTo(9f, 12f);
            q.lineTo(20f, 12f);
            q.moveTo(9f, 17.4f);
            q.lineTo(20f, 17.4f);
            q.moveTo(4.6f, 6.6f);
            q.lineTo(4.7f, 6.6f);
            q.moveTo(4.6f, 12f);
            q.lineTo(4.7f, 12f);
            q.moveTo(4.6f, 17.4f);
            q.lineTo(4.7f, 17.4f);
            c.drawPath(q, pt);
        } else if ("more".equals(k)) {
            pt.setStyle(Paint.Style.FILL);
            pt.setStrokeWidth(0f);
            c.drawCircle(6f, 12f, 1.5f, pt);
            c.drawCircle(12f, 12f, 1.5f, pt);
            c.drawCircle(18f, 12f, 1.5f, pt);
        } else if ("signal".equals(k)) {
            pt.setStyle(Paint.Style.FILL);
            pt.setStrokeWidth(0f);
            q.addRoundRect(new RectF(3.4f, 14.4f, 7f, 20f), 1f, 1f, Path.Direction.CW);
            q.addRoundRect(new RectF(8.8f, 10.6f, 12.4f, 20f), 1f, 1f, Path.Direction.CW);
            q.addRoundRect(new RectF(14.2f, 6.8f, 17.8f, 20f), 1f, 1f, Path.Direction.CW);
            q.addRoundRect(new RectF(19.6f, 3.6f, 22f, 20f), 1f, 1f, Path.Direction.CW);
            c.drawPath(q, pt);
        } else if ("bluetooth".equals(k)) {
            q.moveTo(7.4f, 7.6f);
            q.lineTo(16.6f, 16.4f);
            q.lineTo(12f, 20.6f);
            q.lineTo(12f, 3.4f);
            q.lineTo(16.6f, 7.6f);
            q.lineTo(7.4f, 16.4f);
            c.drawPath(q, pt);
        } else if ("usb".equals(k)) {
            // USB 三叉戟
            q.moveTo(12f, 3.4f);
            q.lineTo(12f, 20.2f);
            q.moveTo(12f, 8.2f);
            q.lineTo(7.8f, 11.4f);
            q.lineTo(7.8f, 13.6f);
            q.moveTo(12f, 12.2f);
            q.lineTo(16.4f, 15.4f);
            q.lineTo(16.4f, 17.6f);
            c.drawPath(q, pt);
            pt.setStyle(Paint.Style.FILL);
            pt.setStrokeWidth(0f);
            q.reset();
            q.addCircle(12f, 21.2f, 1.7f, Path.Direction.CW);   // 下端
            q.addRect(10.6f, 2.2f, 13.4f, 4.6f, Path.Direction.CW); // 上端箭头座
            q.addCircle(7.8f, 14.8f, 1.7f, Path.Direction.CW);  // 左端
            q.addRect(15.2f, 18.2f, 17.6f, 19.4f, Path.Direction.CW); // 右端方头
            c.drawPath(q, pt);
            pt.setStyle(Paint.Style.STROKE);
            pt.setStrokeWidth(1.9f);
        } else if ("terminal".equals(k)) {
            q.addRoundRect(new RectF(2.8f, 4.4f, 21.2f, 19.6f), 2.6f, 2.6f, Path.Direction.CW);
            q.moveTo(6.8f, 9.6f);
            q.lineTo(9.8f, 12.2f);
            q.lineTo(6.8f, 14.8f);
            q.moveTo(12.4f, 15f);
            q.lineTo(16.6f, 15f);
            c.drawPath(q, pt);
        } else if ("refresh".equals(k)) {
            q.addArc(new RectF(4.4f, 4.6f, 19.6f, 19.4f), 40f, 280f);
            c.drawPath(q, pt);
            q.reset();
            q.moveTo(16.4f, 2.6f);
            q.lineTo(19.6f, 5.6f);
            q.lineTo(16.2f, 8.4f);
            c.drawPath(q, pt);
        } else if ("wifi".equals(k)) {
            c.drawCircle(12f, 18.4f, 1.4f, pt);
            q.addArc(new RectF(7.4f, 10.4f, 16.6f, 19.6f), 215f, 110f);
            c.drawPath(q, pt);
            q.reset();
            q.addArc(new RectF(4.2f, 5.4f, 19.8f, 21f), 215f, 110f);
            c.drawPath(q, pt);
        } else if ("tag".equals(k)) {
            q.moveTo(4.4f, 11.4f);
            q.lineTo(11.4f, 4.4f);
            q.lineTo(20.4f, 4.4f);
            q.lineTo(20.4f, 13.4f);
            q.lineTo(13.4f, 20.4f);
            q.close();
            c.drawPath(q, pt);
            c.drawCircle(16.4f, 8.4f, 1.3f, pt);
        } else if ("hash".equals(k)) {
            q.moveTo(9.6f, 4.4f);
            q.lineTo(8.2f, 19.6f);
            q.moveTo(15.8f, 4.4f);
            q.lineTo(14.4f, 19.6f);
            q.moveTo(4.6f, 9.2f);
            q.lineTo(19.4f, 9.2f);
            q.moveTo(4.6f, 14.8f);
            q.lineTo(19.4f, 14.8f);
            c.drawPath(q, pt);
        } else if ("grid".equals(k)) {
            q.addRoundRect(new RectF(4.4f, 4.4f, 10.6f, 10.6f), 2f, 2f, Path.Direction.CW);
            q.addRoundRect(new RectF(13.4f, 4.4f, 19.6f, 10.6f), 2f, 2f, Path.Direction.CW);
            q.addRoundRect(new RectF(4.4f, 13.4f, 10.6f, 19.6f), 2f, 2f, Path.Direction.CW);
            q.addRoundRect(new RectF(13.4f, 13.4f, 19.6f, 19.6f), 2f, 2f, Path.Direction.CW);
            c.drawPath(q, pt);
        } else if ("font".equals(k)) {
            q.moveTo(5.4f, 19f);
            q.lineTo(12f, 5f);
            q.lineTo(18.6f, 19f);
            q.moveTo(8.2f, 13.8f);
            q.lineTo(15.8f, 13.8f);
            c.drawPath(q, pt);
        } else if ("info".equals(k)) {
            c.drawCircle(12f, 12f, 8.4f, pt);
            q.moveTo(12f, 10.6f);
            q.lineTo(12f, 16.4f);
            q.moveTo(12f, 7.6f);
            q.lineTo(12.1f, 7.6f);
            c.drawPath(q, pt);
        }
    }
}
