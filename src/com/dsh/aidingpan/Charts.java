package com.dsh.aidingpan;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 分时、资金博弈、K 线三个轻量自绘图表，避免引入图表库。 */
final class MinuteChartView extends View {
    interface OnPointSelect { void onSelect(int index, MinutePoint p); }

    private MinuteData data;
    private int selected = -1;
    private OnPointSelect selectListener;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);

    MinuteChartView(Context c) {
        super(c);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Ui.dp(c, 1.6f));
        line.setStrokeJoin(Paint.Join.ROUND);
        grid.setColor(0xFF222B39);
        grid.setStrokeWidth(Ui.dp(c, 0.6f));
        text.setColor(Ui.MUTED);
        text.setTextSize(Ui.dp(c, 9));
        dot.setStyle(Paint.Style.FILL);
        setClickable(true);
    }

    void setData(MinuteData d) {
        data = d;
        selected = -1;
        invalidate();
    }

    void setOnPointSelect(OnPointSelect l) {
        selectListener = l;
    }

    void setSelected(int index) {
        selected = index;
        invalidate();
    }

    @Override
    public boolean onTouchEvent(android.view.MotionEvent e) {
        if (data == null || data.points.size() < 2) return false;
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        if (e.getAction() == android.view.MotionEvent.ACTION_DOWN
                || e.getAction() == android.view.MotionEvent.ACTION_MOVE) {
            float left = Ui.dp(getContext(), 43);
            float right = getWidth() - Ui.dp(getContext(), 49);
            float x = Math.max(left, Math.min(right, e.getX()));
            int idx = Math.round((x - left) / Math.max(1, right - left) * (data.points.size() - 1));
            idx = Math.max(0, Math.min(data.points.size() - 1, idx));
            selected = idx;
            if (selectListener != null) selectListener.onSelect(idx, data.points.get(idx));
            invalidate();
            return true;
        }
        if (e.getAction() == android.view.MotionEvent.ACTION_UP
                || e.getAction() == android.view.MotionEvent.ACTION_CANCEL) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
            return true;
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (data == null || data.points.size() < 2 || data.prevClose <= 0) return;
        int n = data.points.size();
        float left = Ui.dp(getContext(), 43);
        float right = getWidth() - Ui.dp(getContext(), 49);
        float top = Ui.dp(getContext(), 7);
        float bottom = getHeight() - Ui.dp(getContext(), 23);
        if (right <= left || bottom <= top) return;
        float priceBottom = top + (bottom - top) * 0.72f;
        float volTop = priceBottom + Ui.dp(getContext(), 8);
        float volBottom = bottom;

        double span = Math.max(Math.max(data.high - data.prevClose, data.prevClose - data.low), data.prevClose * 0.012);
        double hi = data.prevClose + span;
        double lo = data.prevClose - span;
        double range = hi - lo;
        if (range <= 0) return;

        for (int i = 0; i < 5; i++) {
            float y = top + (priceBottom - top) * i / 4f;
            double p = hi - range * i / 4.0;
            c.drawLine(left, y, right, y, grid);
            text.setTextAlign(Paint.Align.RIGHT);
            text.setColor(i == 2 ? Ui.SUB : Ui.MUTED);
            c.drawText(String.format(Locale.CHINA, "%.2f", p), left - Ui.dp(getContext(), 4),
                    y + Ui.dp(getContext(), 3), text);
            double pct = (p / data.prevClose - 1) * 100;
            text.setTextAlign(Paint.Align.LEFT);
            c.drawText(String.format(Locale.CHINA, "%+.2f%%", pct), right + Ui.dp(getContext(), 4),
                    y + Ui.dp(getContext(), 3), text);
        }

        float spanX = right - left;
        float[] px = new float[n];
        float[] py = new float[n];
        float[] ay = new float[n];
        for (int i = 0; i < n; i++) {
            MinutePoint p = data.points.get(i);
            px[i] = left + spanX * i / (n - 1f);
            py[i] = (float) (top + (hi - p.price) / range * (priceBottom - top));
            double av = p.avg;
            if (Double.isNaN(av) || av <= 0) av = data.prevClose;
            ay[i] = (float) (top + (hi - av) / range * (priceBottom - top));
        }

        // 价格线下方淡色面积
        fill.setColor((data.points.get(n - 1).price >= data.prevClose ? Ui.UP : Ui.DOWN) & 0x22FFFFFF);
        fill.setStyle(Paint.Style.FILL);
        Path area = new Path();
        area.moveTo(px[0], priceBottom);
        for (int i = 0; i < n; i++) area.lineTo(px[i], py[i]);
        area.lineTo(px[n - 1], priceBottom);
        area.close();
        c.drawPath(area, fill);

        // 成交量柱
        double maxVol = 1;
        for (int i = 0; i < n; i++) maxVol = Math.max(maxVol, data.points.get(i).volume);
        float barW = Math.max(1f, spanX / n * 0.56f);
        for (int i = 0; i < n; i++) {
            MinutePoint p = data.points.get(i);
            float h = (float) (p.volume / maxVol * (volBottom - volTop));
            if (h < 1) h = 1;
            boolean up = i == 0 ? p.price >= data.prevClose : p.price >= data.points.get(i - 1).price;
            fill.setColor(up ? 0x99FF5252 : 0x991EC98A);
            c.drawRect(px[i] - barW / 2, volBottom - h, px[i] + barW / 2, volBottom, fill);
        }

        Path avg = new Path();
        Path price = new Path();
        for (int i = 0; i < n; i++) {
            if (i == 0) { avg.moveTo(px[i], ay[i]); price.moveTo(px[i], py[i]); }
            else { avg.lineTo(px[i], ay[i]); price.lineTo(px[i], py[i]); }
        }
        Paint avgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        avgPaint.setStyle(Paint.Style.STROKE);
        avgPaint.setStrokeWidth(Ui.dp(getContext(), 1.1f));
        avgPaint.setColor(Ui.GOLD);
        c.drawPath(avg, avgPaint);

        line.setColor(data.points.get(n - 1).price >= data.prevClose ? Ui.UP : Ui.DOWN);
        c.drawPath(price, line);
        dot.setColor(line.getColor());
        c.drawCircle(px[n - 1], py[n - 1], Ui.dp(getContext(), 2.4f), dot);

        if (selected >= 0 && selected < n) {
            float sx = px[selected], sy = py[selected];
            Paint cross = new Paint(Paint.ANTI_ALIAS_FLAG);
            cross.setStyle(Paint.Style.STROKE);
            cross.setStrokeWidth(Ui.dp(getContext(), 0.8f));
            cross.setColor(0x99AAB6C8);
            cross.setPathEffect(new DashPathEffect(new float[]{Ui.dp(getContext(), 3), Ui.dp(getContext(), 3)}, 0));
            c.drawLine(sx, top, sx, volBottom, cross);
            c.drawLine(left, sy, right, sy, cross);
            dot.setColor(line.getColor());
            c.drawCircle(sx, sy, Ui.dp(getContext(), 3.0f), dot);
            MinutePoint p = data.points.get(selected);
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(Ui.TEXT);
            String tip = p.time.substring(0, 2) + ":" + p.time.substring(2)
                    + "  " + String.format(Locale.CHINA, "%.2f", p.price)
                    + "  " + String.format(Locale.CHINA, "%+.2f%%", p.dayPct);
            float tw = text.measureText(tip);
            float tx = Math.max(left + tw / 2 + Ui.dp(getContext(), 4), Math.min(right - tw / 2 - Ui.dp(getContext(), 4), sx));
            Paint box = new Paint(Paint.ANTI_ALIAS_FLAG);
            box.setColor(0xE61A2230);
            c.drawRoundRect(tx - tw / 2 - Ui.dp(getContext(), 7), top + Ui.dp(getContext(), 4),
                    tx + tw / 2 + Ui.dp(getContext(), 7), top + Ui.dp(getContext(), 24),
                    Ui.dp(getContext(), 5), Ui.dp(getContext(), 5), box);
            c.drawText(tip, tx, top + Ui.dp(getContext(), 17), text);
        }

        // 时间刻度
        String[] labels = {"09:30", "10:30", "11:30/13:00", "14:00", "15:00"};
        int[] ids = {0, Math.round((n - 1) * 0.25f), Math.round((n - 1) * 0.5f),
                Math.round((n - 1) * 0.75f), n - 1};
        text.setColor(Ui.MUTED);
        text.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < ids.length; i++) {
            float tx = px[Math.max(0, Math.min(n - 1, ids[i]))];
            if (i == 0) { text.setTextAlign(Paint.Align.LEFT); tx = left - Ui.dp(getContext(), 6); }
            else if (i == ids.length - 1) { text.setTextAlign(Paint.Align.RIGHT); tx = right + Ui.dp(getContext(), 6); }
            else text.setTextAlign(Paint.Align.CENTER);
            c.drawText(labels[i], tx, getHeight() - Ui.dp(getContext(), 5), text);
        }
    }
}

