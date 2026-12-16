package com.hzmct.androidpc.rfid.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.hzmct.androidpc.R;
import com.hzmct.androidpc.rfid.data.AbnormalRecord;
import com.hzmct.androidpc.rfid.network.StockApiClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class AbnormalRecordAdapter extends RecyclerView.Adapter<AbnormalRecordAdapter.VH> {
    private final List<AbnormalRecord> data = new ArrayList<>();
    private final Map<String, StockApiClient.ConsumableMeta> metaCache = new HashMap<>();
    private final SimpleDateFormat sdf = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault());

    public void setData(List<AbnormalRecord> list) {
        data.clear();
        if (list != null) data.addAll(list);
        notifyDataSetChanged();
    }

    /** 合并异步按 RFID 补查到的耗材基础信息并刷新列表展示。 */
    public void updateMetadata(Map<String, StockApiClient.ConsumableMeta> extra) {
        if (extra == null || extra.isEmpty()) return;
        boolean changed = false;
        for (Map.Entry<String, StockApiClient.ConsumableMeta> e : extra.entrySet()) {
            if (e.getKey() != null && e.getValue() != null && e.getValue().hasDisplayInfo()) {
                metaCache.put(e.getKey(), e.getValue());
                changed = true;
            }
        }
        if (changed) notifyDataSetChanged();
    }

    /** 从本地 detailJson 解析耗材基础信息（同时兼容新版单条 JSON 与旧版整批 rawJson）。 */
    public static StockApiClient.ConsumableMeta extractLocalMeta(AbnormalRecord r) {
        if (r == null || r.detailJson == null || r.detailJson.trim().isEmpty()) return null;
        try {
            JSONObject root = new JSONObject(r.detailJson);
            // 1. 新版单条结构：直接含 name/spec/code/manufacturer
            StockApiClient.ConsumableMeta direct = StockApiClient.ConsumableMeta.fromJson(root, r.rfid);
            if (direct != null && direct.hasDisplayInfo()) return direct;
            // 2. 兼容旧版：detailJson 存了整批接口响应 { data: { inStockList: [...] } }
            JSONObject dataObj = root.optJSONObject("data");
            if (dataObj != null && r.rfid != null && !r.rfid.isEmpty()) {
                for (String key : new String[]{"inStockList", "takenList", "consumedList", "usedReturnList"}) {
                    JSONArray arr = dataObj.optJSONArray(key);
                    if (arr == null) continue;
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject item = arr.optJSONObject(i);
                        if (item != null && r.rfid.equals(item.optString("rfid", ""))) {
                            StockApiClient.ConsumableMeta found = StockApiClient.ConsumableMeta.fromJson(item, r.rfid);
                            if (found != null && found.hasDisplayInfo()) return found;
                        }
                    }
                }
            }
        } catch (Exception ignore) {}
        return null;
    }

    private String formatInfoText(AbnormalRecord r) {
        String rfid = (r.rfid != null && !r.rfid.isEmpty()) ? r.rfid : "";
        StockApiClient.ConsumableMeta meta = extractLocalMeta(r);
        if (meta == null && !rfid.isEmpty()) {
            meta = metaCache.get(rfid);
        }
        if (meta == null || !meta.hasDisplayInfo()) {
            return !rfid.isEmpty() ? ("院内码: " + rfid) : "批次: 见详情";
        }
        StringBuilder sb = new StringBuilder();
        if (!meta.name.isEmpty()) {
            sb.append(meta.name);
            if (!meta.spec.isEmpty()) sb.append("  (").append(meta.spec).append(")");
        } else if (!meta.spec.isEmpty()) {
            sb.append(meta.spec);
        }
        List<String> extras = new ArrayList<>();
        if (!meta.code.isEmpty()) extras.add("编码: " + meta.code);
        if (!meta.manufacturer.isEmpty()) extras.add("厂家: " + meta.manufacturer);
        if (!meta.batch.isEmpty()) extras.add("批号: " + meta.batch);
        if (!meta.unit.isEmpty()) extras.add("单位: " + meta.unit);
        if (!extras.isEmpty()) {
            if (sb.length() > 0) sb.append('\n');
            for (int i = 0; i < extras.size(); i++) {
                if (i > 0) sb.append(" · ");
                sb.append(extras.get(i));
            }
        }
        if (!rfid.isEmpty()) {
            if (sb.length() > 0) sb.append('\n');
            sb.append("院内码: ").append(rfid);
        }
        return sb.toString();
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
        h.info.setText(formatInfoText(r));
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
