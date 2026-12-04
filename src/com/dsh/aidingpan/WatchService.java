package com.dsh.aidingpan;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class WatchService extends Service {

    private static final String CHANNEL = "ai_dingpan_watch";
    private static final int FOREGROUND_ID = 1001;
    private static final int ALERT_BASE = 2001;

    // 后台盯盘策略（三者为「或」关系，任一满足即通知）
    private static final double PCT_MOVE = 2.0;        // 涨跌速达到 2%
    private static final double PCT_LIMIT = 9.8;      // 触及涨停 / 跌停
    private static final double FUND_DELTA = 5_000_000; // 资金快速流入/流出阈值（相邻两次轮询净额变化，元）
    private static final long DEDUP_WINDOW = 4 * 3600_000L; // 同类提醒去重窗口：4 小时

    private final Handler h = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private volatile boolean busy;

    private final Runnable poll = new Runnable() {
        public void run() {
            tick();
            h.postDelayed(this, 90_000L);
        }
    };

    static void start(Context c) {
        try {
            Intent i = new Intent(c, WatchService.class);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (Throwable ignored) {
        }
    }

    static void stop(Context c) {
        try {
            c.stopService(new Intent(c, WatchService.class));
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
        try {
            startForeground(FOREGROUND_ID, serviceNotification("正在读取自选股…"));
        } catch (Throwable e) {
            stopSelf();
            return;
        }
        h.post(poll);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!Repo.Store.notifyOn(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        h.removeCallbacks(poll);
        h.post(poll);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        h.removeCallbacks(poll);
        io.shutdownNow();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void tick() {
        if (busy) return;
        busy = true;
        io.execute(new Runnable() {
            public void run() {
                final List<QuoteRow> rows = Repo.loadWatch(WatchService.this);
                // 资金流策略需要主力净额：批量补充（腾讯分时），失败时该字段保持 NaN，不影响涨跌判断。
                Repo.enrichWatch(rows);
                final int[] alerts = {0};
                final StringBuilder brief = new StringBuilder();
                final long now = System.currentTimeMillis();
                for (QuoteRow q : rows) {
                    if (q.price <= 0) continue;
                    if (brief.length() == 0) {
                        brief.append(q.name).append(" ").append(Ui.pct(q.pct));
                    }
                    double a = Math.abs(q.pct);

                    // 条件 1 & 2：涨跌速达 2% / 触及涨跌停（涨跌停优先，二者互斥）
                    if (a >= PCT_LIMIT) {
                        if (fireOnce(q, "limit", now)) alerts[0]++;
                    } else if (a >= PCT_MOVE) {
                        if (fireOnce(q, "move", now)) alerts[0]++;
                    }

                    // 条件 3：资金快速流入 / 流出（与涨跌为「或」关系，独立判断）
                    if (!Double.isNaN(q.mainInflow)) {
                        double prev = Repo.Store.lastFund(WatchService.this, q.code);
                        Repo.Store.setLastFund(WatchService.this, q.code, q.mainInflow);
                        if (!Double.isNaN(prev)) {
                            double delta = q.mainInflow - prev;
                            if (Math.abs(delta) >= FUND_DELTA) {
                                String ftype = delta > 0 ? "fin" : "fout";
                                if (fireOnce(q, ftype, now)) alerts[0]++;
                            }
                        }
                    }
                }
                final String text = rows.isEmpty()
                        ? "暂无自选股，去自选页添加后开始盯盘"
                        : (brief.length() == 0 ? "自选 " + rows.size() + " 只 · 等待盘中报价"
                        : "自选 " + rows.size() + " 只 · " + brief + (alerts[0] > 0 ? " · 新提醒" + alerts[0] : ""));
                h.post(new Runnable() {
                    public void run() {
                        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                        try {
                            nm.notify(FOREGROUND_ID, serviceNotification(text));
                        } catch (Throwable ignored) {
                        }
                        busy = false;
                    }
                });
            }
        });
    }

    /** 同类提醒在窗口内只通知一次，返回是否实际发出。 */
    private boolean fireOnce(QuoteRow q, String type, long now) {
        String key = q.code + "_" + type;
        long last = Repo.Store.lastNotify(this, key);
        if (now - last > DEDUP_WINDOW) {
            Repo.Store.setLastNotify(this, key, now);
            alert(q, type);
            return true;
        }
        return false;
    }

    private void alert(QuoteRow q, String type) {
        String title;
        if ("limit".equals(type)) title = q.name + (q.pct >= 0 ? " 触及涨停" : " 触及跌停");
        else if ("fin".equals(type)) title = q.name + " 资金快速流入";
        else if ("fout".equals(type)) title = q.name + " 资金快速流出";
        else title = q.name + " 涨跌速 " + Ui.pct(q.pct);
        String text = "现价 " + Ui.price(q.price) + " · " + Ui.pct(q.pct) + " · 成交 " + Ui.money(q.amount)
                + (!Double.isNaN(q.mainInflow)
                    ? " · 主力" + (q.mainInflow >= 0 ? "+" : "") + Ui.money(q.mainInflow) : "")
                + (q.src == null ? "" : " · " + q.src);
        Intent i = new Intent(this, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, q.code.hashCode(), i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = builder(CHANNEL);
        b.setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                .setSmallIcon(R.drawable.ic_stat).setColor(Ui.GOLD).setAutoCancel(true)
                .setContentIntent(pi);
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        try {
            nm.notify(ALERT_BASE + Math.abs(q.code.hashCode() % 500), b.build());
        } catch (Throwable ignored) {
        }
    }

    private Notification serviceNotification(String text) {
        Intent i = new Intent(this, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 1, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = builder(CHANNEL);
        b.setContentTitle("Ai盯盘 · 后台盯盘")
                .setContentText(text)
                .setSmallIcon(R.drawable.ic_stat)
                .setColor(Ui.GOLD)
                .setOngoing(true)
                .setContentIntent(pi);
        return b.build();
    }

    private Notification.Builder builder(String channel) {
        if (Build.VERSION.SDK_INT >= 26) return new Notification.Builder(this, channel);
        return new Notification.Builder(this);
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel(CHANNEL) != null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, getString(R.string.watch_channel),
                NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription(getString(R.string.watch_channel_desc));
        ch.enableVibration(true);
        nm.createNotificationChannel(ch);
    }
}
