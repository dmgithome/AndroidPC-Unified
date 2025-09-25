package com.hzmct.androidpc.rfid.ui;

import android.os.Bundle;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.hzmct.androidpc.R;
import com.hzmct.androidpc.rfid.data.AbnormalLogRepository;
import com.hzmct.androidpc.rfid.data.AbnormalRecord;

import java.util.List;

public class AbnormalBatchDetailActivity extends AppCompatActivity {
    public static final String EXTRA_BATCH_ID = "batch_id";
    public static final String EXTRA_TIME_START = "time_start";
    public static final String EXTRA_TIME_END = "time_end";

    private long batchId;
    private long timeStart;
    private long timeEnd;
    private AbnormalLogRepository repo;
    private AbnormalRecordAdapter adapter;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_abnormal_batch_detail);
        repo = new AbnormalLogRepository(this);

        batchId = getIntent().getLongExtra(EXTRA_BATCH_ID, 0);
        timeStart = getIntent().getLongExtra(EXTRA_TIME_START, 0);
        timeEnd = getIntent().getLongExtra(EXTRA_TIME_END, 0);
        TextView title = findViewById(R.id.tv_title);
        java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault());
        long ts = timeEnd > 0 ? timeEnd : (timeStart > 0 ? timeStart : 0);
        title.setText(ts > 0 ? sdf.format(new java.util.Date(ts)) : ("批次 #" + batchId));

        RecyclerView rv = findViewById(R.id.rv_records);
        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new AbnormalRecordAdapter();
        rv.setAdapter(adapter);

        Button markRead = findViewById(R.id.btn_mark_read);
        Button delete = findViewById(R.id.btn_delete);
        TextView statTake = findViewById(R.id.tv_stat_take);
        TextView statNotin = findViewById(R.id.tv_stat_notin);
        TextView statTimeout = findViewById(R.id.tv_stat_timeout);
        TextView statOther = findViewById(R.id.tv_stat_other);
        markRead.setOnClickListener(v -> { repo.markBatchRead(batchId); refresh(); });
        delete.setOnClickListener(v -> { repo.deleteBatch(batchId); finish(); });

        refresh();
    }

    private void refresh() {
        List<AbnormalRecord> list = repo.listByBatch(batchId);
        if (list == null || list.isEmpty()) {
            // 回退方案：按时间窗口筛选（兼容早期无 batchId 的数据）
            List<AbnormalRecord> all = repo.listAll();
            List<AbnormalRecord> filtered = new java.util.ArrayList<>();
            for (AbnormalRecord r : all) {
                if (timeStart > 0 && timeEnd > 0) {
                    if (r.timestamp >= timeStart && r.timestamp <= timeEnd) filtered.add(r);
                } else if (r.timestamp == batchId) { // 极端：用时间戳作为组键
                    filtered.add(r);
                }
            }
            list = filtered;
        }

        // 统计与原始 JSON（取第一条的 detailJson 作为参考）
        int cTake = 0, cNotin = 0, cTimeout = 0, cOther = 0;
        for (AbnormalRecord r : list) {
            if ("未取用".equals(r.title)) cTake++;
            else if ("未入库".equals(r.title)) cNotin++;
            else if ("网络超时".equals(r.title)) cTimeout++;
            else cOther++;
        }

        ((TextView)findViewById(R.id.tv_stat_take)).setText("未取用["+cTake+"]");
        ((TextView)findViewById(R.id.tv_stat_notin)).setText("未入库["+cNotin+"]");
        ((TextView)findViewById(R.id.tv_stat_timeout)).setText("网络超时["+cTimeout+"]");
        ((TextView)findViewById(R.id.tv_stat_other)).setText("其他["+cOther+"]");
        // 不展示 JSON 明文

        adapter.setData(list);
    }
}
