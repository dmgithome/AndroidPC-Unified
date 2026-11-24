package com.hzmct.androidpc.rfid.service;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.gg.reader.api.protocol.gx.MsgAppGetGpiState;
import com.gg.reader.api.protocol.gx.MsgAppGetBaseVersion;
import com.hzmct.androidpc.R;
import com.hzmct.androidpc.main.MainActivity.HomeFragment;
import com.hzmct.androidpc.rfid.settings.RfidSettings;
import com.hzmct.androidpc.smartlock.ui.OfflineLogActivity;
import java.io.DataInputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import com.hzmct.androidpc.settings.AlertSettings;
import com.hzmct.androidpc.smartlock.util.OnlineEventLogger;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class HomeRfidStartupTest {
    private Context context;
    private RfidSettings settings;
    private SharedPreferences history;
    private ActivityScenario<OfflineLogActivity> screen;
    private ServerSocket reader;
    private int savedDelay;
    private int savedHeartbeat;
    private boolean savedSound;
    private boolean savedBanner;
    private boolean savedEnabled;
    private String savedHost;
    private int savedPort;

    @Before public void openHome() throws Exception {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        settings = new RfidSettings(context);
        history = context.getSharedPreferences("OnlineStatePrefs", Context.MODE_PRIVATE);
        savedEnabled = settings.isMonitorEnabled();
        savedHost = settings.getDeviceIp();
        savedPort = settings.getDevicePort();
        AlertSettings alerts = new AlertSettings(context);
        savedDelay = alerts.getOfflineAlertDelaySec();
        savedHeartbeat = alerts.getRfidHeartbeatIntervalSec();
        savedSound = alerts.isSoundEnabled();
        savedBanner = alerts.isBannerEnabled();
        alerts.setSoundEnabled(false);
        alerts.setBannerEnabled(true);
        alerts.setOfflineAlertDelaySec(0);
        alerts.setRfidHeartbeatIntervalSec(5);
        // 让网关维持离线，验证横幅列举的设备，即使读写器还在检测中。
        history.edit().putBoolean("gateway_online", false).putLong("muted_event_seq", 0).apply();
        OnlineEventLogger.get(context).refreshAlert();
        reader = openReader(0);
        // 首个界面带有首页和日志页，两者在同一个界面生命周期中接收状态变化。
        settings.setMonitorEnabled(false);
        screen = ActivityScenario.launch(OfflineLogActivity.class);
        screen.onActivity(activity -> activity.getSupportFragmentManager().beginTransaction()
                .add(android.R.id.content, new HomeFragment(), "home").commitNow());
    }

    private ServerSocket openReader(int port) throws Exception {
        ServerSocket socket = new ServerSocket(port, 1, InetAddress.getByName("127.0.0.1"));
        socket.setSoTimeout(9000);
        return socket;
    }

    private void configure(int port) {
        screen.onActivity(activity -> {
            settings.setDeviceIp("127.0.0.1");
            settings.setDevicePort(port);
            settings.setMonitorEnabled(true);
        });
    }

    private void startMonitoring() {
        screen.onActivity(activity -> activity.startForegroundService(new Intent(activity, RfidMonitorService.class)));
    }

    @After public void closeHome() throws Exception {
        settings.setMonitorEnabled(false);
        context.stopService(new Intent(context, RfidMonitorService.class));
        if (reader != null) reader.close();
        if (screen != null) screen.close();
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        settings.setDeviceIp(savedHost);
        settings.setDevicePort(savedPort);
        settings.setMonitorEnabled(savedEnabled);
        AlertSettings alerts = new AlertSettings(context);
        alerts.setOfflineAlertDelaySec(savedDelay);
        alerts.setRfidHeartbeatIntervalSec(savedHeartbeat);
        alerts.setSoundEnabled(savedSound);
        alerts.setBannerEnabled(savedBanner);
    }

    private View home(OfflineLogActivity activity) {
        return activity.getSupportFragmentManager().findFragmentByTag("home").requireView();
    }

    private void checkStatus(String label, int color) {
        AtomicReference<String> actual = new AtomicReference<>();
        long end = SystemClock.elapsedRealtime() + 6500;
        do {
            screen.onActivity(activity -> {
                View home = home(activity);
                TextView status = home.findViewById(R.id.tv_rfid_status);
                ImageView dot = home.findViewById(R.id.status_rfid);
                if (!status.isLaidOut() || status.isLayoutRequested()) {
                    actual.set("等待状态行完成布局");
                    return;
                }
                actual.set(status.getText().toString());
                if (actual.get().equals("RFID 状态：" + label)) {
                    assertTrue("RFID 状态行被卡片裁切", status.getHeight() >= status.getLineHeight());
                    TextView logStatus = activity.findViewById(R.id.tv_rfid_status);
                    assertEquals("状态：" + label, logStatus.getText().toString());
                    assertEquals(activity.getColor(color), status.getCurrentTextColor());
                    assertEquals(activity.getColor(color), dot.getImageTintList().getDefaultColor());
                }
            });
            if (actual.get().equals("RFID 状态：" + label)) return;
            SystemClock.sleep(30);
        } while (SystemClock.elapsedRealtime() < end);
        assertEquals("RFID 状态：" + label, actual.get());
    }

    private void awaitQuery(Socket socket) throws Exception {
        socket.setSoTimeout(4000);
        byte[] query = new MsgAppGetGpiState().toBytes();
        byte[] request = new byte[query.length];
        DataInputStream input = new DataInputStream(socket.getInputStream());
        MsgAppGetBaseVersion version = new MsgAppGetBaseVersion();
        byte[] versionQuery = version.toBytes();
        input.readFully(request);
        // SDK 在连接空闲时也会读取版本号。
        while (Arrays.equals(request, versionQuery)) {
            version.setBaseVersions("1.0");
            version.ackPack();
            socket.getOutputStream().write(version.toBytes());
            input.readFully(request);
        }
        assertArrayEquals(query, request);
    }

    private void reply(Socket socket) throws Exception {
        MsgAppGetGpiState response = new MsgAppGetGpiState();
        response.getHpGpiState().put(1, 0);
        response.ackPack();
        socket.getOutputStream().write(response.toBytes());
    }

    private void checkBanner(boolean listsReader) {
        screen.onActivity(activity -> {
            View root = home(activity);
            assertEquals(View.VISIBLE, root.findViewById(R.id.banner_offline).getVisibility());
            TextView banner = root.findViewById(R.id.tv_offline_summary);
            assertEquals(banner.getText().toString(), listsReader, banner.getText().toString().contains("RFID"));
        });
    }

    @Test public void priorOfflineAndLiveReaderUpdateTheVisibleHome() throws Exception {
        history.edit().putBoolean("rfid_online", false).apply();
        configure(reader.getLocalPort());
        checkStatus("检测中", android.R.color.darker_gray);
        checkBanner(false);
        startMonitoring();
        try (Socket connection = reader.accept()) {
            awaitQuery(connection);
            checkStatus("检测中", android.R.color.darker_gray);
            reply(connection);
            checkStatus("在线", android.R.color.holo_green_dark);
            checkBanner(false);
        }
    }

    @Test public void priorOnlineAndSilentReaderProduceAConfirmedOfflineAlert() throws Exception {
        // 包括旧版本保存在磁盘上的、因校时而位于未来的读卡时间。
        history.edit().putBoolean("rfid_online", true)
                .putLong("rfid_last_seen_ms", System.currentTimeMillis() + 86_400_000L).apply();
        configure(reader.getLocalPort());
        checkStatus("检测中", android.R.color.darker_gray);
        startMonitoring();
        try (Socket connection = reader.accept()) {
            awaitQuery(connection);
            checkStatus("检测中", android.R.color.darker_gray);
            checkStatus("离线", android.R.color.holo_red_dark);
            checkBanner(true);
            long firstFailure = history.getLong("offline_event_seq", 0);
            startMonitoring();
            awaitQuery(connection);
            reply(connection);
            checkStatus("在线", android.R.color.holo_green_dark);
            assertEquals(firstFailure, history.getLong("offline_event_seq", 0));
        }
    }

    @Test public void refusedConnectionRecoversOnHeartbeatWithoutReopeningHome() throws Exception {
        int port = reader.getLocalPort();
        reader.close();
        history.edit().remove("rfid_online").apply();
        configure(port);
        startMonitoring();
        checkStatus("离线", android.R.color.holo_red_dark);
        assertTrue(history.contains("rfid_online"));
        assertFalse(history.getBoolean("rfid_online", true));
        try (ServerSocket recovered = openReader(port); Socket connection = recovered.accept()) {
            awaitQuery(connection);
            reply(connection);
            checkStatus("在线", android.R.color.holo_green_dark);
        }
    }

    @Test public void disabledAndMissingReaderStayOutOfOtherDevicesAlert() {
        history.edit().putBoolean("rfid_online", false).apply();
        checkStatus("监控已停用", android.R.color.darker_gray);
        checkBanner(false);
        screen.onActivity(activity -> {
            settings.setDeviceIp("");
            settings.setMonitorEnabled(true);
        });
        checkStatus("未配置读写器", android.R.color.darker_gray);
        checkBanner(false);
        configure(65536);
        checkStatus("未配置读写器", android.R.color.darker_gray);
        checkBanner(false);
    }

    @Test public void lateReplyFromPreviousAddressCannotMarkTheNewReaderOnline() throws Exception {
        history.edit().putBoolean("rfid_online", false).apply();
        configure(reader.getLocalPort());
        startMonitoring();
        try (Socket first = reader.accept(); ServerSocket replacement = openReader(0)) {
            awaitQuery(first);
            configure(replacement.getLocalPort());
            reply(first);
            startMonitoring();
            try (Socket second = replacement.accept()) {
                awaitQuery(second);
                checkStatus("检测中", android.R.color.darker_gray);
                assertFalse(history.getBoolean("rfid_online", true));
                reply(second);
                checkStatus("在线", android.R.color.holo_green_dark);
            }
        }
    }

}
