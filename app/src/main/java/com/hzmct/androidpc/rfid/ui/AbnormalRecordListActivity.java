package com.hzmct.androidpc.rfid.ui;

import android.os.Bundle;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.RadioButton;
import android.widget.RadioGroup;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.hzmct.androidpc.R;
import com.hzmct.androidpc.rfid.data.AbnormalLogRepository;
import com.hzmct.androidpc.rfid.data.AbnormalRecord;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class AbnormalRecordListActivity extends AppCompatActivity {
    private AbnormalLogRepository repo;
    private AbnormalRecordAdapter recordAdapter;
    private AbnormalBatchAdapter batchAdapter;
    private boolean batchMode = true;
    private boolean onlyUnread = false;
    private final SimpleDateFormat sdf = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault());

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_abnormal_records);
        repo = new AbnormalLogRepository(this);

        RecyclerView rv = findViewById(R.id.rv_records);
        Button btn = findViewById(R.id.btn_mark_all_read);
        RadioGroup rg = findViewById(R.id.rg_mode);
        RadioButton rbBatch = findViewById(R.id.rb_batch);
        RadioButton rbRecord = findViewById(R.id.rb_record);
        CheckBox cbOnlyUnread = findViewById(R.id.cb_only_unread);

        recordAdapter = new AbnormalRecordAdapter();
        batchAdapter = new AbnormalBatchAdapter();
        batchAdapter.setListener(new AbnormalBatchAdapter.Listener() {
            @Override public void onDetail(long batchId, long timeStart, long timeEnd) {
                android.content.Intent it = new android.content.Intent(AbnormalRecordListActivity.this, AbnormalBatchDetailActivity.class);
                it.putExtra(AbnormalBatchDetailActivity.EXTRA_BATCH_ID, batchId);
                it.putExtra(AbnormalBatchDetailActivity.EXTRA_TIME_START, timeStart);
                it.putExtra(AbnormalBatchDetailActivity.EXTRA_TIME_END, timeEnd);
                startActivity(it);
            }
            @Override public void onMarkRead(long batchId) { repo.markBatchRead(batchId); refresh(); }
            @Override public void onDelete(long batchId) { repo.deleteBatch(batchId); refresh(); }
        });

        // 默认批次模式，使用网格布局（平板2列）
        final int spanVal;
        int tmp = getResources().getInteger(R.integer.ab_batch_span);
        spanVal = tmp <= 0 ? 1 : tmp;
        rv.setLayoutManager(new GridLayoutManager(this, spanVal));
        rv.setAdapter(batchAdapter);

        btn.setOnClickListener(v -> { repo.markAllRead(); refresh(); });

        rg.setOnCheckedChangeListener((group, checkedId) -> {
            batchMode = checkedId == R.id.rb_batch;
            cbOnlyUnread.setEnabled(batchMode);
            if (batchMode) {
                rv.setLayoutManager(new GridLayoutManager(this, spanVal));
                rv.setAdapter(batchAdapter);
            } else {
                rv.setLayoutManager(new LinearLayoutManager(this));
                rv.setAdapter(recordAdapter);
            }
            refresh();
        });

        cbOnlyUnread.setOnCheckedChangeListener((buttonView, isChecked) -> { onlyUnread = isChecked; refresh(); });

        // initial state
        rbBatch.setChecked(true);
        cbOnlyUnread.setChecked(false);
        refresh();
    }

    private void refresh() {
        if (batchMode) {
            List<AbnormalRecord> records = repo.listAll();
            List<com.hzmct.androidpc.rfid.data.AbnormalBatch> batches = com.hzmct.androidpc.rfid.data.BatchAggregator.group(records);
            if (onlyUnread) {
                List<com.hzmct.androidpc.rfid.data.AbnormalBatch> filtered = new ArrayList<>();
                for (com.hzmct.androidpc.rfid.data.AbnormalBatch b : batches) if (b.unreadCount > 0) filtered.add(b);
                batches = filtered;
            }
            batchAdapter.setData(batches);
        } else {
            List<AbnormalRecord> list = repo.listAll();
            recordAdapter.setData(list);
        }
    }
}
