package com.example.cryptoalarm;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.media.*;
import android.os.*;
import java.io.*;
import java.net.*;
import java.text.DateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;
import org.json.JSONObject;

public class PriceService extends Service {
    static final String RULE = "([A-Z0-9]+)\\s*([<>])\\s*([0-9]+(\\.[0-9]+)?)";
    private final Handler main = new Handler(Looper.getMainLooper());
    private ScheduledExecutorService worker;
    private PowerManager.WakeLock lock;
    private MediaPlayer player;

    @Override
    public void onCreate() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("status", "Status",
                NotificationManager.IMPORTANCE_LOW));
        nm.createNotificationChannel(new NotificationChannel("alarm", "Price alarms",
                NotificationManager.IMPORTANCE_HIGH));
        lock = getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cryptoalarm:poll");
        lock.acquire();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Notification n = note("status", "Monitoring prices");
        if (Build.VERSION.SDK_INT >= 34)
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1, n);

        String action = intent == null ? null : intent.getAction();
        if ("TEST".equals(action)) ring();
        else if ("SILENCE".equals(action)) silence();

        if (worker == null) {
            worker = Executors.newSingleThreadScheduledExecutor();
            worker.scheduleWithFixedDelay(this::check, 0, 5, TimeUnit.SECONDS);
        }
        return START_STICKY;
    }

    private void check() {
        SharedPreferences prefs = getSharedPreferences("app", MODE_PRIVATE);
        String saved = prefs.getString("alerts", "");
        StringBuilder keep = new StringBuilder();
        StringBuilder status = new StringBuilder();
        List<String> hits = new ArrayList<>();
        for (String line : saved.split("\n")) {
            Matcher m = Pattern.compile(RULE).matcher(line.trim());
            if (!m.matches()) continue;
            try {
                double price = fetch(m.group(1));
                double target = Double.parseDouble(m.group(3));
                boolean hit = m.group(2).equals(">") ? price >= target : price <= target;
                status.append(m.group(1)).append(' ').append(price).append("  ");
                if (hit) {
                    hits.add(line.trim() + " (now " + price + ")");
                    continue;
                }
            } catch (Exception e) {
                status.append(m.group(1)).append(" NO DATA  ");
            }
            keep.append(line.trim()).append('\n');
        }
        // Skip saving if the user changed the list during this check
        if (!saved.equals(prefs.getString("alerts", ""))) return;
        if (!hits.isEmpty()) prefs.edit().putString("alerts", keep.toString().trim()).apply();

        NotificationManager nm = getSystemService(NotificationManager.class);
        String time = DateFormat.getTimeInstance().format(new Date());
        nm.notify(1, note("status", status.length() == 0 ? "No active alerts" : time + "  " + status));
        if (!hits.isEmpty()) {
            nm.notify(2, note("alarm", String.join(", ", hits)));
            main.post(this::ring);
        }
    }

    private double fetch(String symbol) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(
                "https://api.binance.com/api/v3/ticker/price?symbol=" + symbol).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream()))) {
            return new JSONObject(r.readLine()).getDouble("price");
        } finally {
            c.disconnect();
        }
    }

    private Notification note(String channel, String text) {
        PendingIntent stop = PendingIntent.getForegroundService(this, 0,
                new Intent(this, PriceService.class).setAction("SILENCE"),
                PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(this, channel)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("Crypto Alarm")
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text));
        if (channel.equals("alarm"))
            b.addAction(new Notification.Action.Builder(null, "Stop alarm", stop).build());
        return b.build();
    }

    // The alarm audio stream plays even when the ringer is silent
    private void ring() {
        if (player != null) return;
        try {
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM).build());
            player.setDataSource(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM));
            player.setLooping(true);
            player.prepare();
            player.start();
        } catch (IOException e) {
            player = null;
        }
    }

    private void silence() {
        if (player != null) {
            player.release();
            player = null;
        }
    }

    @Override
    public void onDestroy() {
        if (worker != null) worker.shutdownNow();
        silence();
        lock.release();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
