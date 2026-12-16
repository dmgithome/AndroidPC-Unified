package com.hzmct.androidpc.rfid.core;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * 按院内码（RFID）对「未取用预警」做短时冷却去重，防止同一在库标签短时间内反复报警与重复落库。
 * 使用调用方传入的单调时间（SystemClock.elapsedRealtime），不受系统时钟校准或跳变影响。
 */
public final class UnclaimedAlertDeduplicator {
    public static final class FilterResult {
        public final Set<String> freshTags;
        public final Set<String> suppressedTags;

        FilterResult(Set<String> freshTags, Set<String> suppressedTags) {
            this.freshTags = Collections.unmodifiableSet(freshTags);
            this.suppressedTags = Collections.unmodifiableSet(suppressedTags);
        }

        public boolean hasFresh() {
            return !freshTags.isEmpty();
        }
    }

    private final Map<String, Long> lastAlertElapsedMs = new HashMap<>();

    public synchronized FilterResult filterAndRecord(Collection<String> inStockTags, long nowElapsedMs, int cooldownSec) {
        LinkedHashSet<String> fresh = new LinkedHashSet<>();
        LinkedHashSet<String> suppressed = new LinkedHashSet<>();
        if (inStockTags == null || inStockTags.isEmpty()) {
            return new FilterResult(fresh, suppressed);
        }

        long cooldownMs = Math.max(0, cooldownSec) * 1000L;
        if (cooldownMs == 0L) {
            for (String tag : inStockTags) {
                if (tag != null && !tag.isEmpty()) {
                    fresh.add(tag);
                    lastAlertElapsedMs.put(tag, nowElapsedMs);
                }
            }
            return new FilterResult(fresh, suppressed);
        }

        pruneExpired(nowElapsedMs, cooldownMs);

        for (String tag : inStockTags) {
            if (tag == null || tag.isEmpty()) continue;
            Long prev = lastAlertElapsedMs.get(tag);
            if (prev != null && nowElapsedMs >= prev && (nowElapsedMs - prev) < cooldownMs) {
                suppressed.add(tag);
            } else {
                fresh.add(tag);
                lastAlertElapsedMs.put(tag, nowElapsedMs);
            }
        }
        return new FilterResult(fresh, suppressed);
    }

    public synchronized void clear() {
        lastAlertElapsedMs.clear();
    }

    public synchronized int trackedSize() {
        return lastAlertElapsedMs.size();
    }

    private void pruneExpired(long nowElapsedMs, long cooldownMs) {
        Iterator<Map.Entry<String, Long>> it = lastAlertElapsedMs.entrySet().iterator();
        while (it.hasNext()) {
            long ts = it.next().getValue();
            if (nowElapsedMs < ts || (nowElapsedMs - ts) >= cooldownMs) {
                it.remove();
            }
        }
    }
}
