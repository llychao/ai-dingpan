package com.dsh.aidingpan;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.security.MessageDigest;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * 数据仓库：开盘啦优先，失败自动降级财联社 / 同花顺。
 * 所有方法都可网络失败，尽量返回部分数据，绝不让界面空白崩溃。
 */
final class Repo {

    static final String PREF = "ai_dingpan";
    static final String KPL = "开盘啦";
    static final String CLS = "财联社";
    static final String THS = "同花顺";

    private static final String KPL_Q = "https://apphwhq.longhuvip.com/w1/api/index.php";
    private static final String KPL_HIS = "https://apphis.longhuvip.com/w1/api/index.php";
    private static final String KPL_LHB = "https://applhb.longhuvip.com/w1/api/index.php";
    private static final String KPL_REF = "https://pchq.kaipanla.com/";
    private static final String THS_REF = "http://www.10jqka.com.cn/";
    private static final String CLS_REF = "https://www.cls.cn/telegraph";

    private static final String DEVICE_ID = "a1d8c5f26b7e4c3f9a0d8e7b6c5a4f31";
    private static final String BASE = "DeviceID=" + DEVICE_ID
            + "&PhoneOSNew=2&VerSion=5.23.0.1&apiv=w44";

    private static final Map<String, String> HEALTH = Collections.synchronizedMap(new LinkedHashMap<String, String>());
    private static volatile long limitsAt = 0;
    private static volatile long lhbAt = 0;

    private Repo() { }

    /** 手动刷新时强制补拉涨停池和龙虎榜。 */
    static void forceSecondary() {
        limitsAt = 0;
        lhbAt = 0;
    }

    // ---------------------------------------------------------------- 网络状态

    static Map<String, String> health() {
        synchronized (HEALTH) {
            return new LinkedHashMap<>(HEALTH);
        }
    }

    private static void mark(String name, long start, boolean ok, String err) {
        long ms = System.currentTimeMillis() - start;
        String v = (ok ? "✓ " : "✗ ") + (ms > 9999 ? "超时" : ms + "ms");
        if (!ok && err != null && !err.isEmpty()) {
            String e = err.replace('\n', ' ');
            if (e.length() > 18) e = e.substring(0, 18) + "…";
            v += " " + e;
        }
        HEALTH.put(name, v);
    }

    // ---------------------------------------------------------------- 主加载

    static Snapshot load(Context ctx) {
        long t0 = System.currentTimeMillis();
        Snapshot s = Cache.load(ctx);
        boolean hadCache = s != null && s.ts > 0;
        if (s == null) s = new Snapshot();

        ExecutorService pool = Executors.newFixedThreadPool(6);
        Future<Block<List<IndexRow>>> fi = pool.submit(new Callable<Block<List<IndexRow>>>() {
            public Block<List<IndexRow>> call() { return loadIndices(); }
        });
        Future<Block<StatData>> fs = pool.submit(new Callable<Block<StatData>>() {
            public Block<StatData> call() { return loadStats(); }
        });
        Future<Block<int[]>> fbr = pool.submit(new Callable<Block<int[]>>() {
            public Block<int[]> call() { return loadBreadth(); }
        });
        Future<Block<List<SectorRow>>> fb = pool.submit(new Callable<Block<List<SectorRow>>>() {
            public Block<List<SectorRow>> call() { return loadSectors(); }
        });
        Future<Block<List<LiveRow>>> fl = pool.submit(new Callable<Block<List<LiveRow>>>() {
            public Block<List<LiveRow>> call() { return loadLive(); }
        });
        long now0 = System.currentTimeMillis();
        Future<Block<List<LimitRow>>> ft = null;
        if (now0 - limitsAt > 120_000L) {
            ft = pool.submit(new Callable<Block<List<LimitRow>>>() {
                public Block<List<LimitRow>> call() { return loadLimits(); }
            });
        }
        Future<Block<List<LhbRow>>> fh = null;
        if (now0 - lhbAt > 300_000L) {
            fh = pool.submit(new Callable<Block<List<LhbRow>>>() {
                public Block<List<LhbRow>> call() { return loadLhb(); }
            });
        }

        int okCount = 0;
        try {
            Block<List<IndexRow>> r = get(fi, 14500);
            if (r != null && r.ok && !r.data.isEmpty()) {
                s.indices.clear();
                s.indices.addAll(r.data);
                s.indexSrc = r.src;
                okCount++;
            }
            Block<StatData> st = get(fs, 14500);
            if (st != null && st.ok && st.data != null
                    && (st.data.zt > 0 || st.data.amount > 0 || st.data.up > 0 || st.data.down > 0)) {
                s.zt = st.data.zt;
                s.dt = st.data.dt;
                s.amountYi = st.data.amount;
                s.predictedYi = st.data.predicted;
                s.strong = st.data.strong;
                if (st.data.up > 0 || st.data.down > 0) {
                    s.up = st.data.up;
                    s.down = st.data.down;
                }
                s.statSrc = st.src;
                okCount++;
            }
            Block<int[]> br = get(fbr, 14500);
            if (br != null && br.ok && br.data != null
                    && (br.data[0] > 0 || br.data[1] > 0)) {
                s.up = br.data[0];
                s.down = br.data[1];
                if (br.data[2] > 0) s.zt = br.data[2];
                if (br.data[3] > 0) s.dt = br.data[3];
                if (br.data.length > 4 && br.data[4] > 0) s.heat = br.data[4];
                s.statSrc = CLS;
                okCount++;
            }
            Block<List<SectorRow>> sb = get(fb, 14500);
            if (sb != null && sb.ok && !sb.data.isEmpty()) {
                s.sectors.clear();
                s.sectors.addAll(sb.data);
                s.sectorSrc = sb.src;
                okCount++;
            }
            Block<List<LiveRow>> lv = get(fl, 14500);
            if (lv != null && lv.ok && !lv.data.isEmpty()) {
                s.live.clear();
                s.live.addAll(lv.data);
                s.liveSrc = lv.src;
                if (s.zt <= 0 && lv.zt > 0) s.zt = lv.zt;
                if (s.dt <= 0 && lv.dt > 0) s.dt = lv.dt;
                for (LiveRow row : s.live) {
                    if (row.text != null && !row.text.isEmpty()) {
                        // 广度数据在首条“收盘/午评”里，由 loadLive 填入 Snapshot 不现实；
                        // 这里从 StockRef 之外没有携带，保留 liveRows 的 zt/dt 统计在下方计算。
                    }
                }
                int z = countTag(s.live, "涨停");
                int d = countTag(s.live, "跌停");
                if (s.zt == 0 && z > 0) s.zt = z;
                if (s.dt == 0 && d > 0) s.dt = d;
                okCount++;
            }
            if (ft != null) {
                Block<List<LimitRow>> lt = get(ft, 14500);
                if (lt != null && lt.ok && !lt.data.isEmpty()) {
                    s.limits.clear();
                    s.limits.addAll(lt.data);
                    s.limitSrc = lt.src;
                    limitsAt = System.currentTimeMillis();
                    okCount++;
                }
            }
            if (fh != null) {
                Block<List<LhbRow>> lhb = get(fh, 14500);
                if (lhb != null && lhb.ok && !lhb.data.isEmpty()) {
                    s.lhb.clear();
                    s.lhb.addAll(lhb.data);
                    s.lhbSrc = lhb.src;
                    if (!lhb.date.isEmpty()) s.lhbDate = lhb.date;
                    lhbAt = System.currentTimeMillis();
                    okCount++;
                }
            }
        } catch (Exception ignored) {
        } finally {
            fi.cancel(true);
            fs.cancel(true);
            fbr.cancel(true);
            fb.cancel(true);
            fl.cancel(true);
            if (ft != null) ft.cancel(true);
            if (fh != null) fh.cancel(true);
            pool.shutdownNow();
        }

        if (s.ts == 0) s.ts = System.currentTimeMillis();
        if (okCount > 0) {
            s.ts = System.currentTimeMillis();
            s.stale = false;
            s.note = "";
        } else {
            s.stale = true;
            if (hadCache) {
                s.note = "网络暂不可用，当前展示上次缓存";
            } else {
                s.ts = 0;
                s.note = "网络暂不可用，请检查网络后刷新";
            }
        }
        long cost = System.currentTimeMillis() - t0;
        s.note = (s.note == null ? "" : s.note);
        if (cost > 12000) s.note = s.note.isEmpty() ? "网络较慢，数据可能延迟" : s.note;
        Cache.save(ctx, s);
        return s;
    }

