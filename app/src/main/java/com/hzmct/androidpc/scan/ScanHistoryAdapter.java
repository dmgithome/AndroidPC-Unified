package com.hzmct.androidpc.scan;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;
import com.hzmct.androidpc.R;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 扫码历史记录适配器
 * 
 * 功能：
 * 1. 显示扫码历史记录
 * 2. 提供记录选择功能
 * 3. 支持历史记录清除
 */
public class ScanHistoryAdapter extends RecyclerView.Adapter<ScanHistoryAdapter.ScanHistoryViewHolder> {
    
    private List<ScanHistoryItem> historyItems;
    private SimpleDateFormat timeFormat;
    
    public ScanHistoryAdapter(List<String> scanResults) {
        this.historyItems = new ArrayList<>();
        this.timeFormat = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());
        
        // 转换字符串为历史记录项
        updateHistory(scanResults);
    }
    
    /**
     * 更新历史记录
     */
    public void updateHistory(List<String> scanResults) {
        historyItems.clear();
        
        if (scanResults != null) {
            for (String result : scanResults) {
                historyItems.add(new ScanHistoryItem(result, new Date()));
            }
        }
        
        notifyDataSetChanged();
    }
    
    @NonNull
    @Override
    public ScanHistoryViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_scan_history, parent, false);
        return new ScanHistoryViewHolder(view);
    }
    
    @Override
    public void onBindViewHolder(@NonNull ScanHistoryViewHolder holder, int position) {
        ScanHistoryItem item = historyItems.get(position);
        
        holder.bind(item);
    }
    
    @Override
    public int getItemCount() {
        return historyItems.size();
    }
    
    /**
     * 获取指定位置的扫码结果
     */
    public String getScanResult(int position) {
        if (position >= 0 && position < historyItems.size()) {
            return historyItems.get(position).getResult();
        }
        return null;
    }
    
    /**
     * 清除所有历史记录
     */
    public void clearHistory() {
        historyItems.clear();
        notifyDataSetChanged();
    }
    
    /**
     * 扫码历史记录项
     */
    public static class ScanHistoryItem {
        private String result;
        private Date timestamp;
        
        public ScanHistoryItem(String result, Date timestamp) {
            this.result = result;
            this.timestamp = timestamp;
        }
        
        public String getResult() {
            return result;
        }
        
        public Date getTimestamp() {
            return timestamp;
        }
        
        public String getFormattedTime() {
            return new SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                    .format(timestamp);
        }
    }
    
    /**
     * 扫码历史记录视图持有者
     */
    public static class ScanHistoryViewHolder extends RecyclerView.ViewHolder {
        
        private MaterialCardView cardView;
        private TextView tvResult;
        private TextView tvTime;
        private TextView tvIndex;
        
        public ScanHistoryViewHolder(@NonNull View itemView) {
            super(itemView);
            
            cardView = (MaterialCardView) itemView;
            tvResult = itemView.findViewById(R.id.tv_scan_result);
            tvTime = itemView.findViewById(R.id.tv_scan_time);
            tvIndex = itemView.findViewById(R.id.tv_scan_index);
        }
        
        /**
         * 绑定数据到视图
         */
        public void bind(ScanHistoryItem item) {
            // 设置索引
            tvIndex.setText(String.format("%02d", getAdapterPosition() + 1));
            
            // 设置扫码结果
            tvResult.setText(item.getResult());
            
            // 设置时间
            tvTime.setText(item.getFormattedTime());
            
            // 设置点击事件
            cardView.setOnClickListener(v -> {
                // 可以在这里处理点击事件，比如复制结果
                android.content.ClipboardManager clipboard = 
                    (android.content.ClipboardManager) itemView.getContext()
                        .getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                android.content.ClipData clip = android.content.ClipData
                    .newPlainText("扫码结果", item.getResult());
                clipboard.setPrimaryClip(clip);
                
                android.widget.Toast.makeText(itemView.getContext(), 
                    "已复制到剪贴板", android.widget.Toast.LENGTH_SHORT).show();
            });
        }
    }
}