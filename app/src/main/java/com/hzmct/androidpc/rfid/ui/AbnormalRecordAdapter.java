package com.hzmct.androidpc.rfid.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.hzmct.androidpc.R;
import com.hzmct.androidpc.rfid.data.AbnormalRecord;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class AbnormalRecordAdapter extends RecyclerView.Adapter<AbnormalRecordAdapter.VH> {
    private final List<AbnormalRecord> data = new ArrayList<>();
    private final SimpleDateFormat sdf = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault());

    public void setData(List<AbnormalRecord> list) {
        data.clear();
        if (list != null) data.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_abnormal_record, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        AbnormalRecord r = data.get(position);
        h.title.setText(r.title == null || r.title.isEmpty() ? "异常" : r.title);
        String info = r.rfid != null && !r.rfid.isEmpty() ? r.rfid : "批次: 见详情";
        h.info.setText(info);
        h.time.setText(sdf.format(new Date(r.timestamp)));
        h.unread.setVisibility(r.unread ? View.VISIBLE : View.GONE);

        int color;
        if ("网络超时".equals(r.title)) color = android.R.color.holo_red_dark;
        else if ("未取用".equals(r.title)) color = android.R.color.holo_orange_dark;
        else if ("未入库".equals(r.title)) color = android.R.color.holo_blue_dark;
        else color = android.R.color.darker_gray;
        h.title.setTextColor(h.itemView.getResources().getColor(color));
    }

    @Override
    public int getItemCount() { return data.size(); }

    static class VH extends RecyclerView.ViewHolder {
        TextView title, info, time, unread;
        VH(@NonNull View itemView) {
            super(itemView);
            title = itemView.findViewById(R.id.tv_title);
            info = itemView.findViewById(R.id.tv_info);
            time = itemView.findViewById(R.id.tv_time);
            unread = itemView.findViewById(R.id.tv_unread);
        }
    }
}

