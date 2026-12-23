package com.example.cryptoalarm;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.InputType;
import android.widget.*;

public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(40, 40, 40, 40);
        box.setFitsSystemWindows(true);

        TextView help = new TextView(this);
        help.setText("One alert per line, price in USDT:\nBTCUSDT > 100000\nETHUSDT < 2500");
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        input.setMinLines(4);
        input.setText(getSharedPreferences("app", MODE_PRIVATE).getString("alerts", ""));
        box.addView(help);
        box.addView(input);

        button(box, "Start monitoring", () -> {
            String text = input.getText().toString().toUpperCase().trim();
            if (text.isEmpty()) return;
            for (String line : text.split("\n")) {
                if (!line.trim().matches(PriceService.RULE)) {
                    Toast.makeText(this, "Check this line: " + line, Toast.LENGTH_LONG).show();
                    return;
                }
            }
            getSharedPreferences("app", MODE_PRIVATE).edit().putString("alerts", text).apply();
            startForegroundService(new Intent(this, PriceService.class));
            Toast.makeText(this, "Monitoring started", Toast.LENGTH_SHORT).show();
        });
        button(box, "Test alarm sound", () ->
                startForegroundService(new Intent(this, PriceService.class).setAction("TEST")));
        button(box, "Stop alarm", () ->
                startForegroundService(new Intent(this, PriceService.class).setAction("SILENCE")));
        button(box, "Stop monitoring", () -> stopService(new Intent(this, PriceService.class)));
        button(box, "Allow background running", () ->
                startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + getPackageName()))));
        setContentView(box);

        if (Build.VERSION.SDK_INT >= 33)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
    }

    private void button(LinearLayout box, String label, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(v -> action.run());
        box.addView(b);
    }
}
