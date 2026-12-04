package com.dsh.aidingpan;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ConceptStocksActivity extends Activity {

    private String name = "";
    private String code = "";
    private String cls = "";
    private String stock = "";
    private String source = "财联社";
    private String fallback = "";
    private final Map<String, String> conceptMap = new HashMap<>();
    private boolean fallbackUsed = false;
    private String dataSrc = "";
    private double pct = 0;
    private LinearLayout body;
    private TextView title;
    private TextView sub;
    private List<ConceptStock> rows = new ArrayList<>();
    private boolean onlyCore = false;
    private int sortMode = 0;
    private boolean sortAsc = false;
    private String limitBoard = "";
    private boolean loadingData;
    private boolean mainLoaded = false;
    private boolean mainLoading = false;
    private LinearLayout listBox;
    private TextView countView;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private static final Map<String, CacheEntry> MEM = new HashMap<>();
    private static final class CacheEntry {
        long ts;
        List<ConceptStock> rows;
        String src;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Window w = getWindow();
        w.setStatusBarColor(Ui.BG);
        w.setNavigationBarColor(Ui.NAV);
        name = getIntent().getStringExtra("name");
        code = getIntent().getStringExtra("code");
        cls = getIntent().getStringExtra("cls");
        stock = getIntent().getStringExtra("stock");
        source = getIntent().getStringExtra("source");
        fallback = getIntent().getStringExtra("fallback");
        String conceptData = getIntent().getStringExtra("concepts");
        if (conceptData != null) {
            for (String line : conceptData.split("\\n")) {
                String[] p = line.split("\\|", 2);
                if (p.length == 2 && !p[0].isEmpty()) conceptMap.put(p[0], p[1]);
            }
        }
        pct = getIntent().getDoubleExtra("pct", 0);
        if (name == null) name = "概念";
        if (code == null) code = "";
        if (cls == null) cls = "";
        if (stock == null) stock = "";
        if (source == null) source = "财联社";
        if (fallback == null) fallback = "";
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
            public void onRefresh() { load(true); }
        });
        LinearLayout page = Ui.col(this);
        page.setPadding(Ui.dp(this, 18), Ui.dp(this, 12), Ui.dp(this, 18), Ui.dp(this, 28));

        LinearLayout top = Ui.row(this);
        TextView back = Ui.tv(this, "‹", 30, Ui.TEXT, false);
        back.setGravity(Gravity.CENTER);
        back.setPadding(0, 0, 0, 0);
        top.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 40)));
        Ui.click(back, new Runnable() {
            public void run() { finish(); }
        });
        LinearLayout head = Ui.col(this);
        title = Ui.bold(this, name, 19, Ui.TEXT);
        head.addView(title);
        String srcHint;
        if ("涨停池".equals(source)) srcHint = "今日涨停 · 东方财富优先 · 财联社兜底";
        else if ("跌停池".equals(source)) srcHint = "今日跌停 · 东方财富优先 · 财联社兜底";
        else if ("开盘啦".equals(source)) srcHint = "开盘啦完整板块 · 财联社兜底";
        else if ("同花顺".equals(source)) srcHint = "同花顺概念 · 财联社完整成份优先";
        else srcHint = "财联社 · 开盘啦兜底";
        sub = Ui.tv(this, "成份股 · " + srcHint, 10, Ui.MUTED, false);
        sub.setPadding(0, Ui.dp(this, 3), 0, 0);
        head.addView(sub);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.leftMargin = Ui.dp(this, 4);
        top.addView(head, hlp);
        View sp = new View(this);
        top.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView pctView = Ui.bold(this, Ui.pct(pct), 15, Ui.pctColor(pct));
        top.addView(pctView);
        page.addView(top);

        body = Ui.col(this);
        page.addView(body);
        sv.addView(page, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);

        body.addView(Ui.spacer(this, 12));
        LinearLayout tools = Ui.row(this);
        final TextView core = Ui.tv(this, "只看核心", 11, onlyCore ? Ui.GOLD : Ui.SUB, onlyCore);
        core.setPadding(Ui.dp(this, 11), Ui.dp(this, 6), Ui.dp(this, 11), Ui.dp(this, 6));
        core.setBackground(Ui.bg(onlyCore ? Ui.GOLD_BG : 0xFF171E2A, 9,
                onlyCore ? 0xFF5D4922 : Ui.LINE, 1, this));
        Ui.click(core, new Runnable() {
            public void run() {
                onlyCore = !onlyCore;
                core.setTextColor(onlyCore ? Ui.GOLD : Ui.SUB);
                core.setBackground(Ui.bg(onlyCore ? Ui.GOLD_BG : 0xFF171E2A, 9,
                        onlyCore ? 0xFF5D4922 : Ui.LINE, 1, ConceptStocksActivity.this));
                renderRows();
            }
        });
        tools.addView(core);
        View sp2 = new View(this);
        tools.addView(sp2, new LinearLayout.LayoutParams(0, 1, 1f));
        countView = Ui.tv(this, "加载中…", 10, Ui.MUTED, false);
        tools.addView(countView);
        body.addView(tools);
        LinearLayout sortRow = Ui.row(this);
        sortRow.setPadding(0, Ui.dp(this, 5), 0, 0);
        sortRow.addView(Ui.tv(this, "排序", 10, Ui.MUTED, false));
        final TextView byPct = sortBtn("涨幅 ↓", 0);
        final TextView byMain = sortBtn("主力净流入", 1);
        final TextView byHeat = sortBtn("换手率", 2);
        final boolean clsFields = "财联社".equals(source);
        final TextView byLead = clsFields ? sortBtn("领涨次数", 3) : null;
        final TextView byWeight = clsFields ? sortBtn("权重", 4) : null;
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.leftMargin = Ui.dp(this, 7);
        sortRow.addView(byPct, slp);
        LinearLayout.LayoutParams slp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp2.leftMargin = Ui.dp(this, 5);
        sortRow.addView(byMain, slp2);
        LinearLayout.LayoutParams slp3 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp3.leftMargin = Ui.dp(this, 5);
        sortRow.addView(byHeat, slp3);
        if (byLead != null) {
            LinearLayout.LayoutParams slp4 = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp4.leftMargin = Ui.dp(this, 5);
            sortRow.addView(byLead, slp4);
            LinearLayout.LayoutParams slp5 = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp5.leftMargin = Ui.dp(this, 5);
            sortRow.addView(byWeight, slp5);
        }
        Ui.click(byPct, new Runnable() {
            public void run() {
                if (sortMode == 0) sortAsc = !sortAsc; else { sortMode = 0; sortAsc = false; }
                updateSort(byPct, byMain, byHeat, byLead, byWeight);
                reloadSorted();
            }
        });
        Ui.click(byMain, new Runnable() {
            public void run() {
                if (sortMode == 1) sortAsc = !sortAsc; else { sortMode = 1; sortAsc = false; }
                updateSort(byPct, byMain, byHeat, byLead, byWeight);
                if (!mainLoaded && "开盘啦".equals(source)) loadMainThenSort();
                else reloadSorted();
            }
        });
        Ui.click(byHeat, new Runnable() {
            public void run() {
                if (sortMode == 2) sortAsc = !sortAsc; else { sortMode = 2; sortAsc = false; }
                updateSort(byPct, byMain, byHeat, byLead, byWeight);
                reloadSorted();
            }
        });        if (byLead != null) {
            Ui.click(byLead, new Runnable() {
                public void run() {
                    if (sortMode == 3) sortAsc = !sortAsc; else { sortMode = 3; sortAsc = false; }
                    updateSort(byPct, byMain, byHeat, byLead, byWeight);
                    reloadSorted();
                }
            });
            Ui.click(byWeight, new Runnable() {
                public void run() {
                    if (sortMode == 4) sortAsc = !sortAsc; else { sortMode = 4; sortAsc = false; }
                    updateSort(byPct, byMain, byHeat, byLead, byWeight);
                    reloadSorted();
                }
            });
        }
        HorizontalScrollView sortScroll = new HorizontalScrollView(this);
        sortScroll.setHorizontalScrollBarEnabled(false);
        sortScroll.addView(sortRow);
        body.addView(sortScroll);
        body.addView(Ui.spacer(this, 8));

        listBox = Ui.col(this);
        body.addView(listBox);
        listBox.addView(empty("正在读取成份股…", false));
    }

    private boolean hasMain(List<ConceptStock> list) {
        if (list == null) return false;
        for (ConceptStock s : list) if (!Double.isNaN(s.mainInflow)) return true;
        return false;
    }

    private void loadMainThenSort() {
        if (mainLoading) return;
        mainLoading = true;
        if (countView != null) countView.setText("读取主力…");
        final List<ConceptStock> snapshot = rows;
        io.execute(new Runnable() {
            public void run() {
                Repo.loadMainFlows(snapshot);
                runOnUiThread(new Runnable() {
                    public void run() {
                        mainLoading = false;
                        mainLoaded = true;
                        rows = snapshot;
                        renderRows();
                    }
                });
            }
        });
    }

    private void applyConcepts(List<ConceptStock> list) {
        if (list == null || conceptMap.isEmpty()) return;
        for (ConceptStock s : list) {
            String c = conceptMap.get(s.code);
            if (c != null) s.concepts = c;
        }
    }

    private void load() {
        load(false);
    }

    private void load(final boolean force) {
        if (loadingData) return;
        final String cacheKey = source + "|" + name + "|" + code + "|" + cls + "|" + stock;
        if (!force) {
            CacheEntry cached = MEM.get(cacheKey);
            if (cached != null && System.currentTimeMillis() - cached.ts < 60000L) {
                rows = new ArrayList<>(cached.rows);
                dataSrc = cached.src;
                applyConcepts(rows);
                mainLoaded = hasMain(rows);
                renderRows();
                return;
            }
        } else {
            MEM.remove(cacheKey);
        }
        loadingData = true;
        io.execute(new Runnable() {
            public void run() {
                List<ConceptStock> list;
                String src;
                if ("涨停池".equals(source) || "跌停池".equals(source)) {
                    // 涨停/跌停：优先东方财富，兜底财联社。
                    boolean up = "涨停池".equals(source);
                    list = Repo.loadLimitPool(up);
                    src = "东方财富 / 财联社";
                } else if ("开盘啦".equals(source)) {
                    // 概念/板块成份股：优先开盘啦，兜底财联社。
                    list = Repo.loadKplPlateStocks(name, code);
                    src = "开盘啦";
                    if (list.isEmpty()) {
                        list = Repo.loadConceptStocks(name, cls.isEmpty() ? code : cls, stock);
                        src = "财联社";
                    }
                    if (list.isEmpty()) {
                        list = Repo.loadConceptStocks(name, "", stock);
                        src = "财联社";
                    }
                } else if ("同花顺".equals(source)) {
                    // 有明确财联社板块代码时直接取完整成份；否则先取同花顺，
                    // 避免每次打开都先做个股-板块映射造成额外等待。
                    if (!cls.isEmpty()) {
                        list = Repo.loadConceptStocks(name, cls, stock);
                        src = "财联社（同花顺概念兜底）";
                    } else {
                        list = Repo.loadThsConceptStocks(name, code);
                        src = "同花顺";
                    }
                    if (list.isEmpty()) {
                        list = Repo.loadConceptStocks(name, cls.isEmpty() ? code : cls, stock);
                        src = "财联社";
                    }
                    if (list.isEmpty()) {
                        list = Repo.loadThsConceptStocks(name, code);
                        src = "同花顺";
                    }
                    if (list.isEmpty() && !stock.isEmpty()) {
                        ConceptBundle cb = Repo.loadConcepts(stock);
                        for (ConceptRow kr : cb.kpl) {
                            if (sameConcept(kr.name, name)) {
                                list = Repo.loadKplPlateStocks(kr.name, kr.code);
                                if (!list.isEmpty()) { src = "开盘啦兜底"; break; }
                            }
                        }
                    }
                } else {
                    // 其他来源：保持财联社优先。
                    list = Repo.loadConceptStocks(name, cls.isEmpty() ? code : cls, stock);
                    src = "财联社";
                    if (list.isEmpty()) list = Repo.loadConceptStocks(name, "", stock);
                }
                final List<ConceptStock> fetched = list;
                final String usedSrc = list.isEmpty() ? "" : src;
                runOnUiThread(new Runnable() {
                    public void run() {
                        rows = fetched;
                        dataSrc = usedSrc;
                        applyConcepts(rows);
                        mainLoaded = hasMain(rows);
                        if (!rows.isEmpty()) {
                            CacheEntry ce = new CacheEntry();
                            ce.ts = System.currentTimeMillis();
                            ce.rows = new ArrayList<>(rows);
                            ce.src = usedSrc;
                            MEM.put(cacheKey, ce);
                        }
                        if (rows.isEmpty() && !fallback.isEmpty()) {
                            rows = new ArrayList<>();
                            for (String line : fallback.split("\\n")) {
                                String[] p = line.split("\\|");
                                if (p.length < 3) continue;
                                ConceptStock s = new ConceptStock();
                                s.code = p[0];
                                s.name = p[1];
                                s.pct = Repo.parseD(p[2]);
                                s.desc = "完整成份股暂不可用，先展示开盘啦涨停池中的相关个股。";
                                rows.add(s);
                            }
                            fallbackUsed = !rows.isEmpty();
                        }
                        renderRows();
                    }
                });
            }
        });
    }

    private void renderRows() {
        if (listBox == null) return;
        listBox.removeAllViews();
        boolean limitMode = "涨停池".equals(source) || "跌停池".equals(source);
        List<String> boards = new ArrayList<>();
        if (limitMode) {
            for (ConceptStock s : rows) {
                String b = boardOf(s);
                if (!boards.contains(b)) boards.add(b);
            }
            if (!limitBoard.isEmpty() && !boards.contains(limitBoard)) limitBoard = "";
            final HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout chips = Ui.row(this);
            for (int i = -1; i < boards.size(); i++) {
                final String b = i < 0 ? "" : boards.get(i);
                boolean active = limitBoard.equals(b);
                TextView chip = Ui.tv(this, b.isEmpty() ? "全部" : b, 10,
                        active ? Ui.GOLD : Ui.SUB, active);
                chip.setPadding(Ui.dp(this, 10), Ui.dp(this, 5), Ui.dp(this, 10), Ui.dp(this, 5));
                chip.setBackground(Ui.bg(active ? Ui.GOLD_BG : 0xFF171E2A, 8,
                        active ? 0xFF5D4922 : Ui.LINE, 1, this));
                Ui.click(chip, new Runnable() {
                    public void run() { limitBoard = b; renderRows(); }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = Ui.dp(this, 5);
                chips.addView(chip, lp);
            }
            hs.addView(chips);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hlp.bottomMargin = Ui.dp(this, 9);
            listBox.addView(hs, hlp);
        }
        List<ConceptStock> filtered = new ArrayList<>();
        for (ConceptStock s : rows) {
            if (onlyCore && !s.core) continue;
            if (limitMode && !limitBoard.isEmpty() && !limitBoard.equals(boardOf(s))) continue;
            filtered.add(s);
        }
        final int dir = sortAsc ? 1 : -1;
        java.util.Collections.sort(filtered, new java.util.Comparator<ConceptStock>() {
            public int compare(ConceptStock a, ConceptStock b) {
                if (sortMode >= 1 && sortMode <= 4) {
                    double av = sortMode == 1 ? a.mainInflow
                            : sortMode == 2 ? a.heat
                            : sortMode == 3 ? a.leadNum : a.weight;
                    double bv = sortMode == 1 ? b.mainInflow
                            : sortMode == 2 ? b.heat
                            : sortMode == 3 ? b.leadNum : b.weight;
                    boolean an = Double.isNaN(av), bn = Double.isNaN(bv);
                    if (an != bn) return an ? 1 : -1;
                    if (an) return 0;
                    return Double.compare(av, bv) * dir;
                }
                return Double.compare(a.pct, b.pct) * dir;
            }
        });
        int shown = Math.min(60, filtered.size());
        if (countView != null) countView.setText(shown + " 只 · 共 " + filtered.size());
        if (fallbackUsed) sub.setText("相关涨停股 · 开盘啦");
        if (limitMode && !filtered.isEmpty()) {
            double seal = 0;
            for (ConceptStock s : filtered) seal += Math.max(0, s.sealAmount);
            LinearLayout summary = Ui.card2(this);
            LinearLayout sr = Ui.row(this);
            sr.addView(Ui.tv(this, ("涨停池".equals(source) ? "涨停 " : "跌停 ")
                    + filtered.size() + " 家", 12, Ui.TEXT, true));
            View ssp = new View(this);
            sr.addView(ssp, new LinearLayout.LayoutParams(0, 1, 1f));
            sr.addView(Ui.tv(this, "封单合计 " + Ui.money(seal), 10.5f, Ui.GOLD, false));
            summary.addView(sr);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.bottomMargin = Ui.dp(this, 9);
            listBox.addView(summary, slp);
        }
        if (filtered.isEmpty()) {
            listBox.addView(empty(rows.isEmpty() ? "暂未获取到成份股，可稍后重试" : "没有符合筛选条件的成份股", true));
            return;
        }
        LinearLayout card = Ui.card(this);
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 2), Ui.dp(this, 14), Ui.dp(this, 2));
        for (int i = 0; i < shown; i++) {
            final ConceptStock s = filtered.get(i);
            LinearLayout row = Ui.col(this);
            row.setPadding(0, Ui.dp(this, 11), 0, Ui.dp(this, 11));

            LinearLayout r1 = Ui.row(this);
            TextView rank = Ui.bold(this, String.format(Locale.CHINA, "%02d", i + 1),
                    9.5f, i < 3 ? Ui.GOLD : Ui.MUTED);
            rank.setWidth(Ui.dp(this, 24));
            r1.addView(rank);
            r1.addView(Ui.bold(this, s.name, 15, Ui.TEXT));
            TextView codeV = Ui.tv(this, "  " + s.code, 9.5f, Ui.MUTED, false);
            Ui.copyCodeOnLongClick(this, codeV, s.code);
            r1.addView(codeV);
            if (s.core) {
                TextView coreTag = Ui.pill(this, "核心", Ui.GOLD, Ui.GOLD_BG);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                clp.leftMargin = Ui.dp(this, 5);
                r1.addView(coreTag, clp);
            }
            View sp = new View(this);
            r1.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
            r1.addView(Ui.bold(this, Ui.pct(s.pct), 14, Ui.pctColor(s.pct)));
            row.addView(r1);

            LinearLayout r2 = Ui.row(this);
            r2.setPadding(0, Ui.dp(this, 3), 0, 0);
            boolean isLimitMode = "涨停池".equals(source) || "跌停池".equals(source);
            r2.addView(Ui.tv(this, "现价 " + Ui.price(s.price), 10, Ui.pctColor(s.pct), false));
            if (isLimitMode) {
                // 涨停/跌停模式:去掉流通市值,改为展示涨停类型 / 几天几板 / 封单额
                if (!s.limitType.isEmpty()) {
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.leftMargin = Ui.dp(this, 8);
                    r2.addView(Ui.pill(this, s.limitType, Ui.GOLD, Ui.GOLD_BG), lp);
                }
                if (!s.boards.isEmpty()) {
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.leftMargin = Ui.dp(this, 6);
                    r2.addView(Ui.pill(this, s.boards, Ui.BLUE, 0xFF14202C), lp);
                }
                if (s.sealAmount > 0) {
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.leftMargin = Ui.dp(this, 8);
                    r2.addView(Ui.tv(this, "封单 " + Ui.money(s.sealAmount)
                            + (s.sealTime > 0 ? " · " + Repo.hm(s.sealTime) : ""), 10, Ui.MUTED, false), lp);
                }
                row.addView(r2);
                LinearLayout r3 = Ui.row(this);
                r3.setPadding(0, Ui.dp(this, 4), 0, 0);
                if (!Double.isNaN(s.heat)) {
                    r3.addView(Ui.tv(this, "换手 " + String.format(Locale.CHINA, "%.2f%%", s.heat),
                            10, Ui.MUTED, false));
                }
                if (!Double.isNaN(s.volRatio)) {
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.leftMargin = Ui.dp(this, 12);
                    r3.addView(Ui.tv(this, "量比 " + String.format(Locale.CHINA, "%.2f", s.volRatio),
                            10, Ui.MUTED, false), lp);
                }
                if (s.amount > 0) {
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.leftMargin = Ui.dp(this, 12);
                    r3.addView(Ui.tv(this, "成交 " + Ui.money(s.amount), 10, Ui.MUTED, false), lp);
                }
                if (s.marketCap > 0) {
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.leftMargin = Ui.dp(this, 12);
                    r3.addView(Ui.tv(this, "总市值 " + Ui.amount(s.marketCap / 1e8),
                            10, Ui.MUTED, false), lp);
                }
                if (r3.getChildCount() > 0) row.addView(r3);
            } else {
                r2.addView(Ui.tv(this, "   总市值 " + Ui.amount(s.marketCap / 1e8), 10, Ui.MUTED, false));
                if (!Double.isNaN(s.mainInflow)) {
                    r2.addView(Ui.tv(this, "   主力 " + (s.mainInflow >= 0 ? "+" : "") + Ui.money(s.mainInflow),
                            10, Ui.pctColor(s.mainInflow), false));
                }
                boolean clsExtra = s.leadNum > 0 || s.weight > 0;
                if (!clsExtra && !Double.isNaN(s.heat)) {
                    r2.addView(Ui.tv(this, "   换手 " + String.format(Locale.CHINA, "%.2f%%", s.heat),
                            10, Ui.MUTED, false));
                }
                row.addView(r2);
                if (clsExtra) {
                    LinearLayout r3 = Ui.row(this);
                    r3.setPadding(0, Ui.dp(this, 4), 0, 0);
                    if (s.leadNum > 0) {
                        r3.addView(Ui.tv(this, "领涨 " + s.leadNum + "次", 10, Ui.GOLD, false));
                    }
                    if (s.weight > 0) {
                        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        wlp.leftMargin = Ui.dp(this, 12);
                        r3.addView(Ui.tv(this, "权重 " + s.weight, 10, Ui.MUTED, false), wlp);
                    }
                    if (!Double.isNaN(s.heat)) {
                        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        hlp.leftMargin = Ui.dp(this, 12);
                        r3.addView(Ui.tv(this, "换手 " + String.format(Locale.CHINA, "%.2f%%", s.heat),
                                10, Ui.MUTED, false), hlp);
                    }
                    row.addView(r3);
                }
            }

            if (!isLimitMode && s.desc != null && !s.desc.isEmpty()) {
                TextView d = Ui.tv(this, s.desc, 10.5f, 0xFFAAB4C4, false);
                d.setMaxLines(3);
                d.setEllipsize(android.text.TextUtils.TruncateAt.END);
                d.setPadding(0, Ui.dp(this, 5), 0, 0);
                row.addView(d);
            }
            if (s.concepts != null && !s.concepts.isEmpty()) {
                TextView fc = Ui.tv(this, "风口概念  " + s.concepts, 10, Ui.GOLD, false);
                fc.setPadding(0, Ui.dp(this, 4), 0, 0);
                row.addView(fc);
            }
            Ui.click(row, new Runnable() {
                public void run() {
                    Intent i = new Intent(ConceptStocksActivity.this, StockDetailActivity.class);
                    i.putExtra("code", s.code);
                    i.putExtra("name", s.name);
                    startActivity(i);
                }
            });
            card.addView(row);
            if (i < shown - 1) {
                card.addView(Ui.line(this), new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)));
            }
        }
        listBox.addView(card);
        String srcName = dataSrc.isEmpty() ? "公开行情接口" : dataSrc;
        TextView note = Ui.tv(this, "成份股数据来自" + srcName + "，行情可能有延迟，不构成投资建议。",
                9.5f, Ui.MUTED, false);
        note.setPadding(0, Ui.dp(this, 8), 0, 0);
        listBox.addView(note);
    }

    private String boardOf(ConceptStock s) {
        String b = s.boards == null ? "" : s.boards.trim();
        if (b.isEmpty() || "null".equals(b)) return "其他";
        return b;
    }

    private boolean sameConcept(String a, String b) {
        String x = a == null ? "" : a.replace("概念", "").replace("板块", "").trim();
        String y = b == null ? "" : b.replace("概念", "").replace("板块", "").trim();
        return !x.isEmpty() && (x.equals(y) || x.contains(y) || y.contains(x));
    }

    private void reloadSorted() {
        renderRows();
        load(true);
    }

    private TextView sortBtn(String text, int mode) {
        boolean active = sortMode == mode;
        TextView v = Ui.tv(this, text, 10, active ? Ui.GOLD : Ui.SUB, active);
        v.setPadding(Ui.dp(this, 8), Ui.dp(this, 5), Ui.dp(this, 8), Ui.dp(this, 5));
        v.setBackground(Ui.bg(active ? Ui.GOLD_BG : 0xFF171E2A, 8,
                active ? 0xFF5D4922 : Ui.LINE, 1, this));
        return v;
    }

    private void updateSort(TextView... btns) {
        String[] names = {"涨幅", "主力净流入", "换手率", "领涨次数", "权重"};
        for (int i = 0; i < names.length && i < btns.length; i++) {
            TextView b = btns[i];
            if (b == null) continue;
            b.setText(names[i] + " " + (sortMode == i ? (sortAsc ? "↑" : "↓") : ""));
            b.setTextColor(sortMode == i ? Ui.GOLD : Ui.SUB);
            b.setBackground(Ui.bg(sortMode == i ? Ui.GOLD_BG : 0xFF171E2A, 8,
                    sortMode == i ? 0xFF5D4922 : Ui.LINE, 1, this));
        }
    }

    private View empty(String text, boolean retry) {
        LinearLayout card = Ui.card(this);
        TextView t = Ui.tv(this, text, 12, Ui.SUB, false);
        t.setGravity(Gravity.CENTER);
        card.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 70)));
        if (retry) {
            TextView b = Ui.action(this, "重试");
            b.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.gravity = Gravity.CENTER_HORIZONTAL;
            card.addView(b, lp);
            Ui.click(b, new Runnable() {
                public void run() {
                    if (listBox != null) {
                        listBox.removeAllViews();
                        listBox.addView(empty("正在读取成份股…", false));
                    }
                    load();
                }
            });
        }
        return card;
    }
}
