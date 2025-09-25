package com.hzmct.androidpc.lock.util;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 按主题存储最近消息（仅内存，不持久化）
 */
public class TopicMessageStore {

    public enum Direction { RECV, SENT }

    public static class MessageItem {
        public final String topic;
        public final String payload;
        public final long timestamp;
        public final int qos;
        public final Direction direction;

        public MessageItem(String topic, String payload, long timestamp, int qos, Direction direction) {
            this.topic = topic;
            this.payload = payload;
            this.timestamp = timestamp;
            this.qos = qos;
            this.direction = direction;
        }

        public String timeText() {
            return new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date(timestamp));
        }
    }

    public interface Listener {
        void onNewMessage(MessageItem item);
    }

    private static final int DEFAULT_LIMIT = 20;
    private static TopicMessageStore instance;

    private final Map<String, Deque<MessageItem>> store = new HashMap<>();
    private final Map<String, Set<Listener>> listeners = new HashMap<>();
    private int limit = DEFAULT_LIMIT;

    public static synchronized TopicMessageStore getInstance() {
        if (instance == null) instance = new TopicMessageStore();
        return instance;
    }

    public synchronized void setLimit(int limit) {
        this.limit = Math.max(1, limit);
    }

    public synchronized void appendReceived(String topic, String payload, int qos) {
        Deque<MessageItem> q = store.computeIfAbsent(topic, t -> new ArrayDeque<>());
        MessageItem item = new MessageItem(topic, payload, System.currentTimeMillis(), qos, Direction.RECV);
        q.addLast(item);
        while (q.size() > limit) q.removeFirst();
        // 通知监听
        Set<Listener> ls = listeners.get(topic);
        if (ls != null) {
            for (Listener l : new HashSet<>(ls)) {
                l.onNewMessage(item);
            }
        }
    }

    public synchronized List<MessageItem> getLast(String topic, int maxCount) {
        Deque<MessageItem> q = store.get(topic);
        List<MessageItem> res = new ArrayList<>();
        if (q == null) return res;
        int start = Math.max(0, q.size() - Math.max(1, maxCount));
        int i = 0;
        for (MessageItem mi : q) {
            if (i++ >= start) res.add(mi);
        }
        return res;
    }

    public synchronized void clear(String topic) {
        Deque<MessageItem> q = store.get(topic);
        if (q != null) q.clear();
    }

    public synchronized void addListener(String topic, Listener listener) {
        listeners.computeIfAbsent(topic, t -> new HashSet<>()).add(listener);
    }

    public synchronized void removeListener(String topic, Listener listener) {
        Set<Listener> ls = listeners.get(topic);
        if (ls != null) {
            ls.remove(listener);
            if (ls.isEmpty()) listeners.remove(topic);
        }
    }
}