final class MoneyFlowView extends View {
    interface OnFlowSelect { void onSelect(int index, MinutePoint p); }

    private MinuteData data;
    private int selected = -1;
    private OnFlowSelect selectListener;
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);

    MoneyFlowView(Context c) {
        super(c);
        line.setColor(0xFF2A3443);
        line.setStrokeWidth(Ui.dp(c, 0.7f));
    }

    void setData(MinuteData d) {
        data = d;
        selected = -1;
        invalidate();
    }

    void setOnFlowSelect(OnFlowSelect l) {
        selectListener = l;
    }

    void setSelected(int index) {
        selected = index;
        invalidate();
    }

    @Override
    public boolean onTouchEvent(android.view.MotionEvent e) {
        if (data == null || data.points.size() < 2) return false;
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        if (e.getAction() == android.view.MotionEvent.ACTION_DOWN
                || e.getAction() == android.view.MotionEvent.ACTION_MOVE) {
            float left = Ui.dp(getContext(), 43);
            float right = getWidth() - Ui.dp(getContext(), 49);
            float x = Math.max(left, Math.min(right, e.getX()));
            int idx = Math.round((x - left) / Math.max(1, right - left) * (data.points.size() - 1));
            idx = Math.max(0, Math.min(data.points.size() - 1, idx));
            selected = idx;
            if (selectListener != null) selectListener.onSelect(idx, data.points.get(idx));
            invalidate();
            return true;
        }
        if (e.getAction() == android.view.MotionEvent.ACTION_UP
                || e.getAction() == android.view.MotionEvent.ACTION_CANCEL) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
            return true;
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (data == null || data.points.size() < 2) return;
        float left = Ui.dp(getContext(), 43);
        float right = getWidth() - Ui.dp(getContext(), 49);
        float mid = getHeight() / 2f;
        c.drawLine(left, mid, right, mid, line);
        int n = data.points.size();
        double max = 1;
        for (MinutePoint p : data.points) max = Math.max(max, Math.abs(p.flow));
        float span = right - left;
        float bw = Math.max(1f, span / n * 0.58f);
        for (int i = 0; i < n; i++) {
            MinutePoint p = data.points.get(i);
            float h = (float) (Math.sqrt(Math.abs(p.flow) / max) * (getHeight() * 0.42f));
            if (h < 1) h = 1;
            float x = left + span * i / (n - 1f);
            bar.setColor(p.flow >= 0 ? 0xCCFF5252 : 0xCC1EC98A);
            if (p.flow >= 0) c.drawRect(x - bw / 2, mid - h, x + bw / 2, mid, bar);
            else c.drawRect(x - bw / 2, mid, x + bw / 2, mid + h, bar);
        }
        if (selected >= 0 && selected < n) {
            float x = left + span * selected / (n - 1f);
            Paint cross = new Paint(Paint.ANTI_ALIAS_FLAG);
            cross.setColor(0x99AAB6C8);
            cross.setStrokeWidth(Ui.dp(getContext(), 0.8f));
            cross.setPathEffect(new DashPathEffect(new float[]{Ui.dp(getContext(), 3), Ui.dp(getContext(), 3)}, 0));
            c.drawLine(x, 0, x, getHeight(), cross);
            MinutePoint p = data.points.get(selected);
            String tip = String.format(Locale.CHINA, "%s %s", p.time.substring(0, 2) + ":" + p.time.substring(2),
                    p.flow == 0 ? "0" : (p.flow > 0 ? "+" : "-") + Repo.trimNum(Math.abs(p.flow)));
            Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
            t.setColor(Ui.GOLD);
            t.setTextSize(Ui.dp(getContext(), 8));
            t.setTextAlign(Paint.Align.CENTER);
            float tw = t.measureText(tip);
            float tx = Math.max(left + tw / 2, Math.min(right - tw / 2, x));
            c.drawText(tip, tx, Ui.dp(getContext(), 10), t);
        }
    }
}

