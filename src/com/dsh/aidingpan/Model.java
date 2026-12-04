package com.dsh.aidingpan;

import java.util.ArrayList;
import java.util.List;

final class IndexRow {
    String name = "";
    String code = "";
    double price = Double.NaN;
    double pct = 0;
    double amount = 0;
}

final class SectorRow {
    String name = "";
    String code = "";
    double strength = 0;
    double pct = 0;
    double mainNet = Double.NaN;
    int cont = 0;
    int limitUp = 0;
    String strengthLabel = "";
}

final class StockRef {
    String code = "";
    String name = "";
    double pct = 0;
    double price = Double.NaN;
}

final class LiveRow {
    long time = 0;
    String title = "";
    String detail = "";
    String text = "";
    String tag = "";
    boolean important = false;
    List<StockRef> stocks = new ArrayList<>();
}

final class LimitRow {
    String code = "";
    String name = "";
    String reason = "";
    String sector = "";
    String board = "";
    String limitType = "";   // 封板形态:一字板/T字板/大长腿/换手板 等(按封板时间与换手率推断)
    String boards = "";      // 连板描述:首板 / 4天3板
    double price = Double.NaN;
    double pct = 0;
    double sealAmount = 0;
    double turnover = 0;
    long time = 0;
}

final class LhbRow {
    String code = "";
    String name = "";
    double pct = 0;
    double netBuy = 0;
    double turnover = 0;
    double ratio = 0;
    int joinNum = 0;
    int streak = 0;
    boolean threeDay = false;
    final List<String> tags = new ArrayList<>();
    final List<String> concepts = new ArrayList<>();
}

final class SeatRow {
    String name = "";
    double buy = 0;
    double sell = 0;
    boolean buySide = true;
    final List<String> tags = new ArrayList<>();
}

final class CommentItem {
    String time = "";
    String text = "";
    String source = "";
}

final class CommentBundle {
    String source = "";
    final List<CommentItem> items = new ArrayList<>();
}

final class LhbDetail {
    String name = "";
    String code = "";
    String date = "";
    double price = Double.NaN;
    double pct = 0;
    double turnoverRatio = 0;
    double circulation = 0;
    double netBuy = 0;
    double buyTotal = 0;
    double sellTotal = 0;
    int times = 0;
    final List<SeatRow> buySeats = new ArrayList<>();
    final List<SeatRow> sellSeats = new ArrayList<>();
}

final class QuoteRow {
    String code = "";
    String name = "";
    double price = Double.NaN;
    double pct = 0;
    double prevClose = Double.NaN;
    double open = Double.NaN;
    double high = Double.NaN;
    double low = Double.NaN;
    double amount = 0;
    double turnover = Double.NaN;
    double volRatio = Double.NaN;
    double mainInflow = Double.NaN;
    double marketCap = 0;
    final List<Double> spark = new ArrayList<>();
    String src = "";
    String concepts = "";
}

final class StockSuggest {
    String code = "";
    String name = "";
    String market = "";
}

final class Snapshot {
    final List<IndexRow> indices = new ArrayList<>();
    final List<SectorRow> sectors = new ArrayList<>();
    final List<LiveRow> live = new ArrayList<>();
    final List<LimitRow> limits = new ArrayList<>();
    final List<LhbRow> lhb = new ArrayList<>();

    double amountYi = Double.NaN;
    double predictedYi = Double.NaN;
    int zt = 0;
    int dt = 0;
    int up = 0;
    int down = 0;
    int heat = 0;
    int strong = 0;

    String indexSrc = "";
    String statSrc = "";
    String sectorSrc = "";
    String liveSrc = "";
    String limitSrc = "";
    String lhbSrc = "";
    String lhbDate = "";
    String note = "";
    boolean stale = false;
    long ts = 0;

    int liveCount() {
        return live.size();
    }

    String mainSource() {
        if (isKpl(indexSrc) && isKpl(sectorSrc) && isKpl(liveSrc)) return "开盘啦";
        java.util.LinkedHashSet<String> set = new java.util.LinkedHashSet<>();
        if (!indexSrc.isEmpty()) set.add(indexSrc);
        if (!statSrc.isEmpty()) set.add(statSrc);
        if (!sectorSrc.isEmpty()) set.add(sectorSrc);
        if (!liveSrc.isEmpty()) set.add(liveSrc);
        if (set.isEmpty()) return "缓存";
        return join(set, " / ");
    }

