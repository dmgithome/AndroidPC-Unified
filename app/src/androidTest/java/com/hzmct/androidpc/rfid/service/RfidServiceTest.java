package com.hzmct.androidpc.rfid.service;

import android.app.Service;
import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.hzmct.androidpc.rfid.settings.RfidSettings;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class RfidServiceTest {
    private static Field field(String name) throws Exception {
        Field f = RfidMonitorService.class.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
    @Test public void disabledServiceDoesNotStartHeartbeatOrConnect() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        RfidSettings settings = new RfidSettings(context);
        boolean original = settings.isMonitorEnabled();
        try {
            settings.setMonitorEnabled(false);
            RfidMonitorService service = new RfidMonitorService();
            field("settings").set(service,settings);
            assertEquals(Service.START_NOT_STICKY,service.onStartCommand(null,0,1));
            assertNull(field("pingScheduler").get(service));
            Method heartbeat = RfidMonitorService.class.getDeclaredMethod("rfidHeartbeatProbe");
            heartbeat.setAccessible(true);
            heartbeat.invoke(service);
        } finally { settings.setMonitorEnabled(original); }
    }
}
