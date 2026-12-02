package com.sunmoon.tap;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.os.Build;
import android.os.IBinder;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import org.json.JSONObject;

/** Keeps a connection open and alerts this phone when the partner taps. */
public class TapService extends Service {
    private volatile Thread listener;
    private volatile HttpURLConnection connection;

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(
                new NotificationChannel("listening", "Connection", NotificationManager.IMPORTANCE_MIN));
        Notification ongoing = new Notification.Builder(this, "listening")
                .setSmallIcon(R.drawable.logo)
                .setContentTitle("Sun & Moon is listening")
                .setContentIntent(openApp(this))
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, ongoing, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, ongoing);
        }
        if (listener == null) {
            listener = new Thread(this::listen);
            listener.start();
        }
        return START_STICKY;
    }

    private void listen() {
        SharedPreferences prefs = getSharedPreferences("sunmoon", MODE_PRIVATE);
        Thread self = Thread.currentThread();
        while (listener == self) {
            String code = prefs.getString("code", null);
            if (code == null) return;
            try {
                // "since" also delivers taps that arrived while this phone was offline
                URL url = new URL("https://ntfy.sh/sunmoon-" + code + "-" + prefs.getString("role", "sun")
                        + "/json?since=" + prefs.getString("since", "10m"));
                connection = (HttpURLConnection) url.openConnection();
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(100000);
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while (listener == self && (line = reader.readLine()) != null) {
                        JSONObject data = new JSONObject(line);
                        if (!"message".equals(data.optString("event"))) continue;
                        prefs.edit().putString("since", data.getString("id")).apply();
                        String text = data.optString("message");
                        remember(this, text);
                        alert(this, text);
                    }
                }
            } catch (Exception e) {
                // Network dropped: try again below
            }
            try {
                Thread.sleep(5000);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    /** Notification with its own vibration pattern and sound. */
    static void alert(Context context, String message) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.deleteNotificationChannel("taps");
        NotificationChannel channel = new NotificationChannel("taps2", "Partner taps", NotificationManager.IMPORTANCE_HIGH);
        channel.enableVibration(true);
        channel.setVibrationPattern(new long[] { 0, 500, 150, 500, 150, 800 });
        channel.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build());
        manager.createNotificationChannel(channel);
        manager.notify((int) (System.currentTimeMillis() % 100000) + 10, new Notification.Builder(context, "taps2")
                .setSmallIcon(R.drawable.logo)
                .setContentTitle("Sun & Moon")
                .setContentText(message)
                .setContentIntent(openApp(context))
                .setAutoCancel(true)
                .build());
    }

    /** Keeps the last 20 taps for the history list. */
    static void remember(Context context, String message) {
        SharedPreferences prefs = context.getSharedPreferences("sunmoon", MODE_PRIVATE);
        String old = prefs.getString("history", "");
        String clean = message.replace('\n', ' ');
        StringBuilder all = new StringBuilder(new SimpleDateFormat("d MMM, h:mm a", Locale.getDefault())
                .format(new Date()) + "  " + clean);
        String[] parts = old.isEmpty() ? new String[0] : old.split("\n");
        for (int i = 0; i < Math.min(parts.length, 19); i++) all.append('\n').append(parts[i]);
        prefs.edit().putString("history", all.toString()).apply();
    }

    private static PendingIntent openApp(Context context) {
        return PendingIntent.getActivity(context, 0, new Intent(context, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
    }

    @Override
    public void onDestroy() {
        Thread old = listener;
        listener = null;
        if (old != null) old.interrupt();
        HttpURLConnection open = connection;
        if (open != null) new Thread(open::disconnect).start();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