    int heat() {
        if (heat > 0) return Math.min(100, heat);
        int total = up + down;
        return total > 0 ? (int) (up * 100L / total) : 0;
    }

    String mood() {
        if (zt >= 80 || strong >= 75) return "亢奋";
        if (zt >= 45 || strong >= 55) return "活跃";
        if (zt >= 15 || strong >= 30) return "平淡";
        return "低迷";
    }

    int moodScore() {
        if (strong > 0) return Math.max(0, Math.min(100, strong));
        return Math.max(0, Math.min(100, zt * 2 + up / 120));
    }

    String strongestSectors(int n) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Math.min(n, sectors.size()); i++) {
            if (i > 0) b.append(" · ");
            b.append(sectors.get(i).name);
        }
        return b.toString();
    }

    private static boolean isKpl(String s) {
        return "开盘啦".equals(s);
    }

    private static String join(java.util.Collection<String> c, String sep) {
        StringBuilder b = new StringBuilder();
        for (String s : c) {
            if (b.length() > 0) b.append(sep);
            b.append(s);
        }
        return b.toString();
    }
}

final class MinutePoint {
    String time = "";
    double price = Double.NaN;
    double avg = Double.NaN;
    double volume = 0;
    double amount = 0;
    double deltaAmount = 0;
    double flow = 0;
    double dayPct = 0;
}

final class ShortEvent {
    String time = "";
    String kind = "";
    String desc = "";
    boolean buy = false;
    double amount = 0;
    double dayPct = 0;
}

final class MinuteData {
    String code = "";
    String name = "";
    String date = "";
    String src = "腾讯财经";
    double prevClose = Double.NaN;
    double open = Double.NaN;
    double high = Double.NaN;
    double low = Double.NaN;
    double price = Double.NaN;
    double pct = 0;
    double avg = Double.NaN;
    double amount = 0;
    double moneyFlow = 0;
    double inflow = 0;
    double outflow = 0;
    double mainInflow = 0;
    double turnover = Double.NaN;
    double volRatio = Double.NaN;
    final List<MinutePoint> points = new ArrayList<>();
    final List<ShortEvent> events = new ArrayList<>();
}

final class Candle {
    String date = "";
    double open = Double.NaN;
    double close = Double.NaN;
    double high = Double.NaN;
    double low = Double.NaN;
    double volume = 0;
}

final class KlineBundle {
    String src = "腾讯财经";
    final List<Candle> day = new ArrayList<>();
    final List<Candle> week = new ArrayList<>();
    final List<Candle> month = new ArrayList<>();
    final List<Candle> m60 = new ArrayList<>();
    final List<Candle> m15 = new ArrayList<>();

    List<Candle> get(int type) {
        if (type == 1) return week;
        if (type == 2) return month;
        if (type == 3) return m60;
        if (type == 4) return m15;
        return day;
    }
}

final class RankRow {
    String code = "";
    String name = "";
    String source = "";
    double price = Double.NaN;
    double pct = 0;
    double value = 0;
}

final class RankingData {
    final List<RankRow> people = new ArrayList<>();
    final List<RankRow> fund = new ArrayList<>();
    final List<RankRow> speed = new ArrayList<>();
    final List<RankRow> main = new ArrayList<>();
}

final class ConceptRow {
    String name = "";
    String code = "";
    String clsCode = "";
    String source = "";
    double pct = 0;
}

final class ConceptBundle {
    final List<ConceptRow> kpl = new ArrayList<>();
    final List<ConceptRow> ths = new ArrayList<>();
}

final class ConceptStock {
    String code = "";
    String name = "";
    String desc = "";
    String concepts = "";
    String limitType = "";   // 封板形态:一字板/T字板/大长腿/换手板 等(按封板时间与换手率推断)
    String boards = "";      // 连板描述:首板 / 4天3板
    double price = Double.NaN;
    double pct = 0;
    double marketCap = 0;
    double mainInflow = Double.NaN;
    double heat = Double.NaN;
    double volRatio = Double.NaN;
    double amount = 0;
    int leadNum = 0;         // 财联社领涨次数
    int weight = 0;          // 财联社权重
    double sealAmount = 0;   // 封单额
    long sealTime = 0;       // 首次封板时间戳(秒)
    boolean core = false;
}

