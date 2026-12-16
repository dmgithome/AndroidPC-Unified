package com.hzmct.androidpc.rfid.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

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

    // 分页相关
    private static final int PAGE_SIZE = 50; // 每页加载 50 条
    private int currentPage = 0;
    private boolean isLoading = false;
    private boolean hasMoreData = true;
    private List<AbnormalRecord> allLoadedRecords = new ArrayList<>();
    private final Runnable onRecordsChanged = () -> runOnUiThread(() -> {
        if (!isFinishing() && !isDestroyed()) resetAndRefresh();
    });

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_abnormal_records);
        repo = new AbnormalLogRepository(this);
        repo.observeChanges(onRecordsChanged);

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
            @Override public void onMarkRead(long batchId) { repo.markBatchRead(batchId); resetAndRefresh(); }
            @Override public void onDelete(long batchId) { repo.deleteBatch(batchId); resetAndRefresh(); }
        });

        // 默认批次模式，使用网格布局（平板2列）
        final int spanVal;
        int tmp = getResources().getInteger(R.integer.ab_batch_span);
        spanVal = tmp <= 0 ? 1 : tmp;

        GridLayoutManager gridLayoutManager = new GridLayoutManager(this, spanVal);
        rv.setLayoutManager(gridLayoutManager);
        rv.setAdapter(batchAdapter);

        // 添加滚动监听器实现分页加载
        rv.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(RecyclerView recyclerView, int dx, int dy) {
                super.onScrolled(recyclerView, dx, dy);

                if (!batchMode && !isLoading && hasMoreData) {
                    RecyclerView.LayoutManager layoutManager = recyclerView.getLayoutManager();
                    if (layoutManager instanceof LinearLayoutManager) {
                        LinearLayoutManager linearLayoutManager = (LinearLayoutManager) layoutManager;
                        int totalItemCount = linearLayoutManager.getItemCount();
                        int lastVisibleItem = linearLayoutManager.findLastVisibleItemPosition();

                        // 当滚动到倒数第 5 项时，加载下一页
                        if (totalItemCount - lastVisibleItem <= 5) {
                            loadNextPage();
                        }
                    }
                }
            }
        });

        btn.setOnClickListener(v -> { repo.markAllRead(); resetAndRefresh(); });

        rg.setOnCheckedChangeListener((group, checkedId) -> {
            batchMode = checkedId == R.id.rb_batch;
            cbOnlyUnread.setEnabled(batchMode);
            if (!batchMode && cbOnlyUnread.isChecked()) {
                onlyUnread = false;
                cbOnlyUnread.setChecked(false);
            }
            if (batchMode) {
                rv.setLayoutManager(new GridLayoutManager(this, spanVal));
                rv.setAdapter(batchAdapter);
            } else {
                rv.setLayoutManager(new LinearLayoutManager(this));
                rv.setAdapter(recordAdapter);
            }
            resetAndRefresh();
        });

        cbOnlyUnread.setOnCheckedChangeListener((buttonView, isChecked) -> { onlyUnread = isChecked; resetAndRefresh(); });

        // initial state
        rbBatch.setChecked(true);
        cbOnlyUnread.setChecked(false);
        resetAndRefresh();
    }

    /**
     * 重置分页状态并刷新
     */
    private void resetAndRefresh() {
        currentPage = 0;
        hasMoreData = true;
        allLoadedRecords.clear();
        refresh();
    }

    /**
     * 加载下一页数据
     */
    private void loadNextPage() {
        if (isLoading || !hasMoreData || batchMode) return;

        isLoading = true;
        currentPage++;

        // 在后台线程加载数据
        new Thread(() -> {
            List<AbnormalRecord> newRecords = repo.listPaged(currentPage, PAGE_SIZE);

            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || batchMode) return;
                if (newRecords.isEmpty()) {
                    hasMoreData = false;
                } else {
                    allLoadedRecords.addAll(newRecords);
                    recordAdapter.setData(allLoadedRecords);
                }
                isLoading = false;
            });
        }).start();
    }

    private void refresh() {
        if (batchMode) {
            final boolean filterUnread = onlyUnread;
            new Thread(() -> {
                List<AbnormalRecord> records = repo.listAll();
                List<com.hzmct.androidpc.rfid.data.AbnormalBatch> batches = com.hzmct.androidpc.rfid.data.BatchAggregator.group(records);
                if (filterUnread) {
                    List<com.hzmct.androidpc.rfid.data.AbnormalBatch> filtered = new ArrayList<>();
                    for (com.hzmct.androidpc.rfid.data.AbnormalBatch b : batches) if (b.unreadCount > 0) filtered.add(b);
                    batches = filtered;
                }
                final List<com.hzmct.androidpc.rfid.data.AbnormalBatch> finalBatches = batches;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || !batchMode) return;
                    batchAdapter.setData(finalBatches);
                });
            }).start();
        } else {
            // 记录模式：分页加载
            isLoading = true;
            new Thread(() -> {
                List<AbnormalRecord> firstPage = repo.listPaged(0, PAGE_SIZE);
                int totalCount = repo.getTotalCount();

                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || batchMode) return;
                    allLoadedRecords.clear();
                    allLoadedRecords.addAll(firstPage);
                    recordAdapter.setData(allLoadedRecords);

                    // 检查是否还有更多数据
                    hasMoreData = allLoadedRecords.size() < totalCount;
                    isLoading = false;

                    // 显示分页信息
                    if (totalCount > PAGE_SIZE) {
                        Toast.makeText(this,
                            String.format("已加载 %d/%d 条记录", allLoadedRecords.size(), totalCount),
                            Toast.LENGTH_SHORT).show();
                    }
                });
            }).start();
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, 1, 0, "数据管理");
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == 1) {
            Intent intent = new Intent(this, AbnormalDataManagementActivity.class);
            startActivity(intent);
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 从数据管理页面返回后刷新列表
        resetAndRefresh();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (repo != null) repo.stopObserving(onRecordsChanged);
    }
}
