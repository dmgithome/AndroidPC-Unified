package com.hzmct.androidpc.rfid.core;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.*;

public class UnclaimedAlertDeduplicatorTest {

    @Test
    public void suppressesRepeatedTagWithinCooldownAndAllowsAfterExpiry() {
        UnclaimedAlertDeduplicator dedup = new UnclaimedAlertDeduplicator();

        UnclaimedAlertDeduplicator.FilterResult first =
                dedup.filterAndRecord(Collections.singletonList("TAG001"), 10_000L, 30);
        assertTrue(first.hasFresh());
        assertEquals(Collections.singleton("TAG001"), first.freshTags);
        assertTrue(first.suppressedTags.isEmpty());

        // 10 秒后仍在 30 秒冷却期内 -> 抑制
        UnclaimedAlertDeduplicator.FilterResult second =
                dedup.filterAndRecord(Collections.singletonList("TAG001"), 20_000L, 30);
        assertFalse(second.hasFresh());
        assertTrue(second.freshTags.isEmpty());
        assertEquals(Collections.singleton("TAG001"), second.suppressedTags);

        // 30 秒后冷却到期 -> 重新报警（防止二次忘扫漏报）
        UnclaimedAlertDeduplicator.FilterResult third =
                dedup.filterAndRecord(Collections.singletonList("TAG001"), 40_000L, 30);
        assertTrue(third.hasFresh());
        assertEquals(Collections.singleton("TAG001"), third.freshTags);
        assertTrue(third.suppressedTags.isEmpty());
    }

    @Test
    public void mixedBatchOnlyReportsFreshTags() {
        UnclaimedAlertDeduplicator dedup = new UnclaimedAlertDeduplicator();
        dedup.filterAndRecord(Collections.singletonList("TAG001"), 1_000L, 30);

        UnclaimedAlertDeduplicator.FilterResult mixed =
                dedup.filterAndRecord(Arrays.asList("TAG001", "TAG002"), 5_000L, 30);
        assertTrue(mixed.hasFresh());
        assertEquals(Collections.singleton("TAG002"), mixed.freshTags);
        assertEquals(Collections.singleton("TAG001"), mixed.suppressedTags);
    }

    @Test
    public void zeroCooldownDisablesSuppression() {
        UnclaimedAlertDeduplicator dedup = new UnclaimedAlertDeduplicator();
        assertTrue(dedup.filterAndRecord(Collections.singletonList("TAG001"), 1_000L, 0).hasFresh());
        assertTrue(dedup.filterAndRecord(Collections.singletonList("TAG001"), 1_500L, 0).hasFresh());
    }

    @Test
    public void prunesExpiredEntriesToAvoidUnboundedGrowth() {
        UnclaimedAlertDeduplicator dedup = new UnclaimedAlertDeduplicator();
        dedup.filterAndRecord(Arrays.asList("OLD1", "OLD2"), 1_000L, 30);
        assertEquals(2, dedup.trackedSize());

        dedup.filterAndRecord(Collections.singletonList("NEW1"), 40_000L, 30);
        assertEquals(1, dedup.trackedSize());
    }
}