    private static <T> T get(Future<T> f, long ms) {
        try {
            return f.get(ms, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            f.cancel(true);
            return null;
        }
    }

    private static int countTag(List<LiveRow> rows, String tag) {
        int n = 0;
        for (LiveRow r : rows) {
            if (r.tag.contains(tag)) n++;
        }
        return n;
    }

    // ---------------------------------------------------------------- 指数

    private static Block<List<IndexRow>> loadIndices() {
        long t = System.currentTimeMillis();
        Block<List<IndexRow>> b = new Block<>();
        try {
            String body = kplPost(KPL_Q, "a=RefreshStockList&c=UserSelectStock&StockIDList="
                    + enc("SH000001,SZ399001,SZ399006,SH000688,SH000300,CN0Y"), 2800);
            List<IndexRow> out = parseKplIndices(body);
            if (out.size() >= 4) {
                b.ok = true;
                b.data = out;
                b.src = KPL;
                mark("开盘啦·指数", t, true, null);
                return b;
            }
            throw new Exception("指数为空");
        } catch (Exception e) {
            mark("开盘啦·指数", t, false, e.getMessage());
        }
        long t2 = System.currentTimeMillis();
        try {
            List<IndexRow> out = thsIndices();
            if (out.size() >= 3) {
                b.ok = true;
                b.data = out;
                b.src = THS;
                mark("同花顺·指数", t2, true, null);
                return b;
            }
            throw new Exception("指数为空");
        } catch (Exception e) {
            mark("同花顺·指数", t2, false, e.getMessage());
            b.err = "指数源暂不可用";
            return b;
        }
    }

    private static List<IndexRow> parseKplIndices(String body) {
        List<IndexRow> out = new ArrayList<>();
        Map<String, IndexRow> map = new HashMap<>();
        try {
            Object root = Json.parse(body);
            List<Object> arr = Json.list(Json.map(root).get("StockList"));
            if (arr == null) return out;
            for (Object o : arr) {
                IndexRow r = new IndexRow();
                r.code = Json.str(o, "StockID");
                r.name = Json.str(o, "prod_name");
                r.price = Json.num(o, "last_px");
                String pct = Json.str(o, "increase_rate").replace("%", "");
                r.pct = parseD(pct);
                r.amount = Json.num(o, "turnover") / 1e8;
                if ("CN0Y".equals(r.code)) r.name = "富时A50连续";
                if (!r.code.isEmpty() && r.price > 0) map.put(r.code, r);
            }
            String[] order = {"SH000001", "SH000300", "SZ399006", "SZ399001", "SH000688", "CN0Y"};
            for (String code : order) {
                IndexRow r = map.get(code);
                if (r != null) out.add(r);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static List<IndexRow> thsIndices() throws Exception {
        String[][] codes = {
                {"1A0001", "上证指数"},
                {"1B0300", "沪深300"},
                {"399006", "创业板指"},
                {"399001", "深证成指"},
                {"1B0688", "科创50"}
        };
        List<IndexRow> out = new ArrayList<>();
        for (String[] c : codes) {
            try {
                String url = "http://d.10jqka.com.cn/v6/realhead/hs_" + c[0] + "/last.js";
                byte[] bytes = Http.rawBytes(url, null, 2600, Http.UA_WEB, THS_REF);
                String raw = new String(bytes, "GBK");
                Map<String, Object> root = jsonp(raw);
                if (root == null) continue;
                Map<String, Object> items = Json.map(root.get("items"));
                if (items == null) continue;
                IndexRow r = new IndexRow();
                r.code = c[0];
                r.name = c[1];
                r.price = Json.num(items, "10");
                r.pct = Json.num(items, "199112");
                r.amount = Json.num(items, "19") / 1e8;
                if (r.price > 0) out.add(r);
            } catch (Throwable ignored) {
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- 市场统计

    private static int[] breadthCache;
    private static long breadthAt = 0;

    private static Block<int[]> loadBreadth() {
        Block<int[]> b = new Block<>();
        if (breadthCache != null && System.currentTimeMillis() - breadthAt < 15000L) {
            b.ok = true;
            b.data = breadthCache;
            b.src = CLS;
            return b;
        }
        try {
            String url = clsSigned("https://x-quote.cls.cn/v2/quote/a/stock/emotion");
            String body = Http.get(url, 4000, Http.UA_WEB, CLS_REF);
            Object root = Json.parse(body);
            Map<String, Object> data = Json.map(Json.map(root).get("data"));
            Map<String, Object> dis = data == null ? null : Json.map(data.get("up_down_dis"));
            if (dis != null) {
                int up = (int) Json.num(dis, "rise_num");
                int down = (int) Json.num(dis, "fall_num");
                int zt = (int) Json.num(dis, "up_num");
                int dt = (int) Json.num(dis, "down_num");
                int heat = (int) Json.num(data, "market_degree");
                if (up > 0 || down > 0) {
                    int[] v = new int[]{up, down, zt, dt, heat};
                    breadthCache = v;
                    breadthAt = System.currentTimeMillis();
                    b.ok = true;
                    b.data = v;
                    b.src = CLS;
                    return b;
                }
            }
        } catch (Throwable ignored) {
        }
        b.err = "财联社市场概况暂不可用";
        return b;
    }

    private static Block<StatData> loadStats() {
        long t = System.currentTimeMillis();
        Block<StatData> b = new Block<>();
        StatData d = new StatData();
        int hits = 0;
        String date = dateTrade();
        try {
            String z = kplPost(KPL_Q, "a=MarketStockZDNum&c=HomeDingPan&Date=" + date, 2800);
            Object root = Json.parse(z);
            Map<String, Object> info = Json.map(Json.map(root).get("info"));
            if (info != null) {
                d.zt = (int) Json.num(info, "SJZT");
                d.dt = (int) Json.num(info, "SJDT");
                if (d.zt > 0 || d.dt > 0) hits++;
            }
        } catch (Throwable ignored) {
        }
        try {
            String cap = kplPost(KPL_Q, "a=MarketCapacity&c=HomeDingPan&Date=" + date + "&Type=0", 3000);
            Object root = Json.parse(cap);
            Map<String, Object> info = Json.map(Json.map(root).get("info"));
            if (info != null) {
                double last = Json.num(info, "last");
                if (last > 0) {
                    d.amount = last / 10000.0;
                    hits++;
                }
                String y = Json.str(info, "ycln");
                if (y.isEmpty()) y = Json.str(info, "yclnstr");
                d.predicted = parseYi(y);
                if (Double.isNaN(d.predicted) && d.amount > 0) d.predicted = d.amount;
            }
        } catch (Throwable ignored) {
        }
        try {
            String ch = kplGet(KPL_HIS, "a=ChangeStatistics&c=HisHomeDingPan&Date=" + dateTrade() + "&st=30", 2800);
            Object root = Json.parse(ch);
            List<Object> info = Json.list(Json.map(root).get("info"));
            if (info != null && !info.isEmpty()) {
                d.strong = (int) Json.num(info.get(0), "strong");
                if (d.strong > 0) hits++;
            }
        } catch (Throwable ignored) {
        }
        if (hits >= 1) {
            b.ok = true;
            b.data = d;
            b.src = KPL;
            mark("开盘啦·市场", t, true, null);
            return b;
        }
        mark("开盘啦·市场", t, false, "参数或网络异常");

        long t2 = System.currentTimeMillis();
        try {
            d = new StatData();
            int total = thsLimitCount();
            if (total > 0) {
                d.zt = total;
                b.ok = true;
                b.data = d;
                b.src = THS;
                mark("同花顺·市场", t2, true, null);
                return b;
            }
        } catch (Throwable e) {
            mark("同花顺·市场", t2, false, e.getMessage());
        }
        b.err = "市场统计暂不可用";
        return b;
    }

    private static int thsLimitCount() throws Exception {
        String body = Http.get("http://data.10jqka.com.cn/dataapi/limit_up/limit_up_pool?page=1&limit=200",
                3200, Http.UA_WEB, THS_REF);
        Object root = Json.parse(body);
        Map<String, Object> data = Json.map(Json.map(root).get("data"));
        if (data == null) return 0;
        Map<String, Object> page = Json.map(data.get("page"));
        return page == null ? 0 : (int) Json.num(page, "total");
    }

    // ---------------------------------------------------------------- 板块强度

    private static Block<List<SectorRow>> loadSectors() {
        long t = System.currentTimeMillis();
        Block<List<SectorRow>> b = new Block<>();
        // 板块强度数据源固定为开盘啦。盘前 / 凌晨当天尚无板块数据时,
        // 自动回退到最近的交易日(最多往前 6 个自然日,覆盖周末与节假日),
        // 避免降级到同花顺导致数据源与强度口径不一致。
        String base = dateTrade();
        List<SectorRow> out = new ArrayList<>();
        for (int back = 0; back < 6; back++) {
            String day = shiftDate(base, -back);
            try {
                String body = kplPost(KPL_Q, "a=RealRankingInfo&c=ZhiShuRanking&Date=" + day
                        + "&Type=1&Order=1&ZSType=7&Index=0&st=30", 2200);
                Object root = Json.parse(body);
                List<Object> list = Json.list(Json.map(root).get("list"));
                out.clear();
                if (list != null) {
                    for (Object o : list) {
                        SectorRow r = new SectorRow();
                        r.code = Json.str(o, 0);
                        r.name = Json.str(o, 1);
                        r.strength = Json.num(o, 2);
                        r.pct = Json.num(o, 3);
                        r.mainNet = Json.num(o, 6);
                        r.limitUp = 0;
                        r.strengthLabel = "强度 " + String.format(Locale.CHINA, "%.0f", r.strength);
                        if (!r.name.isEmpty()) out.add(r);
                    }
                }
                if (out.size() >= 3) {
                    sortSectors(out, true);
                    b.ok = true;
                    b.data = out;
                    b.src = KPL;
                    mark("开盘啦·板块", t, true, null);
                    return b;
                }
            } catch (Exception e) {
                if (back == 0) mark("开盘啦·板块", t, false, e.getMessage());
            }
        }
        mark("开盘啦·板块", t, false, "近6日无数据");

        long t2 = System.currentTimeMillis();
        try {
            String body = Http.get("http://data.10jqka.com.cn/dataapi/limit_up/block_top?filter=HS,GEM2STAR",
                    3200, Http.UA_WEB, THS_REF);
            Object root = Json.parse(body);
            List<Object> list = Json.list(Json.map(root).get("data"));
            List<SectorRow> outThs = new ArrayList<>();
            if (list != null) {
                for (Object o : list) {
                    SectorRow r = new SectorRow();
                    r.code = Json.str(o, "code");
                    r.name = Json.str(o, "name");
                    r.pct = Json.num(o, "change");
                    if (Math.abs(r.pct) > 30) r.pct = 0;
                    r.limitUp = (int) Json.num(o, "limit_up_num");
                    r.strength = r.limitUp;
                    r.strengthLabel = "涨停 " + r.limitUp;
                    if (!r.name.isEmpty()) outThs.add(r);
                }
            }
            sortSectors(outThs, true);
            if (outThs.size() >= 3) {
                b.ok = true;
                b.data = outThs;
                b.src = THS;
                mark("同花顺·板块", t2, true, null);
                return b;
            }
            throw new Exception("板块为空");
        } catch (Exception e) {
            mark("同花顺·板块", t2, false, e.getMessage());
            b.err = "板块数据暂不可用";
            return b;
        }
    }

    private static List<LiveRow> thsLiveCache = new ArrayList<>();
    static List<LiveRow> thsAnomalies() {
        return new ArrayList<>(thsLiveCache);
    }

    static List<SectorRow> loadClsSectors() {
        List<SectorRow> out = new ArrayList<>();
        try {
            String url = clsSigned("https://x-quote.cls.cn/web_quote/plate/plate_list",
                    "page", "20", "rever", "1", "type", "concept", "way", "change");
            String body = Http.get(url, 5000, Http.UA_WEB, CLS_REF);
            Object root = Json.parse(body);
            Map<String, Object> data = Json.map(Json.map(root).get("data"));
            List<Object> list = data == null ? null : Json.list(data.get("plate_data"));
            if (list != null) {
                for (Object o : list) {
                    SectorRow r = new SectorRow();
                    r.name = Json.str(o, "secu_name");
                    r.code = Json.str(o, "secu_code");
                    r.pct = Json.num(o, "change") * 100;
                    r.mainNet = Json.num(o, "main_fund_diff");
                    r.limitUp = (int) Json.num(o, "limit_up_num");
                    r.strength = r.limitUp;
                    r.strengthLabel = "涨停 " + r.limitUp;
                    if (!r.name.isEmpty()) out.add(r);
                }
            }
            sortSectors(out, true);
        } catch (Throwable ignored) {
        }
        return out;
    }

    static List<LiveRow> loadClsLive() {
        List<LiveRow> out = clsFocusLive();
        if (out.size() >= 2) return out;
        try {
            return clsLive();
        } catch (Throwable ignored) {
            return out;
        }
    }

    /** 财联社 App「盯盘 → 直播 → 焦点看盘」的精选快讯流。 */
    private static List<LiveRow> clsFocusLive() {
        List<LiveRow> out = new ArrayList<>();
        try {
            String url = clsAppSigned("https://api3.cls.cn/v1/roll/get_roll_list",
                    "refresh_type", "1", "last_time", String.valueOf(System.currentTimeMillis() / 1000),
                    "rn", "50", "category", "red");
            String body = Http.get(url, 4000, "okhttp/4.9.0", "https://api3.cls.cn/");
            Object root = Json.parse(body);
            Map<String, Object> data = Json.map(Json.map(root).get("data"));
            List<Object> list = data == null ? null : Json.list(data.get("roll_data"));
            if (list == null) return out;
            for (Object o : list) {
                String content = clean(Json.str(o, "content"));
                if (content.isEmpty()) content = clean(Json.str(o, "brief"));
                if (content.isEmpty()) continue;
                LiveRow r = new LiveRow();
                r.time = (long) Json.num(o, "ctime");
                r.text = content;
                r.important = "A".equals(Json.str(o, "level")) || "B".equals(Json.str(o, "level"));
                List<Object> stocks = Json.list(Json.map(o).get("stock_list"));
                if (stocks != null) {
                    for (Object so : stocks) {
                        StockRef ref = new StockRef();
                        ref.code = Json.str(so, "StockID").replace("sh", "").replace("sz", "").replace("bj", "");
                        ref.name = Json.str(so, "name");
                        ref.price = Json.num(so, "last");
                        ref.pct = Json.num(so, "RiseRange");
                        if (Math.abs(ref.pct) <= 1.5) ref.pct *= 100;
                        if (ref.code.length() == 6) r.stocks.add(ref);
                    }
                }
                if (content.contains("涨停")) r.tag = "涨停";
                else if (content.contains("跌停")) r.tag = "跌停";
                else if (content.contains("板块") || content.contains("概念")) r.tag = "板块";
                else r.tag = "消息";
                splitLive(r, content);
                out.add(r);
                if (out.size() >= 50) break;
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static String clsAppSigned(String endpoint, String... kv) {
        TreeMap<String, String> p = new TreeMap<>();
        p.put("app", "cailianpress");
        p.put("sv", "8.7.4");
        p.put("os", "android");
        p.put("mb", "Xiaomi-2206123SC");
        p.put("ov", "32");
        p.put("channel", "8");
        p.put("motif", "0");
        p.put("net", "");
        p.put("province_code", "3205");
        p.put("token", "");
        p.put("uid", "");
        for (int i = 0; i + 1 < kv.length; i += 2) p.put(kv[i], kv[i + 1]);
        StringBuilder q = new StringBuilder();
        for (Map.Entry<String, String> e : p.entrySet()) {
            if (q.length() > 0) q.append('&');
            q.append(enc(e.getKey())).append('=').append(enc(e.getValue()));
        }
        return endpoint + "?" + q + "&sign=" + md5(sha1(q.toString()));
    }

    static List<SectorRow> loadThsSectors() {
        List<SectorRow> out = new ArrayList<>();
        List<LiveRow> lives = new ArrayList<>();
        try {
            String body = Http.get("http://data.10jqka.com.cn/dataapi/limit_up/block_top?filter=HS,GEM2STAR",
                    3200, Http.UA_WEB, THS_REF);
            Object root = Json.parse(body);
            List<Object> list = Json.list(Json.map(root).get("data"));
            if (list != null) {
                for (Object o : list) {
                    SectorRow r = new SectorRow();
                    r.code = Json.str(o, "code");
                    r.name = Json.str(o, "name");
                    r.pct = Json.num(o, "change");
                    if (Math.abs(r.pct) > 30) r.pct = 0;
                    r.limitUp = (int) Json.num(o, "limit_up_num");
                    r.cont = (int) Json.num(o, "continuous_plate_num");
                    // 同花顺官方涨停板块字段:涨停家数、连板家数、板块涨幅。
                    r.strength = r.limitUp * 10 + r.cont * 5
                            + Math.min(100, Math.abs(r.pct) * 10);
                    r.strengthLabel = "强度 " + String.format(Locale.CHINA, "%.0f", r.strength);
                    if (!r.name.isEmpty()) out.add(r);
                    List<Object> stocks = Json.list(Json.map(o).get("stock_list"));
                    List<StockRef> refs = new ArrayList<>();
                    List<Long> times = new ArrayList<>();
                    if (stocks != null) {
                        for (Object so : stocks) {
                            String code = Json.str(so, "code");
                            String sname = Json.str(so, "name");
                            if (code.isEmpty() || sname.isEmpty()) continue;
                            StockRef ref = new StockRef();
                            ref.code = code;
                            ref.name = sname;
                            ref.pct = Json.num(so, "change_rate");
                            ref.price = Json.num(so, "latest");
                            refs.add(ref);
                            times.add((long) Json.num(so, "first_limit_up_time"));
                        }
                    }
                    if (refs.isEmpty()) {
                        LiveRow lr = new LiveRow();
                        lr.time = System.currentTimeMillis() / 1000;
                        lr.tag = "板块";
                        lr.text = r.name + (r.pct < 0 ? "板块异动走弱" : "板块异动拉升")
                                + "，" + r.strengthLabel;
                        lr.title = lr.text;
                        lives.add(lr);
                    } else {
                        for (int j = 0; j < Math.min(3, refs.size()); j++) {
                            StockRef lead = refs.get(j);
                            LiveRow lr = new LiveRow();
                            lr.time = times.get(j) > 0 ? times.get(j) : System.currentTimeMillis() / 1000;
                            lr.tag = "涨停";
                            lr.text = r.name + "板块异动，" + lead.name + "涨停 "
                                    + Ui.pct(lead.pct) + "，" + r.strengthLabel;
                            lr.title = lr.text;
                            lr.stocks.addAll(refs);
                            lr.important = lives.size() < 3;
                            lives.add(lr);
                        }
                    }
                }
            }
            sortSectors(out, true);
            Collections.sort(lives, new Comparator<LiveRow>() {
                public int compare(LiveRow a, LiveRow b) {
                    return Long.compare(b.time, a.time);
                }
            });
            thsLiveCache = lives;
        } catch (Throwable ignored) {
        }
        return out;
    }

    static void sortSectors(List<SectorRow> rows, final boolean byStrength) {
        Collections.sort(rows, new Comparator<SectorRow>() {
            public int compare(SectorRow a, SectorRow b) {
                double av = byStrength ? a.strength : a.pct;
                double bv = byStrength ? b.strength : b.pct;
                return Double.compare(bv, av);
            }
        });
    }

    // ---------------------------------------------------------------- 大盘直播

    private static Block<List<LiveRow>> loadLive() {
        long t = System.currentTimeMillis();
        Block<List<LiveRow>> b = new Block<>();
        try {
            String body = kplPost(KPL_Q, "a=ZhiBoContent&c=ConceptionPoint", 3000);
            List<LiveRow> out = parseKplLive(body);
            if (out.size() >= 2) {
                enrichLive(out);
                b.ok = true;
                b.data = out;
                b.src = KPL;
                mark("开盘啦·直播", t, true, null);
                return b;
            }
            throw new Exception("直播为空");
        } catch (Exception e) {
            mark("开盘啦·直播", t, false, e.getMessage());
        }

        long t2 = System.currentTimeMillis();
        try {
            List<LiveRow> out = clsLive();
            if (out.size() >= 2) {
                b.ok = true;
                b.data = out;
                b.src = CLS;
                mark("财联社·直播", t2, true, null);
                return b;
            }
            throw new Exception("直播为空");
        } catch (Exception e) {
            mark("财联社·直播", t2, false, e.getMessage());
            b.err = "直播源暂不可用";
            return b;
        }
    }

    private static List<LiveRow> parseKplLive(String body) {
        List<LiveRow> out = new ArrayList<>();
        try {
            Object root = Json.parse(body);
            List<Object> list = Json.list(Json.map(root).get("List"));
            if (list == null) return out;
            for (Object o : list) {
                String comment = clean(Json.str(o, "Comment"));
                if (comment.isEmpty()) continue;
                LiveRow r = new LiveRow();
                r.time = (long) Json.num(o, "Time");
                r.text = comment;
                r.stocks = parseStocks(Json.list(Json.map(o).get("Stock")));
                String type = Json.str(o, "Type");
                Map<String, Object> sd = Json.map(Json.map(o).get("ShareData"));
                boolean zdtj = sd != null && "1".equals(Json.str(sd, "ZDTJ"));
                boolean hasLimit = comment.contains("涨停") || comment.contains("封板");
                boolean hasDown = comment.contains("跌停");
                boolean hasSector = comment.contains("板块") || comment.contains("概念")
                        || comment.contains("题材") || comment.contains("方向");
                boolean actualLimit = false, actualDown = false;
                for (StockRef sr : r.stocks) {
                    if (sr.pct >= 9.8) actualLimit = true;
                    if (sr.pct <= -9.8) actualDown = true;
                }
                boolean recap = comment.contains("收盘") || comment.contains("午评")
                        || comment.contains("复盘") || (hasLimit && hasDown);
                if (recap) r.tag = "复盘";
                else if (actualLimit || (hasLimit && r.stocks.isEmpty())) r.tag = "涨停";
                else if (actualDown || (hasDown && r.stocks.isEmpty())) r.tag = "跌停";
                else if (hasSector) r.tag = "板块";
                else r.tag = "消息";
                r.important = zdtj || "3".equals(type) || comment.contains("重磅")
                        || comment.contains("重要") || comment.contains("收盘");
                splitLive(r, comment);
                if (r.stocks.size() == 1) {
                    StockRef s = r.stocks.get(0);
                    if (Math.abs(s.pct) >= 9.8) r.tag = s.pct > 0 ? "涨停" : "跌停";
                }
                out.add(r);
                if (out.size() >= 80) break;
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static List<StockRef> parseStocks(List<Object> arr) {
        List<StockRef> out = new ArrayList<>();
        if (arr == null) return out;
        for (Object o : arr) {
            try {
                StockRef s = new StockRef();
                s.code = Json.str(o, 0);
                s.name = Json.str(o, 1);
                s.pct = Json.num(o, 2);
                if (s.code.length() == 6) out.add(s);
                if (out.size() >= 8) break;
            } catch (Throwable ignored) {
            }
        }
        return out;
    }

    private static void splitLive(LiveRow r, String comment) {
        if (r.stocks.size() == 1 && Math.abs(r.stocks.get(0).pct) >= 9.8) {
            StockRef s = r.stocks.get(0);
            String nm = s.name == null || s.name.isEmpty() ? s.code : s.name;
            r.title = "「" + nm + "」" + (s.pct >= 0 ? "封涨停" : "封跌停");
            String price = (s.price > 0 && !Double.isNaN(s.price)) ? "现价 " + trimNum(s.price) + " · " : "";
            r.detail = price + "涨跌幅 " + (s.pct >= 0 ? "+" : "") + trimNum(s.pct) + "% · " + trim(comment, 86);
            return;
        }
        String rest = comment;
        String title = "";
        if (comment.startsWith("【")) {
            int end = comment.indexOf('】');
            if (end > 1 && end < 70) {
                title = comment.substring(1, end).trim();
                rest = comment.substring(end + 1).trim();
            }
        }
        if (title.isEmpty()) {
            int p = comment.indexOf('。');
            if (p >= 8 && p <= 62) {
                title = comment.substring(0, p + 1);
                rest = comment.substring(p + 1).trim();
            }
        }
        if (title.isEmpty()) {
            if (comment.length() > 54) {
                title = comment.substring(0, 54) + "…";
                rest = comment.substring(54);
            } else {
                title = comment;
                rest = "";
            }
        }
        r.title = title;
        r.detail = trim(rest, 118);
        if (r.stocks.size() == 1) {
            StockRef s = r.stocks.get(0);
            if (s.price > 0 && !Double.isNaN(s.price)) {
                String head = "现价 " + trimNum(s.price) + " · "
                        + (s.pct >= 0 ? "涨幅 +" : "跌幅 ") + trimNum(Math.abs(s.pct)) + "%";
                r.detail = head + (rest.isEmpty() ? "" : " · " + rest);
            }
        }
    }

    private static void addIconTags(List<String> tags, Map<String, Object> map, String code) {
        if (map == null) return;
        Object v = map.get(code);
        List<Object> list = Json.list(v);
        if (list != null) {
            for (Object o : list) {
                String t = o == null ? "" : String.valueOf(o);
                if (!t.isEmpty() && !"null".equals(t) && !tags.contains(t)) tags.add(t);
            }
        } else if (v instanceof String) {
            String t = (String) v;
            if (!t.isEmpty() && !tags.contains(t)) tags.add(t);
        }
    }

    private static String trim(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, n) + "…";
    }

    private static void enrichLive(List<LiveRow> rows) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        for (LiveRow r : rows) {
            for (StockRef s : r.stocks) {
                if (set.size() >= 15) break;
                set.add(s.code);
            }
            if (set.size() >= 15) break;
        }
        if (set.isEmpty()) return;
        try {
            StringBuilder ids = new StringBuilder();
            for (String c : set) {
                if (ids.length() > 0) ids.append(',');
                ids.append(c);
            }
            String body = kplPost(KPL_Q, "a=RefreshStockList&c=UserSelectStock&StockIDList=" + ids, 2600);
            Map<String, double[]> map = new HashMap<>();
            Object root = Json.parse(body);
            List<Object> list = Json.list(Json.map(root).get("StockList"));
            if (list != null) {
                for (Object o : list) {
                    String code = Json.str(o, "StockID");
                    double p = Json.num(o, "last_px");
                    double pct = parseD(Json.str(o, "increase_rate").replace("%", ""));
                    if (!code.isEmpty() && p > 0) map.put(code, new double[]{p, pct});
                }
            }
            for (LiveRow r : rows) {
                for (StockRef s : r.stocks) {
                    double[] v = map.get(s.code);
                    if (v != null) {
                        s.price = v[0];
                        if (s.pct == 0) s.pct = v[1];
                    }
                }
                if (r.detail == null || !r.detail.startsWith("现价 ")) splitLive(r, r.text);
            }
        } catch (Throwable ignored) {
        }
    }

    private static List<LiveRow> clsLive() {
        List<LiveRow> out = new ArrayList<>();
        try {
            String html = Http.get("https://m.cls.cn/telegraph", 3500, Http.UA_WEB, CLS_REF);
            String marker = "__NEXT_DATA__ = ";
            int p = html.indexOf(marker);
            if (p < 0) marker = "__NEXT_DATA__";
            if (p < 0) return out;
            p = html.indexOf(marker);
            int start = html.indexOf('{', p);
            if (start < 0) return out;
            String json = balanced(html, start);
            if (json == null) return out;
            Object root = Json.parse(json);
            Map<String, Object> props = Json.map(Json.map(root).get("props"));
            Map<String, Object> init = props == null ? null : Json.map(props.get("initialState"));
            List<Object> list = init == null ? null : Json.list(init.get("roll_data"));
            if (list == null) return out;
            for (Object o : list) {
                String content = clean(Json.str(o, "content"));
                if (content.isEmpty()) content = clean(Json.str(o, "brief"));
                if (content.isEmpty()) continue;
                LiveRow r = new LiveRow();
                r.time = (long) Json.num(o, "ctime");
                r.text = content;
                String level = Json.str(o, "level");
                r.important = "B".equals(level) || "A".equals(level) || content.contains("重磅");
                List<Object> sl = Json.list(Json.map(o).get("stock_list"));
                if (sl != null) {
                    for (Object so : sl) {
                        StockRef s = new StockRef();
                        s.code = Json.str(so, "StockID").replace("sh", "").replace("sz", "");
                        s.name = Json.str(so, "name");
                        s.price = Json.num(so, "last");
                        s.pct = Json.num(so, "RiseRange");
                        if (Math.abs(s.pct) <= 1.5) s.pct *= 100;
                        if (s.code.length() == 6) r.stocks.add(s);
                    }
                }
                if (content.contains("涨停")) r.tag = "涨停";
                else if (content.contains("跌停")) r.tag = "跌停";
                else if (content.contains("板块") || content.contains("概念")) r.tag = "板块";
                else r.tag = "消息";
                splitLive(r, content);
                out.add(r);
                if (out.size() >= 60) break;
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    // ---------------------------------------------------------------- 涨停 / 龙虎榜

    private static Block<List<LimitRow>> loadLimits() {
        long t = System.currentTimeMillis();
        Block<List<LimitRow>> b = new Block<>();
        try {
            List<LimitRow> out = new ArrayList<>();
            ExecutorService p = Executors.newFixedThreadPool(5);
            List<Future<List<LimitRow>>> fs = new ArrayList<>();
            for (int pid = 1; pid <= 5; pid++) {
                final int id = pid;
                fs.add(p.submit(new Callable<List<LimitRow>>() {
                    public List<LimitRow> call() { return kplLimits(id); }
                }));
            }
            for (Future<List<LimitRow>> f : fs) {
                try {
                    List<LimitRow> rows = f.get(4500, TimeUnit.MILLISECONDS);
                    if (rows != null) out.addAll(rows);
                } catch (Exception ignored) {
                    f.cancel(true);
                }
            }
            p.shutdownNow();
            if (!out.isEmpty()) {
                b.ok = true;
                b.data = out;
                b.src = KPL;
                mark("开盘啦·涨停", t, true, null);
                return b;
            }
            throw new Exception("涨停池为空");
        } catch (Exception e) {
            mark("开盘啦·涨停", t, false, e.getMessage());
        }

        long t2 = System.currentTimeMillis();
        try {
            String body = Http.get("http://data.10jqka.com.cn/dataapi/limit_up/limit_up_pool?page=1&limit=200",
                    3500, Http.UA_WEB, THS_REF);
            Object root = Json.parse(body);
            Map<String, Object> data = Json.map(Json.map(root).get("data"));
            List<Object> info = data == null ? null : Json.list(data.get("info"));
            List<LimitRow> out = new ArrayList<>();
            if (info != null) {
                for (Object o : info) {
                    LimitRow r = new LimitRow();
                    r.code = Json.str(o, "code");
                    r.name = Json.str(o, "name");
                    r.board = "涨停";
                    r.reason = "LIMIT_BACK".equals(Json.str(o, "change_tag")) ? "回封" : "";
                    if (!r.code.isEmpty()) out.add(r);
                }
            }
            if (!out.isEmpty()) {
                b.ok = true;
                b.data = out;
                b.src = THS;
                mark("同花顺·涨停", t2, true, null);
                return b;
            }
            throw new Exception("涨停池为空");
        } catch (Exception e) {
            mark("同花顺·涨停", t2, false, e.getMessage());
            b.err = "涨停池暂不可用";
            return b;
        }
    }

    private static List<LimitRow> kplLimits(int pid) {
        List<LimitRow> out = new ArrayList<>();
        try {
            String body = kplPost(KPL_Q, "a=DailyLimitPerformance&c=HomeDingPan&PidType=" + pid
                    + "&Type=4&Index=0&Order=0&st=1000", 3200);
            Object root = Json.parse(body);
            List<Object> info = Json.list(Json.map(root).get("info"));
            if (info == null || info.isEmpty()) return out;
            List<Object> rows = Json.list(info.get(0));
            if (rows == null) return out;
            for (Object o : rows) {
                LimitRow r = new LimitRow();
                r.code = Json.str(o, 0);
                r.name = Json.str(o, 1);
                r.time = (long) Json.num(o, 4);
                r.reason = Json.str(o, 5);
                r.sector = Json.str(o, 12);
                r.sealAmount = Json.num(o, 6);
                r.turnover = Json.num(o, 11);
                String desc = Json.str(o, 18);
                r.board = desc;
                r.boards = desc;
                r.price = Json.num(o, 21);
                r.pct = Json.num(o, 22);
                r.time = (long) Json.num(o, 4);
                double hs = Json.num(o, 14);
                // 封板形态推断:开盘啦接口用封板时间 + 换手率 + 封单额近似判断
                if (!r.boards.isEmpty()) {
                    int fbt = hmToInt(r.time);
                    r.limitType = guessLimitType(fbt, 0, hs);
                }
                if (r.board.isEmpty()) r.board = pid == 1 ? "首板" : (pid - 1) + "进" + pid;
                if (!r.code.isEmpty()) out.add(r);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static Block<List<LhbRow>> loadLhb() {
        for (int back = 0; back < 6; back++) {
            String day = shiftDate(dateTrade(), -back);
            Block<List<LhbRow>> r = loadKplLhb(day);
            if (r.ok) return r;
        }
        long t2 = System.currentTimeMillis();
        Block<List<LhbRow>> b = new Block<>();
        try {
            byte[] bytes = Http.rawBytes("http://data.10jqka.com.cn/market/longhu/", null,
                    4500, Http.UA_WEB, THS_REF);
            String html = new String(bytes, "GBK");
            List<LhbRow> out = parseThsLhb(html);
            if (!out.isEmpty()) {
                b.ok = true;
                b.data = out;
                b.src = THS;
                b.date = dateTrade();
                mark("同花顺·龙虎榜", t2, true, null);
                return b;
            }
            throw new Exception("龙虎榜为空");
        } catch (Exception e) {
            mark("同花顺·龙虎榜", t2, false, e.getMessage());
            b.err = "今日龙虎榜暂未发布";
            return b;
        }
    }

    private static Block<List<LhbRow>> loadKplLhb(String day) {
        long t = System.currentTimeMillis();
        Block<List<LhbRow>> b = new Block<>();
        try {
            String body = kplPost(KPL_LHB, "a=GetStockList&c=LongHuBang&Time=" + day
                    + "&Index=0&st=300", 3200);
            Object root = Json.parse(body);
            List<Object> list = Json.list(Json.map(root).get("list"));
            Map<String, Object> lb = Json.map(Json.map(root).get("lb"));
            Map<String, Object> bIcon = Json.map(Json.map(root).get("BIcon"));
            Map<String, Object> sIcon = Json.map(Json.map(root).get("SIcon"));
            Map<String, Object> tIcon = Json.map(Json.map(root).get("TIcon"));
            Map<String, Object> status = Json.map(Json.map(root).get("Status"));
            Map<String, Object> fkgn = Json.map(Json.map(root).get("fkgn"));
            List<Object> tList = Json.list(Json.map(root).get("T"));
            List<LhbRow> out = new ArrayList<>();
            if (list != null) {
                for (Object o : list) {
                    LhbRow r = new LhbRow();
                    r.code = Json.str(o, "ID");
                    r.name = Json.str(o, "Name");
                    r.pct = parseD(Json.str(o, "IncreaseAmount").replace("%", ""));
                    r.netBuy = Json.num(o, "BuyIn");
                    r.turnover = Json.num(o, "Turnover");
                    r.ratio = Json.num(o, "TurnoverRatio");
                    r.joinNum = (int) Json.num(o, "JoinNum");
                    r.threeDay = "1".equals(Json.str(o, "D3"));
                    if (lb != null) r.streak = (int) Json.num(lb, r.code);
                    addIconTags(r.tags, bIcon, r.code);
                    addIconTags(r.tags, sIcon, r.code);
                    addIconTags(r.tags, tIcon, r.code);
                    if (status != null) {
                        String st = Json.str(status, r.code);
                        if (!st.isEmpty() && !"null".equals(st) && !r.tags.contains(st)) r.tags.add(st);
                    }
                    if (tList != null) {
                        for (Object tc : tList) {
                            if (r.code.equals(String.valueOf(tc)) && !r.tags.contains("T")) r.tags.add("T");
                        }
                    }
                    if (fkgn != null) {
                        Map<String, Object> cm = Json.map(fkgn.get(r.code));
                        if (cm != null) {
                            for (Object v : cm.values()) {
                                String c = v == null ? "" : String.valueOf(v);
                                if (!c.isEmpty() && !"null".equals(c) && !r.concepts.contains(c)) r.concepts.add(c);
                                if (r.concepts.size() >= 3) break;
                            }
                        }
                    }
                    if (!r.code.isEmpty()) out.add(r);
                }
            }
            if (!out.isEmpty()) {
                b.ok = true;
                b.data = out;
                b.src = KPL;
                String rt = Json.str(root, "Time");
                b.date = rt.isEmpty() ? day : rt;
                mark("开盘啦·龙虎榜", t, true, null);
                return b;
            }
            throw new Exception("龙虎榜为空");
        } catch (Exception e) {
            mark("开盘啦·龙虎榜", t, false, e.getMessage());
            return b;
        }
    }

    private static List<LhbRow> parseThsLhb(String html) {
        List<LhbRow> out = new ArrayList<>();
        try {
            java.util.regex.Matcher tr = java.util.regex.Pattern.compile(
                    "<tr[^>]*>(.*?)</tr>", java.util.regex.Pattern.DOTALL).matcher(html);
            while (tr.find() && out.size() < 120) {
                String row = tr.group(1);
                java.util.regex.Matcher td = java.util.regex.Pattern.compile(
                        "<td[^>]*>(.*?)</td>", java.util.regex.Pattern.DOTALL).matcher(row);
                List<String> cells = new ArrayList<>();
                while (td.find()) cells.add(stripTags(td.group(1)));
                if (cells.size() < 7) continue;
                String code = cells.get(1).trim();
                if (!code.matches("\\d{6}")) continue;
                LhbRow r = new LhbRow();
                r.code = code;
                r.name = cells.get(2).trim();
                r.pct = parseD(cells.get(4).replace("%", "").trim());
                r.turnover = parseMoney(cells.get(5));
                r.netBuy = parseMoney(cells.get(6));
                r.threeDay = cells.get(0).contains("3日") || cells.get(0).contains("三日");
                if (!r.name.isEmpty()) out.add(r);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static String stripTags(String s) {
        String v = s.replaceAll("<[^>]+>", "").replace("&nbsp;", " ")
                .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").trim();
        return v;
    }

    private static double parseMoney(String s) {
        try {
            String v = s.trim();
            double mul = 1;
            if (v.endsWith("亿")) { mul = 1e8; v = v.substring(0, v.length() - 1); }
            else if (v.endsWith("万")) { mul = 1e4; v = v.substring(0, v.length() - 1); }
            return Double.parseDouble(v) * mul;
        } catch (Exception e) {
            return 0;
        }
    }

    // ---------------------------------------------------------------- 自选 / 个股

    static List<QuoteRow> loadWatch(Context ctx) {
        List<String> codes = Store.watch(ctx);
        if (codes.isEmpty()) return new ArrayList<>();
        Map<String, QuoteRow> map = new LinkedHashMap<>();
        long t = System.currentTimeMillis();
        try {
            StringBuilder ids = new StringBuilder();
            for (String c : codes) {
                if (ids.length() > 0) ids.append(',');
                ids.append(c);
            }
            String body = kplPost(KPL_Q, "a=RefreshStockList&c=UserSelectStock&StockIDList=" + ids, 3000);
            Object root = Json.parse(body);
            List<Object> arr = Json.list(Json.map(root).get("StockList"));
            if (arr != null) {
                for (Object o : arr) {
                    QuoteRow q = parseKplQuote(o);
                    if (q != null) {
                        q.src = KPL;
                        map.put(q.code, q);
                    }
                }
            }
            mark("开盘啦·自选", t, !map.isEmpty(), map.isEmpty() ? "无报价" : null);
        } catch (Exception e) {
            mark("开盘啦·自选", t, false, e.getMessage());
        }
        for (String code : codes) {
            if (map.containsKey(code)) continue;
            long t2 = System.currentTimeMillis();
            try {
                QuoteRow q = thsQuote(code);
                if (q != null) {
                    q.src = THS;
                    map.put(code, q);
                    mark("同花顺·自选", t2, true, null);
                    continue;
                }
            } catch (Exception e) {
                mark("同花顺·自选", t2, false, e.getMessage());
            }
            long t3 = System.currentTimeMillis();
            try {
                QuoteRow q = clsQuote(code);
                if (q != null) {
                    q.src = CLS;
                    map.put(code, q);
                    mark("财联社·自选", t3, true, null);
                }
            } catch (Exception e) {
                mark("财联社·自选", t3, false, e.getMessage());
            }
        }
        List<QuoteRow> out = new ArrayList<>();
        for (String code : codes) {
            QuoteRow q = map.get(code);
            if (q != null) out.add(q);
            else {
                QuoteRow miss = new QuoteRow();
                miss.code = code;
                miss.name = code;
                miss.src = "—";
                out.add(miss);
            }
        }
        return out;
    }

    /** KPL 历史列表没有实时主力，按需并发补全财联社主力净额。 */
    static void loadMainFlows(List<ConceptStock> rows) {
        if (rows == null || rows.isEmpty()) return;
        ExecutorService ex = Executors.newFixedThreadPool(8);
        List<Future<?>> futures = new ArrayList<>();
        for (final ConceptStock s : rows) {
            if (s == null || s.code == null || s.code.length() != 6) continue;
            futures.add(ex.submit(new Callable<Void>() {
                public Void call() {
                    try {
                        s.mainInflow = loadMainInflow(s.code);
                    } catch (Throwable ignored) {
                    }
                    return null;
                }
            }));
        }
        long until = System.currentTimeMillis() + 4500L;
        for (Future<?> f : futures) {
            long left = until - System.currentTimeMillis();
            if (left <= 0) break;
            try { f.get(left, TimeUnit.MILLISECONDS); } catch (Throwable ignored) { }
        }
        ex.shutdownNow();
    }

    /** 财联社个股资金流：主力净额，单位元。 */
    static double loadMainInflow(String code) throws Exception {
        String bare = bareCode(code);
        String pre = (bare.startsWith("6") || bare.startsWith("5") || bare.startsWith("9")) ? "sh" : "sz";
        String url = clsSigned("https://x-quote.cls.cn/quote/stock/fundflow",
                "secu_code", pre + bare);
        String body = Http.get(url, 3000, Http.UA_WEB, CLS_REF);
        Object root = Json.parse(body);
        Map<String, Object> data = Json.map(Json.map(root).get("data"));
        if (data == null) throw new Exception("资金流为空");
        double v = Json.num(data, "main_fund_diff");
        if (Double.isNaN(v)) throw new Exception("主力为空");
        return v;
    }

    static QuoteRow loadStock(String code, String fallbackName) {
        long t = System.currentTimeMillis();
        QuoteRow q = null;
        try {
            String body = kplPost(KPL_Q, "a=RefreshStockList&c=UserSelectStock&StockIDList=" + code, 3000);
            Object root = Json.parse(body);
            List<Object> arr = Json.list(Json.map(root).get("StockList"));
            if (arr != null && !arr.isEmpty()) {
                q = parseKplQuote(arr.get(0));
                if (q != null) q.src = KPL;
            }
            mark("开盘啦·个股", t, q != null, q == null ? "无报价" : null);
        } catch (Exception e) {
            mark("开盘啦·个股", t, false, e.getMessage());
        }
        if (q == null) {
            try {
                q = thsQuote(code);
                q.src = THS;
            } catch (Throwable ignored) {
            }
        }
        if (q == null) {
            try {
                q = clsQuote(code);
                q.src = CLS;
            } catch (Throwable ignored) {
            }
        }
        if (q == null) {
            q = new QuoteRow();
            q.code = code;
            q.src = "—";
        }
        if ((q.name == null || q.name.isEmpty() || q.name.equals(code)) && fallbackName != null) {
            q.name = fallbackName;
        }
        try {
            QuoteRow d = thsQuote(code);
            if (d != null) {
                if (q.price <= 0) q.price = d.price;
                q.prevClose = d.prevClose;
                q.open = d.open;
                q.high = d.high;
                q.low = d.low;
                q.turnover = d.turnover;
                q.volRatio = d.volRatio;
                if (q.amount <= 0) q.amount = d.amount;
                if (KPL.equals(q.src)) q.src = "开盘啦 + 同花顺";
            }
        } catch (Throwable ignored) {
        }
        try {
            String tx = Http.get("https://qt.gtimg.cn/q=" + txSymbol(q.code), 2200,
                    Http.UA_WEB, "https://gu.qq.com/");
            int p0 = tx.indexOf("=\"");
            int p1 = p0 < 0 ? -1 : tx.indexOf('"', p0 + 2);
            if (p0 > 0 && p1 > p0) {
                String[] f = tx.substring(p0 + 2, p1).split("~");
                if (f.length > 44) {
                    double cap = parseD(f[44]) * 1e8;
                    if (cap > 0) q.marketCap = cap;
                }
            }
        } catch (Throwable ignored) {
        }
        return q;
    }

    private static QuoteRow parseKplQuote(Object o) {
        try {
            QuoteRow q = new QuoteRow();
            q.code = Json.str(o, "StockID");
            q.name = Json.str(o, "prod_name");
            q.price = Json.num(o, "last_px");
            q.pct = parseD(Json.str(o, "increase_rate").replace("%", ""));
            q.amount = Json.num(o, "turnover");
            int cl = q.code.length();
            if (!(cl == 6 || cl == 8 || "CN0Y".equals(q.code)) || q.price <= 0) return null;
            return q;
        } catch (Throwable e) {
            return null;
        }
    }

    static QuoteRow thsQuote(String code) throws Exception {
        String bare = bareCode(code);
        String url = "http://d.10jqka.com.cn/v6/realhead/hs_" + bare + "/last.js";
        byte[] bytes = Http.rawBytes(url, null, 2800, Http.UA_WEB, THS_REF);
        String raw = new String(bytes, "GBK");
        Map<String, Object> root = jsonp(raw);
        if (root == null) return null;
        Map<String, Object> it = Json.map(root.get("items"));
        if (it == null) return null;
        QuoteRow q = new QuoteRow();
        q.code = code;
        q.name = Json.str(it, "name");
        q.price = Json.num(it, "10");
        q.prevClose = Json.num(it, "6");
        q.pct = Json.num(it, "199112");
        q.open = Json.num(it, "7");
        q.high = Json.num(it, "8");
        q.low = Json.num(it, "9");
        q.amount = Json.num(it, "19");
        q.turnover = Json.num(it, "1968584");
        q.volRatio = Json.num(it, "1771976");
        if (!(q.price > 0)) return null;
        q.src = THS;
        return q;
    }

    static QuoteRow clsQuote(String code) throws Exception {
        String bare = bareCode(code);
        String pre = (bare.startsWith("6") || bare.startsWith("5") || bare.startsWith("9")) ? "sh" : "sz";
        code = bare;
        long now = System.currentTimeMillis() / 1000L;
        long start = now - 86400L * 12;
        String url = "https://x-quote.cls.cn/quote/stock/kline?secu_code=" + pre + code
                + "&type=d1&start=" + start + "&end=" + now;
        String body = Http.get(url, 3200, Http.UA_WEB, CLS_REF);
        Object root = Json.parse(body);
        List<Object> rows = Json.list(Json.map(root).get("data"));
        if (rows == null || rows.isEmpty()) return null;
        Object last = rows.get(rows.size() - 1);
        QuoteRow q = new QuoteRow();
        q.code = code;
        q.name = code;
        q.price = Json.num(last, "close_px");
        q.prevClose = Json.num(last, "preclose_px");
        q.pct = q.prevClose > 0 ? (q.price / q.prevClose - 1) * 100 : 0;
        q.src = CLS;
        return q.price > 0 ? q : null;
    }

    // ---------------------------------------------------------------- 分时 / K 线（腾讯财经）

    static String bareCode(String code) {
        String c = code == null ? "" : code.trim();
        if (c.startsWith("SH") || c.startsWith("SZ") || c.startsWith("BJ")) return c.substring(2);
        return c;
    }

    static String txSymbol(String code) {
        String c = code == null ? "" : code.trim().toUpperCase(Locale.US);
        if ("CN0Y".equals(c)) return "hf_CHA50CFD";
        if (c.startsWith("SH")) return "sh" + c.substring(2);
        if (c.startsWith("SZ")) return "sz" + c.substring(2);
        if (c.startsWith("BJ")) return "bj" + c.substring(2);
        if (c.startsWith("6") || c.startsWith("5") || c.startsWith("9") && !c.startsWith("92")) return "sh" + c;
        if (c.startsWith("8") || c.startsWith("4") || c.startsWith("92")) return "bj" + c;
        return "sz" + c;
    }

    /** 腾讯分时：价格、均价、分钟成交额、资金博弈与短线大单。 */
    static MinuteData loadMinute(String code) throws Exception {
        String sym = txSymbol(code);
        String url = "https://ifzq.gtimg.cn/appstock/app/minute/query?code=" + sym;
        String body = Http.get(url, 4500, Http.UA_WEB, "https://gu.qq.com/");
        Object root = Json.parse(body);
        Map<String, Object> data = Json.map(Json.map(root).get("data"));
        Map<String, Object> node = data == null ? null : Json.map(data.get(sym));
        Map<String, Object> inner = node == null ? null : Json.map(node.get("data"));
        List<Object> rows = inner == null ? null : Json.list(inner.get("data"));
        if (rows == null || rows.isEmpty()) throw new Exception("分时为空");
        String date = Json.str(inner, "date");
        if (date.length() == 8) date = date.substring(0, 4) + "-" + date.substring(4, 6) + "-" + date.substring(6);

        Map<String, Object> qt = Json.map(node.get("qt"));
        List<Object> qa = qt == null ? null : Json.list(qt.get(sym));
        if (qa == null && qt != null) {
            for (Object v : qt.values()) {
                if (v instanceof List) { qa = Json.list(v); break; }
            }
        }
        MinuteData md = new MinuteData();
        md.code = code;
        md.date = date;
        md.src = "腾讯财经";
        if (qa != null) {
            md.name = Json.str(qa, 1);
            md.price = Json.num(qa, 3);
            md.prevClose = Json.num(qa, 4);
            md.open = Json.num(qa, 5);
            md.high = Json.num(qa, 33);
            md.low = Json.num(qa, 34);
            md.pct = Json.num(qa, 32);
            md.turnover = Json.num(qa, 38);
            md.volRatio = Json.num(qa, 49);
        }
        if (Double.isNaN(md.prevClose) || md.prevClose <= 0) throw new Exception("昨收为空");

        double prevVol = 0, prevAmt = 0, prevPrice = md.prevClose;
        double flow = 0;
        for (String row : strList(rows)) {
            String[] p = row.trim().split("\\s+");
            if (p.length < 4) continue;
            if (p[0].compareTo("0930") < 0 || p[0].compareTo("1500") > 0) continue;
            try {
                MinutePoint pt = new MinutePoint();
                pt.time = p[0];
                pt.price = Double.parseDouble(p[1]);
                double cumVol = Double.parseDouble(p[2]);
                double cumAmt = Double.parseDouble(p[3]);
                pt.volume = Math.max(0, cumVol - prevVol);
                pt.deltaAmount = Math.max(0, cumAmt - prevAmt);
                pt.amount = cumAmt;
                if (cumVol > 0) {
                    double a1 = cumAmt / (cumVol * 100.0);
                    double a2 = cumAmt / cumVol;
                    pt.avg = Math.abs(a1 - pt.price) <= Math.abs(a2 - pt.price) ? a1 : a2;
                } else {
                    pt.avg = md.prevClose;
                }
                pt.dayPct = md.prevClose > 0 ? (pt.price / md.prevClose - 1) * 100 : 0;
                if (pt.price > prevPrice) pt.flow = pt.deltaAmount;
                else if (pt.price < prevPrice) pt.flow = -pt.deltaAmount;
                else pt.flow = 0;
                if (pt.flow > 0) md.inflow += pt.flow;
                else md.outflow -= pt.flow;
                flow += pt.flow;
                md.points.add(pt);
                prevVol = cumVol;
                prevAmt = cumAmt;
                prevPrice = pt.price;
            } catch (NumberFormatException ignored) {
            }
        }
        if (md.points.isEmpty()) throw new Exception("分时为空");
        MinutePoint last = md.points.get(md.points.size() - 1);
        md.amount = last.amount;
        md.avg = last.avg;
        md.price = last.price;
        if (md.prevClose > 0) md.pct = (md.price / md.prevClose - 1) * 100;
        md.moneyFlow = flow;
        double avgAmt = last.amount / Math.max(1, md.points.size());
        double main = 0;
        for (int i = 0; i < md.points.size(); i++) {
            MinutePoint p = md.points.get(i);
            if (p.deltaAmount < avgAmt * 2.2) continue;
            main += p.flow;
        }
        md.mainInflow = main;

        // 短线精灵：单分钟大单 + 5 分钟急拉/跳水 + 1 分钟大幅拉升。
        List<ShortEvent> events = new ArrayList<>();
        List<MinutePoint> picks = new ArrayList<>();
        for (int i = 1; i < md.points.size(); i++) {
            MinutePoint p = md.points.get(i);
            if (p.deltaAmount >= 500_000) picks.add(p);
        }
        Collections.sort(picks, new Comparator<MinutePoint>() {
            public int compare(MinutePoint a, MinutePoint b) {
                return Double.compare(b.deltaAmount, a.deltaAmount);
            }
        });
        for (int i = 0; i < Math.min(6, picks.size()); i++) {
            int idx = md.points.indexOf(picks.get(i));
            if (idx <= 0) continue;
            MinutePoint p = picks.get(i);
            ShortEvent e = new ShortEvent();
            e.time = p.time;
            e.amount = p.deltaAmount;
            e.dayPct = p.dayPct;
            e.buy = p.price >= md.points.get(idx - 1).price;
            e.kind = e.buy ? "大笔买入" : "大笔卖出";
            e.desc = "单分钟成交 " + trimNum(p.deltaAmount);
            events.add(e);
        }
        for (int i = 5; i < md.points.size(); i++) {
            MinutePoint p = md.points.get(i);
            MinutePoint q = md.points.get(i - 5);
            if (q.price <= 0) continue;
            double chg = (p.price / q.price - 1) * 100;
            if (Math.abs(chg) >= 2.0) {
                ShortEvent e = new ShortEvent();
                e.time = p.time;
                e.amount = 0;
                e.dayPct = p.dayPct;
                e.buy = chg > 0;
                e.kind = chg > 0 ? "火箭发射" : "高台跳水";
                e.desc = "5 分钟" + (chg > 0 ? "拉升 " : "下挫 ") + String.format(Locale.CHINA, "%+.2f%%", chg);
                addEvent(events, e);
            }
        }
        for (int i = 1; i < md.points.size(); i++) {
            MinutePoint p = md.points.get(i);
            MinutePoint q = md.points.get(i - 1);
            if (q.price <= 0) continue;
            double chg = (p.price / q.price - 1) * 100;
            if (chg >= 3.0) {
                ShortEvent e = new ShortEvent();
                e.time = p.time;
                e.amount = 0;
                e.dayPct = p.dayPct;
                e.buy = true;
                e.kind = "大幅拉升";
                e.desc = "涨幅 " + String.format(Locale.CHINA, "%+.2f%%", p.dayPct);
                addEvent(events, e);
            }
        }
        Collections.sort(events, new Comparator<ShortEvent>() {
            public int compare(ShortEvent a, ShortEvent b) {
                int t = b.time.compareTo(a.time);
                if (t != 0) return t;
                return a.kind.compareTo(b.kind);
            }
        });
        if (events.size() > 24) events = new ArrayList<>(events.subList(0, 24));
        md.events.addAll(events);
        return md;
    }

    private static void addEvent(List<ShortEvent> list, ShortEvent e) {
        int t = minuteOf(e.time);
        for (ShortEvent x : list) {
            if (!x.kind.equals(e.kind)) continue;
            if (x.time.equals(e.time) || Math.abs(minuteOf(x.time) - t) <= 2) return;
        }
        list.add(e);
    }

    private static int minuteOf(String hhmm) {
        try {
            return Integer.parseInt(hhmm.substring(0, 2)) * 60 + Integer.parseInt(hhmm.substring(2, 4));
        } catch (Exception e) {
            return 0;
        }
    }

    private static List<String> strList(List<Object> rows) {
        List<String> out = new ArrayList<>();
        for (Object o : rows) out.add(String.valueOf(o));
        return out;
    }

    /** 腾讯 K 线：日 / 周 / 月，前复权。 */
    static KlineBundle loadKlines(String code) {
        KlineBundle b = new KlineBundle();
        String sym = txSymbol(code);
        b.day.addAll(txKline(sym, "day", 160));
        b.week.addAll(txKline(sym, "week", 120));
        b.month.addAll(txKline(sym, "month", 84));
        b.m60.addAll(txMinuteKline(sym, "m60", 320));
        b.m15.addAll(txMinuteKline(sym, "m15", 320));
        return b;
    }

    private static List<Candle> txKline(String sym, String type, int count) {
        List<Candle> out = new ArrayList<>();
        try {
            String url = "https://ifzq.gtimg.cn/appstock/app/fqkline/get?param="
                    + sym + "," + type + ",,," + count + ",qfq";
            String body = Http.get(url, 4500, Http.UA_WEB, "https://gu.qq.com/");
            Object root = Json.parse(body);
            Map<String, Object> data = Json.map(Json.map(root).get("data"));
            Map<String, Object> node = data == null ? null : Json.map(data.get(sym));
            if (node == null) return out;
            List<Object> rows = Json.list(node.get("qfq" + type));
            if (rows == null) rows = Json.list(node.get(type));
            if (rows == null) return out;
            for (Object o : rows) {
                Candle c = new Candle();
                c.date = prettyKlineDate(Json.str(o, 0));
                c.open = Json.num(o, 1);
                c.close = Json.num(o, 2);
                c.high = Json.num(o, 3);
                c.low = Json.num(o, 4);
                c.volume = Json.num(o, 5);
                if (c.close > 0 && c.high >= c.low) out.add(c);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static List<Candle> txMinuteKline(String sym, String type, int count) {
        List<Candle> out = new ArrayList<>();
        try {
            String url = "https://ifzq.gtimg.cn/appstock/app/kline/mkline?param="
                    + sym + "," + type + ",," + count;
            String body = Http.get(url, 4500, Http.UA_WEB, "https://gu.qq.com/");
            Object root = Json.parse(body);
            Map<String, Object> data = Json.map(Json.map(root).get("data"));
            Map<String, Object> node = data == null ? null : Json.map(data.get(sym));
            if (node == null) return out;
            List<Object> rows = Json.list(node.get(type));
            if (rows == null) return out;
            for (Object o : rows) {
                Candle c = new Candle();
                c.date = prettyKlineDate(Json.str(o, 0));
                c.open = Json.num(o, 1);
                c.close = Json.num(o, 2);
                c.high = Json.num(o, 3);
                c.low = Json.num(o, 4);
                c.volume = Json.num(o, 5);
                if (c.close > 0 && c.high >= c.low) out.add(c);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static String prettyKlineDate(String s) {
        if (s == null) return "";
        if (s.length() >= 12) {
            return s.substring(0, 4) + "-" + s.substring(4, 6) + "-" + s.substring(6, 8)
                    + " " + s.substring(8, 10) + ":" + s.substring(10, 12);
        }
        return s;
    }

    static List<double[]> minuteFallback(String code) {
        List<double[]> out = new ArrayList<>();
        try {
            byte[] b = Http.rawBytes("http://d.10jqka.com.cn/v6/time/hs_" + code + "/last.js",
                    null, 3000, Http.UA_WEB, THS_REF);
            String raw = new String(b, "GBK");
            int i = raw.indexOf('(');
            int j = raw.lastIndexOf(')');
            if (i < 0 || j <= i) return out;
            Map<String, Object> root = jsonp(raw);
            if (root == null) return out;
            Map<String, Object> node = Json.map(root.get("hs_" + code));
            if (node == null) return out;
            String data = Json.str(node, "data");
            for (String row : data.split(";")) {
                String[] p = row.split(",");
                if (p.length < 5) continue;
                try {
                    out.add(new double[]{Double.parseDouble(p[1]), Double.parseDouble(p[3]),
                            Double.parseDouble(p[4])});
                } catch (NumberFormatException ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    static LhbDetail loadLhbDetail(String code, String date) throws Exception {
        String body = kplPost(KPL_LHB, "a=GetNewOneStockInfo&c=Stock&Type=0&Time="
                + enc(date) + "&StockID=" + enc(code), 4500);
        Object root = Json.parse(body);
        LhbDetail d = new LhbDetail();
        d.code = code;
        d.date = date;
        d.name = Json.str(root, "Name");
        d.price = Json.num(root, "CurPrice");
        d.pct = parseD(Json.str(root, "QuoteChange").replace("%", ""));
        d.turnoverRatio = Json.num(root, "TurnoverRatio");
        d.circulation = Json.num(root, "Circulation");
        d.netBuy = Json.num(root, "BuyIn");
        List<Object> times = Json.list(Json.map(root).get("OnTimeList"));
        d.times = times == null ? 0 : times.size();
        List<Object> groups = Json.list(Json.map(root).get("List"));
        if (groups != null) {
            for (Object g : groups) {
                List<Object> buys = Json.list(Json.map(g).get("BuyList"));
                List<Object> sells = Json.list(Json.map(g).get("SellList"));
                if (buys != null) for (Object o : buys) {
                    SeatRow s = seat(o, true);
                    if (s != null) {
                        d.buySeats.add(s);
                        d.buyTotal += s.buy;
                    }
                }
                if (sells != null) for (Object o : sells) {
                    SeatRow s = seat(o, false);
                    if (s != null) {
                        d.sellSeats.add(s);
                        d.sellTotal += s.sell;
                    }
                }
            }
        }
        if (d.name.isEmpty()) throw new Exception("龙虎榜详情为空");
        return d;
    }

    static CommentBundle loadLhbComments(String code, String name) {
        CommentBundle b = new CommentBundle();
        try {
            String body = kplPost(KPL_Q, "a=ZhiBoContent&c=ConceptionPoint", 3500);
            List<Object> list = Json.list(Json.map(Json.parse(body)).get("List"));
            if (list != null) {
                for (Object o : list) {
                    String text = clean(Json.str(o, "Comment"));
                    if (text.isEmpty()) continue;
                    if (!text.contains(name) && !text.contains(code)) continue;
                    CommentItem c = new CommentItem();
                    c.time = hm((long) Json.num(o, "Time"));
                    c.text = text;
                    c.source = "开盘啦精选";
                    b.items.add(c);
                    if (b.items.size() >= 6) break;
                }
            }
        } catch (Throwable ignored) {
        }
        if (!b.items.isEmpty()) {
            b.source = "开盘啦精选";
            return b;
        }
        try {
            byte[] bytes = Http.rawBytes("http://basic.10jqka.com.cn/" + code + "/news.html",
                    null, 3500, Http.UA_WEB, THS_REF);
            String page = new String(bytes, "GBK");
            java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                    "<a[^>]+href=\"[^\"]*news[^\"]*\"[^>]*>(.*?)</a>",
                    java.util.regex.Pattern.DOTALL).matcher(page);
            while (m.find() && b.items.size() < 6) {
                String text = stripTags(m.group(1));
                if (text.length() < 6 || text.contains("新闻公告")) continue;
                CommentItem c = new CommentItem();
                c.time = "";
                c.text = text;
                c.source = "同花顺评论";
                b.items.add(c);
            }
        } catch (Throwable ignored) {
        }
        b.source = b.items.isEmpty() ? "" : "同花顺评论";
        return b;
    }

    private static SeatRow seat(Object o, boolean buySide) {
        try {
            SeatRow s = new SeatRow();
            s.name = Json.str(o, "Name");
            s.buy = Json.num(o, "Buy");
            s.sell = Json.num(o, "Sell");
            s.buySide = buySide;
            if (Json.num(o, "YouZiIcon") > 0) s.tags.add("游资");
            if (Json.num(o, "AssocIcon") > 0) s.tags.add("机构");
            if (Json.num(o, "ExpendablesIcon") > 0) s.tags.add("量化");
            if (s.tags.isEmpty()) {
                if (s.name.contains("机构专用")) s.tags.add("机构");
                else if (s.name.contains("深股通") || s.name.contains("沪股通")) s.tags.add("北向");
                else if (s.name.contains("东方财富") || s.name.contains("拉萨")) s.tags.add("量化/散户");
                else if (s.name.contains("华鑫证券")) s.tags.add("量化");
            }
            List<Object> groups = Json.list(Json.map(o).get("UserGroupIcon"));
            if (groups != null) for (Object g : groups) {
                String t = String.valueOf(g);
                if (!t.isEmpty() && !"null".equals(t) && !s.tags.contains(t)) s.tags.add(t);
            }
            return s.name.isEmpty() ? null : s;
        } catch (Throwable e) {
            return null;
        }
    }

    /** 开盘啦涨停原因板块的成份股（KPL 数据源）。 */
    static List<ConceptStock> loadKplPlateStocks(String name, String plateId) {
        List<ConceptStock> out = new ArrayList<>();
        if (plateId == null || plateId.length() < 6) return loadKplPlateStocks(name);
        for (int back = 1; back <= 2; back++) {
            String day = shiftDate(dateTrade(), -back);
            try {
                String body = kplPost(KPL_HIS, "a=ZhiShuStockList_W8&c=ZhiShuRanking&Order=1&st=1000"
                        + "&old=1&Index=0&Date=" + day + "&Type=6&PlateID=" + plateId
                        + "&IsZZ=0&IsKZZType=0&TSZB=0&TSZB_Type=0&filterType=0", 3800);
                Object root = Json.parse(body);
                List<Object> rows = Json.list(Json.map(root).get("list"));
                if (rows == null || rows.isEmpty()) continue;
                for (Object o : rows) {
                    ConceptStock s = new ConceptStock();
                    s.code = Json.str(o, 0);
                    s.name = Json.str(o, 1);
                    s.desc = Json.str(o, 4);
                    s.price = Json.num(o, 5);
                    s.pct = Json.num(o, 6);
                    s.heat = Json.num(o, 8);
                    s.marketCap = Json.num(o, 10);
                    s.mainInflow = Double.NaN; // 历史接口的主力净额不是实时值，改为不展示
                    s.boards = Json.str(o, 23);
                    s.core = !s.boards.isEmpty() && !"首板".equals(s.boards);
                    if (!s.code.isEmpty() && s.code.length() == 6) out.add(s);
                }
                if (!out.isEmpty()) {
                    refreshKplQuotes(out);
                    return out;
                }
            } catch (Throwable ignored) {
            }
        }
        List<ConceptStock> fallback = loadKplPlateStocks(name);
        refreshKplQuotes(fallback);
        return fallback;
    }

    /** 历史板块成份的价格/换手是上一交易日, 用腾讯实时行情校正。 */
    private static void refreshKplQuotes(List<ConceptStock> rows) {
        if (rows == null || rows.isEmpty()) return;
        int limit = rows.size();
        StringBuilder sb = new StringBuilder();
        int start = 0;
        while (start < limit) {
            int end = Math.min(start + 100, limit);
            sb.setLength(0);
            for (int i = start; i < end; i++) {
                String c = rows.get(i).code;
                if (c == null || c.length() != 6) continue;
                if (sb.length() > 0) sb.append(',');
                sb.append(txSymbol(c));
            }
            if (sb.length() > 0) {
                try {
                    String body = Http.get("https://qt.gtimg.cn/q=" + sb, 2500, Http.UA_WEB,
                            "https://gu.qq.com/");
                    for (String line : body.split(";")) {
                        int p = line.indexOf("=\"");
                        if (p < 0) continue;
                        int e = line.indexOf('"', p + 2);
                        if (e < 0) continue;
                        String[] f = line.substring(p + 2, e).split("~");
                        if (f.length < 39) continue;
                        String code = f[2];
                        double price = parseD(f[3]);
                        double pct = parseD(f[32]);
                        double tr = parseD(f[38]);
                        double vr = parseD(f[49]);
                        double cmc = parseD(f[45]) * 1e8;
                        for (ConceptStock r : rows) {
                            if (code.equals(r.code)) {
                                if (price > 0) r.price = price;
                                r.pct = pct;
                                if (tr > 0) r.heat = tr;
                                if (vr > 0) r.volRatio = vr;
                                if (cmc > 0) r.marketCap = cmc;
                                break;
                            }
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
            start = end;
        }
    }

    static List<ConceptStock> loadKplPlateStocks(String name) {
        List<ConceptStock> out = new ArrayList<>();
        try {
            String body = kplPost(KPL_Q, "a=GetPlateInfo_w38&c=DailyLimitResumption&st=100&Index=0&Day="
                    + dateTrade(), 5000);
            Object root = Json.parse(body);
            List<Object> sectors = Json.list(Json.map(root).get("list"));
            if (sectors == null) return out;
            String target = normConcept(name);
            for (Object sec : sectors) {
                String sn = normConcept(Json.str(sec, "ZSName"));
                if (!(sn.equals(target) || sn.contains(target) || target.contains(sn))) continue;
                List<Object> rows = Json.list(Json.map(sec).get("StockList"));
                if (rows == null) continue;
                for (Object o : rows) {
                    ConceptStock s = new ConceptStock();
                    s.code = Json.str(o, 0);
                    s.name = Json.str(o, 1);
                    s.pct = Json.num(o, 4);
                    s.desc = Json.str(o, 11);
                    s.mainInflow = Json.num(o, 8);
                    s.heat = Json.num(o, 14);
                    s.core = "首板".equals(Json.str(o, 9));
                    if (!s.code.isEmpty() && s.code.length() == 6) out.add(s);
                }
                if (!out.isEmpty()) {
                    refreshKplQuotes(out);
                    return out;
                }
            }
        } catch (Throwable ignored) {
        }
        refreshKplQuotes(out);
        return out;
    }

    /**
     * 同花顺概念板块成份股（同花顺数据源）。
     * 使用同花顺公开涨停板块接口 data.10jqka.com.cn/dataapi/limit_up/block_top,
     * 板块 code 与 F10 概念页的 clid 为同一套编码,返回该板块当日相关个股(stock_list)。
     * @param name 概念名称
     * @param clid 同花顺概念代码(clid),可为空,为空时仅按名称匹配
     */
    static List<ConceptStock> loadThsConceptStocks(String name, String clid) {
        List<ConceptStock> out = new ArrayList<>();
        try {
            String body = Http.get("http://data.10jqka.com.cn/dataapi/limit_up/block_top?filter=HS,GEM2STAR",
                    4500, Http.UA_WEB, THS_REF);
            Object root = Json.parse(body);
            Object data = Json.map(root) == null ? null : Json.map(root).get("data");
            List<Object> blocks = Json.list(data);
            if (blocks == null) return out;
            String target = normConcept(name);
            for (Object blk : blocks) {
                String bcode = Json.str(blk, "code");
                String bname = normConcept(Json.str(blk, "name"));
                boolean hit = (!clid.isEmpty() && clid.equals(bcode))
                        || (!target.isEmpty() && (bname.equals(target) || bname.contains(target) || target.contains(bname)));
                if (!hit) continue;
                List<Object> stocks = Json.list(Json.map(blk).get("stock_list"));
                if (stocks == null) continue;
                for (Object o : stocks) {
                    ConceptStock s = new ConceptStock();
                    s.code = Json.str(o, "code");
                    s.name = Json.str(o, "name");
                    s.pct = Json.num(o, "change_rate");
                    s.price = Json.num(o, "latest");
                    s.desc = trim(Json.str(o, "reason_type"), 40);
                    int cont = Json.toInt(Json.map(o).get("continue_num"));
                    s.core = cont >= 2;
                    if (!s.code.isEmpty() && s.code.length() == 6) out.add(s);
                }
                if (!out.isEmpty()) return out;
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    /**
     * 涨停 / 跌停池成份股：优先东方财富涨停板行情，失败兜底财联社电报中标记的涨停/跌停个股。
     * @param up true=涨停池，false=跌停池
     */
    static List<ConceptStock> loadLimitPool(boolean up) {
        List<ConceptStock> em = emLimitPool(up);
        if (!em.isEmpty()) {
            refreshKplQuotes(em);
            return em;
        }
        return clsLimitPool(up);
    }

    /** 东方财富涨停/跌停板行情（push2ex）。价格字段 p 放大 1000 倍。 */
    private static List<ConceptStock> emLimitPool(boolean up) {
        List<ConceptStock> out = new ArrayList<>();
        try {
            String kind = up ? "getTopicZTPool" : "getTopicDTPool";
            String sort = up ? "fbt%3Aasc" : "fund%3Aasc";
            String url = "https://push2ex.eastmoney.com/" + kind
                    + "?ut=7eea3edcaed734bea9cbfc24409ed989&dpt=wz.ztzt"
                    + "&Pageindex=0&pagesize=200&sort=" + sort + "&date=" + dateCompact();
            String body = Http.get(url, 5000, Http.UA_WEB, "https://quote.eastmoney.com/");
            Object root = Json.parse(body);
            Object data = Json.map(root) == null ? null : Json.map(root).get("data");
            List<Object> pool = Json.list(Json.map(data).get("pool"));
            if (pool == null) return out;
            for (Object o : pool) {
                ConceptStock s = new ConceptStock();
                s.code = Json.str(o, "c");
                s.name = Json.str(o, "n");
                double price = Json.num(o, "p");
                s.price = price > 0 ? price / 1000.0 : Double.NaN;
                s.pct = Json.num(o, "zdp");
                if (!up) s.pct = -Math.abs(s.pct);
                s.desc = Json.str(o, "hybk");
                double fund = Json.num(o, "fund");
                if (!Double.isNaN(fund)) s.mainInflow = fund;
                int boards = Json.toInt(Json.map(o).get("lbc"));
                s.core = boards >= 2;
                // 封单额 / 首次封板时间 / 形态 / 连板描述
                s.sealAmount = Json.num(o, "fund");
                s.heat = Json.num(o, "hs");
                s.amount = Json.num(o, "amount");
                s.marketCap = Json.num(o, "tshare");
                int fbt = Json.toInt(Json.map(o).get("fbt"));
                s.sealTime = fbt > 0 ? parseHm(fbt) : 0L;
                int zbc = Json.toInt(Json.map(o).get("zbc"));
                double hs = Json.num(o, "hs");
                if (up) s.limitType = guessLimitType(fbt, zbc, hs);
                Object zttj = Json.map(o).get("zttj");
                if (zttj != null) {
                    int days = Json.toInt(Json.map(zttj).get("days"));
                    int ct = Json.toInt(Json.map(zttj).get("ct"));
                    if (days > 0 && ct > 0) s.boards = days + "天" + ct + "板";
                }
                if (s.boards.isEmpty() && boards > 0) s.boards = boards > 1 ? boards + "连板" : "首板";
                if (!s.code.isEmpty() && s.code.length() == 6) out.add(s);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    /** 财联社兜底：从电报中筛选被标记涨停/跌停且带个股的条目。 */
    private static List<ConceptStock> clsLimitPool(boolean up) {
        List<ConceptStock> out = new ArrayList<>();
        try {
            String tag = up ? "涨停" : "跌停";
            java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<>();
            for (LiveRow r : clsLive()) {
                if (!tag.equals(r.tag)) continue;
                for (StockRef ref : r.stocks) {
                    if (ref.code.isEmpty() || ref.code.length() != 6 || seen.contains(ref.code)) continue;
                    seen.add(ref.code);
                    ConceptStock s = new ConceptStock();
                    s.code = ref.code;
                    s.name = ref.name;
                    s.price = ref.price;
                    s.pct = up ? Math.abs(ref.pct) : -Math.abs(ref.pct);
                    s.desc = trim(r.text, 40);
                    out.add(s);
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    /** 把 HHMMSS 形式的整数(如 92500)转成当天的时间戳(秒)。 */
    private static long parseHm(int hhmmss) {
        try {
            int h = hhmmss / 10000;
            int m = (hhmmss / 100) % 100;
            int sec = hhmmss % 100;
            if (h < 0 || h > 23 || m < 0 || m > 59) return 0;
            String d = dateCompact();
            SimpleDateFormat f = new SimpleDateFormat("yyyyMMdd", Locale.CHINA);
            long day = f.parse(d).getTime() / 1000L;
            return day + h * 3600L + m * 60L + sec;
        } catch (Exception e) {
            return 0;
        }
    }

    /** 时间戳(秒)转成 HHMMSS 整数,供 guessLimitType 使用。 */
    private static int hmToInt(long sec) {
        if (sec <= 0) return 0;
        try {
            SimpleDateFormat f = new SimpleDateFormat("HHmmss", Locale.CHINA);
            return Integer.parseInt(f.format(new Date(sec * 1000L)));
        } catch (Exception e) {
            return 0;
        }
    }

    /**
     * 根据封板时间 / 炸板次数 / 换手率推断封板形态(用户标注为推断值,非精确形态)。
     * fbt: 首次封板时间(HHMMSS); zbc: 炸板次数; hs: 换手率(%)。
     */
    private static String guessLimitType(int fbt, int zbc, double hs) {
        if (fbt <= 0) return "";
        boolean early = fbt <= 93500;          // 9:35 前封板
        boolean superEarly = fbt <= 93000;     // 集合竞价/开盘瞬间封板
        if (zbc >= 2 || (hs > 18 && !superEarly)) return "大长腿";  // 反复炸板或超高换手
        if (superEarly && hs < 3) return "一字板";                  // 秒板且换手极低
        if (early && hs < 8) return "T字板";                        // 早盘快速封板
        if (hs > 10) return "换手板";
        return early ? "秒板" : "换手板";
    }

    /** yyyyMMdd 格式日期，供东方财富接口使用。 */
    private static String dateCompact() {
        return dateTrade().replace("-", "");
    }

    // ---------------------------------------------------------------- 市场榜单

    static RankingData loadRankings() {
        RankingData d = new RankingData();
        try {
            String body = Http.get("https://dq.10jqka.com.cn/fuyao/hot_list_data/out/hot_list/v1/stock"
                    + "?stock_type=a&type=hour&list_type=normal", 4500, Http.UA_WEB, "https://eq.10jqka.com.cn/");
            Object root = Json.parse(body);
            Map<String, Object> data = Json.map(Json.map(root).get("data"));
            List<Object> list = data == null ? null : Json.list(data.get("stock_list"));
            if (list != null) for (Object o : list) {
                RankRow r = new RankRow();
                r.code = Json.str(o, "code");
                r.name = Json.str(o, "name");
                r.pct = Json.num(o, "rise_and_fall");
                r.value = Json.num(o, "rate");
                r.source = "人气榜";
                if (!r.code.isEmpty()) d.people.add(r);
                if (d.people.size() >= 100) break;
            }
        } catch (Throwable ignored) {
        }
        try {
            String url = clsSigned("https://x-quote.cls.cn/web_quote/web_stock/index_stock_list",
                    "change", "1", "main_fund_diff", "1", "tr", "1");
            String body = Http.postOnce(url, "", 5000, Http.UA_WEB, CLS_REF);
            Object root = Json.parse(body);
            Map<String, Object> data = Json.map(Json.map(root).get("data"));
            if (data != null) {
                for (Object o : safeList(data.get("change"))) {
                    RankRow r = rank(o, "涨速榜");
                    r.pct = Json.num(o, "change") * 100;
                    r.value = r.pct;
                    d.speed.add(r);
                }
                for (Object o : safeList(data.get("main_fund_diff"))) {
                    RankRow r = rank(o, "资金榜");
                    r.pct = Json.num(o, "change") * 100;
                    r.value = Json.num(o, "main_fund_diff");
                    d.fund.add(r);
                    RankRow m = rank(o, "主力净流入榜");
                    m.pct = r.pct;
                    m.value = r.value;
                    d.main.add(m);
                }
            }
        } catch (Throwable ignored) {
        }
        return d;
    }

    private static List<Object> safeList(Object o) {
        List<Object> l = Json.list(o);
        return l == null ? new ArrayList<Object>() : l;
    }

    private static RankRow rank(Object o, String source) {
        RankRow r = new RankRow();
        r.code = Json.str(o, "secu_code").replace("sh", "").replace("sz", "").replace("bj", "");
        r.name = Json.str(o, "secu_name");
        r.price = Json.num(o, "last_px");
        r.pct = Json.num(o, "rise_and_fall");
        r.source = source;
        return r;
    }

    // ---------------------------------------------------------------- 所属概念 / 成份股

    private static final String KPL_STOCK = "https://apphwshhq.longhuvip.com/w1/api/index.php";

    /** 同时取开盘啦、同花顺概念，并用财联社名称映射到可查询成份股的板块代码。 */
    static ConceptBundle loadConcepts(String code) {
        ConceptBundle b = new ConceptBundle();
        Map<String, String> clsMap = new HashMap<>();
        try {
            clsMap = clsAssoc(code);
        } catch (Throwable ignored) {
        }
        long t = System.currentTimeMillis();
        try {
            String body = Http.postOnce(KPL_STOCK, BASE + "&a=GetStockIDPlate&c=StockL2Data&StockID="
                    + enc(code) + "&Type=1", 3200, Http.UA_ANDROID, KPL_REF);
            List<Object> list = Json.list(Json.map(Json.parse(body)).get("List"));
            if (list != null) {
                for (Object o : list) {
                    ConceptRow r = new ConceptRow();
                    r.code = Json.str(o, 0);
                    r.name = Json.str(o, 1);
                    r.pct = Json.num(o, 2);
                    r.source = "开盘啦";
                    r.clsCode = matchCls(clsMap, r.name);
                    if (!r.name.isEmpty()) b.kpl.add(r);
                }
            }
            mark("开盘啦·概念", t, !b.kpl.isEmpty(), b.kpl.isEmpty() ? "空数据" : null);
        } catch (Throwable e) {
            mark("开盘啦·概念", t, false, e.getMessage());
        }
        long t2 = System.currentTimeMillis();
        try {
            byte[] bytes = Http.rawBytes("http://basic.10jqka.com.cn/" + code + "/concept.html",
                    null, 3500, Http.UA_WEB, THS_REF);
            String page = new String(bytes, "GBK");
            java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                    "clid=\"(\\d+)\"\\s*>\\s*([^<]{2,30}?)\\s*</td>").matcher(page);
            int n = 0;
            while (m.find() && n < 14) {
                ConceptRow r = new ConceptRow();
                r.code = m.group(1);
                r.name = m.group(2).trim();
                r.pct = thsConceptPct(r.code);
                r.source = "同花顺";
                r.clsCode = matchCls(clsMap, r.name);
                b.ths.add(r);
                n++;
            }
            mark("同花顺·概念", t2, !b.ths.isEmpty(), b.ths.isEmpty() ? "空数据" : null);
        } catch (Throwable e) {
            mark("同花顺·概念", t2, false, e.getMessage());
        }
        sortConcepts(b.kpl);
        sortConcepts(b.ths);
        return b;
    }

    private static void sortConcepts(List<ConceptRow> list) {
        Collections.sort(list, new Comparator<ConceptRow>() {
            public int compare(ConceptRow a, ConceptRow b) {
                return Double.compare(b.pct, a.pct);
            }
        });
    }

    private static double thsConceptPct(String clid) {
        try {
            byte[] b = Http.rawBytes("http://d.10jqka.com.cn/v6/realhead/48_" + clid + "/last.js",
                    null, 2000, Http.UA_WEB, THS_REF);
            String raw = new String(b, "GBK");
            Map<String, Object> root = jsonp(raw);
            if (root == null) return 0;
            Map<String, Object> it = Json.map(root.get("items"));
            return it == null ? 0 : Json.num(it, "199112");
        } catch (Throwable e) {
            return 0;
        }
    }

    /** 财联社：个股关联板块，返回 标准化名称 -> cls 板块代码。 */
    /** 自选列表用的轻量风口概念：只取财联社关联板块名称。 */
    private static String hotConcepts(String code) {
        try {
            String sym = clsSymbol(code);
            String url = clsSigned("https://x-quote.cls.cn/web_quote/stock/assoc_plate",
                    "secu_code", sym);
            String body = Http.get(url, 2200, Http.UA_WEB, CLS_REF);
            Object root = Json.parse(body);
            List<Object> list = Json.list(Json.map(root).get("data"));
            if (list == null) return "";
            StringBuilder b = new StringBuilder();
            for (Object o : list) {
                String n = Json.str(o, "secu_name");
                if (n.isEmpty() || b.indexOf(n) >= 0) continue;
                if (b.length() > 0) b.append(" · ");
                b.append(n);
                if (b.length() > 16) break;
            }
            return b.toString();
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static Map<String, String> clsAssoc(String code) throws Exception {
        String sym = clsSymbol(code);
        String url = clsSigned("https://x-quote.cls.cn/web_quote/stock/assoc_plate",
                "secu_code", sym);
        String body = Http.get(url, 4000, Http.UA_WEB, CLS_REF);
        Object root = Json.parse(body);
        List<Object> list = Json.list(Json.map(root).get("data"));
        Map<String, String> map = new HashMap<>();
        if (list != null) {
            for (Object o : list) {
                String name = Json.str(o, "secu_name");
                String cls = Json.str(o, "secu_code");
                if (!name.isEmpty() && cls.startsWith("cls")) map.put(normConcept(name), cls);
            }
        }
        return map;
    }

    /** 财联社板块成份股；code 可以是 cls 板块代码，也可以传空由名称映射。 */
    static List<ConceptStock> loadConceptStocks(String name, String code, String stockCode) {
        String cls = code != null && code.startsWith("cls") ? code : "";
        if (cls.isEmpty()) {
            try {
                cls = matchCls(clsAssoc(stockCode), name);
            } catch (Throwable ignored) {
            }
        }
        if (cls.isEmpty()) {
            try {
                cls = findClsPlate(name);
            } catch (Throwable ignored) {
            }
        }
        if (cls.isEmpty()) {
            List<ConceptStock> sina = sinaSectorStocks(name);
            if (!sina.isEmpty()) return sina;
            return new ArrayList<>();
        }
        try {
            String url = clsSigned("https://x-quote.cls.cn/web_quote/plate/stocks",
                    "secu_code", cls, "way", "change_px", "rever", "1", "page", "0", "rn", "100");
            String body = Http.get(url, 5000, Http.UA_WEB, CLS_REF);
            Object root = Json.parse(body);
            Map<String, Object> data = Json.map(Json.map(root).get("data"));
            List<Object> list = data == null ? null : Json.list(data.get("stocks"));
            List<ConceptStock> out = new ArrayList<>();
            if (list != null) {
                for (Object o : list) {
                    ConceptStock s = new ConceptStock();
                    s.code = Json.str(o, "secu_code").replace("sh", "").replace("sz", "").replace("bj", "");
                    s.name = Json.str(o, "secu_name");
                    s.desc = Json.str(o, "assoc_desc");
                    s.pct = Json.num(o, "change") * 100;
                    s.price = Json.num(o, "last_px");
                    s.marketCap = Json.num(o, "cmc");
                    s.mainInflow = Json.num(o, "fundflow");
                    s.heat = Json.num(o, "tr") * 100;
                    s.leadNum = (int) Json.num(o, "head_num");
                    s.weight = (int) Json.num(o, "weight");
                    s.core = Json.num(o, "is_core") > 0;
                    if (!s.name.isEmpty() && s.code.length() == 6) out.add(s);
                }
            }
            refreshKplQuotes(out);
            return out;
        } catch (Throwable e) {
            return new ArrayList<>();
        }
    }

    /** 全局财联社概念列表按名称查 cls 板块代码。 */
    private static String findClsPlate(String name) throws Exception {
        String url = clsSigned("https://x-quote.cls.cn/web_quote/plate/plate_list",
                "page", "5", "rever", "1", "type", "concept", "way", "change");
        String body = Http.get(url, 5000, Http.UA_WEB, CLS_REF);
        Object root = Json.parse(body);
        Map<String, Object> data = Json.map(Json.map(root).get("data"));
        List<Object> list = data == null ? null : Json.list(data.get("plate_data"));
        String target = normConcept(name);
        if (list != null) {
            for (Object o : list) {
                String n = Json.str(o, "secu_name");
                String c = Json.str(o, "secu_code");
                if (normConcept(n).equals(target) && c.startsWith("cls")) return c;
            }
        }
        return "";
    }

    /** 新浪行业/概念兜底：开盘啦板块没有财联社映射时使用。 */
    private static List<ConceptStock> sinaSectorStocks(String name) {
        List<ConceptStock> out = new ArrayList<>();
        try {
            String node = sinaNode(name);
            if (node.isEmpty()) return out;
            String url = "https://vip.stock.finance.sina.com.cn/quotes_service/api/json_v2.php/Market_Center.getHQNodeData"
                    + "?page=1&num=100&sort=changepercent&asc=0&node=" + node;
            String body = Http.get(url, 4500, Http.UA_WEB, "https://finance.sina.com.cn/");
            List<Object> list = Json.list(Json.parse(body));
            if (list == null) return out;
            for (Object o : list) {
                ConceptStock s = new ConceptStock();
                s.code = Json.str(o, "code");
                s.name = Json.str(o, "name");
                s.price = Json.num(o, "trade");
                s.pct = Json.num(o, "changepercent");
                if (!s.name.isEmpty() && s.code.length() == 6) out.add(s);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static String sinaNode(String name) {
        String n = normConcept(name);
        try {
            String[] urls = {
                    "https://vip.stock.finance.sina.com.cn/q/view/newSinaHy.php",
                    "https://vip.stock.finance.sina.com.cn/q/view/newFLJK.php?param=class"
            };
            for (String u : urls) {
                String raw = new String(Http.rawBytes(u, null, 3000, Http.UA_WEB,
                        "https://finance.sina.com.cn/"), "GBK");
                int i = raw.indexOf('{');
                int j = raw.lastIndexOf('}');
                if (i < 0 || j <= i) continue;
                Map<String, Object> obj = Json.map(Json.parse(raw.substring(i, j + 1)));
                if (obj == null) continue;
                String loose = "";
                for (Map.Entry<String, Object> e : obj.entrySet()) {
                    String[] p = String.valueOf(e.getValue()).split(",");
                    if (p.length < 2) continue;
                    String sn = normConcept(p[1]);
                    if (sn.equals(n)) return e.getKey();
                    if (loose.isEmpty() && sn.length() >= 2 && (sn.contains(n) || n.contains(sn))) {
                        loose = e.getKey();
                    }
                }
                if (!loose.isEmpty()) return loose;
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private static String clsSigned(String endpoint, String... kv) {
        TreeMap<String, String> p = new TreeMap<>();
        p.put("app", "CailianpressWeb");
        p.put("os", "web");
        p.put("sv", "8.4.6");
        for (int i = 0; i + 1 < kv.length; i += 2) p.put(kv[i], kv[i + 1]);
        StringBuilder q = new StringBuilder();
        for (Map.Entry<String, String> e : p.entrySet()) {
            if (q.length() > 0) q.append('&');
            q.append(enc(e.getKey())).append('=').append(enc(e.getValue()));
        }
        String sign = md5(sha1(q.toString()));
        return endpoint + "?" + q + "&sign=" + sign;
    }

    private static String sha1(String s) {
        return digest("SHA-1", s);
    }

    private static String md5(String s) {
        return digest("MD5", s);
    }

    private static String digest(String algo, String s) {
        try {
            MessageDigest md = MessageDigest.getInstance(algo);
            byte[] b = md.digest(s.getBytes("UTF-8"));
            StringBuilder out = new StringBuilder();
            for (byte x : b) out.append(String.format(Locale.US, "%02x", x & 0xff));
            return out.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static String clsSymbol(String code) {
        if (code.startsWith("6") || code.startsWith("5")) return "sh" + code;
        if (code.startsWith("8") || code.startsWith("4") || code.startsWith("92")) return "bj" + code;
        return "sz" + code;
    }

    private static String normConcept(String s) {
        return s.replace("概念", "").replace("板块", "").replace("指数", "")
                .replace("题材", "").replace(" ", "").replace("　", "").trim();
    }

    private static String matchCls(Map<String, String> map, String name) {
        if (map == null || name == null) return "";
        String n = normConcept(name);
        String hit = map.get(n);
        if (hit != null) return hit;
        for (Map.Entry<String, String> e : map.entrySet()) {
            if (e.getKey().length() >= 2 && (e.getKey().contains(n) || n.contains(e.getKey()))) {
                return e.getValue();
            }
        }
        return "";
    }

    static void enrichWatch(List<QuoteRow> rows) {
        if (rows == null || rows.isEmpty()) return;
        ExecutorService p = Executors.newFixedThreadPool(Math.min(6, rows.size()));
        List<Future<?>> fs = new ArrayList<>();
        for (final QuoteRow q : rows) {
            fs.add(p.submit(new Callable<Object>() {
                public Object call() {
                    try {
                        MinuteData m = loadMinute(q.code);
                        q.turnover = m.turnover;
                        q.volRatio = m.volRatio;
                        if (Double.isNaN(q.prevClose)) q.prevClose = m.prevClose;
                        if (q.price <= 0) q.price = m.price;
                        if (q.name == null || q.name.isEmpty()) q.name = m.name;
                        q.concepts = hotConcepts(q.code);
                        q.spark.clear();
                        int n = m.points.size();
                        for (int i = 0; i < 32; i++) {
                            int idx = Math.round(i * (n - 1) / 31f);
                            q.spark.add(m.points.get(Math.max(0, Math.min(n - 1, idx))).price);
                        }
                    } catch (Throwable ignored) {
                    }
                    return null;
                }
            }));
        }
        for (Future<?> f : fs) {
            try { f.get(6000, TimeUnit.MILLISECONDS); } catch (Exception e) { f.cancel(true); }
        }
        p.shutdownNow();
    }

    /** 腾讯 smartbox：按名称、拼音首字母或代码搜索 A 股。 */
    static List<StockSuggest> searchStocks(String query) {
        List<StockSuggest> out = new ArrayList<>();
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) return out;
        try {
            String body = Http.get("https://smartbox.gtimg.cn/s3/?q=" + enc(q) + "&t=all",
                    2500, Http.UA_WEB, "https://gu.qq.com/");
            int a = body.indexOf("v_hint=\"");
            if (a < 0) return out;
            a += 8;
            int b = body.indexOf('"', a);
            if (b < 0) return out;
            String hint = decodeUnicode(body.substring(a, b));
            for (String item : hint.split("\\^")) {
                String[] p = item.split("~");
                if (p.length < 5) continue;
                String market = p[0];
                String code = p[1];
                String name = p[2];
                String type = p[4];
                if (!code.matches("\\d{6}")) continue;
                if (!(type.startsWith("GP") || type.contains("A股"))) continue;
                StockSuggest s = new StockSuggest();
                s.code = code;
                s.name = name;
                s.market = market;
                out.add(s);
                if (out.size() >= 8) break;
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static String decodeUnicode(String s) {
        if (s == null) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\\\u([0-9a-fA-F]{4})").matcher(s);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            try {
                m.appendReplacement(b, String.valueOf((char) Integer.parseInt(m.group(1), 16)));
            } catch (Exception e) {
                m.appendReplacement(b, "");
            }
        }
        m.appendTail(b);
        return b.toString().replace("\\/", "/");
    }

    // ---------------------------------------------------------------- 数据源自测

    static List<String> selfTest() {
        List<String> out = new ArrayList<>();
        out.add(testIndex());
        out.add(testSectors());
        out.add(testLive());
        out.add(testEastmoney());
        out.add(testThs());
        out.add(testClsMarket());
        out.add(testCls());
        out.add(testTencent());
        return out;
    }

    private static String testIndex() {
        long t = System.currentTimeMillis();
        try {
            String body = kplPost(KPL_Q, "a=RefreshStockList&c=UserSelectStock&StockIDList="
                    + enc("SH000001,SZ399001,SZ399006"), 3000);
            int n = parseKplIndices(body).size();
            boolean ok = n >= 3;
            mark("测试·开盘啦指数", t, ok, ok ? null : "返回不足");
            return (ok ? "✓ " : "✗ ") + "开盘啦指数  " + (n >= 3 ? "正常" : "异常")
                    + "  " + (System.currentTimeMillis() - t) + "ms";
        } catch (Exception e) {
            mark("测试·开盘啦指数", t, false, e.getMessage());
            return "✗ 开盘啦指数  " + e.getMessage();
        }
    }

    private static String testSectors() {
        long t = System.currentTimeMillis();
        try {
            String base = dateTrade();
            for (int back = 0; back < 6; back++) {
                String body = kplPost(KPL_Q, "a=RealRankingInfo&c=ZhiShuRanking&Date=" + shiftDate(base, -back)
                        + "&Type=1&Order=1&ZSType=7&Index=0&st=5", 2500);
                List<Object> list = Json.list(Json.map(Json.parse(body)).get("list"));
                if (list != null && !list.isEmpty()) {
                    return "✓ 开盘啦板块  正常  " + (System.currentTimeMillis() - t) + "ms";
                }
            }
            return "✗ 开盘啦板块  近6日空数据  " + (System.currentTimeMillis() - t) + "ms";
        } catch (Exception e) {
            return "✗ 开盘啦板块  " + e.getMessage();
        }
    }

    private static String testLive() {
        long t = System.currentTimeMillis();
        try {
            String body = kplPost(KPL_Q, "a=ZhiBoContent&c=ConceptionPoint", 3000);
            List<Object> list = Json.list(Json.map(Json.parse(body)).get("List"));
            boolean ok = list != null && !list.isEmpty();
            return (ok ? "✓ " : "✗ ") + "开盘啦直播  " + (ok ? "正常" : "空数据")
                    + "  " + (System.currentTimeMillis() - t) + "ms";
        } catch (Exception e) {
            return "✗ 开盘啦直播  " + e.getMessage();
        }
    }

    private static String testEastmoney() {
        long t = System.currentTimeMillis();
        try {
            String body = Http.get("https://push2ex.eastmoney.com/getTopicZTPool"
                            + "?ut=7eea3edcaed734bea9cbfc24409ed989&dpt=wz.ztzt&Pageindex=0&pagesize=1"
                            + "&sort=fbt%3Aasc&date=" + dateCompact(),
                    3500, Http.UA_WEB, "https://quote.eastmoney.com/");
            Object root = Json.parse(body);
            Map<String, Object> data = Json.map(Json.map(root).get("data"));
            boolean ok = data != null;
            return (ok ? "✓ " : "✗ ") + "东方财富涨停池  " + (ok ? "正常" : "空数据")
                    + "  " + (System.currentTimeMillis() - t) + "ms";
        } catch (Exception e) {
            return "✗ 东方财富涨停池  " + e.getMessage();
        }
    }

    private static String testClsMarket() {
        long t = System.currentTimeMillis();
        try {
            Block<int[]> b = loadBreadth();
            boolean ok = b.ok && b.data != null && b.data.length >= 5;
            return (ok ? "✓ " : "✗ ") + "财联社市场概况  " + (ok ? "正常" : "空数据")
                    + "  " + (System.currentTimeMillis() - t) + "ms";
        } catch (Exception e) {
            return "✗ 财联社市场概况  " + e.getMessage();
        }
    }

    private static String testTencent() {
        long t = System.currentTimeMillis();
        try {
            String body = Http.get("https://qt.gtimg.cn/q=sh000001", 3000, Http.UA_WEB,
                    "https://gu.qq.com/");
            boolean ok = body != null && body.contains("~");
            return (ok ? "✓ " : "✗ ") + "腾讯行情  " + (ok ? "正常" : "空数据")
                    + "  " + (System.currentTimeMillis() - t) + "ms";
        } catch (Exception e) {
            return "✗ 腾讯行情  " + e.getMessage();
        }
    }

    private static String testThs() {
        long t = System.currentTimeMillis();
        try {
            QuoteRow q = thsQuote("1A0001");
            boolean ok = q != null && q.price > 0;
            return (ok ? "✓ " : "✗ ") + "同花顺行情  " + (ok ? "正常" : "空数据")
                    + "  " + (System.currentTimeMillis() - t) + "ms";
        } catch (Exception e) {
            return "✗ 同花顺行情  " + e.getMessage();
        }
    }

    private static String testCls() {
        long t = System.currentTimeMillis();
        try {
            List<LiveRow> rows = clsFocusLive();
            boolean ok = !rows.isEmpty();
            return (ok ? "✓ " : "✗ ") + "财联社焦点看盘  " + (ok ? "正常" : "空数据")
                    + "  " + (System.currentTimeMillis() - t) + "ms";
        } catch (Exception e) {
            return "✗ 财联社电报  " + e.getMessage();
        }
    }

    // ---------------------------------------------------------------- 基础工具

    private static String kplPost(String url, String extra, int timeout) throws Exception {
        return Http.postOnce(url, BASE + "&" + extra, timeout, Http.UA_ANDROID, KPL_REF);
    }

    private static String kplGet(String url, String extra, int timeout) throws Exception {
        return Http.getOnceRaw(url + "?" + BASE + "&" + extra, timeout, Http.UA_ANDROID, KPL_REF);
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            return s;
        }
    }

    static String dateToday() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(new Date());
    }

    /** 周末自动回退到最近的周五，避免龙虎榜 / 历史接口空数据。 */
    static String dateTrade() {
        Calendar c = Calendar.getInstance();
        int day = c.get(Calendar.DAY_OF_WEEK);
        if (day == Calendar.SATURDAY) c.add(Calendar.DAY_OF_MONTH, -1);
        else if (day == Calendar.SUNDAY) c.add(Calendar.DAY_OF_MONTH, -2);
        return new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(c.getTime());
    }

    /** 将 yyyy-MM-dd 日期前后平移 days 天,用于回退到最近交易日。 */
    static String shiftDate(String date, int days) {
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA);
            Calendar c = Calendar.getInstance();
            c.setTime(f.parse(date));
            c.add(Calendar.DAY_OF_MONTH, days);
            return f.format(c.getTime());
        } catch (Exception e) {
            return date;
        }
    }

    static String hm(long sec) {
        return new SimpleDateFormat("HH:mm", Locale.CHINA).format(new Date(sec * 1000L));
    }

    static String clean(String s) {
        if (s == null) return "";
        return s.replace("\r", " ").replace("\n", " ")
                .replace("（该内容由AI大模型根据行情自动生成）", "")
                .replace("(该内容由AI大模型根据行情自动生成)", "")
                .replaceAll("\\s+", " ").trim();
    }

    private static String balanced(String s, int start) {
        int depth = 0;
        boolean in = false, esc = false;
        for (int i = start; i < s.length(); i++) {
            char c = s.charAt(i);
            if (in) {
                if (esc) esc = false;
                else if (c == '\\') esc = true;
                else if (c == '"') in = false;
            } else {
                if (c == '"') in = true;
                else if (c == '{') depth++;
                else if (c == '}') {
                    depth--;
                    if (depth == 0) return s.substring(start, i + 1);
                }
            }
        }
        return null;
    }

    private static Map<String, Object> jsonp(String raw) {
        int i = raw.indexOf('(');
        int j = raw.lastIndexOf(')');
        if (i < 0 || j <= i) return null;
        return Json.map(Json.parse(raw.substring(i + 1, j)));
    }

    static double parseD(String s) {
        try {
            return Double.parseDouble(s.trim());
        } catch (Exception e) {
            return 0;
        }
    }

    static double parseYi(String s) {
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("([0-9]+(?:\\.[0-9]+)?)亿").matcher(s);
            if (m.find()) return Double.parseDouble(m.group(1));
        } catch (Throwable ignored) {
        }
        return Double.NaN;
    }

    static String fmtInt(double v) {
        if (Double.isNaN(v)) return "—";
        if (Math.abs(v) >= 10000) return String.format(Locale.CHINA, "%.1f万", v / 10000);
        return String.format(Locale.CHINA, "%.0f", v);
    }

    static String trimNum(double v) {
        if (Double.isNaN(v)) return "—";
        if (Math.abs(v) >= 1e8) return String.format(Locale.CHINA, "%.2f亿", v / 1e8);
        if (Math.abs(v) >= 1e4) return String.format(Locale.CHINA, "%.1f万", v / 1e4);
        if (Math.abs(v - Math.rint(v)) < 0.001) return String.format(Locale.CHINA, "%.0f", v);
        return String.format(Locale.CHINA, "%.2f", v);
    }

    static String amount(double yi) {
        if (Double.isNaN(yi) || yi <= 0) return "—";
        if (yi >= 10000) return String.format(Locale.CHINA, "%.2f万亿", yi / 10000);
        return String.format(Locale.CHINA, "%.0f亿", yi);
    }

    static final class Block<T> {
        boolean ok = false;
        T data;
        String src = "";
        String err = "";
        int up = 0;
        int down = 0;
        int zt = 0;
        int dt = 0;
        String date = "";
    }

    static final class StatData {
        double amount = Double.NaN;
        double predicted = Double.NaN;
        int zt = 0;
        int dt = 0;
        int up = 0;
        int down = 0;
        int strong = 0;
    }

    // ---------------------------------------------------------------- 自选存储

    static final class Store {
        private Store() { }

        static SharedPreferences sp(Context c) {
            return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        }

        static List<String> watch(Context c) {
            String s = sp(c).getString("watch", "");
            List<String> out = new ArrayList<>();
            for (String x : s.split(",")) {
                String v = x.trim();
                if (v.matches("\\d{6}") && !out.contains(v)) out.add(v);
            }
            return out;
        }

        static void setWatch(Context c, List<String> list) {
            StringBuilder b = new StringBuilder();
            for (String s : list) {
                if (b.length() > 0) b.append(',');
                b.append(s);
            }
            sp(c).edit().putString("watch", b.toString()).apply();
        }

        static boolean addWatch(Context c, String code) {
            if (!code.matches("\\d{6}")) return false;
            List<String> list = watch(c);
            if (list.contains(code) || list.size() >= 30) return false;
            list.add(code);
            setWatch(c, list);
            return true;
        }

        static void removeWatch(Context c, String code) {
            List<String> list = watch(c);
            list.remove(code);
            setWatch(c, list);
        }

        static int refreshSec(Context c) {
            return sp(c).getInt("refresh_sec", 20);
        }

        static void setRefreshSec(Context c, int sec) {
            sp(c).edit().putInt("refresh_sec", sec).apply();
        }

        static boolean notifyOn(Context c) {
            return sp(c).getBoolean("notify_on", false);
        }

        static void setNotify(Context c, boolean on) {
            sp(c).edit().putBoolean("notify_on", on).apply();
        }

        static long lastNotify(Context c, String key) {
            return sp(c).getLong("n_" + key, 0);
        }

        static void setLastNotify(Context c, String key, long v) {
            sp(c).edit().putLong("n_" + key, v).apply();
        }

        /** 后台盯盘：上次轮询记录的主力净流入基线，用于判断资金快速流入/流出。 */
        static double lastFund(Context c, String code) {
            // SharedPreferences 无 double，用位模式存 long；0L 表示尚无基线。
            long bits = sp(c).getLong("fund_" + code, 0L);
            return bits == 0L ? Double.NaN : Double.longBitsToDouble(bits);
        }

        static void setLastFund(Context c, String code, double v) {
            sp(c).edit().putLong("fund_" + code, Double.doubleToRawLongBits(v)).apply();
        }
    }

    // ---------------------------------------------------------------- 离线缓存

    static final class Cache {
        private static final String KEY = "cache_v1";

        static void save(Context c, Snapshot s) {
            try {
                JSONObject o = new JSONObject();
                o.put("ts", s.ts);
                o.put("amount", num(s.amountYi));
                o.put("pred", num(s.predictedYi));
                o.put("zt", s.zt);
                o.put("dt", s.dt);
                o.put("up", s.up);
                o.put("down", s.down);
                o.put("heat", s.heat);
                o.put("lhbDate", s.lhbDate);
                o.put("strong", s.strong);
                o.put("indexSrc", s.indexSrc);
                o.put("statSrc", s.statSrc);
                o.put("sectorSrc", s.sectorSrc);
                o.put("liveSrc", s.liveSrc);
                o.put("limitSrc", s.limitSrc);
                o.put("lhbSrc", s.lhbSrc);
                JSONArray ia = new JSONArray();
                for (IndexRow r : s.indices) {
                    JSONObject x = new JSONObject();
                    x.put("n", r.name); x.put("c", r.code); x.put("p", num(r.price));
                    x.put("pct", r.pct); x.put("a", num(r.amount));
                    ia.put(x);
                }
                o.put("idx", ia);
                JSONArray sa = new JSONArray();
                for (SectorRow r : s.sectors) {
                    JSONObject x = new JSONObject();
                    x.put("n", r.name); x.put("c", r.code); x.put("s", r.strength);
                    x.put("pct", r.pct); x.put("lu", r.limitUp); x.put("sl", r.strengthLabel);
                    x.put("mn", num(r.mainNet));
                    sa.put(x);
                }
                o.put("sec", sa);
                JSONArray la = new JSONArray();
                for (LiveRow r : s.live) {
                    JSONObject x = new JSONObject();
                    x.put("t", r.time); x.put("ti", r.title); x.put("d", r.detail);
                    x.put("tx", r.text); x.put("g", r.tag); x.put("im", r.important);
                    JSONArray st = new JSONArray();
                    for (StockRef q : r.stocks) {
                        JSONObject y = new JSONObject();
                        y.put("c", q.code); y.put("n", q.name); y.put("p", num(q.price)); y.put("pct", q.pct);
                        st.put(y);
                    }
                    x.put("st", st);
                    la.put(x);
                }
                o.put("live", la);
                JSONArray ta = new JSONArray();
                for (LimitRow r : s.limits) {
                    JSONObject x = new JSONObject();
                    x.put("c", r.code); x.put("n", r.name); x.put("r", r.reason); x.put("b", r.board);
                    x.put("p", num(r.price)); x.put("pct", r.pct); x.put("s", num(r.sealAmount));
                    x.put("t", r.time);
                    ta.put(x);
                }
                o.put("lim", ta);
                JSONArray ha = new JSONArray();
                for (LhbRow r : s.lhb) {
                    JSONObject x = new JSONObject();
                    x.put("c", r.code); x.put("n", r.name); x.put("pct", r.pct);
                    x.put("nb", num(r.netBuy)); x.put("t", num(r.turnover)); x.put("rt", num(r.ratio));
                    x.put("j", r.joinNum); x.put("s", r.streak); x.put("d3", r.threeDay);
                    ha.put(x);
                }
                o.put("lhb", ha);
                Store.sp(c).edit().putString(KEY, o.toString()).apply();
            } catch (Throwable ignored) {
            }
        }

        static Snapshot load(Context c) {
            String raw = Store.sp(c).getString(KEY, "");
            if (raw.isEmpty()) return null;
            try {
                JSONObject o = new JSONObject(raw);
                Snapshot s = new Snapshot();
                s.ts = o.optLong("ts");
                s.amountYi = d(o, "amount");
                s.predictedYi = d(o, "pred");
                s.zt = o.optInt("zt");
                s.dt = o.optInt("dt");
                s.up = o.optInt("up");
                s.down = o.optInt("down");
                s.heat = o.optInt("heat");
                s.lhbDate = o.optString("lhbDate");
                s.strong = o.optInt("strong");
                s.indexSrc = o.optString("indexSrc");
                s.statSrc = o.optString("statSrc");
                s.sectorSrc = o.optString("sectorSrc");
                s.liveSrc = o.optString("liveSrc");
                s.limitSrc = o.optString("limitSrc");
                s.lhbSrc = o.optString("lhbSrc");
                JSONArray ia = o.optJSONArray("idx");
                if (ia != null) for (int i = 0; i < ia.length(); i++) {
                    JSONObject x = ia.getJSONObject(i);
                    IndexRow r = new IndexRow();
                    r.name = x.optString("n"); r.code = x.optString("c");
                    r.price = d(x, "p"); r.pct = d(x, "pct"); r.amount = d(x, "a");
                    s.indices.add(r);
                }
                JSONArray sa = o.optJSONArray("sec");
                if (sa != null) for (int i = 0; i < sa.length(); i++) {
                    JSONObject x = sa.getJSONObject(i);
                    SectorRow r = new SectorRow();
                    r.name = x.optString("n"); r.code = x.optString("c");
                    r.strength = d(x, "s"); r.pct = d(x, "pct"); r.limitUp = x.optInt("lu");
                    r.mainNet = d(x, "mn"); r.strengthLabel = x.optString("sl");
                    s.sectors.add(r);
                }
                JSONArray la = o.optJSONArray("live");
                if (la != null) for (int i = 0; i < la.length(); i++) {
                    JSONObject x = la.getJSONObject(i);
                    LiveRow r = new LiveRow();
                    r.time = x.optLong("t"); r.title = x.optString("ti"); r.detail = x.optString("d");
                    r.text = x.optString("tx"); r.tag = x.optString("g"); r.important = x.optBoolean("im");
                    JSONArray st = x.optJSONArray("st");
                    if (st != null) for (int j = 0; j < st.length(); j++) {
                        JSONObject y = st.getJSONObject(j);
                        StockRef q = new StockRef();
                        q.code = y.optString("c"); q.name = y.optString("n");
                        q.price = d(y, "p"); q.pct = d(y, "pct");
                        r.stocks.add(q);
                    }
                    s.live.add(r);
                }
                JSONArray ta = o.optJSONArray("lim");
                if (ta != null) for (int i = 0; i < ta.length(); i++) {
                    JSONObject x = ta.getJSONObject(i);
                    LimitRow r = new LimitRow();
                    r.code = x.optString("c"); r.name = x.optString("n");
                    r.reason = x.optString("r"); r.board = x.optString("b");
                    r.price = d(x, "p"); r.pct = d(x, "pct"); r.sealAmount = d(x, "s");
                    r.time = x.optLong("t");
                    s.limits.add(r);
                }
                JSONArray ha = o.optJSONArray("lhb");
                if (ha != null) for (int i = 0; i < ha.length(); i++) {
                    JSONObject x = ha.getJSONObject(i);
                    LhbRow r = new LhbRow();
                    r.code = x.optString("c"); r.name = x.optString("n");
                    r.pct = d(x, "pct"); r.netBuy = d(x, "nb"); r.turnover = d(x, "t");
                    r.ratio = d(x, "rt"); r.joinNum = x.optInt("j"); r.streak = x.optInt("s");
                    r.threeDay = x.optBoolean("d3");
                    s.lhb.add(r);
                }
                return s;
            } catch (Throwable e) {
                return null;
            }
        }

        private static double d(JSONObject o, String k) {
            double v = o.optDouble(k, 0);
            return Double.isFinite(v) ? v : 0;
        }

        private static double num(double v) {
            return (Double.isNaN(v) || Double.isInfinite(v)) ? 0 : v;
        }
    }
}
