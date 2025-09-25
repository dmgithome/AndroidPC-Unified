package com.hzmct.androidpc.rfid.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.hzmct.androidpc.R;
import com.hzmct.androidpc.rfid.data.AbnormalBatch;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class AbnormalBatchAdapter extends RecyclerView.Adapter<AbnormalBatchAdapter.VH> {
    public interface Listener {
        void onDetail(long batchId, long timeStart, long timeEnd);
        void onMarkRead(long batchId);
        void onDelete(long batchId);
    }

    private final List<AbnormalBatch> data = new ArrayList<>();
    private Listener listener;
    private final SimpleDateFormat sdfTime = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());

    public void setListener(Listener l) { this.listener = l; }

    public void setData(List<AbnormalBatch> list) {
        data.clear();
        if (list != null) data.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_abnormal_batch, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        AbnormalBatch b = data.get(position);
        long ts = b.timeEnd > 0 ? b.timeEnd : (b.timeStart > 0 ? b.timeStart : 0);
        String title = ts > 0 ? sdfTime.format(new Date(ts)) : "";
        h.title.setText(title);
        h.status.setText("未读 " + b.unreadCount + " / " + b.total);
        h.unreadDot.setVisibility(b.unreadCount > 0 ? View.VISIBLE : View.INVISIBLE);

        h.take.setText("未取用[" + b.countTake + "]");
        h.notin.setText("未入库[" + b.countNotIn + "]");
        h.timeout.setText("网络超时[" + b.countTimeout + "]");
        h.other.setText("其他[" + b.countOther + "]");

        View.OnClickListener toDetail = v -> { if (listener != null) listener.onDetail(b.batchId, b.timeStart, b.timeEnd); };
        h.itemView.setOnClickListener(toDetail);
        h.btnDetail.setOnClickListener(toDetail);
        h.btnMarkRead.setOnClickListener(v -> { if (listener != null) listener.onMarkRead(b.batchId); });
        h.btnDelete.setOnClickListener(v -> { if (listener != null) listener.onDelete(b.batchId); });
    }

    @Override
    public int getItemCount() { return data.size(); }

    static class VH extends RecyclerView.ViewHolder {
        TextView title, status, take, notin, timeout, other; View unreadDot; Button btnDetail, btnMarkRead, btnDelete;
        VH(@NonNull View itemView) {
            super(itemView);
            title = itemView.findViewById(R.id.tv_title);
            status = itemView.findViewById(R.id.tv_status);
            take = itemView.findViewById(R.id.tv_take);
            notin = itemView.findViewById(R.id.tv_notin);
            timeout = itemView.findViewById(R.id.tv_timeout);
            other = itemView.findViewById(R.id.tv_other);
            unreadDot = itemView.findViewById(R.id.view_unread_dot);
            btnDetail = itemView.findViewById(R.id.btn_detail);
            btnMarkRead = itemView.findViewById(R.id.btn_mark_read);
            btnDelete = itemView.findViewById(R.id.btn_delete);
        }
    }
}
