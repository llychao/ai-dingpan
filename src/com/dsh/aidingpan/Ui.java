package com.dsh.aidingpan;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

final class Ui {

    static final int BG = 0xFF070A0F;
    static final int NAV = 0xFF080C12;
    static final int CARD = 0xFF10151F;
    static final int CARD2 = 0xFF141A26;
    static final int LINE = 0xFF202836;
    static final int TEXT = 0xFFF3F5F8;
    static final int SUB = 0xFF9AA4B4;
    static final int MUTED = 0xFF657083;
    static final int GOLD = 0xFFF0B44C;
    static final int GOLD_BG = 0xFF2A2113;
    static final int UP = 0xFFFF5252;
    static final int DOWN = 0xFF1EC98A;
    static final int BLUE = 0xFF61A8FF;
    static final int RED_BG = 0xFF301619;
    static final int GREEN_BG = 0xFF102A22;

    private Ui() { }

    static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    static TextView tv(Context c, String text, float sp, int color, boolean bold) {
        TextView v = new TextView(c);
        v.setText(text);
        v.setTextSize(sp);
        v.setTextColor(color);
        v.setIncludeFontPadding(false);
        v.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif",
                bold ? Typeface.BOLD : Typeface.NORMAL));
        v.setLineSpacing(dp(c, 2), 1.08f);
        return v;
    }

    static TextView bold(Context c, String text, float sp, int color) {
        return tv(c, text, sp, color, true);
    }

    static LinearLayout col(Context c) {
        LinearLayout v = new LinearLayout(c);
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }

    static LinearLayout row(Context c) {
        LinearLayout v = new LinearLayout(c);
        v.setOrientation(LinearLayout.HORIZONTAL);
        v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }

    static GradientDrawable bg(int fill, int radiusDp, Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    static GradientDrawable bg(int fill, int radiusDp, int stroke, int swDp, Context c) {
        GradientDrawable g = bg(fill, radiusDp, c);
        g.setStroke(dp(c, swDp), stroke);
        return g;
    }

    static LinearLayout card(Context c) {
        LinearLayout v = col(c);
        v.setPadding(dp(c, 16), dp(c, 16), dp(c, 16), dp(c, 16));
        v.setBackground(bg(CARD, 18, LINE, 1, c));
        return v;
    }

    static LinearLayout card2(Context c) {
        LinearLayout v = col(c);
        v.setPadding(dp(c, 14), dp(c, 14), dp(c, 14), dp(c, 14));
        v.setBackground(bg(CARD2, 14, 0, 0, c));
        return v;
    }

    static View line(Context c) {
        View v = new View(c);
        v.setBackgroundColor(LINE);
        return v;
    }

    static View spacer(Context c, int h) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(c, h)));
        return v;
    }

    static void margins(View v, int l, int t, int r, int b) {
        ViewGroup.LayoutParams p = v.getLayoutParams();
        if (p instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) p;
            m.setMargins(dp(v.getContext(), l), dp(v.getContext(), t),
                    dp(v.getContext(), r), dp(v.getContext(), b));
        }
    }

    static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    static LinearLayout.LayoutParams lpw(float weight) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
    }

    static LinearLayout.LayoutParams lpwMat(float weight) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight);
    }

    static String pct(double v) {
        if (Double.isNaN(v)) return "—";
        return String.format(Locale.CHINA, "%+.2f%%", v);
    }

    static String pctAbs(double v) {
        if (Double.isNaN(v)) return "—";
        return String.format(Locale.CHINA, "%.2f%%", Math.abs(v));
    }

    static int pctColor(double v) {
        if (v > 0.0001) return UP;
        if (v < -0.0001) return DOWN;
        return SUB;
    }

    static String price(double v) {
        if (Double.isNaN(v) || v <= 0) return "—";
        if (v >= 10000) return String.format(Locale.CHINA, "%.0f", v);
        return String.format(Locale.CHINA, "%.2f", v);
    }

    static String amount(double yi) {
        if (Double.isNaN(yi) || yi <= 0) return "—";
        if (yi >= 10000) return String.format(Locale.CHINA, "%.2f万亿", yi / 10000);
        return String.format(Locale.CHINA, "%.0f亿", yi);
    }

    static String money(double yuan) {
        if (Double.isNaN(yuan)) return "—";
        double a = Math.abs(yuan);
        if (a >= 1e8) return String.format(Locale.CHINA, "%.2f亿", yuan / 1e8);
        if (a >= 1e4) return String.format(Locale.CHINA, "%.0f万", yuan / 1e4);
        return String.format(Locale.CHINA, "%.0f", yuan);
    }

    static TextView pill(Context c, String text, int color, int fill) {
        TextView v = tv(c, text, 10, color, true);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(c, 6), dp(c, 3), dp(c, 6), dp(c, 3));
        v.setBackground(bg(fill, 6, c));
        return v;
    }

    static void click(View v, final Runnable r) {
        v.setClickable(true);
        v.setFocusable(true);
        v.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) {
                if (r != null) r.run();
            }
        });
    }

    /** 长按复制股票代码,复制后 Toast 提示。可传入带前缀的文本,会自动提取 6 位代码。 */
    static void copyCodeOnLongClick(final Context c, View v, final String text) {
        v.setLongClickable(true);
        v.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View x) {
                String code = text;
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\d{6}").matcher(text);
                if (m.find()) code = m.group();
                try {
                    ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("股票代码", code));
                        android.widget.Toast.makeText(c, "已复制代码 " + code, android.widget.Toast.LENGTH_SHORT).show();
                    }
                } catch (Throwable e) {
                    android.widget.Toast.makeText(c, "复制失败", android.widget.Toast.LENGTH_SHORT).show();
                }
                return true;
            }
        });
    }

    static View hDivider(Context c, int topBottom) {
        View v = line(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 1)));
        return v;
    }

    static LinearLayout emptyCardError(Context c, String title, String desc, final Runnable retry) {
        LinearLayout card = card(c);
        TextView t = bold(c, title, 15, TEXT);
        t.setGravity(Gravity.CENTER);
        card.addView(t);
        TextView d = tv(c, desc, 11.5f, SUB, false);
        d.setGravity(Gravity.CENTER);
        d.setPadding(0, dp(c, 7), 0, dp(c, 12));
        card.addView(d);
        if (retry != null) {
            TextView b = action(c, "重试");
            b.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.gravity = Gravity.CENTER_HORIZONTAL;
            card.addView(b, lp);
            click(b, retry);
        }
        return card;
    }

    static TextView action(Context c, String text) {
        TextView v = tv(c, text, 12, GOLD, true);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(c, 10), dp(c, 7), dp(c, 10), dp(c, 7));
        v.setBackground(bg(GOLD_BG, 8, 0x336B5426, 1, c));
        return v;
    }

    static TextView ghostAction(Context c, String text) {
        TextView v = tv(c, text, 12, 0xFFCED5E0, false);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(c, 10), dp(c, 7), dp(c, 10), dp(c, 7));
        v.setBackground(bg(0xFF171E2A, 8, LINE, 1, c));
        return v;
    }

    /** 底部导航线性图标。 */
    static final class NavIcon extends View {
        static final int TARGET = 0, RADAR = 1, STAR = 2, LIVE = 3, BARS = 4, GEAR = 5;
        private final int kind;
        private int color = MUTED;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        NavIcon(Context c, int kind) {
            super(c);
            this.kind = kind;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(dp(c, 1.6f));
        }

        void setColor(int c) {
            color = c;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f;
            float r = Math.min(w, h) * 0.34f;
            p.setColor(color);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(getContext(), 1.6f));
            if (kind == TARGET) {
                canvas.drawCircle(cx, cy, r, p);
                canvas.drawCircle(cx, cy, r * 0.55f, p);
                p.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx, cy, r * 0.15f, p);
            } else if (kind == RADAR) {
                canvas.drawCircle(cx, cy, r, p);
                canvas.drawCircle(cx, cy, r * 0.55f, p);
                canvas.drawLine(cx, cy, cx + r * 0.72f, cy - r * 0.72f, p);
                p.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx, cy, dp(getContext(), 1.7f), p);
            } else if (kind == STAR) {
                Path path = new Path();
                for (int i = 0; i < 10; i++) {
                    double a = -Math.PI / 2 + i * Math.PI / 5;
                    float rr = (i % 2 == 0) ? r : r * 0.44f;
                    float x = cx + (float) Math.cos(a) * rr;
                    float y = cy + (float) Math.sin(a) * rr;
                    if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
                }
                path.close();
                canvas.drawPath(path, p);
            } else if (kind == LIVE) {
                Path path = new Path();
                path.moveTo(cx - r * 0.95f, cy - r * 0.26f);
                path.lineTo(cx - r * 0.95f, cy + r * 0.30f);
                path.lineTo(cx - r * 0.38f, cy + r * 0.36f);
                path.lineTo(cx + r * 0.28f, cy + r * 0.86f);
                path.lineTo(cx + r * 0.28f, cy - r * 0.86f);
                path.lineTo(cx - r * 0.38f, cy - r * 0.36f);
                path.close();
                canvas.drawPath(path, p);
                canvas.drawLine(cx + r * 0.48f, cy - r * 0.48f, cx + r * 0.82f, cy - r * 0.16f, p);
                canvas.drawLine(cx + r * 0.82f, cy - r * 0.16f, cx + r * 0.48f, cy + r * 0.16f, p);
            } else if (kind == BARS) {
                float base = cy + r;
                canvas.drawLine(cx - r * 0.9f, base, cx + r * 0.9f, base, p);
                canvas.drawLine(cx - r * 0.55f, base - dp(getContext(), 2), cx - r * 0.55f, cy - r * 0.1f, p);
                canvas.drawLine(cx, base - dp(getContext(), 2), cx, cy - r * 0.85f, p);
                canvas.drawLine(cx + r * 0.55f, base - dp(getContext(), 2), cx + r * 0.55f, cy + r * 0.35f, p);
            } else if (kind == GEAR) {
                canvas.drawCircle(cx, cy, r * 0.62f, p);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    canvas.drawLine(cx + (float) Math.cos(a) * r * 0.78f,
                            cy + (float) Math.sin(a) * r * 0.78f,
                            cx + (float) Math.cos(a) * r * 1.03f,
                            cy + (float) Math.sin(a) * r * 1.03f, p);
                }
                p.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx, cy, r * 0.18f, p);
            }
        }
    }

    /** 支持下拉刷新的 ScrollView，用于所有主页面。 */
    static final class PullScrollView extends ScrollView {
        interface OnRefresh { void onRefresh(); }
        private OnRefresh listener;
        private float downY = -1;
        private float pull;
        private boolean tracking;
        private boolean refreshing;
        private boolean refreshEnabled = true;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        PullScrollView(Context c) {
            super(c);
            setFillViewport(true);
            setVerticalScrollBarEnabled(false);
            setOverScrollMode(OVER_SCROLL_NEVER);
        }

        void setOnRefresh(OnRefresh l) {
            listener = l;
        }

        void setRefreshEnabled(boolean enabled) {
            refreshEnabled = enabled;
            if (!enabled) {
                pull = 0;
                refreshing = false;
                invalidate();
            }
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                downY = e.getY();
                tracking = refreshEnabled && getScrollY() <= 0 && !refreshing;
                pull = 0;
            } else if (tracking) {
                float dy = e.getY() - downY;
                if (dy > 0 && getScrollY() <= 0) {
                    pull = Math.min(dy, dp(getContext(), 96));
                    invalidate();
                }
                if (e.getAction() == MotionEvent.ACTION_UP
                        || e.getAction() == MotionEvent.ACTION_CANCEL) {
                    if (pull > dp(getContext(), 52) && listener != null) {
                        refreshing = true;
                        listener.onRefresh();
                        postDelayed(new Runnable() {
                            public void run() {
                                refreshing = false;
                                invalidate();
                            }
                        }, 800);
                    }
                    pull = 0;
                    tracking = false;
                    invalidate();
                }
            }
            return super.dispatchTouchEvent(e);
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            if (!refreshEnabled || (pull <= 0 && !refreshing)) return;
            float h = dp(getContext(), 30);
            float top = dp(getContext(), 8);
            float left = (getWidth() - dp(getContext(), 116)) / 2f;
            float right = left + dp(getContext(), 116);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xEE151B26);
            RectF box = new RectF(left, top, right, top + h);
            canvas.drawRoundRect(box, h / 2f, h / 2f, paint);
            String text = refreshing ? "刷新中…"
                    : (pull > dp(getContext(), 52) ? "松开刷新" : "下拉刷新");
            paint.setColor(0xFFB9C2D0);
            paint.setTextSize(dp(getContext(), 10));
            paint.setTextAlign(Paint.Align.CENTER);
            Paint.FontMetrics fm = paint.getFontMetrics();
            float baseline = top + h / 2f - (fm.ascent + fm.descent) / 2f;
            canvas.drawText(text, getWidth() / 2f, baseline, paint);
        }
    }

    /** 固定顶栏搜索图标。 */
    static final class SearchView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        SearchView(Context c) {
            super(c);
            setClickable(true);
            setContentDescription("搜索");
        }
        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx = getWidth() * 0.44f, cy = getHeight() * 0.42f;
            float r = Math.min(getWidth(), getHeight()) * 0.18f;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(getContext(), 1.8f));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(SUB);
            canvas.drawCircle(cx, cy, r, p);
            canvas.drawLine(cx + r * 0.72f, cy + r * 0.72f,
                    cx + r * 1.9f, cy + r * 1.9f, p);
        }
    }

    /** 可旋转的刷新图标。 */
    static final class RefreshView extends View {
        private boolean loading;
        private float angle;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        RefreshView(Context c) {
            super(c);
            setClickable(true);
            setContentDescription("刷新");
        }

        void setLoading(boolean v) {
            if (loading == v) return;
            loading = v;
            if (loading) {
                angle = 0;
                postInvalidateOnAnimation();
            } else {
                invalidate();
            }
        }

        boolean isLoading() {
            return loading;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float r = Math.min(getWidth(), getHeight()) * 0.29f;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(getContext(), 1.8f));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(loading ? GOLD : SUB);
            canvas.save();
            canvas.rotate(angle, cx, cy);
            android.graphics.RectF box = new android.graphics.RectF(cx - r, cy - r, cx + r, cy + r);
            canvas.drawArc(box, -55, 255, false, p);
            float ax = cx + (float) Math.cos(Math.toRadians(-55)) * r;
            float ay = cy + (float) Math.sin(Math.toRadians(-55)) * r;
            p.setStyle(Paint.Style.FILL);
            canvas.drawCircle(ax, ay, dp(getContext(), 2.1f), p);
            canvas.restore();
            if (loading) {
                angle += 9;
                if (angle >= 360) angle -= 360;
                postInvalidateOnAnimation();
            }
        }
    }

    static int statusBar(Context c) {
        int id = c.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? c.getResources().getDimensionPixelSize(id) : dp(c, 24);
    }
}
