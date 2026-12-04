package com.dsh.aidingpan;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LhbDetailActivity extends Activity {

    private String code = "";
    private String name = "";
    private String date = "";
    private LinearLayout body;
    private TextView title;
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Window w = getWindow();
        w.setStatusBarColor(Ui.BG);
        w.setNavigationBarColor(Ui.NAV);
        code = getIntent().getStringExtra("code");
        name = getIntent().getStringExtra("name");
        date = getIntent().getStringExtra("date");
        if (code == null) code = "";
        if (name == null) name = "";
        if (date == null || date.isEmpty()) date = Repo.dateTrade();
        build();
        load();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
    }

    private void build() {
        LinearLayout root = Ui.col(this);
        root.setBackgroundColor(Ui.BG);
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout page = Ui.col(this);
        page.setPadding(Ui.dp(this, 18), Ui.dp(this, 12), Ui.dp(this, 18), Ui.dp(this, 28));

        LinearLayout top = Ui.row(this);
        TextView back = Ui.tv(this, "‹", 30, Ui.TEXT, false);
        back.setGravity(Gravity.CENTER);
        top.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 40)));
        Ui.click(back, new Runnable() {
            public void run() { finish(); }
        });
        LinearLayout head = Ui.col(this);
        title = Ui.bold(this, name.isEmpty() ? "龙虎榜详情" : name, 19, Ui.TEXT);
        head.addView(title);
        TextView sub = Ui.tv(this, code + " · " + date, 10, Ui.MUTED, false);
        Ui.copyCodeOnLongClick(this, sub, code);
        sub.setPadding(0, Ui.dp(this, 3), 0, 0);
        head.addView(sub);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.leftMargin = Ui.dp(this, 4);
        top.addView(head, hlp);
        page.addView(top);

        body = Ui.col(this);
        page.addView(body);
        sv.addView(page, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        showLoading();
    }

    private void showLoading() {
        body.removeAllViews();
        LinearLayout card = Ui.card(this);
        TextView t = Ui.tv(this, "正在读取买入 / 卖出席位…", 12, Ui.SUB, false);
        t.setGravity(Gravity.CENTER);
        card.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 100)));
        body.addView(card);
    }

    private void load() {
        io.execute(new Runnable() {
            public void run() {
                LhbDetail d = null;
                String err = "";
                try {
                    d = Repo.loadLhbDetail(code, date);
                } catch (Throwable e) {
                    err = e.getMessage();
                }
                final LhbDetail detail = d;
                final String error = err;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (detail == null) showError(error);
                        else render(detail);
                    }
                });
            }
        });
    }

    private void showError(String e) {
        body.removeAllViews();
        TextView t = Ui.tv(this, "席位详情暂不可用" + (e == null || e.isEmpty() ? "" : "：" + e),
                12, Ui.SUB, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(this, 30), 0, Ui.dp(this, 20));
        body.addView(t);
        TextView retry = Ui.action(this, "重试");
        retry.setGravity(Gravity.CENTER);
        body.addView(retry, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Ui.click(retry, new Runnable() {
            public void run() { load(); }
        });
    }

    private void render(LhbDetail d) {
        title.setText(d.name.isEmpty() ? name : d.name);
        body.removeAllViews();

        LinearLayout hero = Ui.card(this);
        LinearLayout p = Ui.row(this);
        p.setGravity(Gravity.BOTTOM);
        p.addView(Ui.bold(this, Ui.price(d.price), 30, Ui.pctColor(d.pct)));
        TextView pc = Ui.bold(this, "  " + Ui.pct(d.pct), 14, Ui.pctColor(d.pct));
        pc.setPadding(0, 0, 0, Ui.dp(this, 3));
        p.addView(pc);
        View sp = new View(this);
        p.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        p.addView(Ui.pill(this, "开盘啦", Ui.GOLD, Ui.GOLD_BG));
        hero.addView(p);
        LinearLayout stats = Ui.row(this);
        stats.setPadding(0, Ui.dp(this, 12), 0, 0);
        stats.setBaselineAligned(false);
        stats.addView(stat("净买入", Ui.money(d.netBuy), Ui.pctColor(d.netBuy)),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        stats.addView(stat("买入合计", Ui.money(d.buyTotal), Ui.UP),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        stats.addView(stat("卖出合计", Ui.money(d.sellTotal), Ui.DOWN),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        stats.addView(stat("换手", String.format(Locale.CHINA, "%.2f%%", d.turnoverRatio), Ui.TEXT),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        hero.addView(stats);
        TextView meta = Ui.tv(this, "流通 " + (d.circulation > 0 ? String.format(Locale.CHINA, "%.2f亿", d.circulation) : "—")
                + " · 历史上榜 " + d.times + " 次 · 数据为公开龙虎榜", 9.5f, Ui.MUTED, false);
        meta.setPadding(0, Ui.dp(this, 9), 0, 0);
        hero.addView(meta);
        body.addView(hero);

        body.addView(Ui.spacer(this, 14));
        addSeatCard("买入席位", d.buySeats, true);
        body.addView(Ui.spacer(this, 14));
        addSeatCard("卖出席位", d.sellSeats, false);

        TextView dis = Ui.tv(this, "席位名称来自开盘啦公开龙虎榜，营业部与游资标记仅供参考。", 9.5f, Ui.MUTED, false);
        dis.setPadding(0, Ui.dp(this, 10), 0, 0);
        body.addView(dis);
    }

    private void addSeatCard(String title, List<SeatRow> seats, boolean buySide) {
        LinearLayout card = Ui.card(this);
        LinearLayout h = Ui.row(this);
        h.addView(Ui.bold(this, title, 15, Ui.TEXT));
        View gap = new View(this);
        h.addView(gap, new LinearLayout.LayoutParams(0, 1, 1f));
        h.addView(Ui.tv(this, seats.size() + " 家", 10, Ui.MUTED, false));
        card.addView(h);
        if (seats.isEmpty()) {
            TextView e = Ui.tv(this, "暂无席位数据", 11, Ui.MUTED, false);
            e.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 2));
            card.addView(e);
            body.addView(card);
            return;
        }
        LinearLayout head = Ui.row(this);
        head.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 4));
        head.addView(Ui.tv(this, "营业部", 9, Ui.MUTED, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(Ui.tv(this, buySide ? "买入" : "卖出", 9, Ui.MUTED, false));
        card.addView(head);
        for (int i = 0; i < seats.size(); i++) {
            SeatRow s = seats.get(i);
            LinearLayout row = Ui.row(this);
            row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            TextView rank = Ui.bold(this, String.valueOf(i + 1), 9, i == 0 ? Ui.GOLD : Ui.MUTED);
            rank.setWidth(Ui.dp(this, 18));
            row.addView(rank);
            LinearLayout nameBox = Ui.col(this);
            TextView n = Ui.tv(this, s.name, 11, Ui.TEXT, false);
            n.setMaxLines(2);
            nameBox.addView(n);
            if (!s.tags.isEmpty()) {
                LinearLayout tagRow = Ui.row(this);
                tagRow.setPadding(0, Ui.dp(this, 3), 0, 0);
                for (int ti = 0; ti < Math.min(3, s.tags.size()); ti++) {
                    TextView tag = Ui.pill(this, s.tags.get(ti), Ui.GOLD, Ui.GOLD_BG);
                    LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    tlp.rightMargin = Ui.dp(this, 4);
                    tagRow.addView(tag, tlp);
                }
                nameBox.addView(tagRow);
            }
            row.addView(nameBox, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout nums = Ui.col(this);
            nums.setGravity(Gravity.END);
            nums.addView(Ui.bold(this, Ui.money(buySide ? s.buy : s.sell), 11,
                    buySide ? Ui.UP : Ui.DOWN));
            nums.addView(Ui.tv(this, "买 " + Ui.money(s.buy) + "  卖 " + Ui.money(s.sell), 8, Ui.MUTED, false));
            row.addView(nums);
            card.addView(row);
            if (i < seats.size() - 1) {
                card.addView(Ui.line(this), new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)));
            }
        }
        body.addView(card);
    }

    private View stat(String label, String value, int color) {
        LinearLayout c = Ui.col(this);
        c.addView(Ui.tv(this, label, 9, Ui.SUB, false));
        TextView v = Ui.bold(this, value, 12, color);
        v.setPadding(0, Ui.dp(this, 4), 0, 0);
        c.addView(v);
        return c;
    }
}
