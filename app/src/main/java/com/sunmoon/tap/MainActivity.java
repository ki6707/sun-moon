package com.sunmoon.tap;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

public class MainActivity extends Activity {
    private static final String[][] QUICK = {
            { "💞", "is thinking of you 💞" }, { "🤗", "sent you a hug 🤗" },
            { "😘", "sent you a kiss 😘" }, { "🥺", "misses you 🥺" } };

    private SharedPreferences prefs;
    private TextView status;
    private TextView history;
    private long lastSent;
    // Kept as a field: Android holds listeners weakly
    private final SharedPreferences.OnSharedPreferenceChangeListener watcher = (p, key) -> {
        if ("history".equals(key)) runOnUiThread(this::showHistory);
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("sunmoon", MODE_PRIVATE);
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] { Manifest.permission.POST_NOTIFICATIONS }, 1);
        }
        prefs.registerOnSharedPreferenceChangeListener(watcher);
        show();
    }

    @Override
    protected void onDestroy() {
        prefs.unregisterOnSharedPreferenceChangeListener(watcher);
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        showHistory();
    }

    private boolean isSun() {
        return "sun".equals(prefs.getString("role", ""));
    }

    private void show() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.setPadding(dp(20), dp(40), dp(20), dp(24));

        String role = prefs.getString("role", null);
        if (role == null) {
            page.setGravity(Gravity.CENTER);
            page.addView(text("☀️ Sun & Moon 🌙", 28));
            page.addView(text("Who are you?", 18));
            page.addView(button("☀️ I am the Sun (start a new pair)", v -> choose("sun", newCode())));
            EditText input = new EditText(this);
            input.setHint("Paste the Sun's code");
            input.setSingleLine(true);
            input.setGravity(Gravity.CENTER);
            input.setTextColor(Color.WHITE);
            input.setHintTextColor(Color.LTGRAY);
            page.addView(input, new LinearLayout.LayoutParams(-1, -2));
            page.addView(button("🌙 I am the Moon (join)", v -> {
                String code = input.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
                if (code.matches("[a-z0-9]{12}")) choose("moon", code);
                else input.setError("The code has 12 letters and numbers");
            }));
        } else {
            startForegroundService(new Intent(this, TapService.class));
            TextView who = text(isSun() ? "You are the ☀️ Sun" : "You are the 🌙 Moon", 22);
            who.setTextColor(isSun() ? Color.rgb(255, 184, 77) : Color.rgb(185, 198, 255));
            page.addView(who);

            ImageButton logo = new ImageButton(this);
            logo.setImageResource(R.drawable.logo);
            logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            logo.setBackgroundColor(Color.TRANSPARENT);
            logo.setContentDescription("Send a tap to your partner");
            logo.setOnClickListener(v -> {
                v.animate().scaleX(0.9f).scaleY(0.9f).setDuration(80)
                        .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()).start();
                send(QUICK[0][1]);
            });
            page.addView(logo, new LinearLayout.LayoutParams(dp(240), dp(240)));

            status = text("Press the logo to send love", 16);
            page.addView(status);

            LinearLayout quick = new LinearLayout(this);
            for (String[] option : QUICK) {
                Button b = button(option[0], v -> send(option[1]));
                b.setTextSize(22);
                quick.addView(b, new LinearLayout.LayoutParams(0, -2, 1f));
            }
            page.addView(quick, new LinearLayout.LayoutParams(-1, -2));

            page.addView(text("Received", 16));
            history = new TextView(this);
            history.setTextColor(Color.LTGRAY);
            history.setTextSize(14);
            page.addView(history, new LinearLayout.LayoutParams(-1, -2));
            showHistory();

            TextView code = text("Pair code: " + prefs.getString("code", ""), 15);
            code.setTextIsSelectable(true);
            page.addView(code);
            page.addView(button("Share pair code", v -> {
                Intent share = new Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "Join me on Sun & Moon. Choose Moon and enter this code: "
                                + prefs.getString("code", ""));
                startActivity(Intent.createChooser(share, "Share code"));
            }));
            page.addView(button("Test this phone", v -> {
                TapService.remember(this, "Test: vibration and sound");
                TapService.alert(this, "Test: vibration and sound");
            }));
            page.addView(button("Allow running in background", v -> askBattery()));
            page.addView(button("Change role", v -> {
                stopService(new Intent(this, TapService.class));
                prefs.edit().clear().apply();
                show();
            }));
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.rgb(20, 22, 58));
        scroll.addView(page);
        setContentView(scroll);
    }

    private void showHistory() {
        if (history == null) return;
        String saved = prefs.getString("history", "");
        history.setText(saved.isEmpty() ? "Nothing yet" : saved);
    }

    private void choose(String role, String code) {
        prefs.edit().putString("role", role).putString("code", code)
                .putString("since", String.valueOf(System.currentTimeMillis() / 1000)).apply();
        show();
    }

    private static String newCode() {
        String letters = "abcdefghjkmnpqrstuvwxyz23456789";
        SecureRandom random = new SecureRandom();
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < 12; i++) code.append(letters.charAt(random.nextInt(letters.length())));
        return code.toString();
    }

    private void send(String action) {
        if (System.currentTimeMillis() - lastSent < 3000) {
            status.setText("Wait a moment");
            return;
        }
        lastSent = System.currentTimeMillis();
        status.setText("Sending…");
        String other = isSun() ? "moon" : "sun";
        String address = "https://ntfy.sh/sunmoon-" + prefs.getString("code", "") + "-" + other + "?priority=5";
        String message = "Your " + (isSun() ? "☀️ Sun" : "🌙 Moon") + " " + action;
        new Thread(() -> {
            String result;
            try {
                HttpURLConnection http = (HttpURLConnection) new URL(address).openConnection();
                http.setConnectTimeout(10000);
                http.setReadTimeout(10000);
                http.setRequestMethod("POST");
                http.setDoOutput(true);
                try (OutputStream out = http.getOutputStream()) {
                    out.write(message.getBytes(StandardCharsets.UTF_8));
                }
                int response = http.getResponseCode();
                result = response == 200 ? "Sent 💛" : response == 429 ? "Sending limit reached" : "Could not send";
                http.disconnect();
            } catch (Exception e) {
                result = "Could not send. Check your internet.";
            }
            String shown = result;
            runOnUiThread(() -> status.setText(shown));
        }).start();
    }

    private void askBattery() {
        if (getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName())) {
            status.setText("Background running is already allowed");
        } else {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private TextView text(String value, int size) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(Color.WHITE);
        view.setGravity(Gravity.CENTER);
        view.setPadding(0, dp(8), 0, dp(8));
        return view;
    }

    private Button button(String label, View.OnClickListener action) {
        Button view = new Button(this);
        view.setText(label);
        view.setAllCaps(false);
        view.setOnClickListener(action);
        view.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        return view;
    }
}
