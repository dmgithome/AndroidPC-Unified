package com.hzmct.androidpc.smartlock.ui;

import android.os.Bundle;
import android.widget.ArrayAdapter;
import android.widget.ListView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.hzmct.androidpc.R;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.List;

public class OfflineLogDetailActivity extends AppCompatActivity {
    @Override protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_offline_log_detail);
        String type = getIntent().getStringExtra("type");
        ListView lv = findViewById(R.id.list_logs);
        ArrayList<String> lines = load(type);
        ArrayAdapter<String> ad = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, lines);
        lv.setAdapter(ad);
    }

    private ArrayList<String> load(String type) {
        ArrayList<String> out = new ArrayList<>();
        try {
            File dir = new File(getFilesDir(), "smartlock_logs");
            File[] files = dir.listFiles((d, name) -> name != null && name.startsWith("online_") && name.endsWith(".log"));
            if (files == null) return out;
            java.util.Arrays.sort(files, (a,b)->b.getName().compareTo(a.getName()));
            for (File f : files) {
                try (BufferedReader br = new BufferedReader(new FileReader(f))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        if (type != null && !line.contains("\"type\":\"" + type + "\"")) continue;
                        // 简易转人类可读
                        org.json.JSONObject o = new org.json.JSONObject(line);
                        long ts = o.optLong("ts", 0);
                        String t = new java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.ROOT)
                                .format(new java.util.Date(ts));
                        String tp = o.optString("type");
                        boolean online = o.optBoolean("online", false);
                        String cause = o.optString("cause", "");
                        String gw = o.optString("gatewayId", "");
                        String lk = o.optString("lockId", "");
                        String human = t + "  [" + tp + "] " + (online?"上线":"离线") +
                                (gw.isEmpty()?"":"  gw="+gw) + (lk.isEmpty()?"":"  lock="+lk) +
                                (cause.isEmpty()?"":"  cause="+cause);
                        out.add(human);
                    }
                }
            }
        } catch (Throwable ignore) {}
        return out;
    }
}

