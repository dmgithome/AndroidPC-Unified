package com.hzmct.androidpc.review;

import static org.junit.Assert.*;

import android.content.Context;
import android.os.SystemClock;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.hzmct.androidpc.R;
import com.hzmct.androidpc.common.AndroidPCApplication;
import com.hzmct.androidpc.common.manager.SessionManager;
import com.hzmct.androidpc.common.model.UserInfo;
import com.hzmct.androidpc.common.model.UserRole;
import com.hzmct.androidpc.lock.util.SimpleMqttClientManager;
import com.hzmct.androidpc.main.MainActivity.HomeFragment;
import com.hzmct.androidpc.rfid.data.*;
import com.hzmct.androidpc.smartlock.ui.OfflineLogActivity;
import com.hzmct.androidpc.smartlock.util.OnlineEventLogger;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.*;
import java.net.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class TerminalStateTest {
    private final Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();

    private static View home(OfflineLogActivity a) {
        return a.getSupportFragmentManager().findFragmentByTag("reviewHome").requireView();
    }

    private static void mount(OfflineLogActivity a) {
        a.getSupportFragmentManager()
                .beginTransaction()
                .add(android.R.id.content, new HomeFragment(), "reviewHome")
                .commitNow();
    }

    @org.junit.After
    public void stopTestServices() {
        ctx.stopService(
                new android.content.Intent(
                        ctx, com.hzmct.androidpc.rfid.service.RfidMonitorService.class));
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    @Test
    public void homeUsesOneSnapshotForLabelsAndLights() throws Exception {
        Field m = AndroidPCApplication.class.getDeclaredField("mqttClientManager");
        m.setAccessible(true);
        AndroidPCApplication app = (AndroidPCApplication) ctx.getApplicationContext();
        Object original = m.get(app);
        java.util.concurrent.atomic.AtomicBoolean connected =
                new java.util.concurrent.atomic.AtomicBoolean(true);
        try (ActivityScenario<OfflineLogActivity> screen =
                ActivityScenario.launch(OfflineLogActivity.class)) {
            screen.onActivity(
                    a -> {
                        try {
                            m.set(
                                    app,
                                    new SimpleMqttClientManager(null) {
                                        @Override
                                        public boolean isConnected() {
                                            return connected.get();
                                        }
                                    });
                        } catch (Exception e) {
                            throw new AssertionError(e);
                        }
                        ctx.getSharedPreferences("SmartLockPrefs", 0)
                                .edit()
                                .putString("gateway_id", "test-gw")
                                .remove("gateway_online")
                                .remove("lock_online")
                                .apply();
                        OnlineEventLogger log = OnlineEventLogger.get(ctx);
                        log.logGateway(true, "review", "test-gw", "test-lock");
                        log.logLock(true, "review", "test-gw", "test-lock");
                        log.logMqtt(true, "review");
                        mount(a);
                    });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            screen.onActivity(
                    a -> {
                        View v = home(a);
                        String label =
                                ((TextView) v.findViewById(R.id.tv_smart_lock_status))
                                        .getText()
                                        .toString();
                        int light =
                                ((ImageView) v.findViewById(R.id.status_smart_lock))
                                        .getImageTintList()
                                        .getDefaultColor();

                        assertTrue(label.contains(a.getString(R.string.status_gateway_online)));
                        assertTrue(label.contains(a.getString(R.string.status_lock_online)));
                        assertEquals(a.getColor(android.R.color.holo_green_dark), light);
                    });
            screen.onActivity(
                    a -> {
                        connected.set(false);
                        OnlineEventLogger.get(ctx).logMqtt(false, "disconnect");
                    });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            screen.onActivity(
                    a -> {
                        View v = home(a);
                        String label =
                                ((TextView) v.findViewById(R.id.tv_mqtt_status))
                                        .getText()
                                        .toString();
                        int light =
                                ((ImageView) v.findViewById(R.id.status_mqtt))
                                        .getImageTintList()
                                        .getDefaultColor();
                        assertEquals(a.getString(R.string.mqtt_disconnected), label);
                        assertEquals(a.getColor(android.R.color.holo_red_dark), light);
                    });
        } finally {
            m.set(app, original);
        }
    }

    @Test
    public void unreadCountUpdatesWhileHomeIsVisible() throws Exception {
        AbnormalLogRepository db = new AbnormalLogRepository(ctx);
        db.deleteAll();
        try (ActivityScenario<OfflineLogActivity> screen =
                ActivityScenario.launch(OfflineLogActivity.class)) {
            screen.onActivity(TerminalStateTest::mount);
            AtomicReference<String> label = new AtomicReference<>();
            long start = SystemClock.elapsedRealtime();
            do {
                screen.onActivity(
                        a ->
                                label.set(
                                        ((TextView) home(a).findViewById(R.id.tv_abnormal_unread))
                                                .getText()
                                                .toString()));
                if (label.get().contains("0")) break;
                SystemClock.sleep(40);
            } while (SystemClock.elapsedRealtime() - start < 2500);
            assertTrue(label.get().contains("0"));
            AbnormalRecord r = new AbnormalRecord();
            r.batchId = 1;
            r.timestamp = System.currentTimeMillis();
            r.rfid = "fixture";
            r.action = AbnormalRecord.ActionGuess.TAKE;
            r.errorType = AbnormalRecord.ErrorType.TAKELIST_EVENT;
            r.unread = true;
            db.add(r);
            SystemClock.sleep(1100);
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            screen.onActivity(
                    a ->
                            label.set(
                                    ((TextView) home(a).findViewById(R.id.tv_abnormal_unread))
                                            .getText()
                                            .toString()));
            assertEquals(1, db.unreadCount());
            assertTrue(label.get().contains("1"));
            db.markAllRead();
            SystemClock.sleep(350);
            screen.onActivity(
                    a ->
                            assertTrue(
                                    ((TextView) home(a).findViewById(R.id.tv_abnormal_unread))
                                            .getText()
                                            .toString()
                                            .contains("0")));
        }
    }

    @Test
    public void initialConnectionFailureRetriesUntilBrokerReturns() throws Exception {
        int port;
        try (ServerSocket reserve = new ServerSocket(0, 2, InetAddress.getByName("127.0.0.1"))) {
            port = reserve.getLocalPort();
        }
        CountDownLatch failed = new CountDownLatch(1);
        SimpleMqttClientManager mqtt =
                new SimpleMqttClientManager(
                        new SimpleMqttClientManager.MqttCallback() {
                            public void onConnected() {}

                            public void onMessageReceived(String t, String x) {}

                            public void onDisconnected() {}

                            public void onError(String x) {
                                failed.countDown();
                            }

                            public void onSubscribeSuccess(String t, int q) {}

                            public void onUnsubscribeSuccess(String t) {}
                        });
        mqtt.setConnectionConfig("tcp://127.0.0.1:" + port, "", "", false, 10, 1);
        mqtt.connectToBroker();
        assertTrue(failed.await(6, TimeUnit.SECONDS));
        try (ServerSocket available =
                new ServerSocket(port, 2, InetAddress.getByName("127.0.0.1"))) {
            available.setSoTimeout(11000);
            try (Socket connection = available.accept()) {
                connection.setSoTimeout(3000);
                java.io.DataInputStream input =
                        new java.io.DataInputStream(connection.getInputStream());
                assertEquals(0x10, input.readUnsignedByte());
                int size = 0, multiplier = 1, next;
                do {
                    next = input.readUnsignedByte();
                    size += (next & 127) * multiplier;
                    multiplier *= 128;
                } while ((next & 128) != 0);
                input.readFully(new byte[size]);
                connection.getOutputStream().write(new byte[] {0x20, 2, 0, 0});
                long end = SystemClock.elapsedRealtime() + 4500;
                while (!mqtt.isConnected() && SystemClock.elapsedRealtime() < end)
                    SystemClock.sleep(20);
                assertTrue(mqtt.isConnected());
            } finally {
                mqtt.disconnect();
            }
        }
    }

    @Test
    public void diagnosticClientDisconnectDoesNotChangeTerminalStatus() throws Exception {
        OnlineEventLogger log = OnlineEventLogger.get(ctx);
        boolean original = log.isMqttOnline();
        log.logMqtt(true, "test-confirmation");
        SimpleMqttClientManager diagnostic = new SimpleMqttClientManager(null);
        try {
            diagnostic.disconnect();
            java.lang.reflect.Field executor =
                    SimpleMqttClientManager.class.getDeclaredField("scheduler");
            executor.setAccessible(true);
            ((java.util.concurrent.ExecutorService) executor.get(diagnostic))
                    .submit(() -> {})
                    .get(2, TimeUnit.SECONDS);
            assertTrue(log.isMqttOnline());
        } finally {
            log.logMqtt(original, "test-finished");
        }
    }

    @Test
    public void terminalUsesHandheldFormatter() {
        String id = "123456789012345678";
        assertEquals(id, com.pda.hcw.rfid.EpcFormatter.normalizeOnReceive("000000" + id));
        assertEquals(id, com.pda.hcw.rfid.EpcFormatter.normalizeOnReceive(id + "00"));
    }

    @Test
    public void restoredSessionUsesRecentActivity() throws Exception {
        android.content.SharedPreferences prefs = ctx.getSharedPreferences("settings_prefs", 0);
        boolean hadTimeout = prefs.contains("session_timeout_ms");
        long previous = prefs.getLong("session_timeout_ms", 900000);
        prefs.edit().putLong("session_timeout_ms", 2200L).commit();
        Constructor<SessionManager> constructor =
                SessionManager.class.getDeclaredConstructor(Context.class);
        constructor.setAccessible(true);
        SessionManager live = constructor.newInstance(ctx);
        try {
            live.startLocalSession(
                    new UserInfo("review-user", "review-user", "测试操作员", UserRole.OPERATOR));
            assertTrue(live.isSessionActive());
            SystemClock.sleep(1600);
            live.updateActivity();
            SystemClock.sleep(850);
            long remaining = live.getRemainingTime();
            assertTrue(remaining > 600L);
            SessionManager restored = constructor.newInstance(ctx);
            assertTrue(restored.isSessionActive());
            restored.endSession("测试结束");

        } finally {
            live.endSession("test complete");
            android.content.SharedPreferences.Editor restore = prefs.edit();
            if (hadTimeout) restore.putLong("session_timeout_ms", previous);
            else restore.remove("session_timeout_ms");
            restore.commit();
        }
    }
}