final class KLineChartView extends View {
    interface OnCandleSelect { void onSelect(Candle c); }

    private List<Candle> candles = new ArrayList<>();
    private int selected = -1;
    private OnCandleSelect selectListener;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);

    KLineChartView(Context c) {
        super(c);
        p.setStrokeCap(Paint.Cap.ROUND);
        grid.setColor(0xFF222B39);
        grid.setStrokeWidth(Ui.dp(c, 0.6f));
        text.setColor(Ui.MUTED);
        text.setTextSize(Ui.dp(c, 9));
        setClickable(true);
    }

    void setData(List<Candle> list) {
        candles = list == null ? new ArrayList<Candle>() : list;
        selected = -1;
        invalidate();
    }

    void setOnCandleSelect(OnCandleSelect l) {
        selectListener = l;
    }

    @Override
    public boolean onTouchEvent(android.view.MotionEvent e) {
        if (candles.size() < 2) return false;
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        if (e.getAction() == android.view.MotionEvent.ACTION_DOWN
                || e.getAction() == android.view.MotionEvent.ACTION_MOVE) {
            int n = Math.min(72, candles.size());
            float left = Ui.dp(getContext(), 5);
            float right = getWidth() - Ui.dp(getContext(), 44);
            float slot = (right - left) / n;
            int idx = (int) ((e.getX() - left) / Math.max(1, slot));
            idx = Math.max(0, Math.min(n - 1, idx));
            selected = idx;
            Candle c = candles.get(candles.size() - n + idx);
            if (selectListener != null) selectListener.onSelect(c);
            invalidate();
            return true;
        }
        if (e.getAction() == android.view.MotionEvent.ACTION_UP
                || e.getAction() == android.view.MotionEvent.ACTION_CANCEL) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
            return true;
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (candles.size() < 2) {
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(Ui.MUTED);
            c.drawText("K线数据加载中…", getWidth() / 2f, getHeight() / 2f, text);
            return;
        }
        int n = Math.min(72, candles.size());
        List<Candle> list = candles.subList(candles.size() - n, candles.size());
        float left = Ui.dp(getContext(), 5);
        float right = getWidth() - Ui.dp(getContext(), 44);
        float top = Ui.dp(getContext(), 7);
        float bottom = getHeight() - Ui.dp(getContext(), 23);
        float priceBottom = top + (bottom - top) * 0.72f;
        float volTop = priceBottom + Ui.dp(getContext(), 7);
        float volBottom = bottom;

        double hi = -Double.MAX_VALUE, lo = Double.MAX_VALUE, maxVol = 1;
        for (Candle k : list) {
            hi = Math.max(hi, Math.max(k.high, k.close));
            lo = Math.min(lo, Math.min(k.low, k.close));
            maxVol = Math.max(maxVol, k.volume);
        }
        double pad = Math.max((hi - lo) * 0.08, 0.01);
        hi += pad;
        lo -= pad;
        double range = hi - lo;
        if (range <= 0) return;

        for (int i = 0; i < 4; i++) {
            float y = top + (priceBottom - top) * i / 3f;
            double v = hi - range * i / 3.0;
            c.drawLine(left, y, right, y, grid);
            text.setTextAlign(Paint.Align.LEFT);
            text.setColor(Ui.MUTED);
            c.drawText(String.format(Locale.CHINA, "%.2f", v), right + Ui.dp(getContext(), 5),
                    y + Ui.dp(getContext(), 3), text);
        }

        float slot = (right - left) / n;
        float bw = Math.max(1.4f, slot * 0.58f);
        for (int i = 0; i < n; i++) {
            Candle k = list.get(i);
            float x = left + slot * i + slot / 2;
            boolean up = k.close >= k.open;
            p.setColor(up ? Ui.UP : Ui.DOWN);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Ui.dp(getContext(), 1.1f));
            float yh = y(k.high, hi, range, top, priceBottom);
            float yl = y(k.low, hi, range, top, priceBottom);
            c.drawLine(x, yh, x, yl, p);
            p.setStyle(Paint.Style.FILL);
            float yo = y(k.open, hi, range, top, priceBottom);
            float yc = y(k.close, hi, range, top, priceBottom);
            float topY = Math.min(yo, yc);
            float botY = Math.max(yo, yc);
            if (botY - topY < 1) botY = topY + 1;
            c.drawRect(x - bw / 2, topY, x + bw / 2, botY, p);

            float vh = (float) (k.volume / maxVol * (volBottom - volTop));
            if (vh < 1) vh = 1;
            p.setColor(up ? 0xAAFF5252 : 0xAA1EC98A);
            c.drawRect(x - bw / 2, volBottom - vh, x + bw / 2, volBottom, p);
        }

        drawMa(c, list, 5, 0xFFF5A623, left, slot, hi, range, top, priceBottom);
        drawMa(c, list, 10, 0xFF4FD1C5, left, slot, hi, range, top, priceBottom);
        drawMa(c, list, 20, 0xFFA78BFA, left, slot, hi, range, top, priceBottom);

        // 底部时间轴
        String first = axisDate(list.get(0).date);
        String mid = axisDate(list.get(n / 2).date);
        String last = axisDate(list.get(n - 1).date);
        text.setTextSize(Ui.dp(getContext(), 8));
        text.setColor(Ui.MUTED);
        text.setTextAlign(Paint.Align.LEFT);
        c.drawText(first, left, getHeight() - Ui.dp(getContext(), 4), text);
        text.setTextAlign(Paint.Align.CENTER);
        c.drawText(mid, (left + right) / 2, getHeight() - Ui.dp(getContext(), 4), text);
        text.setTextAlign(Paint.Align.RIGHT);
        c.drawText(last, right, getHeight() - Ui.dp(getContext(), 4), text);
        text.setTextSize(Ui.dp(getContext(), 9));

        if (selected >= 0 && selected < n) {
            Candle k = list.get(selected);
            float x = left + slot * selected + slot / 2;
            float yc = y(k.close, hi, range, top, priceBottom);
            Paint cross = new Paint(Paint.ANTI_ALIAS_FLAG);
            cross.setStyle(Paint.Style.STROKE);
            cross.setStrokeWidth(Ui.dp(getContext(), 0.8f));
            cross.setColor(0x99AAB6C8);
            cross.setPathEffect(new DashPathEffect(new float[]{Ui.dp(getContext(), 3), Ui.dp(getContext(), 3)}, 0));
            c.drawLine(x, top, x, volBottom, cross);
            c.drawLine(left, yc, right, yc, cross);
            String tag = String.format(Locale.CHINA, "%.2f", k.close);
            float tw = text.measureText(tag) + Ui.dp(getContext(), 10);
            Paint box = new Paint(Paint.ANTI_ALIAS_FLAG);
            box.setColor(0xE62A3443);
            c.drawRoundRect(right - tw - Ui.dp(getContext(), 2), yc - Ui.dp(getContext(), 8),
                    right - Ui.dp(getContext(), 2), yc + Ui.dp(getContext(), 8),
                    Ui.dp(getContext(), 4), Ui.dp(getContext(), 4), box);
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(Ui.TEXT);
            c.drawText(tag, right - tw / 2 - Ui.dp(getContext(), 2), yc + Ui.dp(getContext(), 3), text);
        }
    }

    private String axisDate(String d) {
        if (d == null) return "";
        if (d.contains(":")) return d.length() >= 16 ? d.substring(5, 16) : d;
        return d.length() >= 10 ? d.substring(5) : d;
    }

    private float y(double v, double hi, double range, float top, float bottom) {
        return (float) (top + (hi - v) / range * (bottom - top));
    }

    private void drawMa(Canvas c, List<Candle> list, int period, int color,
                        float left, float slot, double hi, double range, float top, float bottom) {
        if (list.size() < period) return;
        Path path = new Path();
        boolean first = true;
        double sum = 0;
        for (int i = 0; i < list.size(); i++) {
            sum += list.get(i).close;
            if (i >= period) sum -= list.get(i - period).close;
            if (i >= period - 1) {
                float x = left + slot * i + slot / 2;
                float yy = y(sum / period, hi, range, top, bottom);
                if (first) { path.moveTo(x, yy); first = false; }
                else path.lineTo(x, yy);
            }
        }
        Paint ma = new Paint(Paint.ANTI_ALIAS_FLAG);
        ma.setStyle(Paint.Style.STROKE);
        ma.setStrokeWidth(Ui.dp(getContext(), 1.25f));
        ma.setColor(color);
        c.drawPath(path, ma);
    }
}

