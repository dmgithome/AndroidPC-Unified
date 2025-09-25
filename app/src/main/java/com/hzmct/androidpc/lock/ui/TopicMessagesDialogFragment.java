package com.hzmct.androidpc.lock.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.hzmct.androidpc.R;
import com.hzmct.androidpc.lock.util.TopicMessageStore;

import java.util.ArrayList;
import java.util.List;

public class TopicMessagesDialogFragment extends DialogFragment {

    private static final String ARG_TOPIC = "arg_topic";
    private static final String ARG_QOS = "arg_qos";

    public static TopicMessagesDialogFragment newInstance(String topic, int qos) {
        TopicMessagesDialogFragment f = new TopicMessagesDialogFragment();
        Bundle b = new Bundle();
        b.putString(ARG_TOPIC, topic);
        b.putInt(ARG_QOS, qos);
        f.setArguments(b);
        return f;
    }

    private String topic;
    private int qos;
    private RecyclerView recyclerView;
    private MessagesAdapter adapter;
    private LinearLayoutManager layoutManager;
    private final TopicMessageStore.Listener listener = item -> {
        if (!topic.equals(item.topic)) return;
        if (getActivity() == null) return;
        getActivity().runOnUiThread(() -> {
            boolean atBottom = isAtBottom();
            adapter.append(item);
            if (atBottom) recyclerView.scrollToPosition(adapter.getItemCount() - 1);
        });
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View v = inflater.inflate(R.layout.dialog_topic_messages, container, false);
        topic = getArguments() != null ? getArguments().getString(ARG_TOPIC) : "";
        qos = getArguments() != null ? getArguments().getInt(ARG_QOS, 0) : 0;

        TextView tvTitle = v.findViewById(R.id.tv_title);
        tvTitle.setText("主题：" + topic + "  (QoS:" + qos + ")");

        recyclerView = v.findViewById(R.id.recycler_messages);
        layoutManager = new LinearLayoutManager(getContext());
        layoutManager.setStackFromEnd(true);
        recyclerView.setLayoutManager(layoutManager);
        adapter = new MessagesAdapter();
        recyclerView.setAdapter(adapter);

        // 载入最近消息
        List<TopicMessageStore.MessageItem> init = TopicMessageStore.getInstance().getLast(topic, 20);
        adapter.setData(init);
        recyclerView.scrollToPosition(adapter.getItemCount() - 1);

        Button btnClear = v.findViewById(R.id.btn_clear);
        btnClear.setOnClickListener(view -> {
            TopicMessageStore.getInstance().clear(topic);
            adapter.setData(new ArrayList<>());
        });

        Button btnClose = v.findViewById(R.id.btn_close);
        btnClose.setOnClickListener(view -> dismiss());

        return v;
    }

    @Override
    public void onStart() {
        super.onStart();
        // 监听新消息
        TopicMessageStore.getInstance().addListener(topic, listener);
    }

    @Override
    public void onStop() {
        super.onStop();
        TopicMessageStore.getInstance().removeListener(topic, listener);
    }

    private boolean isAtBottom() {
        int lastVisible = layoutManager.findLastCompletelyVisibleItemPosition();
        return lastVisible == adapter.getItemCount() - 1 || adapter.getItemCount() <= 1;
    }

    private class MessagesAdapter extends RecyclerView.Adapter<MessagesAdapter.VH> {
        private final List<TopicMessageStore.MessageItem> data = new ArrayList<>();

        void setData(List<TopicMessageStore.MessageItem> list) {
            data.clear();
            if (list != null) data.addAll(list);
            notifyDataSetChanged();
        }

        void append(TopicMessageStore.MessageItem item) {
            data.add(item);
            notifyItemInserted(data.size() - 1);
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View item = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_topic_message, parent, false);
            return new VH(item);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            TopicMessageStore.MessageItem mi = data.get(position);
            holder.tvTime.setText(mi.timeText());
            holder.tvPayload.setText(mi.payload);
            holder.tvDir.setText(mi.direction == TopicMessageStore.Direction.RECV ? "收" : "发");
            holder.itemView.setOnLongClickListener(v -> {
                ClipboardManager cm = (ClipboardManager) v.getContext().getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("payload", mi.payload));
                return true;
            });
        }

        @Override
        public int getItemCount() { return data.size(); }

        class VH extends RecyclerView.ViewHolder {
            TextView tvTime, tvPayload, tvDir;
            VH(@NonNull View itemView) {
                super(itemView);
                tvTime = itemView.findViewById(R.id.tv_time);
                tvPayload = itemView.findViewById(R.id.tv_payload);
                tvDir = itemView.findViewById(R.id.tv_dir);
            }
        }
    }
}

