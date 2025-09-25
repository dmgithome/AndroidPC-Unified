package com.hzmct.androidpc.rfid.core;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 按结束标记收集一批 EPC 标签。
 * 使用 MiniRfidClient 的 onTagEpcLog 上报逐条收集，onTagEpcOver 触发 finalize。
 */
public class RfidBatchCollector {
    public interface BatchListener {
        void onBatchCompleted(Set<String> epcs);
    }

    private final Object lock = new Object();
    private final LinkedHashSet<String> currentBatch = new LinkedHashSet<>();
    private BatchListener listener;

    public void setBatchListener(BatchListener listener) {
        this.listener = listener;
    }

    public void onTagReported(TagInfo tag) {
        if (tag == null || tag.getEpc() == null || tag.getEpc().isEmpty()) return;
        synchronized (lock) {
            currentBatch.add(tag.getEpc());
        }
    }

    /**
     * 由 onTagEpcOver 调用，完成本批次并回调。
     */
    public void onBatchOver() {
        Set<String> snapshot;
        synchronized (lock) {
            snapshot = new LinkedHashSet<>(currentBatch);
            currentBatch.clear();
        }
        if (listener != null) {
            listener.onBatchCompleted(Collections.unmodifiableSet(snapshot));
        }
    }
}

