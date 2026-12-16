package com.hzmct.androidpc.rfid.ui;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.hzmct.androidpc.R;
import com.hzmct.androidpc.rfid.data.AbnormalLogRepository;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 异常记录数据管理页面
 * 支持数据清理、归档、导出等功能
 */
public class AbnormalDataManagementActivity extends AppCompatActivity {

    private static final String PREF_NAME = "AbnormalCleanupSettings";
    private static final String KEY_MAX_RECORDS = "max_records";
    private static final String KEY_DAYS_TO_KEEP = "days_to_keep";
    private static final String KEY_AUTO_CLEANUP = "auto_cleanup";

    private AbnormalLogRepository repo;
    private SharedPreferences prefs;

    private EditText etMaxRecords;
    private EditText etDaysToKeep;
    private Switch swAutoCleanup;
    private TextView tvTotalCount;
    private Button btnCleanupNow;
    private Button btnDeleteRead;
    private Button btnDeleteAll;
    private Button btnExportArchive;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_abnormal_data_management);

        repo = new AbnormalLogRepository(this);
        prefs = getSharedPreferences(PREF_NAME, MODE_PRIVATE);

        initViews();
        loadSettings();
        updateStats();
        setupListeners();
    }

    private void initViews() {
        etMaxRecords = findViewById(R.id.et_max_records);
        etDaysToKeep = findViewById(R.id.et_days_to_keep);
        swAutoCleanup = findViewById(R.id.sw_auto_cleanup);
        tvTotalCount = findViewById(R.id.tv_total_count);
        btnCleanupNow = findViewById(R.id.btn_cleanup_now);
        btnDeleteRead = findViewById(R.id.btn_delete_read);
        btnDeleteAll = findViewById(R.id.btn_delete_all);
        btnExportArchive = findViewById(R.id.btn_export_archive);
    }

    private void loadSettings() {
        int maxRecords = prefs.getInt(KEY_MAX_RECORDS, 1000);
        int daysToKeep = prefs.getInt(KEY_DAYS_TO_KEEP, 30);
        boolean autoCleanup = prefs.getBoolean(KEY_AUTO_CLEANUP, false);

        etMaxRecords.setText(String.valueOf(maxRecords));
        etDaysToKeep.setText(String.valueOf(daysToKeep));
        swAutoCleanup.setChecked(autoCleanup);
    }

    private void saveSettings() {
        try {
            int maxRecords = Integer.parseInt(etMaxRecords.getText().toString());
            int daysToKeep = Integer.parseInt(etDaysToKeep.getText().toString());
            boolean autoCleanup = swAutoCleanup.isChecked();

            prefs.edit()
                .putInt(KEY_MAX_RECORDS, maxRecords)
                .putInt(KEY_DAYS_TO_KEEP, daysToKeep)
                .putBoolean(KEY_AUTO_CLEANUP, autoCleanup)
                .apply();

            Toast.makeText(this, "设置已保存", Toast.LENGTH_SHORT).show();
        } catch (NumberFormatException e) {
            Toast.makeText(this, "请输入有效的数字", Toast.LENGTH_SHORT).show();
        }
    }

    private void updateStats() {
        int totalCount = repo.getTotalCount();
        int unreadCount = repo.unreadCount();
        tvTotalCount.setText(String.format("总记录数：%d 条（未读：%d 条）", totalCount, unreadCount));
    }

    private void setupListeners() {
        // 保存设置按钮
        findViewById(R.id.btn_save_settings).setOnClickListener(v -> saveSettings());

        // 立即清理按钮
        btnCleanupNow.setOnClickListener(v -> {
            new AlertDialog.Builder(this)
                .setTitle("确认清理")
                .setMessage("将根据当前设置清理旧记录，此操作不可恢复！")
                .setPositiveButton("确定", (dialog, which) -> performCleanup())
                .setNegativeButton("取消", null)
                .show();
        });

        // 删除已读记录按钮
        btnDeleteRead.setOnClickListener(v -> {
            new AlertDialog.Builder(this)
                .setTitle("确认删除")
                .setMessage("将删除所有已读记录，此操作不可恢复！")
                .setPositiveButton("确定", (dialog, which) -> {
                    int count = repo.deleteAllRead();
                    Toast.makeText(this, "已删除 " + count + " 条已读记录", Toast.LENGTH_SHORT).show();
                    updateStats();
                })
                .setNegativeButton("取消", null)
                .show();
        });

        // 删除全部记录按钮
        btnDeleteAll.setOnClickListener(v -> {
            new AlertDialog.Builder(this)
                .setTitle("危险操作")
                .setMessage("将删除所有异常记录（包括未读），此操作不可恢复！\n\n建议先导出归档再删除。")
                .setPositiveButton("确定删除", (dialog, which) -> {
                    int count = repo.deleteAll();
                    Toast.makeText(this, "已删除 " + count + " 条记录", Toast.LENGTH_SHORT).show();
                    updateStats();
                })
                .setNegativeButton("取消", null)
                .show();
        });

        // 导出归档按钮
        btnExportArchive.setOnClickListener(v -> performExport());
    }

    private void performCleanup() {
        new Thread(() -> {
            try {
                int maxRecords = Integer.parseInt(etMaxRecords.getText().toString());
                int daysToKeep = Integer.parseInt(etDaysToKeep.getText().toString());

                AbnormalLogRepository.CleanupPolicy policy =
                    new AbnormalLogRepository.CleanupPolicy(maxRecords, daysToKeep, true);

                int count = repo.cleanupOldRecords(policy);

                runOnUiThread(() -> {
                    Toast.makeText(this, "清理完成，删除了 " + count + " 条旧记录", Toast.LENGTH_LONG).show();
                    updateStats();
                });

            } catch (Exception e) {
                runOnUiThread(() ->
                    Toast.makeText(this, "清理失败：" + e.getMessage(), Toast.LENGTH_LONG).show()
                );
            }
        }).start();
    }

    private void performExport() {
        new AlertDialog.Builder(this)
            .setTitle("导出归档")
            .setMessage("是否在导出后删除原记录？")
            .setPositiveButton("导出并删除", (dialog, which) -> exportArchive(true))
            .setNeutralButton("仅导出", (dialog, which) -> exportArchive(false))
            .setNegativeButton("取消", null)
            .show();
    }

    private void exportArchive(boolean deleteAfter) {
        new Thread(() -> {
            try {
                // 生成归档文件名（带时间戳）
                SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault());
                String timestamp = sdf.format(new Date());
                String fileName = "abnormal_archive_" + timestamp + ".json";

                File archiveDir = new File(getExternalFilesDir(null), "archives");
                if (!archiveDir.exists()) archiveDir.mkdirs();

                File archiveFile = new File(archiveDir, fileName);
                int count = repo.exportToArchive(archiveFile, deleteAfter);

                runOnUiThread(() -> {
                    if (count > 0) {
                        String msg = String.format("成功导出 %d 条记录到：\n%s", count, archiveFile.getAbsolutePath());
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                        updateStats();
                    } else {
                        Toast.makeText(this, "没有记录需要导出", Toast.LENGTH_SHORT).show();
                    }
                });

            } catch (Exception e) {
                runOnUiThread(() ->
                    Toast.makeText(this, "导出失败：" + e.getMessage(), Toast.LENGTH_LONG).show()
                );
            }
        }).start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStats();
    }
}