final class SparkView extends View {
    private List<Double> data = new ArrayList<>();
    private double prevClose = Double.NaN;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    SparkView(Context c) {
        super(c);
    }

    void setData(List<Double> list, double prev) {
        data = list == null ? new ArrayList<Double>() : list;
        prevClose = prev;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (data.size() < 2) {
            p.setColor(0xFF2A3443);
            p.setStrokeWidth(Ui.dp(getContext(), 1));
            c.drawLine(0, getHeight() / 2f, getWidth(), getHeight() / 2f, p);
            return;
        }
        double hi = -Double.MAX_VALUE, lo = Double.MAX_VALUE;
        for (double v : data) { hi = Math.max(hi, v); lo = Math.min(lo, v); }
        double range = Math.max(hi - lo, 0.001);
        float left = Ui.dp(getContext(), 2), right = getWidth() - Ui.dp(getContext(), 2);
        float top = Ui.dp(getContext(), 4), bottom = getHeight() - Ui.dp(getContext(), 4);
        boolean up = data.get(data.size() - 1) >= prevClose;
        int color = up ? Ui.UP : Ui.DOWN;
        Path path = new Path();
        float[] xs = new float[data.size()];
        float[] ys = new float[data.size()];
        for (int i = 0; i < data.size(); i++) {
            xs[i] = left + (right - left) * i / (data.size() - 1f);
            ys[i] = (float) (bottom - (data.get(i) - lo) / range * (bottom - top));
            if (i == 0) path.moveTo(xs[i], ys[i]); else path.lineTo(xs[i], ys[i]);
        }
        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Ui.dp(getContext(), 1.2f));
        line.setColor(color);
        c.drawPath(path, line);
        Path area = new Path(path);
        area.lineTo(xs[xs.length - 1], bottom);
        area.lineTo(xs[0], bottom);
        area.close();
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(color & 0x22FFFFFF);
        c.drawPath(area, fill);
        if (prevClose > 0) {
            float y = (float) (bottom - (prevClose - lo) / range * (bottom - top));
            if (y >= top && y <= bottom) {
                Paint dashed = new Paint(Paint.ANTI_ALIAS_FLAG);
                dashed.setColor(0x556B7788);
                dashed.setStrokeWidth(Ui.dp(getContext(), 0.6f));
                dashed.setPathEffect(new DashPathEffect(new float[]{Ui.dp(getContext(), 2), Ui.dp(getContext(), 3)}, 0));
                c.drawLine(left, y, right, y, dashed);
            }
        }
    }
}
