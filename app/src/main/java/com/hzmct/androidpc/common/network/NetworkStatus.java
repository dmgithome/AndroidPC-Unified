package com.hzmct.androidpc.common.network;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;

/**
 * 基于 NetworkCapabilities 的网络可用性判定工具。
 */
public final class NetworkStatus {
    private NetworkStatus() {}

    /**
     * 是否具备可用的互联网连接。
     * 优先要求 VALIDATED；若不可得，则回退检查 INTERNET 能力与常见传输。
     */
    public static boolean isInternetAvailable(Context ctx) {
        if (ctx == null) return false;
        ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return false;
        Network active = cm.getActiveNetwork();
        if (active == null) return false;
        NetworkCapabilities caps = cm.getNetworkCapabilities(active);
        if (caps == null) return false;
        if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return true;
        boolean internet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        boolean transport = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                || caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
        return internet && transport;
    }
}

