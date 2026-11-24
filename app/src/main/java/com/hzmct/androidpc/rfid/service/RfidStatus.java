package com.hzmct.androidpc.rfid.service;

import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.annotation.StringRes;

import com.hzmct.androidpc.R;

public enum RfidStatus {
    CHECKING(R.string.rfid_checking, android.R.color.darker_gray),
    ONLINE(R.string.rfid_online, android.R.color.holo_green_dark),
    OFFLINE(R.string.rfid_offline, android.R.color.holo_red_dark),
    DISABLED(R.string.rfid_disabled, android.R.color.darker_gray),
    UNCONFIGURED(R.string.rfid_unconfigured, android.R.color.darker_gray);

    @StringRes private final int label;
    @ColorRes public final int color;

    RfidStatus(@StringRes int label, @ColorRes int color) {
        this.label = label;
        this.color = color;
    }

    public void render(TextView view, @StringRes int format) {
        view.setText(view.getResources().getString(format, view.getResources().getString(label)));
        view.setTextColor(view.getContext().getColor(color));
    }
}
