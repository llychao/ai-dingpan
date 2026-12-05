package com.dsh.aidingpan;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.dsh.aidingpan.Ui.NavIcon;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private static final int TAB_AI = 0;
    private static final int TAB_RADAR = 1;
    private static final int TAB_WATCH = 2;
    private static final int TAB_LIVE = 3;
    private static final int TAB_LHB = 4;
    private static final int TAB_SETTINGS = 5;

    private FrameLayout content;
    private final List<NavItem> navs = new ArrayList<>();
    private Snapshot snap;
    private volatile boolean loading;
    private long lastLoad;
    private int tab = TAB_LIVE;
    private int liveFilter = 0;
    private int liveLimit = 30;
    private int sectorSort = 0; // 0 强度, 1 涨幅, 2 主力净额
    private boolean sectorAsc = false;
    private int sectorSource = 0;
    private List<SectorRow> clsSectors;
    private List<LiveRow> clsLive;
    private boolean clsLoading;
    private int liveScroll = 0;
    private ScrollView liveScrollView;
    private ScrollView watchScrollView;
    private int watchScroll = 0;
    private int watchShown = 10;
    private LinearLayout watchCard;
    private TextView watchFooter;
    private long watchLast = 0;
    private TextView headerSub;
    private Ui.RefreshView refreshView;
    private int limitFilter = 0;
    private RankingData rankings;
    private boolean rankingLoading;
    private long rankLast;
    private Ui.RefreshView rankRefresh;
    private LinearLayout rankListBox;
    private TextView rankUpdated;
    private boolean aiPointsExpanded = true;
    private int rankTab = 0;
    private boolean rankAsc = false;
    private String expandedLhbCode = "";
    private final java.util.Set<String> expandedLive = new java.util.LinkedHashSet<>();
    private final java.util.Set<String> expandedWatchConcepts = new java.util.LinkedHashSet<>();
    private final java.util.Set<String> rankExclude = new java.util.LinkedHashSet<>();
    private List<QuoteRow> watchRows;
    private boolean watchLoading;
    private boolean watchLoaded;
    private boolean watchEdit;
    private int watchSort = 0;
    private int addSeq = 0;
    private final java.util.Set<String> watchSelected = new java.util.LinkedHashSet<>();
    private AlertDialog addDialog;
    private String selfTestText = "";
    private boolean testing;
    private boolean addPermissionAsked;
    private boolean searchDialogMode;

    private final Handler h = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.CHINA);

    private final Runnable ticker = new Runnable() {
        public void run() {
            if (headerSub != null && tab == TAB_LIVE) headerSub.setText(subtitle());
            long now = System.currentTimeMillis();
            long interval = refreshInterval();
            // 龙虎榜为收盘后静态榜单,不参与自动刷新,也不受"刷新频率"设置控制
            boolean autoTab = tab == TAB_RADAR || tab == TAB_LIVE || tab == TAB_WATCH;
            if (autoTab && !loading && now - lastLoad > interval) {
                if (tab == TAB_WATCH && !watchLoading && now - watchLast > interval) loadWatch();
                else if (tab != TAB_WATCH) refresh(false);
            }
            if (tab == TAB_AI && !rankingLoading && now - rankLast > 3000L) loadRankings();
            h.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Window w = getWindow();
        w.setStatusBarColor(Ui.BG);
        w.setNavigationBarColor(Ui.NAV);
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        buildShell();
        snap = Repo.Cache.load(this);
        renderCurrent();
        refresh(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        h.removeCallbacks(ticker);
        h.post(ticker);
        if (tab == TAB_WATCH) {
            watchLoaded = false;
            loadWatch();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(ticker);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
    }

    @Override
    public void onBackPressed() {
        if (tab != TAB_LIVE) {
            selectTab(TAB_LIVE);
        } else {
            super.onBackPressed();
        }
    }

    // ================================================================ 主框架

    private void buildShell() {
        LinearLayout root = Ui.col(this);
        root.setBackgroundColor(Ui.BG);
        FrameLayout stage = new FrameLayout(this);
        content = new FrameLayout(this);
        stage.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        Ui.SearchView search = new Ui.SearchView(this);
        search.setBackground(Ui.bg(0xFF151B26, 20, Ui.LINE, 1, this));
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40));
        slp.gravity = Gravity.TOP | Gravity.END;
        slp.topMargin = Ui.dp(this, 12);
        slp.rightMargin = Ui.dp(this, 10);
        stage.addView(search, slp);
        Ui.click(search, new Runnable() {
            public void run() { showSearchDialog(); }
        });
        root.addView(stage, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(buildNav());
        setContentView(root);
    }

    private View buildNav() {
        LinearLayout outer = Ui.col(this);
        outer.setBackgroundColor(Ui.NAV);
        View line = Ui.line(this);
        outer.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)));
        LinearLayout row = Ui.row(this);
        row.setPadding(Ui.dp(this, 4), Ui.dp(this, 7), Ui.dp(this, 4), Ui.dp(this, 5));
        outer.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 60)));

        String[] labels = {"自选", "直播", "龙虎榜", "设置"};
        int[] icons = {Ui.NavIcon.STAR, Ui.NavIcon.LIVE, Ui.NavIcon.BARS, Ui.NavIcon.GEAR};
        int[] tabIds = {TAB_WATCH, TAB_LIVE, TAB_LHB, TAB_SETTINGS};
        for (int i = 0; i < labels.length; i++) {
            final int idx = tabIds[i];
            LinearLayout item = Ui.col(this);
            item.setGravity(Gravity.CENTER);
            NavIcon ic = new NavIcon(this, icons[i]);
            item.addView(ic, new LinearLayout.LayoutParams(Ui.dp(this, 23), Ui.dp(this, 23)));
            TextView label = Ui.tv(this, labels[i], 10, Ui.MUTED, false);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0, Ui.dp(this, 3), 0, 0);
            item.addView(label);
            Ui.click(item, new Runnable() {
                public void run() {
                    selectTab(idx);
                }
            });
            row.addView(item, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            navs.add(new NavItem(ic, label, idx));
        }
        updateNav();
        return outer;
    }

    private void updateNav() {
        for (int i = 0; i < navs.size(); i++) {
            boolean active = navs.get(i).tab == tab;
            navs.get(i).icon.setColor(active ? Ui.GOLD : Ui.MUTED);
            navs.get(i).label.setTextColor(active ? Ui.GOLD : Ui.MUTED);
            navs.get(i).label.setTypeface(Typeface.create("sans-serif", active ? Typeface.BOLD : Typeface.NORMAL));
        }
    }

    private void selectTab(int t) {
        if (t == tab && content.getChildCount() > 0) return;
        if (tab == TAB_LIVE && liveScrollView != null) liveScroll = liveScrollView.getScrollY();
        if (tab == TAB_WATCH && watchScrollView != null) watchScroll = watchScrollView.getScrollY();
        tab = t;
        liveScrollView = null;
        headerSub = null;
        updateNav();
        renderCurrent();
        if (t == TAB_WATCH) loadWatch();
    }

    private void renderCurrent() {
        if (content == null) return;
        if (tab == TAB_LIVE && liveScrollView != null) liveScroll = liveScrollView.getScrollY();
        if (tab == TAB_WATCH && watchScrollView != null) watchScroll = watchScrollView.getScrollY();
        content.removeAllViews();
        headerSub = null;
        liveScrollView = null;
        watchScrollView = null;
        watchCard = null;
        watchFooter = null;
        switch (tab) {
            case TAB_AI:
                content.addView(buildAiPage());
                break;
            case TAB_RADAR:
                content.addView(buildRadarPage());
                break;
            case TAB_WATCH:
                content.addView(buildWatchPage());
                break;
            case TAB_LHB:
                content.addView(buildLhbPage());
                break;
            case TAB_SETTINGS:
                content.addView(buildSettingsPage());
                break;
            case TAB_LIVE:
            default:
                content.addView(buildLivePage());
                break;
        }
    }

    // ================================================================ 数据刷新

    private void refresh(boolean manual) {
        if (loading) {
            if (manual) Toast.makeText(this, "正在刷新…", Toast.LENGTH_SHORT).show();
            return;
        }
        loading = true;
        if (refreshView != null) refreshView.setLoading(true);
        if (manual) Repo.forceSecondary();
        if (headerSub != null) headerSub.setText("正在刷新 · " + subtitleSource());
        if (manual) Toast.makeText(this, "正在刷新盘面…", Toast.LENGTH_SHORT).show();
        io.execute(new Runnable() {
            public void run() {
                final Snapshot s = Repo.load(MainActivity.this);
                runOnUiThread(new Runnable() {
                    public void run() {
                        snap = s;
                        loading = false;
                        if (refreshView != null) refreshView.setLoading(false);
                        lastLoad = System.currentTimeMillis();
                        if (manual) Toast.makeText(MainActivity.this, "已更新", Toast.LENGTH_SHORT).show();
                        renderCurrent();
                    }
                });
            }
        });
    }

    private long refreshInterval() {
        int sec = Math.max(10, Repo.Store.refreshSec(this));
        long base = sec * 1000L;
        if (!marketOpen()) base = Math.max(base, 90_000L);
        return base;
    }

    private boolean marketOpen() {
        Calendar c = Calendar.getInstance();
        int day = c.get(Calendar.DAY_OF_WEEK);
        if (day == Calendar.SATURDAY || day == Calendar.SUNDAY) return false;
        int m = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
        return (m >= 9 * 60 + 10 && m <= 11 * 60 + 45) || (m >= 12 * 60 + 55 && m <= 15 * 60 + 10);
    }

    private String subtitleSource() {
        if (snap == null) return "开盘啦";
        return snap.mainSource();
    }

    private String subtitle() {
        if (headerSub == null) return "";
        if (loading) return "正在刷新 · " + subtitleSource();
        if (sectorSource == 1) {
            int n = clsLive == null ? 0 : clsLive.size();
            return "异动雷达 · 板块强度 · 财联社 · " + n + " 条 · "
                    + (clsLoading ? "加载中" : ago(snap == null ? 0 : snap.ts));
        }
        int n = snap == null ? 0 : snap.live.size();
        String src = snap == null ? "连接中" : snap.mainSource();
        String when = snap == null ? "同步中" : ago(snap.ts);
        return "异动雷达 · 板块强度 · " + src + " · " + n + " 条 · " + when;
    }

    private String ago(long ts) {
        if (ts <= 0) return "同步中";
        long d = Math.max(0, System.currentTimeMillis() - ts) / 1000;
        if (d < 15) return "刚刚更新";
        if (d < 60) return d + "秒前";
        if (d < 3600) return (d / 60) + "分钟前";
        return hm.format(new Date(ts)) + " 更新";
    }

    // ================================================================ 页面公共

    private LinearLayout pageShell() {
        LinearLayout root = Ui.col(this);
        root.setPadding(Ui.dp(this, 18), Ui.dp(this, 12), Ui.dp(this, 18), Ui.dp(this, 28));
        return root;
    }

    private ScrollView pageScroll() {
        Ui.PullScrollView sv = new Ui.PullScrollView(this);
        sv.setOnRefresh(new Ui.PullScrollView.OnRefresh() {
            public void onRefresh() { refreshCurrentPage(); }
        });
        sv.addView(pageShell(), new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return sv;
    }

    private void refreshCurrentPage() {
        if (tab == TAB_WATCH) {
            watchRows = null;
            watchLoaded = false;
            loadWatch();
        } else if (tab == TAB_LIVE && sectorSource == 1) {
            clsSectors = null;
            clsLive = null;
            loadClsSectors();
        } else {
            refresh(true);
        }
    }

    private LinearLayout pageHeader(LinearLayout root, String title, String sub, boolean dot) {
        return pageHeader(root, title, sub, dot, true);
    }

    private LinearLayout pageHeader(LinearLayout root, String title, String sub, boolean dot, boolean showRefresh) {
        LinearLayout top = Ui.row(this);
        top.setPadding(0, 0, Ui.dp(this, 50), 0);
        TextView t = Ui.bold(this, title, 27, Ui.TEXT);
        t.setLetterSpacing(0.01f);
        top.addView(t);
        if (dot) {
            View d = new View(this);
            d.setBackground(Ui.bg(Ui.UP, 20, this));
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(this, 7), Ui.dp(this, 7));
            dlp.leftMargin = Ui.dp(this, 8);
            top.addView(d, dlp);
            TextView live = Ui.tv(this, "实时", 11, Ui.UP, true);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            llp.leftMargin = Ui.dp(this, 4);
            top.addView(live, llp);
        }
        View spacer = new View(this);
        top.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        if (showRefresh) {
            Ui.RefreshView refresh = new Ui.RefreshView(this);
            refresh.setLoading(loading);
            refresh.setBackground(Ui.bg(0xFF151B26, 20, Ui.LINE, 1, this));
            top.addView(refresh, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
            Ui.click(refresh, new Runnable() {
                public void run() {
                    refresh(true);
                }
            });
            refreshView = refresh;
        } else {
            refreshView = null;
        }
        root.addView(top);

        headerSub = Ui.tv(this, sub, 12, Ui.SUB, false);
        headerSub.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 14));
        root.addView(headerSub);
        return top;
    }

    private void addSectionTitle(LinearLayout root, String title, String badge, View right) {
        LinearLayout row = Ui.row(this);
        row.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 10));
        row.addView(Ui.bold(this, title, 16, Ui.TEXT));
        if (badge != null && !badge.isEmpty()) {
            TextView b = Ui.tv(this, badge, 9, Ui.MUTED, false);
            b.setPadding(Ui.dp(this, 5), Ui.dp(this, 2), Ui.dp(this, 5), Ui.dp(this, 2));
            b.setBackground(Ui.bg(0xFF171E29, 5, this));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = Ui.dp(this, 7);
            row.addView(b, lp);
        }
        View spacer = new View(this);
        row.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        if (right != null) row.addView(right);
        root.addView(row);
    }

    private View banner(String text, boolean warn) {
        TextView v = Ui.tv(this, text, 11, warn ? Ui.GOLD : Ui.SUB, false);
        v.setPadding(Ui.dp(this, 12), Ui.dp(this, 9), Ui.dp(this, 12), Ui.dp(this, 9));
        v.setBackground(Ui.bg(warn ? 0xFF211B10 : 0xFF10151F, 10,
                warn ? 0xFF4C3A17 : Ui.LINE, 1, this));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 10);
        v.setLayoutParams(lp);
        return v;
    }

    private LinearLayout emptyCard(String title, String desc, String action, Runnable r) {
        LinearLayout card = Ui.card(this);
        TextView t = Ui.bold(this, title, 15, Ui.TEXT);
        t.setGravity(Gravity.CENTER);
        card.addView(t);
        TextView d = Ui.tv(this, desc, 12, Ui.SUB, false);
        d.setGravity(Gravity.CENTER);
        d.setPadding(0, Ui.dp(this, 7), 0, r == null ? 0 : Ui.dp(this, 12));
        card.addView(d);
        if (r != null) {
            TextView b = Ui.action(this, action);
            b.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.gravity = Gravity.CENTER_HORIZONTAL;
            card.addView(b, lp);
            Ui.click(b, r);
        }
        return card;
    }

    // ================================================================ 直播页

    private View buildLivePage() {
        if (tab == TAB_LIVE && liveScrollView != null) liveScroll = liveScrollView.getScrollY();
        ScrollView sv = pageScroll();
        liveScrollView = sv;
        LinearLayout root = (LinearLayout) ((ViewGroup) sv.getChildAt(0));
        root.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 22));
        pageHeader(root, "大盘直播", subtitle(), true);

        if (snap != null && snap.stale) {
            root.addView(banner("离线缓存 · " + snap.note + " · " + ago(snap.ts), true));
        }
        if (snap == null && loading) {
            LinearLayout c = Ui.card(this);
            TextView t = Ui.tv(this, "正在连接开盘啦行情…", 13, Ui.SUB, false);
            t.setGravity(Gravity.CENTER);
            c.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 100)));
            root.addView(c);
            return sv;
        }

        root.addView(buildMarketCard());
        root.addView(Ui.spacer(this, 12));
        root.addView(buildSectorSection());
        root.addView(Ui.spacer(this, 10));
        root.addView(buildLiveFilters());

        View timeline = buildTimeline();
        root.addView(timeline);

        final FrameLayout wrap = new FrameLayout(this);
        wrap.addView(sv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        final LinearLayout sticky = Ui.col(this);
        sticky.setBackgroundColor(0xFF0B1016);
        LinearLayout stickyRow = Ui.row(this);
        stickyRow.setPadding(Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 6));
        stickyRow.addView(Ui.bold(this, "异动雷达", 14, Ui.TEXT));
        View stickySp = new View(this);
        stickyRow.addView(stickySp, new LinearLayout.LayoutParams(0, 1, 1f));
        stickyRow.addView(Ui.tv(this, sectorSource == 1 ? "财联社" : "开盘啦", 9, Ui.MUTED, false));
        sticky.addView(stickyRow);
        sticky.addView(Ui.line(this), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)));
        sticky.setVisibility(View.GONE);
        FrameLayout.LayoutParams stickyLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stickyLp.gravity = Gravity.TOP;
        wrap.addView(sticky, stickyLp);
        sv.getViewTreeObserver().addOnScrollChangedListener(new android.view.ViewTreeObserver.OnScrollChangedListener() {
            public void onScrollChanged() {
                if (liveScrollView != null) {
                    liveScroll = liveScrollView.getScrollY();
                    sticky.setVisibility(liveScroll > Ui.dp(MainActivity.this, 220) ? View.VISIBLE : View.GONE);
                }
            }
        });
        sv.post(new Runnable() {
            public void run() {
                if (liveScrollView != null) liveScrollView.scrollTo(0, liveScroll);
            }
        });
        return wrap;
    }

    private View buildMarketCard() {
        LinearLayout card = Ui.card(this);
        card.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        List<IndexRow> idx = snap == null ? new ArrayList<IndexRow>() : snap.indices;
        if (idx.isEmpty()) {
            TextView t = Ui.tv(this, "指数数据加载中…", 13, Ui.SUB, false);
            t.setGravity(Gravity.CENTER);
            card.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 90)));
            return card;
        }
        for (int i = 0; i < 6; i++) {
            if (i % 3 == 0) {
                LinearLayout row = Ui.row(this);
                row.setBaselineAligned(false);
                card.addView(row);
            }
            LinearLayout parent = (LinearLayout) card.getChildAt(card.getChildCount() - 1);
            if (i < idx.size() && i < 6) {
                final IndexRow ir = idx.get(i);
                View cell = indexCell(ir);
                Ui.click(cell, new Runnable() {
                    public void run() { openStock(ir.code, ir.name); }
                });
                parent.addView(cell, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            } else {
                View v = new View(this);
                parent.addView(v, new LinearLayout.LayoutParams(0, 1, 1f));
            }
        }

        View d1 = Ui.line(this);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1));
        dlp.topMargin = Ui.dp(this, 9);
        dlp.bottomMargin = Ui.dp(this, 8);
        card.addView(d1, dlp);

        LinearLayout amountRow = Ui.row(this);
        amountRow.setBaselineAligned(false);
        amountRow.addView(amountCell("两市成交额", Ui.amount(snap == null ? Double.NaN : snap.amountYi),
                Ui.TEXT, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        amountRow.addView(amountCell("今日预测量能", Ui.amount(snap == null ? Double.NaN : snap.predictedYi),
                Ui.GOLD, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(amountRow);

        View d2 = Ui.line(this);
        LinearLayout.LayoutParams dlp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1));
        dlp2.topMargin = Ui.dp(this, 8);
        dlp2.bottomMargin = Ui.dp(this, 8);
        card.addView(d2, dlp2);

        LinearLayout stats = Ui.row(this);
        stats.setBaselineAligned(false);
        String zt = snap == null || snap.zt == 0 ? "—" : String.valueOf(snap.zt);
        String dt = snap == null || snap.dt == 0 ? "—" : String.valueOf(snap.dt);
        String up = snap == null || snap.up == 0 ? "—" : String.valueOf(snap.up);
        String down = snap == null || snap.down == 0 ? "—" : String.valueOf(snap.down);
        String mood = snap == null ? "—" : snap.heat() + "%";
        stats.addView(statCell("涨停", zt, Ui.UP, "成份股›", new Runnable() {
            public void run() { openLimitPool(true); }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        stats.addView(statCell("跌停", dt, Ui.DOWN, "成份股›", new Runnable() {
            public void run() { openLimitPool(false); }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        stats.addView(statCell("上涨", up, Ui.UP, ""), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        stats.addView(statCell("下跌", down, Ui.DOWN, ""), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        stats.addView(statCell("情绪", mood, Ui.GOLD, ""), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(stats);
        return card;
    }

    private View indexCell(IndexRow r) {
        LinearLayout c = Ui.col(this);
        c.setPadding(0, Ui.dp(this, 1), Ui.dp(this, 5), Ui.dp(this, 5));
        c.addView(Ui.tv(this, r.name, 9.5f, Ui.SUB, false));
        TextView p = Ui.bold(this, Ui.price(r.price), 17, Ui.pctColor(r.pct));
        p.setPadding(0, Ui.dp(this, 2), 0, 0);
        c.addView(p);
        TextView pct = Ui.tv(this, Ui.pct(r.pct), 10.5f, Ui.pctColor(r.pct), false);
        pct.setPadding(0, Ui.dp(this, 1), 0, 0);
        c.addView(pct);
        return c;
    }

    private View amountCell(String label, String value, int color, boolean gold) {
        LinearLayout c = Ui.col(this);
        c.setPadding(0, 0, Ui.dp(this, 8), 0);
        c.addView(Ui.tv(this, label, 9.5f, Ui.SUB, false));
        TextView v = Ui.bold(this, value, 16, color);
        v.setPadding(0, Ui.dp(this, 3), 0, 0);
        c.addView(v);
        return c;
    }

    private View statCell(String label, String value, int color, String hint) {
        return statCell(label, value, color, hint, null);
    }

    private View statCell(String label, String value, int color, String hint, final Runnable click) {
        LinearLayout c = Ui.col(this);
        c.setPadding(0, 0, Ui.dp(this, 3), 0);
        c.addView(Ui.tv(this, label + (hint.isEmpty() ? "" : " " + hint), 9.5f, Ui.SUB, false));
        TextView v = Ui.bold(this, value, 16, color);
        v.setPadding(0, Ui.dp(this, 3), 0, 0);
        c.addView(v);
        if (click != null) Ui.click(c, click);
        return c;
    }

    /** 打开涨停/跌停池成份股列表：东方财富优先，财联社兜底。 */
    private void openLimitPool(boolean up) {
        Intent i = new Intent(this, ConceptStocksActivity.class);
        i.putExtra("name", up ? "今日涨停" : "今日跌停");
        i.putExtra("source", up ? "涨停池" : "跌停池");
        i.putExtra("pct", 0);
        if (snap != null) {
            StringBuilder cb = new StringBuilder();
            for (LimitRow l : snap.limits) {
                if (l.sector == null || l.sector.isEmpty()) continue;
                if (cb.length() > 0) cb.append('\n');
                cb.append(l.code).append('|').append(l.sector);
            }
            i.putExtra("concepts", cb.toString());
        }
        startActivity(i);
    }

    private List<SectorRow> activeSectors() {
        if (sectorSource == 1) {
            return clsSectors == null ? new ArrayList<SectorRow>() : new ArrayList<>(clsSectors);
        }
        return snap == null ? new ArrayList<SectorRow>() : new ArrayList<>(snap.sectors);
    }

    private void loadClsSectors() {
        if (clsLoading) return;
        clsLoading = true;
        io.execute(new Runnable() {
            public void run() {
                final List<SectorRow> rows = Repo.loadClsSectors();
                final List<LiveRow> live = Repo.loadClsLive();
                runOnUiThread(new Runnable() {
                    public void run() {
                        clsSectors = rows;
                        clsLive = live;
                        clsLoading = false;
                        if (tab == TAB_LIVE) renderCurrent();
                    }
                });
            }
        });
    }

    private void switchSectorSource(int source) {
        if (sectorSource == source) return;
        sectorSource = source;
        if (source == 1 && clsSectors == null) loadClsSectors();
        renderCurrent();
    }

    private View buildSectorSection() {
        LinearLayout box = Ui.col(this);
        LinearLayout head = Ui.row(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, 0, 0, Ui.dp(this, 7));
        head.addView(Ui.bold(this, "板块强度", 17, Ui.TEXT));
        TextView sourceLabel = Ui.tv(this, "来源", 9, Ui.MUTED, false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.leftMargin = Ui.dp(this, 8);
        head.addView(sourceLabel, slp);
        final TextView dropdown = Ui.tv(this, (sectorSource == 0 ? "开盘啦" : "财联社") + " ▾",
                10.5f, Ui.GOLD, true);
        dropdown.setGravity(Gravity.CENTER);
        dropdown.setPadding(Ui.dp(this, 9), Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4));
        dropdown.setBackground(Ui.bg(0xFF171E2A, 10, 0xFF2E3A4D, 1, this));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.leftMargin = Ui.dp(this, 5);
        head.addView(dropdown, dlp);
        Ui.click(dropdown, new Runnable() {
            public void run() {
                PopupMenu pm = new PopupMenu(MainActivity.this, dropdown);
                pm.getMenu().add("开盘啦");
                pm.getMenu().add("财联社");
                pm.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                    public boolean onMenuItemClick(android.view.MenuItem item) {
                        switchSectorSource("财联社".contentEquals(item.getTitle()) ? 1 : 0);
                        return true;
                    }
                });
                pm.show();
            }
        });
        View sp = new View(this);
        head.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));

        LinearLayout seg = Ui.row(this);
        seg.setBackground(Ui.bg(0xFF111722, 9, this));
        seg.setPadding(Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 2));
        TextView byStrength = segItem("强度 " + (sectorSort == 0 ? (sectorAsc ? "↑" : "↓") : ""), sectorSort == 0);
        TextView byPct = segItem("涨幅 " + (sectorSort == 1 ? (sectorAsc ? "↑" : "↓") : ""), sectorSort == 1);
        TextView byMain = segItem("主力 " + (sectorSort == 2 ? (sectorAsc ? "↑" : "↓") : ""), sectorSort == 2);
        seg.addView(byStrength);
        seg.addView(byPct);
        seg.addView(byMain);
        Ui.click(byStrength, new Runnable() {
            public void run() { chooseSectorSort(0); }
        });
        Ui.click(byPct, new Runnable() {
            public void run() { chooseSectorSort(1); }
        });
        Ui.click(byMain, new Runnable() {
            public void run() { chooseSectorSort(2); }
        });
        head.addView(seg);
        box.addView(head);

        List<SectorRow> sectors = activeSectors();
        if (sectorSource == 1 && clsSectors == null) {
            TextView v = Ui.tv(this, "财联社板块加载中…", 12, Ui.SUB, false);
            v.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            box.addView(v);
            if (!clsLoading) loadClsSectors();
            return box;
        }
        final int mode = sectorSort;
        final boolean asc = sectorAsc;
        java.util.Collections.sort(sectors, new java.util.Comparator<SectorRow>() {
            public int compare(SectorRow a, SectorRow b) {
                double av = mode == 1 ? a.pct : mode == 2 ? a.mainNet : a.strength;
                double bv = mode == 1 ? b.pct : mode == 2 ? b.mainNet : b.strength;
                boolean an = Double.isNaN(av), bn = Double.isNaN(bv);
                if (an != bn) return an ? 1 : -1;
                if (an) return 0;
                return asc ? Double.compare(av, bv) : Double.compare(bv, av);
            }
        });
        if (sectors.isEmpty()) {
            TextView v = Ui.tv(this, "板块数据加载中…", 12, Ui.SUB, false);
            v.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            box.addView(v);
            return box;
        }
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout cards = Ui.row(this);
        cards.setPadding(0, 0, Ui.dp(this, 2), 0);
        hs.addView(cards, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        for (int i = 0; i < Math.min(10, sectors.size()); i++) {
            SectorRow r = sectors.get(i);
            LinearLayout c = Ui.col(this);
            c.setPadding(Ui.dp(this, 6), Ui.dp(this, 7), Ui.dp(this, 6), Ui.dp(this, 6));
            c.setBackground(Ui.bg(0xFF141A25, 10, i == 0 ? 0xFF3A2F1A : Ui.LINE, 1, this));
            TextView sectorName = Ui.tv(this, r.name, 9.5f, Ui.TEXT, true);
            sectorName.setSingleLine(true);
            sectorName.setEllipsize(android.text.TextUtils.TruncateAt.END);
            c.addView(sectorName);
            TextView p = Ui.bold(this, Ui.pct(r.pct), 11.5f, Ui.pctColor(r.pct));
            p.setSingleLine(true);
            p.setPadding(0, Ui.dp(this, 3), 0, 0);
            c.addView(p);
            String sub = r.strengthLabel;
            if (sectorSort == 2) {
                sub = Double.isNaN(r.mainNet) ? "主力 --"
                        : "主力 " + (r.mainNet >= 0 ? "+" : "") + Ui.money(r.mainNet);
            }
            TextView s = Ui.tv(this, sub, 7.5f,
                    sectorSort == 2 && !Double.isNaN(r.mainNet) ? Ui.pctColor(r.mainNet) : Ui.MUTED, false);
            s.setSingleLine(true);
            s.setEllipsize(android.text.TextUtils.TruncateAt.END);
            s.setPadding(0, Ui.dp(this, 1), 0, 0);
            c.addView(s);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 68), Ui.dp(this, 64));
            lp.rightMargin = Ui.dp(this, 4);
            cards.addView(c, lp);
            if (r.code != null && !r.code.isEmpty()) {
                Ui.click(c, new Runnable() {
                    public void run() { openSector(r); }
                });
            }
        }
        box.addView(hs);
        if (sectorSource == 1) {
            TextView note = Ui.tv(this, "财联社板块：强度按涨停家数统计", 9, Ui.MUTED, false);
            note.setPadding(0, Ui.dp(this, 5), 0, 0);
            box.addView(note);
        }
        return box;
    }

    private void chooseSectorSort(int mode) {
        if (sectorSort == mode) sectorAsc = !sectorAsc;
        else { sectorSort = mode; sectorAsc = false; }
        renderCurrent();
    }

    private TextView segItem(String text, boolean active) {
        TextView v = Ui.tv(this, text, 11, active ? Ui.GOLD : Ui.SUB, active);
        v.setGravity(Gravity.CENTER);
        v.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        v.setBackground(Ui.bg(active ? 0xFF2A2113 : Color.TRANSPARENT, 8, this));
        return v;
    }

    private void openSector(SectorRow r) {
        String hint = "";
        StringBuilder fallback = new StringBuilder();
        if (snap != null) {
            for (LimitRow l : snap.limits) {
                boolean hit = (l.sector != null && l.sector.contains(r.name))
                        || (l.reason != null && l.reason.contains(r.name));
                if (!hit) continue;
                if (hint.isEmpty()) hint = l.code;
                if (fallback.length() < 3000) {
                    if (fallback.length() > 0) fallback.append('\n');
                    fallback.append(l.code).append('|').append(l.name).append('|').append(l.pct);
                }
            }
        }
        Intent i = new Intent(this, ConceptStocksActivity.class);
        i.putExtra("name", r.name);
        i.putExtra("code", r.code);
        i.putExtra("stock", hint);
        i.putExtra("pct", r.pct);
        i.putExtra("source", sectorSource == 1 ? "财联社" : "开盘啦");
        i.putExtra("fallback", fallback.toString());
        startActivity(i);
    }

    private void openSectorByName(String sectorName) {
        Intent i = new Intent(this, ConceptStocksActivity.class);
        i.putExtra("name", sectorName);
        i.putExtra("source", sectorSource == 1 ? "财联社" : "开盘啦");
        i.putExtra("pct", 0);
        startActivity(i);
    }

    private View buildLiveFilters() {
        liveFilter = 0;
        LinearLayout row = Ui.row(this);
        TextView all = Ui.tv(this, "异动雷达", 13, Ui.GOLD, true);
        all.setGravity(Gravity.CENTER);
        all.setPadding(Ui.dp(this, 13), Ui.dp(this, 7), Ui.dp(this, 13), Ui.dp(this, 7));
        all.setBackground(Ui.bg(0xFF2A2113, 11, 0xFF5D4922, 1, this));
        row.addView(all);
        return row;
    }

    private List<LiveRow> filteredLive() {
        if (sectorSource == 1) {
            return clsLive == null ? new ArrayList<LiveRow>() : new ArrayList<>(clsLive);
        }
        List<LiveRow> out = new ArrayList<>();
        if (snap == null) return out;
        out.addAll(snap.live);
        return out;
    }

    private View buildTimeline() {
        LinearLayout box = Ui.col(this);
        List<LiveRow> rows = filteredLive();
        LinearLayout head = Ui.row(this);
        head.setPadding(0, Ui.dp(this, 17), 0, Ui.dp(this, 10));
        head.addView(Ui.bold(this, "今天", 16, Ui.TEXT));
        TextView count = Ui.tv(this, rows.size() + " 条", 10, Ui.MUTED, false);
        count.setPadding(Ui.dp(this, 8), 0, 0, 0);
        head.addView(count);
        View line = Ui.line(this);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, Ui.dp(this, 1), 1f);
        llp.leftMargin = Ui.dp(this, 12);
        head.addView(line, llp);
        box.addView(head);
        if (rows.isEmpty()) {
            String sub = sectorSource == 1
                    ? (clsLoading ? "正在加载财联社直播…" : "财联社直播暂无内容")
                    : (loading ? "正在拉取大盘直播…" : "当前没有播报");
            box.addView(emptyCard("暂无播报", sub, null, null));
            return box;
        }
        int n = Math.min(liveLimit, rows.size());
        for (int i = 0; i < n; i++) {
            box.addView(liveItemView(rows.get(i), i == n - 1));
        }
        if (n < rows.size()) {
            TextView more = Ui.ghostAction(this, "查看更早 " + (rows.size() - n) + " 条");
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 4);
            box.addView(more, lp);
            Ui.click(more, new Runnable() {
                public void run() {
                    liveLimit += 30;
                    renderCurrent();
                }
            });
        }
        return box;
    }

    private View liveItemView(final LiveRow item, boolean last) {
        LinearLayout row = Ui.row(this);
        row.setGravity(Gravity.TOP);
        row.setBaselineAligned(false);

        LinearLayout timeCol = Ui.col(this);
        timeCol.setGravity(Gravity.CENTER_HORIZONTAL);
        timeCol.setPadding(0, Ui.dp(this, 2), 0, 0);
        TextView time = Ui.tv(this, item.time > 0 ? Repo.hm(item.time) : "--:--", 10, Ui.MUTED, false);
        time.setGravity(Gravity.CENTER);
        timeCol.addView(time);
        View dot = new View(this);
        dot.setBackground(Ui.bg(item.tag.contains("跌停") ? Ui.DOWN : Ui.UP, 20, this));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(this, 7), Ui.dp(this, 7));
        dlp.topMargin = Ui.dp(this, 8);
        timeCol.addView(dot, dlp);
        if (!last) {
            View vline = new View(this);
            vline.setBackgroundColor(0xFF242C3A);
            LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(Ui.dp(this, 1), Ui.dp(this, 64));
            vlp.topMargin = Ui.dp(this, 5);
            timeCol.addView(vline, vlp);
        }
        row.addView(timeCol, new LinearLayout.LayoutParams(Ui.dp(this, 44), ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout body = Ui.col(this);
        body.setPadding(Ui.dp(this, 6), 0, 0, Ui.dp(this, 8));
        String text = item.text == null ? "" : item.text;
        if (text.isEmpty()) text = (item.title + " " + item.detail).trim();
        final String liveKey = item.time + "|" + text.hashCode();
        final boolean[] expanded = {expandedLive.contains(liveKey)};
        TextView content = Ui.tv(this, text, 13, 0xFFDDE4EF, false);
        content.setLineSpacing(Ui.dp(this, 2), 1.06f);
        content.setMaxLines(expanded[0] ? Integer.MAX_VALUE : 4);
        content.setEllipsize(expanded[0] ? null : TextUtils.TruncateAt.END);
        body.addView(content);
        if (text.length() > 70) {
            final TextView toggle = Ui.tv(this, expanded[0] ? "收起" : "展开全文", 9.5f, Ui.BLUE, true);
            toggle.setPadding(0, Ui.dp(this, 2), 0, 0);
            final Runnable act = new Runnable() {
                public void run() {
                    expanded[0] = !expanded[0];
                    if (expanded[0]) expandedLive.add(liveKey); else expandedLive.remove(liveKey);
                    content.setMaxLines(expanded[0] ? Integer.MAX_VALUE : 4);
                    content.setEllipsize(expanded[0] ? null : TextUtils.TruncateAt.END);
                    toggle.setText(expanded[0] ? "收起" : "展开全文");
                }
            };
            Ui.click(toggle, act);
            Ui.click(content, act);
            body.addView(toggle);
        }

        SectorRow sector = sectorForText(text);
        int stockCount = item.stocks == null ? 0 : Math.min(5, item.stocks.size());
        if (sector != null || stockCount > 0) {
            LinearLayout grid = Ui.col(this);
            grid.setPadding(0, Ui.dp(this, 3), 0, 0);
            LinearLayout line = null;
            int col = 0;
            if (sector != null) {
                line = Ui.row(this);
                addSectorBlock(line, sector);
                col = 1;
            }
            for (int i = 0; i < stockCount; i++) {
                if (col == 0) line = Ui.row(this);
                addStockBlock(line, item.stocks.get(i));
                col++;
                if (col == 2) {
                    grid.addView(line);
                    line = null;
                    col = 0;
                }
            }
            if (line != null) {
                View blank = new View(this);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, Ui.dp(this, 1), 1f);
                blp.leftMargin = Ui.dp(this, 4);
                line.addView(blank, blp);
                grid.addView(line);
            }
            body.addView(grid);
        }
        row.addView(body, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    private SectorRow sectorForText(String text) {
        if (text == null || text.isEmpty()) return null;
        List<SectorRow> sectors = activeSectors();
        SectorRow best = null;
        for (SectorRow r : sectors) {
            if (r.name == null || r.name.length() < 2) continue;
            if (!text.contains(r.name)) continue;
            if (best == null || r.name.length() > best.name.length()) best = r;
        }
        if (best != null) return best;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "([\\u4e00-\\u9fa5A-Za-z0-9]{2,10})(板块|概念)").matcher(text);
        if (m.find()) {
            String name = m.group(1) + ("概念".equals(m.group(2)) ? "概念" : "");
            for (SectorRow r : sectors) {
                if (r.name != null && (r.name.contains(name) || name.contains(r.name))) return r;
            }
            SectorRow pseudo = new SectorRow();
            pseudo.name = name;
            pseudo.pct = Double.NaN;
            return pseudo;
        }
        return null;
    }

    private void addSectorBlock(LinearLayout line, final SectorRow sector) {
        LinearLayout block = Ui.row(this);
        block.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
        block.setBackground(Ui.bg(0xFF171B22, 7, Ui.GOLD, 1, this));
        TextView name = Ui.tv(this, sector.name, 11, Ui.TEXT, false);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        block.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView pct = Ui.bold(this, Double.isNaN(sector.pct) ? "--" : Ui.pct(sector.pct),
                12, Double.isNaN(sector.pct) ? Ui.MUTED : Ui.pctColor(sector.pct));
        block.addView(pct);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 34), 1f);
        lp.rightMargin = Ui.dp(this, 4);
        line.addView(block, lp);
        Ui.click(block, new Runnable() {
            public void run() {
                if (sector.code != null && !sector.code.isEmpty()) openSector(sector);
                else openSectorByName(sector.name);
            }
        });
    }

    private void addStockBlock(LinearLayout line, final StockRef s) {
        LinearLayout block = Ui.row(this);
        block.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
        block.setBackground(Ui.bg(0xFF171B22, 7, 0xFF2A3038, 1, this));
        TextView name = Ui.tv(this, s.name, 11, Ui.TEXT, false);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        block.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        block.addView(Ui.bold(this, Ui.pct(s.pct), 12, Ui.pctColor(s.pct)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 34), 1f);
        lp.rightMargin = Ui.dp(this, 4);
        line.addView(block, lp);
        Ui.click(block, new Runnable() {
            public void run() {
                openStock(s.code, s.name);
            }
        });
    }

    // ================================================================ AI 页

    private View buildAiPage() {
        ScrollView sv = pageScroll();
        LinearLayout root = (LinearLayout) ((ViewGroup) sv.getChildAt(0));
        pageHeader(root, "AI盯盘", "盘面要点 · 市场榜单", true);
        if (snap == null) {
            root.addView(emptyCard("正在接入行情", "正在从开盘啦获取指数、板块与直播数据。", null, null));
            return sv;
        }

        LinearLayout head = Ui.row(this);
        head.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 8));
        head.addView(Ui.bold(this, "AI 盯盘要点", 16, Ui.TEXT));
        View sp = new View(this);
        head.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView toggle = Ui.tv(this, aiPointsExpanded ? "收起" : "展开", 10, Ui.BLUE, true);
        toggle.setPadding(Ui.dp(this, 8), Ui.dp(this, 5), Ui.dp(this, 8), Ui.dp(this, 5));
        Ui.click(toggle, new Runnable() {
            public void run() {
                aiPointsExpanded = !aiPointsExpanded;
                renderCurrent();
            }
        });
        head.addView(toggle);
        root.addView(head);

        if (aiPointsExpanded) {
            root.addView(aiPoint("01", "主线", snap.strongestSectors(3) + " 居前。"
                    + topSectorLine(), Ui.GOLD));
            root.addView(Ui.spacer(this, 8));
            root.addView(aiPoint("02", "情绪", "涨停 " + snap.zt + " 家、跌停 " + snap.dt
                    + " 家，上涨 " + noZero(snap.up) + " 家、下跌 " + noZero(snap.down)
                    + " 家。当前情绪「" + snap.mood() + "」。", Ui.pctColor(snap.zt - snap.dt)));
            root.addView(Ui.spacer(this, 8));
            root.addView(aiPoint("03", "风险", riskLine(), Ui.BLUE));
        }

        root.addView(Ui.spacer(this, 16));
        root.addView(buildRankingSection());

        root.addView(Ui.spacer(this, 16));
        LinearLayout tip = Ui.card2(this);
        tip.addView(Ui.bold(this, "使用说明", 13, Ui.TEXT));
        TextView note = Ui.tv(this, "盘面要点由本地规则根据实时行情生成，不调用外部大模型，不构成投资建议。数据源：开盘啦（盘面/板块/龙虎榜）、财联社（市场概况/焦点看盘/资金流）、腾讯（分时/K线）、东方财富（涨跌停池）、同花顺（报价兜底）。",
                11, Ui.SUB, false);
        note.setPadding(0, Ui.dp(this, 6), 0, 0);
        tip.addView(note);
        root.addView(tip);
        return sv;
    }

    private void loadRankings() {
        if (rankingLoading) return;
        rankingLoading = true;
        if (rankRefresh != null) rankRefresh.setLoading(true);
        io.execute(new Runnable() {
            public void run() {
                final RankingData d = Repo.loadRankings();
                runOnUiThread(new Runnable() {
                    public void run() {
                        rankings = d;
                        rankingLoading = false;
                        rankLast = System.currentTimeMillis();
                        if (rankRefresh != null) rankRefresh.setLoading(false);
                        fillRankingList();
                    }
                });
            }
        });
    }

    private View buildRankingSection() {
        LinearLayout box = Ui.col(this);
        LinearLayout head = Ui.row(this);
        head.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 8));
        head.addView(Ui.bold(this, "市场榜单", 16, Ui.TEXT));
        View sp = new View(this);
        head.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        rankUpdated = Ui.tv(this, "", 9, Ui.MUTED, false);
        head.addView(rankUpdated);
        TextView filter = Ui.tv(this, "筛选", 10, rankExclude.isEmpty() ? Ui.MUTED : Ui.GOLD, true);
        filter.setPadding(Ui.dp(this, 8), Ui.dp(this, 5), Ui.dp(this, 8), Ui.dp(this, 5));
        filter.setBackground(Ui.bg(0xFF171E2A, 8, Ui.LINE, 1, this));
        Ui.click(filter, new Runnable() {
            public void run() { showRankFilter(); }
        });
        head.addView(filter);
        final TextView sort = Ui.tv(this, rankAsc ? "↑" : "↓", 13, Ui.GOLD, true);
        sort.setPadding(Ui.dp(this, 9), Ui.dp(this, 2), 0, Ui.dp(this, 2));
        Ui.click(sort, new Runnable() {
            public void run() {
                rankAsc = !rankAsc;
                sort.setText(rankAsc ? "↑" : "↓");
                fillRankingList();
            }
        });
        head.addView(sort);
        rankRefresh = new Ui.RefreshView(this);
        rankRefresh.setLoading(rankingLoading);
        rankRefresh.setBackground(Ui.bg(0xFF171E2A, 12, Ui.LINE, 1, this));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 30));
        rlp.leftMargin = Ui.dp(this, 5);
        head.addView(rankRefresh, rlp);
        Ui.click(rankRefresh, new Runnable() {
            public void run() { loadRankings(); }
        });
        box.addView(head);

        String[] names = {"人气榜", "资金榜", "涨速榜", "主力净流入榜"};
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = Ui.row(this);
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            TextView v = Ui.tv(this, names[i], 11, i == rankTab ? Ui.GOLD : Ui.SUB, i == rankTab);
            v.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
            v.setBackground(Ui.bg(i == rankTab ? Ui.GOLD_BG : 0xFF151B26, 8,
                    i == rankTab ? 0xFF5D4922 : Ui.LINE, 1, this));
            Ui.click(v, new Runnable() {
                public void run() {
                    rankTab = idx;
                    rankAsc = false;
                    renderCurrent();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(this, 5);
            tabs.addView(v, lp);
        }
        hs.addView(tabs);
        box.addView(hs);
        box.addView(Ui.spacer(this, 8));

        rankListBox = Ui.col(this);
        box.addView(rankListBox);
        fillRankingList();
        if (rankings == null && !rankingLoading) loadRankings();
        return box;
    }

    private void fillRankingList() {
        if (rankListBox == null) return;
        rankListBox.removeAllViews();
        if (rankings == null) {
            LinearLayout load = Ui.card2(this);
            TextView t = Ui.tv(this, rankingLoading ? "正在独立刷新榜单…" : "榜单加载中…", 11, Ui.SUB, false);
            t.setGravity(Gravity.CENTER);
            load.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 60)));
            rankListBox.addView(load);
            return;
        }
        List<RankRow> source;
        if (rankTab == 0) source = rankings.people;
        else if (rankTab == 1) source = rankings.fund;
        else if (rankTab == 2) source = rankings.speed;
        else source = rankings.main;
        List<RankRow> rows = new ArrayList<>();
        for (RankRow r : source) {
            if (!rankExcluded(r)) rows.add(r);
        }
        java.util.Collections.sort(rows, new java.util.Comparator<RankRow>() {
            public int compare(RankRow a, RankRow b) {
                return rankAsc ? Double.compare(a.value, b.value) : Double.compare(b.value, a.value);
            }
        });
        if (rows.isEmpty()) {
            rankListBox.addView(emptyCard("榜单暂无数据", "切换市场筛选，或稍后刷新。", null, null));
            return;
        }
        LinearLayout card = Ui.card(this);
        card.setPadding(Ui.dp(this, 12), Ui.dp(this, 2), Ui.dp(this, 12), Ui.dp(this, 2));
        int n = Math.min(30, rows.size());
        for (int i = 0; i < n; i++) {
            final RankRow r = rows.get(i);
            LinearLayout row = Ui.row(this);
            row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            TextView rank = Ui.bold(this, String.format(Locale.CHINA, "%02d", i + 1),
                    9, i < 3 ? Ui.GOLD : Ui.MUTED);
            rank.setWidth(Ui.dp(this, 22));
            row.addView(rank);
            LinearLayout body = Ui.col(this);
            LinearLayout r1 = Ui.row(this);
            r1.addView(Ui.tv(this, r.name, 13, Ui.TEXT, true));
            TextView code = Ui.tv(this, " " + r.code, 9, Ui.MUTED, false);
            Ui.copyCodeOnLongClick(this, code, r.code);
            r1.addView(code);
            body.addView(r1);
            body.addView(Ui.tv(this, rankMetric(r), 9.5f, Ui.pctColor(r.pct), false));
            row.addView(body, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout price = Ui.col(this);
            price.setGravity(Gravity.END);
            price.addView(Ui.bold(this, Ui.price(r.price), 13, Ui.pctColor(r.pct)));
            price.addView(Ui.tv(this, Ui.pct(r.pct), 10, Ui.pctColor(r.pct), false));
            row.addView(price);
            Ui.click(row, new Runnable() {
                public void run() { openStock(r.code, r.name); }
            });
            card.addView(row);
            if (i < n - 1) {
                card.addView(Ui.line(this), new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)));
            }
        }
        rankListBox.addView(card);
        rankListBox.addView(Ui.tv(this, rankTab == 0 ? "热度来自同花顺 · 每 3 秒自动刷新"
                        : "榜单来自财联社 · 每 3 秒自动刷新 · 涨速按市场涨幅近似",
                9, Ui.MUTED, false));
        if (rankUpdated != null) {
            rankUpdated.setText(ago(rankLast));
        }
    }

    private String rankMetric(RankRow r) {
        if (rankTab == 0) return "热度 " + compact(r.value);
        if (rankTab == 2) return "涨幅 " + Ui.pct(r.pct);
        return "净流入 " + (r.value >= 0 ? "+" : "") + Ui.money(r.value);
    }

    private String compact(double v) {
        if (Math.abs(v) >= 10000) return String.format(Locale.CHINA, "%.1f万", v / 10000);
        return String.format(Locale.CHINA, "%.0f", v);
    }

    private boolean rankExcluded(RankRow r) {
        if (rankExclude.isEmpty()) return false;
        if (r.name.contains("ST") && rankExclude.contains("ST股")) return true;
        String market;
        if (r.code.startsWith("300") || r.code.startsWith("301")) market = "创业板";
        else if (r.code.startsWith("688") || r.code.startsWith("689")) market = "科创板";
        else if (r.code.startsWith("8") || r.code.startsWith("4") || r.code.startsWith("92")) market = "北交所";
        else market = "沪深主板";
        return rankExclude.contains(market);
    }

    private void showRankFilter() {
        final String[] options = {"不限", "创业板", "科创板", "沪深主板", "北交所", "ST股", "上市5日内新股"};
        final AlertDialog dialog = new AlertDialog.Builder(this).create();
        LinearLayout panel = Ui.col(this);
        panel.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 10));
        panel.setBackground(Ui.bg(0xFF0E141E, 18, Ui.LINE, 1, this));
        panel.addView(Ui.bold(this, "过滤不想看的股票", 18, Ui.TEXT));
        TextView desc = Ui.tv(this, "在过滤条件中勾选不想看的股票类型后，对应股票会在排行榜中被屏蔽。可多选。",
                10.5f, Ui.SUB, false);
        desc.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        panel.addView(desc);
        final CheckBox[] boxes = new CheckBox[options.length];
        for (int i = 0; i < options.length; i++) {
            final String key = options[i];
            CheckBox cb = new CheckBox(this);
            cb.setText(key);
            cb.setTextColor(Ui.TEXT);
            cb.setTextSize(13);
            cb.setButtonTintList(android.content.res.ColorStateList.valueOf(Ui.GOLD));
            cb.setChecked(key.equals("不限") ? rankExclude.isEmpty() : rankExclude.contains(key));
            cb.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                    if (key.equals("不限")) {
                        if (checked) {
                            rankExclude.clear();
                            for (int j = 1; j < boxes.length; j++) if (boxes[j] != null) boxes[j].setChecked(false);
                        }
                    } else if (checked) {
                        rankExclude.add(key);
                        if (boxes[0] != null) boxes[0].setChecked(false);
                    } else {
                        rankExclude.remove(key);
                    }
                }
            });
            boxes[i] = cb;
            panel.addView(cb);
        }
        dialog.setView(panel);
        dialog.setButton(AlertDialog.BUTTON_POSITIVE, "完成", new android.content.DialogInterface.OnClickListener() {
            public void onClick(android.content.DialogInterface d, int w) { renderCurrent(); }
        });
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(Ui.bg(0xFF0E141E, 18, Ui.LINE, 1, this));
        }
    }

    private View aiMetric(String label, String value, String unit, int color) {
        LinearLayout c = Ui.col(this);
        c.setPadding(0, 0, Ui.dp(this, 6), 0);
        c.addView(Ui.tv(this, label, 10, Ui.SUB, false));
        LinearLayout row = Ui.row(this);
        TextView v = Ui.bold(this, value, 18, color);
        row.addView(v);
        if (!unit.isEmpty()) {
            TextView u = Ui.tv(this, " " + unit, 9, Ui.MUTED, false);
            row.addView(u);
        }
        row.setPadding(0, Ui.dp(this, 4), 0, 0);
        c.addView(row);
        return c;
    }

    private View aiPoint(String no, String tag, String text, int accent) {
        LinearLayout card = Ui.card2(this);
        LinearLayout row = Ui.row(this);
        row.setGravity(Gravity.TOP);
        TextView n = Ui.bold(this, no, 12, accent);
        n.setPadding(0, Ui.dp(this, 1), Ui.dp(this, 10), 0);
        row.addView(n);
        LinearLayout body = Ui.col(this);
        body.addView(Ui.tv(this, tag, 11, accent, true));
        TextView t = Ui.tv(this, text, 12.5f, 0xFFC8D1DF, false);
        t.setPadding(0, Ui.dp(this, 5), 0, 0);
        body.addView(t);
        row.addView(body, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(row);
        return card;
    }

    private String aiSummary() {
        if (snap == null) return "";
        String s = "两市成交 " + Ui.amount(snap.amountYi) + "，涨停 " + snap.zt + " 家、跌停 "
                + snap.dt + " 家，上涨 " + noZero(snap.up) + " 家、下跌 " + noZero(snap.down)
                + " 家。板块主线集中在 " + snap.strongestSectors(3) + "，情绪温度 "
                + snap.moodScore() + " / 100。";
        if (!snap.live.isEmpty()) {
            s += " 最新播报：" + trim(snap.live.get(0).title, 42);
        }
        return s;
    }

    private String topSectorLine() {
        if (snap == null || snap.sectors.isEmpty()) return "";
        SectorRow r = snap.sectors.get(0);
        return r.name + " " + Ui.pct(r.pct) + "，" + r.strengthLabel + "。";
    }

    private String riskLine() {
        if (snap == null) return "";
        if (snap.dt >= 20) return "跌停家数达到 " + snap.dt + " 家，注意高位股补跌与流动性风险，控制仓位。";
        if (snap.down > snap.up) return "下跌家数多于上涨家数，赚钱效应偏弱，避免追逐尾盘脉冲。";
        if (snap.zt >= 80) return "涨停家数偏多、情绪处于高位，次日注意分化，优先看主线核心而非跟风。";
        return "当前未见明显极端信号，关注主线板块能否持续放量，留意午后资金回流方向。";
    }

    private String noZero(int n) {
        return n <= 0 ? "—" : String.valueOf(n);
    }

    private String trim(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, n) + "…";
    }

    // ================================================================ 市场雷达

    private View buildRadarPage() {
        ScrollView sv = pageScroll();
        LinearLayout root = (LinearLayout) ((ViewGroup) sv.getChildAt(0));
        pageHeader(root, "市场雷达", "板块强度 · 开盘啦", false);
        if (snap == null) {
            root.addView(emptyCard("正在扫描", "正在获取板块强度数据。", null, null));
            return sv;
        }
        buildSectorList(root);
        return sv;
    }

    private void buildSectorList(LinearLayout root) {
        List<SectorRow> sectors = new ArrayList<>(snap.sectors);
        Repo.sortSectors(sectors, sectorSort == 0);
        LinearLayout head = Ui.row(this);
        head.addView(Ui.tv(this, "强度榜", 12, Ui.SUB, false));
        View sp = new View(this);
        head.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView toggle = Ui.tv(this, sectorSort == 1 ? "按涨幅 ↓" : "按强度 ↓", 11, Ui.GOLD, true);
        Ui.click(toggle, new Runnable() {
            public void run() {
                sectorSort = sectorSort == 0 ? 1 : 0;
                renderCurrent();
            }
        });
        head.addView(toggle);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = Ui.dp(this, 8);
        root.addView(head, hlp);
        if (sectors.isEmpty()) {
            root.addView(emptyCard("板块数据为空", "开盘啦与财联社暂未返回板块排行，稍后自动重试。", "立即重试", new Runnable() {
                public void run() { refresh(true); }
            }));
            return;
        }
        double max = 1;
        for (SectorRow r : sectors) max = Math.max(max, Math.abs(r.strength));
        LinearLayout card = Ui.card(this);
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 6));
        for (int i = 0; i < Math.min(20, sectors.size()); i++) {
            SectorRow r = sectors.get(i);
            LinearLayout row = Ui.row(this);
            row.setPadding(0, Ui.dp(this, 9), 0, Ui.dp(this, 9));
            TextView rank = Ui.bold(this, String.format(Locale.CHINA, "%02d", i + 1), 11, i < 3 ? Ui.GOLD : Ui.MUTED);
            rank.setWidth(Ui.dp(this, 28));
            row.addView(rank);
            LinearLayout body = Ui.col(this);
            LinearLayout nameRow = Ui.row(this);
            nameRow.addView(Ui.tv(this, r.name, 14, Ui.TEXT, true));
            TextView pct = Ui.bold(this, Ui.pct(r.pct), 14, Ui.pctColor(r.pct));
            View spacer1 = new View(this);
            nameRow.addView(spacer1, new LinearLayout.LayoutParams(0, 1, 1f));
            nameRow.addView(pct);
            body.addView(nameRow);
            LinearLayout barRow = Ui.row(this);
            View bar = new View(this);
            int w = Math.max(2, (int) (Math.abs(r.strength) / max * 118));
            bar.setBackground(Ui.bg(i < 3 ? Ui.GOLD : 0xFF4A5A72, 4, this));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(Ui.dp(this, w), Ui.dp(this, 3));
            blp.topMargin = Ui.dp(this, 7);
            barRow.addView(bar, blp);
            TextView sl = Ui.tv(this, "  " + r.strengthLabel, 10, Ui.MUTED, false);
            sl.setPadding(Ui.dp(this, 6), 0, 0, 0);
            barRow.addView(sl);
            body.addView(barRow);
            row.addView(body, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            Ui.click(row, new Runnable() {
                public void run() { openSector(r); }
            });
            card.addView(row);
            if (i < Math.min(20, sectors.size()) - 1) {
                View line = Ui.line(this);
                card.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)));
            }
        }
        root.addView(card);
    }

    // ================================================================ 自选

    private void loadWatch() {
        if (watchLoading) return;
        watchLoading = true;
        watchLoaded = true;
        if (refreshView != null) refreshView.setLoading(true);
        if (tab == TAB_WATCH) renderCurrent();
        io.execute(new Runnable() {
            public void run() {
                final List<QuoteRow> rows = Repo.loadWatch(MainActivity.this);
                // 先展示基础报价，再异步补换手、量比与分时走势。
                runOnUiThread(new Runnable() {
                    public void run() {
                        watchRows = rows;
                        if (tab == TAB_WATCH) renderCurrent();
                    }
                });
                Repo.enrichWatch(rows);
                runOnUiThread(new Runnable() {
                    public void run() {
                        watchRows = rows;
                        watchLoading = false;
                        watchLast = System.currentTimeMillis();
                        if (refreshView != null) refreshView.setLoading(false);
                        if (tab == TAB_WATCH) renderCurrent();
                    }
                });
            }
        });
    }

    private View buildWatchPage() {
        LinearLayout outer = Ui.col(this);
        ScrollView sv = pageScroll();
        watchScrollView = sv;
        LinearLayout root = (LinearLayout) ((ViewGroup) sv.getChildAt(0));
        root.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 28));

        LinearLayout top = Ui.row(this);
        top.setGravity(Gravity.TOP);
        LinearLayout titleBox = Ui.col(this);
        titleBox.addView(Ui.bold(this, "自选股", 27, Ui.TEXT));
        TextView sub = Ui.tv(this, watchSubtitle(), 11, Ui.SUB, false);
        sub.setPadding(0, Ui.dp(this, 5), 0, 0);
        titleBox.addView(sub);
        top.addView(titleBox);
        View sp = new View(this);
        top.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        Ui.RefreshView watchRefresh = new Ui.RefreshView(this);
        watchRefresh.setLoading(watchLoading);
        watchRefresh.setBackground(Ui.bg(0xFF151B26, 20, Ui.LINE, 1, this));
        LinearLayout.LayoutParams wrlp = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40));
        wrlp.leftMargin = Ui.dp(this, 6);
        top.addView(watchRefresh, wrlp);
        Ui.click(watchRefresh, new Runnable() {
            public void run() { loadWatch(); }
        });
        refreshView = watchRefresh;
        top.addView(watchIcon(watchEdit ? "✓" : "✎", new Runnable() {
            public void run() {
                watchEdit = !watchEdit;
                watchSelected.clear();
                renderCurrent();
            }
        }));
        top.addView(watchIcon("⇅", new Runnable() {
            public void run() {
                watchSort = watchSort == 0 ? 1 : (watchSort == 1 ? -1 : 0);
                Toast.makeText(MainActivity.this,
                        watchSort == 1 ? "按涨幅从高到低" : watchSort == -1 ? "按涨幅从低到高" : "恢复自选顺序",
                        Toast.LENGTH_SHORT).show();
                renderCurrent();
            }
        }));
        top.setPadding(Ui.dp(this, 18), Ui.dp(this, 12), Ui.dp(this, 50), Ui.dp(this, 8));
        top.setBackgroundColor(Ui.BG);
        outer.addView(top);
        outer.addView(Ui.line(this), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)));
        outer.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(Ui.spacer(this, 4));

        if (watchEdit) root.addView(buildWatchToolbar());

        List<String> codes = Repo.Store.watch(this);
        if (codes.isEmpty()) {
            LinearLayout empty = emptyCard("还没有自选", "支持按名称、首字母或 6 位代码添加；开盘啦优先取价。", null, null);
            TextView add = Ui.action(this, "＋ 添加自选股");
            add.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            al.gravity = Gravity.CENTER_HORIZONTAL;
            empty.addView(add, al);
            Ui.click(add, new Runnable() {
                public void run() { showAddStockDialog(); }
            });
            root.addView(empty);
            return outer;
        }

        if (watchRows == null) {
            LinearLayout loading = emptyCard(watchLoading ? "正在加载分时预览" : "等待行情",
                    "正在批量获取换手、量比、分时走势和风口概念。", null, null);
            root.addView(loading);
            return outer;
        }

        List<QuoteRow> display = displayWatchRows();
        if (watchShown < 10) watchShown = 10;
        if (watchShown > display.size()) watchShown = display.size();
        LinearLayout card = Ui.card(this);
        card.setPadding(Ui.dp(this, 12), Ui.dp(this, 2), Ui.dp(this, 12), Ui.dp(this, 2));
        watchCard = card;
        for (int i = 0; i < watchShown; i++) {
            card.addView(watchRow(display.get(i), i, display.size()));
        }
        root.addView(card);

        watchFooter = Ui.tv(this, watchShown < display.size() ? "上滑加载更多…" : "", 10, Ui.MUTED, false);
        watchFooter.setGravity(Gravity.CENTER);
        watchFooter.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 4));
        Ui.click(watchFooter, new Runnable() {
            public void run() { appendWatchRows(); }
        });
        root.addView(watchFooter);

        TextView addBottom = Ui.tv(this, "＋  添加自选股", 13, Ui.GOLD, true);
        addBottom.setGravity(Gravity.CENTER_VERTICAL);
        addBottom.setPadding(Ui.dp(this, 12), Ui.dp(this, 15), Ui.dp(this, 12), Ui.dp(this, 10));
        Ui.click(addBottom, new Runnable() {
            public void run() { showAddStockDialog(); }
        });
        root.addView(addBottom);

        TextView note = Ui.tv(this, "换手、量比来自腾讯分时；风口概念来自财联社；行情仅供参考。",
                9.5f, Ui.MUTED, false);
        note.setPadding(Ui.dp(this, 12), Ui.dp(this, 2), Ui.dp(this, 12), 0);
        root.addView(note);

        sv.getViewTreeObserver().addOnScrollChangedListener(new android.view.ViewTreeObserver.OnScrollChangedListener() {
            public void onScrollChanged() {
                if (watchScrollView != null) watchScroll = watchScrollView.getScrollY();
                if (watchScrollView == null || watchScrollView.getChildAt(0) == null) return;
                int remain = watchScrollView.getChildAt(0).getHeight()
                        - watchScrollView.getScrollY() - watchScrollView.getHeight();
                if (remain < Ui.dp(MainActivity.this, 220)) appendWatchRows();
            }
        });
        sv.post(new Runnable() {
            public void run() {
                if (watchScrollView != null) watchScrollView.scrollTo(0, watchScroll);
            }
        });
        return outer;
    }

    private void appendWatchRows() {
        if (tab != TAB_WATCH || watchRows == null || watchCard == null) return;
        List<QuoteRow> display = displayWatchRows();
        if (watchShown >= display.size()) {
            if (watchFooter != null) watchFooter.setText("");
            return;
        }
        int next = Math.min(watchShown + 10, display.size());
        for (int i = watchShown; i < next; i++) {
            watchCard.addView(watchRow(display.get(i), i, display.size()));
        }
        watchShown = next;
        if (watchFooter != null) {
            watchFooter.setText(watchShown < display.size() ? "上滑加载更多…" : "");
        }
    }

    private View watchIcon(String text, final Runnable action) {
        TextView v = Ui.tv(this, text, text.length() > 1 ? 12 : 20, Ui.SUB, false);
        v.setGravity(Gravity.CENTER);
        v.setBackground(Ui.bg(0xFF151B26, 20, Ui.LINE, 1, this));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40));
        lp.leftMargin = Ui.dp(this, 6);
        v.setLayoutParams(lp);
        Ui.click(v, action);
        return v;
    }

    private String watchSubtitle() {
        List<QuoteRow> rows = watchRows;
        int up = 0, down = 0;
        if (rows != null) {
            for (QuoteRow q : rows) {
                if (q.pct > 0) up++;
                else if (q.pct < 0) down++;
            }
        }
        int n = Repo.Store.watch(this).size();
        return "共 " + n + " 只" + (rows == null ? " · 读取中" : " · 涨 " + up + " 跌 " + down);
    }

    private View buildWatchToolbar() {
        LinearLayout bar = Ui.row(this);
        bar.setBackground(Ui.bg(0xFF111722, 10, this));
        bar.setPadding(Ui.dp(this, 5), Ui.dp(this, 4), Ui.dp(this, 5), Ui.dp(this, 4));
        bar.addView(toolAction("全选", new Runnable() {
            public void run() {
                if (watchSelected.size() == Repo.Store.watch(MainActivity.this).size()) watchSelected.clear();
                else watchSelected.addAll(Repo.Store.watch(MainActivity.this));
                renderCurrent();
            }
        }));
        bar.addView(toolAction("置顶", new Runnable() {
            public void run() { moveSelected(true); }
        }));
        bar.addView(toolAction("置底", new Runnable() {
            public void run() { moveSelected(false); }
        }));
        bar.addView(toolAction("删除", new Runnable() {
            public void run() { deleteSelected(); }
        }));
        View sp = new View(this);
        bar.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView done = Ui.tv(this, "完成", 11, Ui.GOLD, true);
        done.setPadding(Ui.dp(this, 9), Ui.dp(this, 6), Ui.dp(this, 9), Ui.dp(this, 6));
        Ui.click(done, new Runnable() {
            public void run() { watchEdit = false; watchSelected.clear(); renderCurrent(); }
        });
        bar.addView(done);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 10);
        bar.setLayoutParams(lp);
        return bar;
    }

    private TextView toolAction(String text, final Runnable r) {
        TextView v = Ui.tv(this, text, 11, Ui.SUB, false);
        v.setPadding(Ui.dp(this, 9), Ui.dp(this, 6), Ui.dp(this, 9), Ui.dp(this, 6));
        Ui.click(v, r);
        return v;
    }

    private View buildWatchSummary() {
        double avg = 0;
        int up = 0;
        List<QuoteRow> rows = watchRows == null ? new ArrayList<QuoteRow>() : watchRows;
        for (QuoteRow q : rows) {
            avg += q.pct;
            if (q.pct > 0) up++;
        }
        if (!rows.isEmpty()) avg /= rows.size();
        int ratio = rows.isEmpty() ? 0 : Math.round(up * 100f / rows.size());
        LinearLayout card = Ui.card(this);
        LinearLayout row = Ui.row(this);
        row.setBaselineAligned(false);
        LinearLayout left = Ui.col(this);
        left.addView(Ui.tv(this, "自选池平均涨幅", 10, Ui.SUB, false));
        left.addView(Ui.bold(this, Ui.pct(avg), 23, Ui.pctColor(avg)));
        row.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout right = Ui.col(this);
        right.setGravity(Gravity.END);
        right.addView(Ui.tv(this, "上涨占比", 10, Ui.SUB, false));
        right.addView(Ui.bold(this, ratio + "%", 23, Ui.TEXT));
        row.addView(right);
        card.addView(row);
        return card;
    }

    private List<QuoteRow> displayWatchRows() {
        List<QuoteRow> list = new ArrayList<>(watchRows);
        if (watchSort != 0) {
            java.util.Collections.sort(list, new java.util.Comparator<QuoteRow>() {
                public int compare(QuoteRow a, QuoteRow b) {
                    return watchSort > 0 ? Double.compare(b.pct, a.pct) : Double.compare(a.pct, b.pct);
                }
            });
        }
        return list;
    }

    private View watchRow(final QuoteRow q, final int index, int total) {
        LinearLayout row = Ui.row(this);
        row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));

        if (watchEdit) {
            CheckBox cb = new CheckBox(this);
            cb.setChecked(watchSelected.contains(q.code));
            cb.setButtonTintList(android.content.res.ColorStateList.valueOf(Ui.GOLD));
            cb.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                    if (checked) watchSelected.add(q.code); else watchSelected.remove(q.code);
                }
            });
            row.addView(cb, new LinearLayout.LayoutParams(Ui.dp(this, 28), Ui.dp(this, 28)));
        }

        LinearLayout body = Ui.col(this);
        body.setMinimumHeight(Ui.dp(this, 52));
        LinearLayout nameRow = Ui.row(this);
        nameRow.addView(Ui.tv(this, q.name, 15, Ui.TEXT, true));
        TextView codeV = Ui.tv(this, "  " + q.code, 9.5f, Ui.MUTED, false);
        codeV.setPadding(0, Ui.dp(this, 2), 0, 0);
        nameRow.addView(codeV);
        if (q.pct >= 9.8) {
            TextView limit = Ui.pill(this, "涨停", 0xFFFF8C8C, 0xFF32171A);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = Ui.dp(this, 5);
            nameRow.addView(limit, lp);
        }
        body.addView(nameRow);
        String meta = "换手 " + (Double.isNaN(q.turnover) ? "--" : String.format(Locale.CHINA, "%.2f%%", q.turnover))
                + " · 量比 " + (Double.isNaN(q.volRatio) ? "--" : String.format(Locale.CHINA, "%.2f", q.volRatio));
        TextView metaV = Ui.tv(this, meta, 10, Ui.MUTED, false);
        metaV.setPadding(0, Ui.dp(this, 1), 0, 0);
        body.addView(metaV);
        String conceptText = q.concepts == null || q.concepts.isEmpty() ? "--" : q.concepts;
        LinearLayout conceptRow = Ui.row(this);
        conceptRow.setPadding(0, Ui.dp(this, 1), 0, 0);
        conceptRow.addView(Ui.tv(this, "风口 ", 10, Ui.GOLD, false));
        final boolean[] conceptOpen = {expandedWatchConcepts.contains(q.code)};
        final TextView conceptV = Ui.tv(this, conceptText, 10, Ui.GOLD, false);
        conceptV.setMaxLines(conceptOpen[0] ? Integer.MAX_VALUE : 1);
        conceptV.setEllipsize(conceptOpen[0] ? null : TextUtils.TruncateAt.END);
        conceptRow.addView(conceptV, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (conceptText.length() > 12) {
            final TextView toggle = Ui.tv(this, conceptOpen[0] ? "收起" : "展开", 9, Ui.BLUE, true);
            toggle.setPadding(Ui.dp(this, 6), 0, 0, 0);
            final Runnable act = new Runnable() {
                public void run() {
                    conceptOpen[0] = !conceptOpen[0];
                    if (conceptOpen[0]) expandedWatchConcepts.add(q.code);
                    else expandedWatchConcepts.remove(q.code);
                    conceptV.setMaxLines(conceptOpen[0] ? Integer.MAX_VALUE : 1);
                    conceptV.setEllipsize(conceptOpen[0] ? null : TextUtils.TruncateAt.END);
                    toggle.setText(conceptOpen[0] ? "收起" : "展开");
                }
            };
            Ui.click(conceptV, act);
            Ui.click(toggle, act);
            conceptRow.addView(toggle);
        }
        body.addView(conceptRow);
        row.addView(body, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        SparkView spark = new SparkView(this);
        spark.setData(q.spark, q.prevClose);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(Ui.dp(this, watchEdit ? 52 : 66), Ui.dp(this, 30));
        slp.leftMargin = Ui.dp(this, 4);
        slp.rightMargin = Ui.dp(this, 4);
        row.addView(spark, slp);

        LinearLayout price = Ui.col(this);
        price.setGravity(Gravity.END);
        TextView priceV = Ui.bold(this, Ui.price(q.price), 16, Ui.pctColor(q.pct));
        priceV.setSingleLine(true);
        price.addView(priceV);
        price.addView(Ui.tv(this, Ui.pct(q.pct), 10.5f, Ui.pctColor(q.pct), false));
        row.addView(price, new LinearLayout.LayoutParams(Ui.dp(this, 68), ViewGroup.LayoutParams.WRAP_CONTENT));

        if (watchEdit) {
            LinearLayout arrows = Ui.col(this);
            TextView up = Ui.tv(this, "↑", 13, index == 0 ? Ui.MUTED : Ui.SUB, true);
            TextView down = Ui.tv(this, "↓", 13, index == total - 1 ? Ui.MUTED : Ui.SUB, true);
            up.setPadding(Ui.dp(this, 5), 0, 0, 0);
            down.setPadding(Ui.dp(this, 5), 0, 0, 0);
            Ui.click(up, new Runnable() {
                public void run() { moveOne(q.code, -1); }
            });
            Ui.click(down, new Runnable() {
                public void run() { moveOne(q.code, 1); }
            });
            arrows.addView(up);
            arrows.addView(down);
            row.addView(arrows);
        }

        Ui.click(row, new Runnable() {
            public void run() {
                if (watchEdit) {
                    if (watchSelected.contains(q.code)) watchSelected.remove(q.code);
                    else watchSelected.add(q.code);
                    renderCurrent();
                } else {
                    openStock(q.code, q.name);
                }
            }
        });
        return row;
    }

    private void moveOne(String code, int delta) {
        List<String> list = Repo.Store.watch(this);
        int i = list.indexOf(code);
        int j = i + delta;
        if (i < 0 || j < 0 || j >= list.size()) return;
        String tmp = list.get(i);
        list.set(i, list.get(j));
        list.set(j, tmp);
        Repo.Store.setWatch(this, list);
        watchSort = 0;
        watchRows = null;
        watchLoaded = false;
        loadWatch();
    }

    private void moveSelected(boolean top) {
        if (watchSelected.isEmpty()) {
            Toast.makeText(this, "请先选择股票", Toast.LENGTH_SHORT).show();
            return;
        }
        List<String> list = Repo.Store.watch(this);
        List<String> selected = new ArrayList<>();
        for (String s : list) if (watchSelected.contains(s)) selected.add(s);
        list.removeAll(selected);
        if (top) list.addAll(0, selected); else list.addAll(selected);
        Repo.Store.setWatch(this, list);
        watchSelected.clear();
        watchSort = 0;
        watchRows = null;
        watchLoaded = false;
        loadWatch();
    }

    private void deleteSelected() {
        if (watchSelected.isEmpty()) {
            Toast.makeText(this, "请先选择股票", Toast.LENGTH_SHORT).show();
            return;
        }
        List<String> list = Repo.Store.watch(this);
        list.removeAll(watchSelected);
        Repo.Store.setWatch(this, list);
        watchSelected.clear();
        watchRows = null;
        watchLoaded = false;
        loadWatch();
    }

    private void showAddStockDialog() {
        showStockDialog(false);
    }

    private void showSearchDialog() {
        showStockDialog(true);
    }

    private void showStockDialog(final boolean searchMode) {
        searchDialogMode = searchMode;
        final AlertDialog dialog = new AlertDialog.Builder(this).create();
        addDialog = dialog;
        LinearLayout panel = Ui.col(this);
        panel.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 14));
        panel.setBackground(Ui.bg(0xFF0E141E, 18, Ui.LINE, 1, this));
        TextView title = Ui.bold(this, searchMode ? "搜索股票" : "添加自选股", 18, Ui.TEXT);
        panel.addView(title);
        final EditText input = new EditText(this);
        input.setHint("名称 / 首字母 / 6 位代码");
        input.setHintTextColor(Ui.MUTED);
        input.setTextColor(Ui.TEXT);
        input.setTextSize(13);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        input.setBackground(Ui.bg(0xFF141A25, 10, Ui.LINE, 1, this));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.topMargin = Ui.dp(this, 12);
        panel.addView(input, ilp);

        final LinearLayout results = Ui.col(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(results);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 250));
        rlp.topMargin = Ui.dp(this, 7);
        panel.addView(scroll, rlp);
        panel.addView(Ui.tv(this, searchMode
                ? "点击结果进入个股详情；点击右侧＋加入自选。"
                : "支持名称、拼音首字母、代码；点击结果直接加入。", 9.5f, Ui.MUTED, false));

        dialog.setView(panel);
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(Ui.bg(0xFF0E141E, 18, Ui.LINE, 1, this));
            android.view.WindowManager.LayoutParams wlp = dialog.getWindow().getAttributes();
            wlp.width = (int) (getResources().getDisplayMetrics().widthPixels * 0.92f);
            dialog.getWindow().setAttributes(wlp);
        }

        final Runnable[] search = new Runnable[1];
        search[0] = new Runnable() {
            public void run() {
                final String q = input.getText().toString().trim();
                final int seq = ++addSeq;
                if (q.isEmpty()) {
                    populateAddResults(results, new ArrayList<StockSuggest>(), "");
                    return;
                }
                io.execute(new Runnable() {
                    public void run() {
                        final List<StockSuggest> list = Repo.searchStocks(q);
                        runOnUiThread(new Runnable() {
                            public void run() {
                                if (seq == addSeq && dialog.isShowing()) populateAddResults(results, list, q);
                            }
                        });
                    }
                });
            }
        };
        input.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int st, int c, int a) { }
            public void onTextChanged(CharSequence s, int st, int b, int c) { }
            public void afterTextChanged(Editable s) {
                h.removeCallbacks(search[0]);
                h.postDelayed(search[0], 260);
            }
        });
        dialog.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            public void onDismiss(android.content.DialogInterface d) {
                h.removeCallbacks(search[0]);
                addDialog = null;
                searchDialogMode = false;
            }
        });
        populateAddResults(results, new ArrayList<StockSuggest>(), "");
        input.requestFocus();
    }

    private void populateAddResults(final LinearLayout box, List<StockSuggest> list, final String query) {
        box.removeAllViews();
        if (query.isEmpty()) {
            TextView tip = Ui.tv(this, "输入名称、拼音首字母或代码开始搜索", 11, Ui.MUTED, false);
            tip.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
            box.addView(tip);
            return;
        }
        if (list.isEmpty() && query.matches("\\d{6}")) {
            box.addView(addResultRow(query, "按代码添加", query, searchDialogMode));
            return;
        }
        if (list.isEmpty()) {
            TextView tip = Ui.tv(this, "没有匹配的 A 股", 11, Ui.MUTED, false);
            tip.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
            box.addView(tip);
            return;
        }
        for (final StockSuggest s : list) {
            box.addView(addResultRow(s.code, s.name, s.code + " · " + s.market.toUpperCase(Locale.CHINA), searchDialogMode));
        }
    }

    private View addResultRow(final String code, String name, String meta, final boolean searchMode) {
        LinearLayout row = Ui.row(this);
        row.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        LinearLayout body = Ui.col(this);
        body.addView(Ui.tv(this, name, 13, Ui.TEXT, true));
        body.addView(Ui.tv(this, meta, 9.5f, Ui.MUTED, false));
        row.addView(body, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView plus = Ui.tv(this, "＋", 18, Ui.GOLD, true);
        plus.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 4), 0);
        row.addView(plus);
        Ui.click(plus, new Runnable() {
            public void run() { addSuggestToWatch(code); }
        });
        Ui.click(row, new Runnable() {
            public void run() {
                if (searchMode) {
                    if (addDialog != null) addDialog.dismiss();
                    openStock(code, name);
                } else {
                    addSuggestToWatch(code);
                }
            }
        });
        return row;
    }

    private void addSuggestToWatch(String code) {
        if (Repo.Store.watch(MainActivity.this).contains(code)) {
            Toast.makeText(MainActivity.this, "已在自选里", Toast.LENGTH_SHORT).show();
            return;
        }
        if (Repo.Store.addWatch(MainActivity.this, code)) {
            Toast.makeText(MainActivity.this, "已添加 " + code, Toast.LENGTH_SHORT).show();
            watchRows = null;
            watchLoaded = false;
            loadWatch();
            if (!searchDialogMode && addDialog != null) addDialog.dismiss();
        } else {
            Toast.makeText(MainActivity.this, "添加失败，最多30只", Toast.LENGTH_SHORT).show();
        }
    }

    private void addWatchQuick(String code) {
        if (Repo.Store.addWatch(this, code)) {
            watchRows = null;
            watchLoaded = false;
            loadWatch();
        }
    }

    // ================================================================ 龙虎榜

    private String lhbDay() {
        return snap != null && snap.lhbDate != null && !snap.lhbDate.isEmpty()
                ? snap.lhbDate : Repo.dateTrade();
    }

    private View buildLhbPage() {
        ScrollView sv = pageScroll();
        LinearLayout root = (LinearLayout) ((ViewGroup) sv.getChildAt(0));
        String lhbDay = lhbDay();
        pageHeader(root, "龙虎榜", lhbDay + " · 上榜 · 开盘啦", false, false);
        if (snap == null || snap.lhb.isEmpty()) {
            root.addView(emptyCard("龙虎榜暂未更新", "开盘啦通常在收盘后发布当日榜单。收盘前可能为空。",
                    "立即刷新", new Runnable() {
                        public void run() { refresh(true); }
                    }));
            return sv;
        }
        double total = 0;
        for (LhbRow r : snap.lhb) total += r.netBuy;
        LinearLayout sum = Ui.card(this);
        sum.setBackground(Ui.bg(0xFF12171F, 18, 0xFF2B3548, 1, this));
        LinearLayout top = Ui.row(this);
        top.addView(Ui.bold(this, "上榜 " + snap.lhb.size() + " 家", 16, Ui.TEXT));
        View sp = new View(this);
        top.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        top.addView(Ui.tv(this, "净买入合计", 10, Ui.SUB, false));
        sum.addView(top);
        TextView t = Ui.bold(this, Ui.money(total), 24, Ui.pctColor(total));
        t.setPadding(0, Ui.dp(this, 7), 0, 0);
        sum.addView(t);
        TextView sub = Ui.tv(this, "按净买入额排序 · 正数为净买入，负数为净卖出", 10, Ui.MUTED, false);
        sub.setPadding(0, Ui.dp(this, 4), 0, 0);
        sum.addView(sub);
        root.addView(sum);
        root.addView(Ui.spacer(this, 14));

        List<LhbRow> rows = new ArrayList<>(snap.lhb);
        java.util.Collections.sort(rows, new java.util.Comparator<LhbRow>() {
            public int compare(LhbRow a, LhbRow b) {
                return Double.compare(Math.abs(b.netBuy), Math.abs(a.netBuy));
            }
        });
        LinearLayout card = Ui.card(this);
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 3), Ui.dp(this, 14), Ui.dp(this, 3));
        for (int i = 0; i < rows.size(); i++) {
            final LhbRow r = rows.get(i);
            LinearLayout item = Ui.col(this);
            LinearLayout row = Ui.row(this);
            row.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
            TextView rank = Ui.bold(this, String.format(Locale.CHINA, "%02d", i + 1), 10, i < 3 ? Ui.GOLD : Ui.MUTED);
            rank.setWidth(Ui.dp(this, 25));
            row.addView(rank);
            LinearLayout body = Ui.col(this);
            LinearLayout r1 = Ui.row(this);
            r1.addView(Ui.tv(this, r.name, 14, Ui.TEXT, true));
            TextView code = Ui.tv(this, " " + r.code, 10, Ui.MUTED, false);
            Ui.copyCodeOnLongClick(this, code, r.code);
            r1.addView(code);
            for (int ti = 0; ti < Math.min(2, r.tags.size()); ti++) {
                TextView tag = Ui.pill(this, r.tags.get(ti), Ui.GOLD, Ui.GOLD_BG);
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                tlp.leftMargin = Ui.dp(this, 4);
                r1.addView(tag, tlp);
            }
            if (r.threeDay) {
                TextView d3 = Ui.pill(this, "3日", Ui.BLUE, 0xFF14202C);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.leftMargin = Ui.dp(this, 5);
                r1.addView(d3, lp);
            }
            View spacer3 = new View(this);
            r1.addView(spacer3, new LinearLayout.LayoutParams(0, 1, 1f));
            r1.addView(Ui.bold(this, Ui.pct(r.pct), 13, Ui.pctColor(r.pct)));
            body.addView(r1);
            String meta = "成交 " + Ui.money(r.turnover) + " · 换手 " + String.format(Locale.CHINA, "%.1f%%", r.ratio)
                    + (r.joinNum > 0 ? " · " + r.joinNum + "家席位" : "");
            body.addView(Ui.tv(this, meta, 9.5f, Ui.MUTED, false));
            if (!r.concepts.isEmpty()) {
                StringBuilder cb = new StringBuilder("风口概念 ");
                for (int ci = 0; ci < r.concepts.size(); ci++) {
                    if (ci > 0) cb.append(" · ");
                    cb.append(r.concepts.get(ci));
                }
                TextView conceptLine = Ui.tv(this, cb.toString(), 9, Ui.GOLD, false);
                conceptLine.setPadding(0, Ui.dp(this, 3), 0, 0);
                body.addView(conceptLine);
            }
            row.addView(body, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout net = Ui.col(this);
            net.setGravity(Gravity.END);
            net.addView(Ui.bold(this, Ui.money(r.netBuy), 13, Ui.pctColor(r.netBuy)));
            net.addView(Ui.tv(this, "席位›", 9, Ui.BLUE, false));
            TextView detailBtn = Ui.tv(this, "个股详情›", 9, Ui.GOLD, true);
            detailBtn.setPadding(0, Ui.dp(this, 3), 0, 0);
            Ui.click(detailBtn, new Runnable() {
                public void run() { openStock(r.code, r.name); }
            });
            net.addView(detailBtn);
            row.addView(net);
            item.addView(row);

            final LinearLayout detailBox = Ui.col(this);
            detailBox.setVisibility(View.GONE);
            item.addView(detailBox);
            if (r.code.equals(expandedLhbCode)) {
                // 重建页面时恢复已展开项
                detailBox.setVisibility(View.VISIBLE);
                loadLhbSeats(detailBox, r);
            }
            Ui.click(row, new Runnable() {
                public void run() { toggleLhbExpand(detailBox, r); }
            });
            card.addView(item);
            if (i < rows.size() - 1) {
                card.addView(Ui.line(this), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)));
            }
        }
        root.addView(card);
        return sv;
    }

    /** 点击龙虎榜条目：向下展开席位面板，再次点击收起（同时只展开一个）。 */
    private void toggleLhbExpand(final LinearLayout detailBox, final LhbRow r) {
        boolean opening = !r.code.equals(expandedLhbCode);
        expandedLhbCode = opening ? r.code : "";
        // 先收起当前所有展开面板
        collapseAllLhbDetails();
        if (opening) {
            detailBox.setVisibility(View.VISIBLE);
            detailBox.removeAllViews();
            detailBox.addView(Ui.tv(this, "正在读取席位…", 11, Ui.MUTED, false));
            loadLhbSeats(detailBox, r);
        }
    }

    /** 收起龙虎榜所有已展开的席位面板（遍历当前卡片容器）。 */
    private void collapseAllLhbDetails() {
        if (!(content.getChildAt(0) instanceof ScrollView)) return;
        ViewGroup page = (ViewGroup) ((ScrollView) content.getChildAt(0)).getChildAt(0);
        collapseDetailViews(page);
    }

    private void collapseDetailViews(ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View v = group.getChildAt(i);
            if (v instanceof LinearLayout) {
                LinearLayout ll = (LinearLayout) v;
                if (ll.getTag() instanceof String && "lhb_detail".equals(ll.getTag())) {
                    ll.setVisibility(View.GONE);
                    ll.removeAllViews();
                }
                collapseDetailViews(ll);
            }
        }
    }

    /** 异步加载并渲染席位面板（不含留言区）。 */
    private void loadLhbSeats(final LinearLayout box, final LhbRow r) {
        box.setTag("lhb_detail");
        io.execute(new Runnable() {
            public void run() {
                LhbDetail d = null;
                try { d = Repo.loadLhbDetail(r.code, lhbDay()); } catch (Throwable ignored) { }
                final LhbDetail detail = d;
                h.post(new Runnable() {
                    public void run() {
                        if (!r.code.equals(expandedLhbCode)) return;
                        box.removeAllViews();
                        if (detail == null) {
                            box.addView(Ui.tv(MainActivity.this, "席位详情暂不可用", 11, Ui.MUTED, false));
                            return;
                        }
                        renderLhbSeats(box, detail);
                    }
                });
            }
        });
    }

    /** 在展开面板内渲染买卖席位（复用个股详情页的席位展示，去掉留言区）。 */
    private void renderLhbSeats(LinearLayout box, LhbDetail d) {
        box.setPadding(Ui.dp(this, 30), Ui.dp(this, 2), Ui.dp(this, 6), Ui.dp(this, 10));
        LinearLayout hero = Ui.card(this);
        LinearLayout p = Ui.row(this);
        p.setGravity(Gravity.BOTTOM);
        p.addView(Ui.bold(this, Ui.price(d.price), 22, Ui.pctColor(d.pct)));
        p.addView(Ui.bold(this, "  " + Ui.pct(d.pct), 13, Ui.pctColor(d.pct)));
        View sp = new View(this);
        p.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        p.addView(Ui.pill(this, "净买 " + Ui.money(d.netBuy), Ui.GOLD, Ui.GOLD_BG));
        hero.addView(p);
        TextView meta = Ui.tv(this, "买 " + Ui.money(d.buyTotal) + " · 卖 " + Ui.money(d.sellTotal)
                + " · 换手 " + String.format(Locale.CHINA, "%.2f%%", d.turnoverRatio), 9.5f, Ui.MUTED, false);
        meta.setPadding(0, Ui.dp(this, 8), 0, 0);
        hero.addView(meta);
        box.addView(hero);
        box.addView(Ui.spacer(this, 8));
        addSeatRows(box, "买入席位", d.buySeats, true);
        box.addView(Ui.spacer(this, 8));
        addSeatRows(box, "卖出席位", d.sellSeats, false);
    }

    private void addSeatRows(LinearLayout box, String title, List<SeatRow> seats, boolean buySide) {
        LinearLayout card = Ui.card(this);
        LinearLayout head = Ui.row(this);
        head.addView(Ui.bold(this, title, 13, Ui.TEXT));
        View gap = new View(this);
        head.addView(gap, new LinearLayout.LayoutParams(0, 1, 1f));
        head.addView(Ui.tv(this, seats.size() + " 家", 9, Ui.MUTED, false));
        card.addView(head);
        if (seats.isEmpty()) {
            card.addView(Ui.tv(this, "暂无席位数据", 10, Ui.MUTED, false));
            box.addView(card);
            return;
        }
        for (int i = 0; i < seats.size(); i++) {
            SeatRow s = seats.get(i);
            LinearLayout row = Ui.row(this);
            row.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            TextView rank = Ui.bold(this, String.valueOf(i + 1), 9, i == 0 ? Ui.GOLD : Ui.MUTED);
            rank.setWidth(Ui.dp(this, 16));
            row.addView(rank);
            LinearLayout nb = Ui.col(this);
            nb.addView(Ui.tv(this, s.name, 10.5f, Ui.TEXT, false));
            if (!s.tags.isEmpty()) {
                LinearLayout tr = Ui.row(this);
                for (int ti = 0; ti < Math.min(2, s.tags.size()); ti++) {
                    tr.addView(Ui.pill(this, s.tags.get(ti), Ui.GOLD, Ui.GOLD_BG));
                }
                nb.addView(tr);
            }
            row.addView(nb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(Ui.bold(this, Ui.money(buySide ? s.buy : s.sell), 10.5f, buySide ? Ui.UP : Ui.DOWN));
            card.addView(row);
        }
        box.addView(card);
    }

    // ================================================================ 设置

    private View buildSettingsPage() {
        ScrollView sv = pageScroll();
        if (sv instanceof Ui.PullScrollView) ((Ui.PullScrollView) sv).setRefreshEnabled(false);
        LinearLayout root = (LinearLayout) ((ViewGroup) sv.getChildAt(0));
        pageHeader(root, "设置", "Ai盯盘 v1.0.43 · 数据与盯盘偏好", false, false);

        LinearLayout refresh = Ui.card(this);
        refresh.addView(Ui.bold(this, "刷新频率", 15, Ui.TEXT));
        LinearLayout opts = Ui.row(this);
        opts.setPadding(0, Ui.dp(this, 11), 0, 0);
        int[] secs = {10, 20, 60};
        String[] names = {"10 秒", "20 秒", "60 秒"};
        for (int i = 0; i < secs.length; i++) {
            final int s = secs[i];
            boolean active = Repo.Store.refreshSec(this) == s;
            TextView v = Ui.tv(this, names[i], 12, active ? Ui.GOLD : Ui.SUB, active);
            v.setGravity(Gravity.CENTER);
            v.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
            v.setBackground(Ui.bg(active ? 0xFF2A2113 : 0xFF171E2A, 9,
                    active ? 0xFF5D4922 : Ui.LINE, 1, this));
            Ui.click(v, new Runnable() {
                public void run() {
                    Repo.Store.setRefreshSec(MainActivity.this, s);
                    renderCurrent();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(this, 7);
            opts.addView(v, lp);
        }
        refresh.addView(opts);
        TextView rt1 = Ui.tv(this, "控制「大盘直播」页面多久自动更新一次。", 10, Ui.SUB, false);
        rt1.setPadding(0, Ui.dp(this, 8), 0, 0);
        refresh.addView(rt1);
        TextView rt2 = Ui.tv(this, "非交易时段自动放慢到至少 90 秒;龙虎榜为收盘静态榜单,不自动刷新、不受此设置影响。", 10, Ui.MUTED, false);
        rt2.setPadding(0, Ui.dp(this, 3), 0, 0);
        refresh.addView(rt2);
        root.addView(refresh);
        root.addView(Ui.spacer(this, 14));

        LinearLayout source = Ui.card(this);
        source.addView(Ui.bold(this, "数据源与兜底", 15, Ui.TEXT));
        source.addView(Ui.tv(this, "每个数据块独立降级；主源失败时自动切换，不阻塞页面。",
                11, Ui.SUB, false));
        source.addView(Ui.spacer(this, 10));
        source.addView(sourceRow("1", "开盘啦", "指数 · 板块强度 · 直播 · 龙虎榜 · 个股报价 · 板块完整成份", Ui.GOLD));
        source.addView(sourceRow("2", "东方财富", "涨停池 / 跌停池", Ui.UP));
        source.addView(sourceRow("3", "同花顺", "指数备用 · 个股报价 · 涨停池兜底", Ui.DOWN));
        source.addView(sourceRow("4", "财联社", "市场概况 · 板块强度 · 焦点看盘 · 概念完整成份 · 领涨/权重/总市值 · 个股主力净额", Ui.BLUE));
        source.addView(sourceRow("5", "腾讯财经", "个股分时 · 资金博弈 · 日/周/月/60分/15分 K 线 · 总市值/换手校正", 0xFF6DD3FF));
        root.addView(source);
        root.addView(Ui.spacer(this, 14));

        LinearLayout test = Ui.card(this);
        test.addView(Ui.bold(this, "数据源自测", 15, Ui.TEXT));
        test.addView(Ui.tv(this, "逐个检测数据源与兜底块中的全部来源：开盘啦、东方财富、同花顺、财联社、腾讯。",
                10.5f, Ui.SUB, false));
        TextView tb = Ui.ghostAction(this, testing ? "检测中…" : "开始检测");
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(this, 10);
        test.addView(tb, tlp);
        Ui.click(tb, new Runnable() {
            public void run() { runSelfTest(); }
        });
        if (!selfTestText.isEmpty()) {
            TextView res = Ui.tv(this, selfTestText, 10.5f, 0xFFC7D0DD, false);
            res.setPadding(0, Ui.dp(this, 10), 0, 0);
            test.addView(res);
        }
        root.addView(test);
        root.addView(Ui.spacer(this, 14));

        LinearLayout cache = Ui.card(this);
        cache.addView(Ui.bold(this, "离线缓存", 15, Ui.TEXT));
        cache.addView(Ui.tv(this, snap == null ? "暂无缓存" : "最后更新 " + ago(snap.ts),
                10.5f, Ui.SUB, false));
        TextView cacheDesc = Ui.tv(this, "保存最近一次成功加载的指数、板块、直播、涨停池和龙虎榜快照。"
                + "网络失败或刷新失败时自动展示，并在页面顶部提示“离线缓存”。"
                + "只缓存行情快照，不缓存分时和 K 线；清除后需联网重新加载，不影响自选股与设置。",
                10, Ui.MUTED, false);
        cacheDesc.setPadding(0, Ui.dp(this, 6), 0, 0);
        cache.addView(cacheDesc);
        TextView clear = Ui.ghostAction(this, "清除缓存");
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = Ui.dp(this, 10);
        cache.addView(clear, clp);
        Ui.click(clear, new Runnable() {
            public void run() {
                Repo.Store.sp(MainActivity.this).edit().remove("cache_v1").apply();
                snap = null;
                Toast.makeText(MainActivity.this, "缓存已清除", Toast.LENGTH_SHORT).show();
                refresh(true);
            }
        });
        root.addView(cache);
        root.addView(Ui.spacer(this, 14));

        LinearLayout about = Ui.card(this);
        about.addView(Ui.bold(this, "关于 Ai盯盘", 15, Ui.TEXT));
        about.addView(Ui.tv(this, "版本 1.0.43 · 包名 com.dsh.aidingpan", 10.5f, Ui.SUB, false));
        TextView dev = Ui.tv(this, "开发者 GitHub：@llychao/ai-dingpan", 10.5f, Ui.BLUE, true);
        dev.setPadding(0, Ui.dp(this, 6), 0, 0);
        Ui.click(dev, new Runnable() {
            public void run() {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW,
                            android.net.Uri.parse("https://github.com/llychao/ai-dingpan")));
                } catch (Throwable ignored) {
                }
            }
        });
        about.addView(dev);
        TextView aboutNote = Ui.tv(this, "数据来自公开行情接口，仅供学习与看盘参考，不构成任何投资建议。\n"
                + "行情有延迟风险，请以券商交易软件为准。", 10.5f, Ui.SUB, false);
        aboutNote.setPadding(0, Ui.dp(this, 6), 0, 0);
        about.addView(aboutNote);
        root.addView(about);
        return sv;
    }

    private View sourceRow(String no, String name, String desc, int color) {
        LinearLayout row = Ui.row(this);
        row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 2));
        TextView n = Ui.bold(this, no, 12, color);
        n.setWidth(Ui.dp(this, 20));
        row.addView(n);
        LinearLayout body = Ui.col(this);
        body.addView(Ui.tv(this, name, 13, Ui.TEXT, true));
        body.addView(Ui.tv(this, desc, 10, Ui.MUTED, false));
        row.addView(body);
        return row;
    }

    private void runSelfTest() {
        if (testing) return;
        testing = true;
        selfTestText = "正在检测…";
        renderCurrent();
        io.execute(new Runnable() {
            public void run() {
                final List<String> lines = Repo.selfTest();
                runOnUiThread(new Runnable() {
                    public void run() {
                        StringBuilder b = new StringBuilder();
                        for (String s : lines) {
                            if (b.length() > 0) b.append('\n');
                            b.append(s);
                        }
                        selfTestText = b.toString();
                        testing = false;
                        renderCurrent();
                    }
                });
            }
        });
    }

    // ================================================================ 路由

    private void openStock(String code, String name) {
        Intent i = new Intent(this, StockDetailActivity.class);
        i.putExtra("code", code);
        i.putExtra("name", name);
        startActivity(i);
    }

    private static final class NavItem {
        final NavIcon icon;
        final TextView label;
        final int tab;

        NavItem(NavIcon icon, TextView label, int tab) {
            this.icon = icon;
            this.label = label;
            this.tab = tab;
        }
    }
}
