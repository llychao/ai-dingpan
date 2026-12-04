package com.dsh.aidingpan;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class StockDetailActivity extends Activity {

    private String code = "";
    private String name = "";
    private LinearLayout body;
    private LinearLayout heroHost;
    private LinearLayout minuteHost;
    private LinearLayout shortHost;
    private LinearLayout klineHost;
    private LinearLayout conceptHost;
    private TextView title;
    private TextView subtitle;
    private TextView watchBtn;

    private final ExecutorService io = Executors.newFixedThreadPool(4);
    private QuoteRow quote;
    private double mainFlow = Double.NaN;
    private String heroConcepts = "";
    private MinuteData minute;
    private KlineBundle klines;
    private int kType = 0;
    private KLineChartView klineChart;
    private TextView maText;
    private final TextView[] maItems = new TextView[3];
    private TextView ohlcText;
    private TextView klineHint;
    private TextView[] kTabs = new TextView[5];
    private TextView klineEmpty;
    private TextView minuteHover;
    private MinuteChartView minuteChart;
    private MoneyFlowView moneyFlowView;
    private int minuteSel = -1;
    private boolean shortExpanded = false;
    private LinearLayout shortRowsBox;
    private TextView shortFooter;
    private ConceptBundle concepts;
    private int conceptTab = 0;
    private boolean conceptExpanded = false;
    private LinearLayout conceptChips;
    private TextView conceptCount;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Window w = getWindow();
        w.setStatusBarColor(Ui.BG);
        w.setNavigationBarColor(Ui.NAV);
        code = getIntent().getStringExtra("code");
        name = getIntent().getStringExtra("name");
        if (code == null) code = "";
        if (name == null) name = "";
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
        Ui.PullScrollView sv = new Ui.PullScrollView(this);
        sv.setOnRefresh(new Ui.PullScrollView.OnRefresh() {
            public void onRefresh() {
                showLoading();
                load();
            }
        });
        LinearLayout page = Ui.col(this);
        page.setPadding(Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 18), Ui.dp(this, 28));

        LinearLayout top = Ui.row(this);
        top.setBackgroundColor(Ui.BG);
        top.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        TextView back = Ui.tv(this, "‹", 30, Ui.TEXT, false);
        back.setGravity(Gravity.CENTER);
        back.setPadding(0, 0, 0, 0);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 40));
        top.addView(back, blp);
        Ui.click(back, new Runnable() {
            public void run() { finish(); }
        });

        LinearLayout head = Ui.col(this);
        title = Ui.bold(this, name.isEmpty() ? "个股详情" : name, 20, Ui.TEXT);
        head.addView(title);
        LinearLayout codeRow = Ui.row(this);
        codeRow.setGravity(Gravity.CENTER_VERTICAL);
        codeRow.setPadding(0, Ui.dp(this, 3), 0, 0);
        TextView codeView = Ui.bold(this, code, 12, Ui.GOLD);
        codeView.setLetterSpacing(0.03f);
        codeView.setPadding(Ui.dp(this, 7), Ui.dp(this, 2), Ui.dp(this, 7), Ui.dp(this, 2));
        codeView.setBackground(Ui.bg(0xFF2A2113, 6, 0xFF5D4922, 1, this));
        codeRow.addView(codeView);
        subtitle = Ui.tv(this, " · " + market(), 10, Ui.MUTED, false);
        codeRow.addView(subtitle);
        TextView copy = Ui.tv(this, "复制代码", 9, Ui.BLUE, true);
        copy.setPadding(Ui.dp(this, 7), Ui.dp(this, 2), 0, Ui.dp(this, 2));
        Ui.click(copy, new Runnable() {
            public void run() { copyCode(); }
        });
        codeRow.addView(copy);
        Ui.copyCodeOnLongClick(this, codeRow, code);
        head.addView(codeRow);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.leftMargin = Ui.dp(this, 4);
        top.addView(head, hlp);

        View sp = new View(this);
        top.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        watchBtn = Ui.tv(this, "加自选", 12, Ui.GOLD, true);
        watchBtn.setGravity(Gravity.CENTER);
        watchBtn.setPadding(Ui.dp(this, 13), Ui.dp(this, 9), Ui.dp(this, 13), Ui.dp(this, 9));
        top.addView(watchBtn);
        top.setElevation(Ui.dp(this, 6));
        Ui.click(watchBtn, new Runnable() {
            public void run() { toggleWatch(); }
        });
        updateWatchButton();
        body = Ui.col(this);
        page.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        sv.addView(page, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(top, 0);
        root.addView(Ui.line(this), 1, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)));
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        showLoading();
    }

    private void copyCode() {
        android.content.ClipboardManager cm = (android.content.ClipboardManager)
                getSystemService(android.content.Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(android.content.ClipData.newPlainText("股票代码", code));
        Toast.makeText(this, "已复制 " + code, Toast.LENGTH_SHORT).show();
    }

    private void updateWatchButton() {
        if (watchBtn == null) return;
        boolean in = Repo.Store.watch(this).contains(code);
        watchBtn.setText(in ? "已在自选" : "加自选");
        watchBtn.setTextColor(in ? Ui.SUB : Ui.GOLD);
        watchBtn.setBackground(Ui.bg(in ? 0xFF1B2230 : 0xFF2A2113, 18,
                in ? Ui.LINE : 0xFF5D4922, 1, this));
    }

    private void toggleWatch() {
        boolean in = Repo.Store.watch(this).contains(code);
        if (in) {
            Repo.Store.removeWatch(this, code);
            Toast.makeText(this, "已移出自选", Toast.LENGTH_SHORT).show();
        } else {
            if (Repo.Store.addWatch(this, code)) {
                Toast.makeText(this, "已加入自选", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "添加失败，最多 30 只", Toast.LENGTH_SHORT).show();
            }
        }
        updateWatchButton();
    }

    private String market() {
        String c = code == null ? "" : code.toUpperCase(java.util.Locale.US);
        if (c.startsWith("SH")) return "SH";
        if (c.startsWith("SZ")) return "SZ";
        if (c.startsWith("BJ")) return "BJ";
        if (c.startsWith("6") || c.startsWith("5")) return "SH";
        if (c.startsWith("8") || c.startsWith("4") || c.startsWith("92")) return "BJ";
        return "SZ";
    }

    private void showLoading() {
        heroConcepts = "";
        body.removeAllViews();
        heroHost = addHost();
        minuteHost = addHost();
        shortHost = addHost();
        klineHost = addHost();
        conceptHost = addHost();
        fill(heroHost, loadingCard("行情加载中…", 74));
        fill(minuteHost, loadingCard("分时走势加载中…", 92));
        fill(shortHost, loadingCard("短线精灵加载中…", 54));
        fill(klineHost, loadingCard("K 线加载中…", 90));
        fill(conceptHost, loadingCard("所属概念加载中…", 64));
        TextView dis = Ui.tv(this, "数据来源：个股报价为开盘啦/同花顺/财联社；分时、资金博弈与 K 线为腾讯财经；主力净额为财联社个股资金流；总市值、换手率用腾讯行情校正。数据可能有延迟，不构成投资建议。", 10, Ui.MUTED, false);
        dis.setPadding(0, Ui.dp(this, 10), 0, 0);
        body.addView(dis);
    }

    private LinearLayout addHost() {
        LinearLayout host = Ui.col(this);
        body.addView(host);
        body.addView(Ui.spacer(this, 14));
        return host;
    }

    private void fill(LinearLayout host, View view) {
        if (host == null) return;
        host.removeAllViews();
        host.addView(view);
    }

    private View loadingCard(String text, int heightDp) {
        LinearLayout card = Ui.card2(this);
        TextView t = Ui.tv(this, text, 11, Ui.MUTED, false);
        t.setGravity(Gravity.CENTER);
        card.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, heightDp)));
        return card;
    }

    private void load() {
        io.execute(new Runnable() {
            public void run() {
                QuoteRow q = null;
                try { q = Repo.loadStock(code, name); } catch (Throwable ignored) { }
                final QuoteRow fq = q;
                runOnUiThread(new Runnable() {
                    public void run() { onQuote(fq); }
                });
            }
        });
        io.execute(new Runnable() {
            public void run() {
                MinuteData m = null;
                try { m = Repo.loadMinute(code); } catch (Throwable ignored) { }
                final MinuteData fm = m;
                runOnUiThread(new Runnable() {
                    public void run() { onMinute(fm); }
                });
            }
        });
        io.execute(new Runnable() {
            public void run() {
                KlineBundle k = null;
                try { k = Repo.loadKlines(code); } catch (Throwable ignored) { }
                final KlineBundle fk = k;
                runOnUiThread(new Runnable() {
                    public void run() { onKline(fk); }
                });
            }
        });
        io.execute(new Runnable() {
            public void run() {
                ConceptBundle c = null;
                try { c = Repo.loadConcepts(code); } catch (Throwable ignored) { }
                final ConceptBundle fc = c;
                runOnUiThread(new Runnable() {
                    public void run() { onConcept(fc); }
                });
            }
        });
        io.execute(new Runnable() {
            public void run() {
                double f = Double.NaN;
                try { f = Repo.loadMainInflow(code); } catch (Throwable ignored) { }
                final double ff = f;
                runOnUiThread(new Runnable() {
                    public void run() { onMainFlow(ff); }
                });
            }
        });
    }

    private void onMainFlow(double f) {
        if (Double.isNaN(f)) return;
        mainFlow = f;
        if (quote == null) return;
        quote.mainInflow = f;
        fill(heroHost, buildHero(quote));
    }

    private void onQuote(QuoteRow q) {
        quote = q;
        if (q != null) {
            if (!Double.isNaN(mainFlow)) q.mainInflow = mainFlow;
            else if (minute != null && Double.isNaN(q.mainInflow)) q.mainInflow = minute.mainInflow;
            title.setText(q.name == null || q.name.isEmpty() ? (name.isEmpty() ? code : name) : q.name);
            subtitle.setText(" · " + market());
            fill(heroHost, buildHero(q));
            if (minute != null) {
                fill(minuteHost, buildMinuteCard(q));
            }
        } else {
            fill(heroHost, Ui.emptyCardError(this, "行情加载失败", "开盘啦与腾讯行情暂未返回，分时和 K 线仍在加载。",
                    new Runnable() { public void run() { showLoading(); load(); } }));
        }
    }

    private void onMinute(MinuteData m) {
        minute = m;
        if (m == null) {
            fill(minuteHost, Ui.emptyCardError(this, "分时数据暂不可用", "腾讯分时接口没有返回数据，可稍后重试。",
                    new Runnable() { public void run() { showLoading(); load(); } }));
            fill(shortHost, loadingCard("短线精灵暂无数据", 54));
            return;
        }
        QuoteRow q = quote;
        if (q == null) {
            q = new QuoteRow();
            q.code = code;
            q.name = m.name;
            q.price = m.price;
            q.pct = m.pct;
            q.prevClose = m.prevClose;
            q.open = m.open;
            q.high = m.high;
            q.low = m.low;
            q.amount = m.amount;
            q.src = "腾讯财经";
            if (title != null) title.setText(q.name);
        }
        if (quote != null && !Double.isNaN(mainFlow)) {
            quote.mainInflow = mainFlow;
            fill(heroHost, buildHero(quote));
        } else if (quote != null && Double.isNaN(quote.mainInflow)) {
            quote.mainInflow = m.mainInflow;
            fill(heroHost, buildHero(quote));
        }
        fill(minuteHost, buildMinuteCard(q));
        fill(shortHost, buildShortCard());
        if (quote != null && !Double.isNaN(mainFlow)) {
            quote.mainInflow = mainFlow;
            fill(heroHost, buildHero(quote));
        } else if (quote != null && Double.isNaN(quote.mainInflow)) {
            quote.mainInflow = m.mainInflow;
            fill(heroHost, buildHero(quote));
        }
    }

    private void onKline(KlineBundle k) {
        klines = k;
        fill(klineHost, buildKlineCard());
    }

    private void onConcept(ConceptBundle c) {
        concepts = c;
        StringBuilder cb = new StringBuilder();
        if (c != null) {
            for (ConceptRow r : c.kpl) {
                if (r.name == null || r.name.isEmpty()) continue;
                if (cb.indexOf(r.name) >= 0) continue;
                if (cb.length() > 0) cb.append(" · ");
                cb.append(r.name);
                if (cb.length() > 18) break;
            }
            if (cb.length() == 0) {
                for (ConceptRow r : c.ths) {
                    if (r.name == null || r.name.isEmpty()) continue;
                    if (cb.length() > 0) cb.append(" · ");
                    cb.append(r.name);
                    if (cb.length() > 18) break;
                }
            }
        }
        heroConcepts = cb.toString();
        if (quote != null) fill(heroHost, buildHero(quote));
        fill(conceptHost, buildConceptCard());
    }

    private View buildHero(final QuoteRow q) {
        LinearLayout hero = Ui.card(this);
        LinearLayout nameRow = Ui.row(this);
        nameRow.addView(Ui.bold(this, q.name == null || q.name.isEmpty() ? code : q.name, 18, Ui.TEXT));
        View sp = new View(this);
        nameRow.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        nameRow.addView(Ui.pill(this, q.src == null || q.src.isEmpty() ? "—" : q.src, Ui.BLUE, 0xFF14202C));
        hero.addView(nameRow);


        LinearLayout priceRow = Ui.row(this);
        priceRow.setPadding(0, Ui.dp(this, 10), 0, 0);
        priceRow.setGravity(Gravity.BOTTOM);
        priceRow.addView(Ui.bold(this, Ui.price(q.price), 35, Ui.pctColor(q.pct)));
        TextView pct = Ui.bold(this, "  " + Ui.pct(q.pct), 16, Ui.pctColor(q.pct));
        pct.setPadding(0, 0, 0, Ui.dp(this, 5));
        priceRow.addView(pct);
        boolean inlineConcept = !heroConcepts.isEmpty() && heroConcepts.length() <= 10;
        if (inlineConcept) {
            View spc = new View(this);
            priceRow.addView(spc, new LinearLayout.LayoutParams(Ui.dp(this, 8), 1));
            TextView hc = Ui.tv(this, "风口 " + heroConcepts, 9f, Ui.GOLD, false);
            hc.setGravity(Gravity.END);
            hc.setPadding(0, 0, 0, Ui.dp(this, 5));
            priceRow.addView(hc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        hero.addView(priceRow);
        if (!heroConcepts.isEmpty() && !inlineConcept) {
            LinearLayout conceptRow = Ui.row(this);
            conceptRow.setGravity(Gravity.END);
            conceptRow.setPadding(0, Ui.dp(this, 4), 0, 0);
            TextView hc = Ui.tv(this, "风口 " + heroConcepts, 9.5f, Ui.GOLD, false);
            hc.setGravity(Gravity.END);
            conceptRow.addView(hc);
            hero.addView(conceptRow);
        }

        LinearLayout data = Ui.row(this);
        data.setPadding(0, Ui.dp(this, 15), 0, 0);
        data.setBaselineAligned(false);
        data.addView(metric("今开", Ui.price(q.open), Ui.pctColor(q.open - q.prevClose)),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        data.addView(metric("最高", Ui.price(q.high), Ui.UP),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        data.addView(metric("最低", Ui.price(q.low), Ui.DOWN),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        data.addView(metric("流通市值", q.marketCap > 0 ? Ui.amount(q.marketCap / 1e8) : "—", Ui.SUB),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        hero.addView(data);

        LinearLayout data2 = Ui.row(this);
        data2.setPadding(0, Ui.dp(this, 13), 0, 0);
        data2.setBaselineAligned(false);
        double main = q.mainInflow;
        if (Double.isNaN(main) && minute != null) main = minute.mainInflow;
        data2.addView(metric("主力净流入", Double.isNaN(main) ? "—"
                        : (main >= 0 ? "+" : "") + Ui.money(main),
                Double.isNaN(main) ? Ui.MUTED : Ui.pctColor(main)),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        data2.addView(metric("成交额", Ui.money(q.amount), Ui.TEXT),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        data2.addView(metric("换手率", Double.isNaN(q.turnover) ? "—"
                        : String.format(Locale.CHINA, "%.2f%%", q.turnover), Ui.TEXT),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        data2.addView(metric("量比", Double.isNaN(q.volRatio) ? "—"
                        : String.format(Locale.CHINA, "%.2f", q.volRatio), Ui.TEXT),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        hero.addView(data2);
        return hero;
    }

    private View buildMinuteCard(final QuoteRow q) {
        LinearLayout card = Ui.card(this);
        LinearLayout head = Ui.row(this);
        head.addView(Ui.bold(this, "分时走势", 16, Ui.TEXT));
        View sp = new View(this);
        head.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        head.addView(Ui.tv(this, "现价 " + Ui.price(q.price), 11, Ui.SUB, false));
        TextView pct = Ui.bold(this, "  " + Ui.pct(q.pct), 12, Ui.pctColor(q.pct));
        head.addView(pct);
        card.addView(head);

        LinearLayout sub = Ui.row(this);
        sub.setPadding(0, Ui.dp(this, 9), 0, Ui.dp(this, 3));
        MinutePoint lastPoint = minute.points.get(minute.points.size() - 1);
        sub.addView(Ui.bold(this, lastPoint.time.substring(0, 2) + ":" + lastPoint.time.substring(2), 12, Ui.TEXT));
        sub.addView(Ui.bold(this, "  " + Ui.pct(minute.pct), 12, Ui.pctColor(minute.pct)));
        View sp2 = new View(this);
        sub.addView(sp2, new LinearLayout.LayoutParams(0, 1, 1f));
        sub.addView(Ui.tv(this, "均价 ", 10, Ui.MUTED, false));
        sub.addView(Ui.bold(this, Ui.price(minute.avg), 12, Ui.GOLD));
        TextView date = Ui.tv(this, "  " + minute.date, 10, Ui.MUTED, false);
        sub.addView(date);
        card.addView(sub);

        minuteHover = Ui.tv(this, "按住分时查看逐分钟数据", 10, Ui.MUTED, false);
        minuteHover.setPadding(0, Ui.dp(this, 4), 0, 0);
        card.addView(minuteHover);

        minuteChart = new MinuteChartView(this);
        minuteChart.setData(minute);
        minuteChart.setOnPointSelect(new MinuteChartView.OnPointSelect() {
            public void onSelect(int index, MinutePoint p) {
                selectMinute(index);
            }
        });
        card.addView(minuteChart, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 195)));

        LinearLayout flowHead = Ui.row(this);
        flowHead.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 2));
        flowHead.addView(Ui.tv(this, "资金博弈", 11, Ui.TEXT, true));
        TextView flow = Ui.bold(this, " " + (minute.moneyFlow >= 0 ? "+" : "") + Ui.money(minute.moneyFlow),
                13, Ui.pctColor(minute.moneyFlow));
        flowHead.addView(flow);
        View sp3 = new View(this);
        flowHead.addView(sp3, new LinearLayout.LayoutParams(0, 1, 1f));
        flowHead.addView(Ui.tv(this, "分时量价估算", 9, Ui.MUTED, false));
        card.addView(flowHead);
        LinearLayout split = Ui.row(this);
        split.setPadding(0, Ui.dp(this, 1), 0, Ui.dp(this, 2));
        split.addView(Ui.tv(this, "流入 " + Ui.money(minute.inflow), 9.5f, Ui.UP, false));
        TextView gap = Ui.tv(this, "    ", 9.5f, Ui.MUTED, false);
        split.addView(gap);
        split.addView(Ui.tv(this, "流出 " + Ui.money(minute.outflow), 9.5f, Ui.DOWN, false));
        View sp4 = new View(this);
        split.addView(sp4, new LinearLayout.LayoutParams(0, 1, 1f));
        split.addView(Ui.tv(this, "红柱流入 / 绿柱流出", 9, Ui.MUTED, false));
        card.addView(split);

        moneyFlowView = new MoneyFlowView(this);
        moneyFlowView.setData(minute);
        moneyFlowView.setOnFlowSelect(new MoneyFlowView.OnFlowSelect() {
            public void onSelect(int index, MinutePoint p) {
                selectMinute(index);
            }
        });
        card.addView(moneyFlowView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 50)));

        TextView note = Ui.tv(this, "资金博弈按分钟涨跌归类成交额估算，红柱为流入、绿柱为流出，不等于逐笔大单", 9.5f, Ui.MUTED, false);
        note.setPadding(0, Ui.dp(this, 4), 0, 0);
        card.addView(note);
        return card;
    }

    private void selectMinute(int index) {
        if (minute == null || minute.points.isEmpty()) return;
        index = Math.max(0, Math.min(minute.points.size() - 1, index));
        minuteSel = index;
        MinutePoint p = minute.points.get(index);
        if (minuteChart != null) minuteChart.setSelected(index);
        if (moneyFlowView != null) moneyFlowView.setSelected(index);
        if (minuteHover != null) {
            minuteHover.setText(p.time.substring(0, 2) + ":" + p.time.substring(2)
                    + "   价 " + Ui.price(p.price)
                    + "   涨跌 " + Ui.pct(p.dayPct)
                    + "   均价 " + Ui.price(p.avg));
            minuteHover.setTextColor(Ui.TEXT);
        }
    }

    private View buildShortCard() {
        LinearLayout card = Ui.card(this);
        LinearLayout head = Ui.row(this);
        head.addView(Ui.bold(this, "短线精灵", 16, Ui.TEXT));
        TextView count = Ui.pill(this, String.valueOf(minute.events.size()), Ui.GOLD, Ui.GOLD_BG);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.leftMargin = Ui.dp(this, 7);
        head.addView(count, clp);
        View sp = new View(this);
        head.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        head.addView(Ui.tv(this, "分时量价推算", 10, Ui.MUTED, false));
        card.addView(head);

        if (minute.events.isEmpty()) {
            TextView empty = Ui.tv(this, "暂未发现明显的分时异动。", 11, Ui.SUB, false);
            empty.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 2));
            card.addView(empty);
            return card;
        }

        shortRowsBox = Ui.col(this);
        card.addView(shortRowsBox);
        for (int i = 0; i < minute.events.size(); i++) {
            ShortEvent e = minute.events.get(i);
            LinearLayout row = Ui.row(this);
            row.setPadding(0, Ui.dp(this, 9), 0, Ui.dp(this, 3));
            row.addView(Ui.tv(this, e.time.substring(0, 2) + ":" + e.time.substring(2), 10.5f, Ui.SUB, false),
                    new LinearLayout.LayoutParams(Ui.dp(this, 42), ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView tag = Ui.pill(this, e.kind,
                    e.buy ? 0xFFFF8C8C : 0xFF63DFB3, e.buy ? 0xFF32171A : 0xFF0F2A22);
            tag.setPadding(Ui.dp(this, 8), Ui.dp(this, 5), Ui.dp(this, 8), Ui.dp(this, 5));
            row.addView(tag);
            TextView txt = Ui.tv(this, "  " + e.desc, 11, Ui.TEXT, false);
            txt.setMaxLines(1);
            txt.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(Ui.bold(this, Ui.pct(e.dayPct), 11, Ui.pctColor(e.dayPct)));
            shortRowsBox.addView(row);
        }
        shortFooter = Ui.tv(this, shortExpanded ? "收起" : "全部 " + minute.events.size() + " 条",
                12, Ui.BLUE, true);
        shortFooter.setPadding(0, Ui.dp(this, 13), 0, Ui.dp(this, 2));
        Ui.click(shortFooter, new Runnable() {
            public void run() {
                shortExpanded = !shortExpanded;
                updateShortRows();
            }
        });
        card.addView(shortFooter);
        updateShortRows();
        return card;
    }

    private void updateShortRows() {
        if (shortRowsBox == null) return;
        for (int i = 0; i < shortRowsBox.getChildCount(); i++) {
            shortRowsBox.getChildAt(i).setVisibility(
                    shortExpanded || i < 6 ? View.VISIBLE : View.GONE);
        }
        if (shortFooter != null) {
            shortFooter.setText(shortExpanded ? "收起" : "全部 " + minute.events.size() + " 条");
        }
    }

    private View buildKlineCard() {
        LinearLayout card = Ui.card(this);
        LinearLayout head = Ui.row(this);
        head.addView(Ui.bold(this, "K线", 16, Ui.TEXT));
        LinearLayout tabs = Ui.row(this);
        tabs.setPadding(Ui.dp(this, 8), 0, 0, 0);
        String[] names = {"日K", "周K", "月K", "60分", "15分"};
        for (int i = 0; i < names.length; i++) {
            final int type = i;
            TextView t = Ui.tv(this, names[i], 10, i == kType ? Ui.GOLD : Ui.SUB, i == kType);
            t.setGravity(Gravity.CENTER);
            t.setPadding(Ui.dp(this, 6), Ui.dp(this, 5), Ui.dp(this, 6), Ui.dp(this, 5));
            t.setBackground(Ui.bg(i == kType ? Ui.GOLD_BG : Color.TRANSPARENT, 7, this));
            Ui.click(t, new Runnable() {
                public void run() { setKType(type); }
            });
            tabs.addView(t, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            kTabs[i] = t;
        }
        head.addView(tabs);
        View sp = new View(this);
        head.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        head.addView(Ui.tv(this, "腾讯财经", 9, Ui.MUTED, false));
        card.addView(head);

        LinearLayout legend = Ui.row(this);
        legend.setPadding(0, Ui.dp(this, 10), 0, 0);
        String[] maNames = {"MA5", "MA10", "MA20"};
        int[] maColors = {0xFFF5A623, 0xFF4FD1C5, 0xFFA78BFA};
        for (int i = 0; i < 3; i++) {
            TextView item = Ui.bold(this, "● " + maNames[i] + " --", 10, maColors[i]);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.leftMargin = Ui.dp(this, 12);
            legend.addView(item, lp);
            maItems[i] = item;
        }
        card.addView(legend);
        ohlcText = Ui.tv(this, "", 10, Ui.SUB, false);
        ohlcText.setPadding(0, Ui.dp(this, 5), 0, 0);
        card.addView(ohlcText);

        klineChart = new KLineChartView(this);
        klineChart.setOnCandleSelect(new KLineChartView.OnCandleSelect() {
            public void onSelect(Candle c) {
                if (ohlcText == null || c == null) return;
                ohlcText.setText(c.date + "   开 " + Ui.price(c.open) + "   高 " + Ui.price(c.high)
                        + "   低 " + Ui.price(c.low) + "   收 " + Ui.price(c.close));
            }
        });
        card.addView(klineChart, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 290)));
        klineEmpty = Ui.tv(this, "", 11, Ui.MUTED, false);
        klineEmpty.setGravity(Gravity.CENTER);
        card.addView(klineEmpty);
        LinearLayout foot = Ui.row(this);
        foot.setPadding(0, Ui.dp(this, 4), 0, 0);
        foot.addView(Ui.tv(this, "前复权 · 数据仅供参考", 9, Ui.MUTED, false));
        View sp2 = new View(this);
        foot.addView(sp2, new LinearLayout.LayoutParams(0, 1, 1f));
        klineHint = Ui.tv(this, "按住查看单根", 9, Ui.GOLD, true);
        foot.addView(klineHint);
        card.addView(foot);
        renderKline();
        return card;
    }

    private void setKType(int type) {
        kType = type;
        for (int i = 0; i < kTabs.length; i++) {
            boolean active = i == type;
            kTabs[i].setTextColor(active ? Ui.GOLD : Ui.SUB);
            kTabs[i].setTypeface(android.graphics.Typeface.create("sans-serif",
                    active ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL));
            kTabs[i].setBackground(Ui.bg(active ? Ui.GOLD_BG : Color.TRANSPARENT, 7, this));
        }
        renderKline();
    }

    private void renderKline() {
        if (klineChart == null) return;
        List<Candle> list = klines == null ? null : klines.get(kType);
        klineChart.setData(list);
        if (list == null || list.isEmpty()) {
            for (int i = 0; i < 3; i++) maItems[i].setText("● MA" + (i == 0 ? 5 : i == 1 ? 10 : 20) + " --");
            ohlcText.setText("");
            klineEmpty.setText("腾讯 K 线暂未返回数据");
            return;
        }
        klineEmpty.setText("");
        Candle last = list.get(list.size() - 1);
        updateMa(0, list, 5, "MA5");
        updateMa(1, list, 10, "MA10");
        updateMa(2, list, 20, "MA20");
        ohlcText.setText(last.date + "   开 " + Ui.price(last.open) + "   高 " + Ui.price(last.high)
                + "   低 " + Ui.price(last.low) + "   收 " + Ui.price(last.close));
    }

    private void updateMa(int idx, List<Candle> list, int period, String label) {
        double sum = 0;
        int n = Math.min(period, list.size());
        for (int i = list.size() - n; i < list.size(); i++) sum += list.get(i).close;
        if (maItems[idx] != null) {
            maItems[idx].setText("● " + label + " " + (n == 0 ? "--" : String.format(Locale.CHINA, "%.2f", sum / n)));
        }
    }

    private CharSequence maLine(List<Candle> list, int period, int color, String label) {
        double sum = 0;
        int n = Math.min(period, list.size());
        for (int i = list.size() - n; i < list.size(); i++) sum += list.get(i).close;
        String text = "● " + label + " " + (n == 0 ? "—" : String.format(Locale.CHINA, "%.2f", sum / n));
        SpannableStringBuilder b = new SpannableStringBuilder(text);
        b.setSpan(new ForegroundColorSpan(color), 0, text.length(), 0);
        return b;
    }

    private View buildConceptCard() {
        if (concepts != null && concepts.kpl.isEmpty() && !concepts.ths.isEmpty()) conceptTab = 1;
        LinearLayout card = Ui.card(this);
        LinearLayout head = Ui.row(this);
        head.addView(Ui.bold(this, "所属概念", 16, Ui.TEXT));
        conceptCount = Ui.pill(this, "0", Ui.GOLD, Ui.GOLD_BG);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.leftMargin = Ui.dp(this, 7);
        head.addView(conceptCount, clp);
        View sp = new View(this);
        head.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));

        final TextView kplTab = Ui.tv(this, "开盘啦", 10, conceptTab == 0 ? Ui.GOLD : Ui.SUB, conceptTab == 0);
        final TextView thsTab = Ui.tv(this, "同花顺", 10, conceptTab == 1 ? Ui.GOLD : Ui.SUB, conceptTab == 1);
        kplTab.setPadding(Ui.dp(this, 8), Ui.dp(this, 5), Ui.dp(this, 8), Ui.dp(this, 5));
        thsTab.setPadding(Ui.dp(this, 8), Ui.dp(this, 5), Ui.dp(this, 8), Ui.dp(this, 5));
        kplTab.setBackground(Ui.bg(conceptTab == 0 ? Ui.GOLD_BG : Color.TRANSPARENT, 7, this));
        thsTab.setBackground(Ui.bg(conceptTab == 1 ? Ui.GOLD_BG : Color.TRANSPARENT, 7, this));
        head.addView(kplTab);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = Ui.dp(this, 3);
        head.addView(thsTab, tlp);
        Ui.click(kplTab, new Runnable() {
            public void run() {
                conceptTab = 0;
                kplTab.setTextColor(Ui.GOLD);
                thsTab.setTextColor(Ui.SUB);
                kplTab.setBackground(Ui.bg(Ui.GOLD_BG, 7, StockDetailActivity.this));
                thsTab.setBackground(Ui.bg(Color.TRANSPARENT, 7, StockDetailActivity.this));
                fillConcepts();
            }
        });
        Ui.click(thsTab, new Runnable() {
            public void run() {
                conceptTab = 1;
                kplTab.setTextColor(Ui.SUB);
                thsTab.setTextColor(Ui.GOLD);
                kplTab.setBackground(Ui.bg(Color.TRANSPARENT, 7, StockDetailActivity.this));
                thsTab.setBackground(Ui.bg(Ui.GOLD_BG, 7, StockDetailActivity.this));
                fillConcepts();
            }
        });
        card.addView(head);

        conceptChips = Ui.col(this);
        conceptChips.setPadding(0, Ui.dp(this, 10), 0, 0);
        card.addView(conceptChips);
        fillConcepts();
        return card;
    }

    private void fillConcepts() {
        if (conceptChips == null || conceptCount == null) return;
        conceptChips.removeAllViews();
        if (concepts == null) {
            conceptCount.setText("0");
            conceptChips.addView(Ui.tv(this, "正在读取概念板块…", 11, Ui.MUTED, false));
            return;
        }
        if (conceptTab == 0 && concepts.kpl.isEmpty() && !concepts.ths.isEmpty()) conceptTab = 1;
        final List<ConceptRow> list = conceptTab == 0 ? concepts.kpl : concepts.ths;
        conceptCount.setText(String.valueOf(list.size()));
        if (list.isEmpty()) {
            conceptChips.addView(Ui.tv(this, conceptTab == 0 ? "开盘啦暂未返回概念" : "同花顺暂未返回概念",
                    11, Ui.MUTED, false));
            return;
        }
        LinearLayout row = null;
        int totalRows = (list.size() + 1) / 2;
        for (int i = 0; i < list.size(); i++) {
            final ConceptRow r = list.get(i);
            if (i % 2 == 0) {
                row = Ui.row(this);
                row.setPadding(0, 0, 0, Ui.dp(this, 7));
                if (!conceptExpanded && (i / 2) >= 6) row.setVisibility(View.GONE);
                conceptChips.addView(row);
            }
            LinearLayout chip = Ui.row(this);
            chip.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
            chip.setBackground(Ui.bg(0xFF171E2A, 9, Ui.LINE, 1, this));
            TextView name = Ui.tv(this, r.name, 11.5f, Ui.TEXT, false);
            name.setMaxLines(1);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            chip.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            chip.addView(Ui.bold(this, Ui.pct(r.pct), 10, Ui.pctColor(r.pct)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.rightMargin = i % 2 == 0 ? Ui.dp(this, 6) : 0;
            row.addView(chip, lp);
            Ui.click(chip, new Runnable() {
                public void run() {
                    openConcept(r);
                }
            });
        }
        if (list.size() % 2 == 1 && row != null) {
            View blank = new View(this);
            row.addView(blank, new LinearLayout.LayoutParams(0, 1, 1f));
        }
        if (totalRows > 6) {
            TextView more = Ui.tv(this, conceptExpanded ? "收起" : "展开全部 " + list.size() + " 个",
                    10, Ui.BLUE, true);
            more.setPadding(0, Ui.dp(this, 3), 0, 0);
            Ui.click(more, new Runnable() {
                public void run() {
                    conceptExpanded = !conceptExpanded;
                    fillConcepts();
                }
            });
            conceptChips.addView(more);
        }
    }

    private void openConcept(ConceptRow r) {
        Intent i = new Intent(this, ConceptStocksActivity.class);
        i.putExtra("name", r.name);
        i.putExtra("code", r.code);
        i.putExtra("cls", r.clsCode);
        i.putExtra("stock", code);
        i.putExtra("pct", r.pct);
        i.putExtra("source", r.source);
        startActivity(i);
    }

    private View buildAiCard(final QuoteRow q) {
        LinearLayout ai = Ui.card(this);
        LinearLayout air = Ui.row(this);
        air.addView(Ui.pill(this, "AI 快评", Ui.GOLD, Ui.GOLD_BG));
        ai.addView(air);
        TextView tip = Ui.tv(this, review(q), 12.5f, 0xFFC8D1DF, false);
        tip.setPadding(0, Ui.dp(this, 10), 0, 0);
        tip.setLineSpacing(Ui.dp(this, 3), 1.08f);
        ai.addView(tip);
        return ai;
    }

    private View metric(String label, String value, int color) {
        LinearLayout c = Ui.col(this);
        c.setPadding(0, 0, Ui.dp(this, 6), 0);
        c.addView(Ui.tv(this, label, 10, Ui.SUB, false));
        TextView v = Ui.bold(this, value, 13, color);
        v.setPadding(0, Ui.dp(this, 4), 0, 0);
        c.addView(v);
        return c;
    }

    private String review(QuoteRow q) {
        if (q == null) return "";
        String nm = q.name == null || q.name.isEmpty() ? q.code : q.name;
        String s = nm + " 当前 " + Ui.price(q.price) + "，" + Ui.pct(q.pct) + "。";
        if (Math.abs(q.pct) >= 9.8) s += q.pct > 0 ? "已触及涨停，关注封单与次日溢价。" : "已触及跌停，注意流动性与止损纪律。";
        else if (Math.abs(q.pct) >= 3) s += "短线波动加大，结合板块强弱判断持续性。";
        else s += "波动相对温和，等待量能或板块方向进一步确认。";
        if (q.amount > 0) s += " 今日成交 " + Ui.money(q.amount) + "。";
        return s;
    }

}
