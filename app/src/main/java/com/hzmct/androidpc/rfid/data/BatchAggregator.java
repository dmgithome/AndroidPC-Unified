package com.hzmct.androidpc.rfid.data;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class BatchAggregator {
    public static List<AbnormalBatch> group(List<AbnormalRecord> records) {
        Map<Long, List<AbnormalRecord>> grouped = new HashMap<>();
        for (AbnormalRecord r : records) {
            long id = (r.batchId != 0 ? r.batchId : r.timestamp);
            if (!grouped.containsKey(id)) grouped.put(id, new ArrayList<>());
            grouped.get(id).add(r);
        }

        List<AbnormalBatch> result = new ArrayList<>();
        for (Map.Entry<Long, List<AbnormalRecord>> e : grouped.entrySet()) {
            long id = e.getKey();
            List<AbnormalRecord> list = e.getValue();
            if (list.isEmpty()) continue;
            AbnormalBatch b = new AbnormalBatch();
            b.batchId = id;
            long min = Long.MAX_VALUE, max = Long.MIN_VALUE;
            int unread = 0, take = 0, notIn = 0, timeout = 0, other = 0;
            for (AbnormalRecord r : list) {
                if (r.timestamp < min) min = r.timestamp;
                if (r.timestamp > max) max = r.timestamp;
                if (r.unread) unread++;
                if ("未取用".equals(r.title)) take++;
                else if ("未入库".equals(r.title)) notIn++;
                else if ("网络超时".equals(r.title)) timeout++;
                else other++;
            }
            b.timeStart = min == Long.MAX_VALUE ? 0 : min;
            b.timeEnd = max == Long.MIN_VALUE ? 0 : max;
            b.total = list.size();
            b.unreadCount = unread;
            b.countTake = take;
            b.countNotIn = notIn;
            b.countTimeout = timeout;
            b.countOther = other;
            result.add(b);
        }

        result.sort(Comparator.comparingLong((AbnormalBatch x) -> x.timeEnd).reversed());
        return result;
    }
}
