package com.hzmct.androidpc.nfc;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.hzmct.androidpc.common.manager.SessionManager;
import com.hzmct.androidpc.common.model.UserInfo;
import com.hzmct.androidpc.common.model.UserRole;
import com.hzmct.androidpc.common.network.NetworkAuthService;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.*;
import static org.junit.Assert.assertEquals;

@RunWith(AndroidJUnit4.class)
public class NfcAuthenticationTest {
    @Test public void anExistingSessionAndVerificationSettingStillMakeOnlyOneAuthenticationRequest() throws Exception {
        Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
        NetworkAuthService auth = NetworkAuthService.getInstance(ctx);
        Field client = NetworkAuthService.class.getDeclaredField("httpClient");
        client.setAccessible(true);
        OkHttpClient previous = (OkHttpClient) client.get(auth);
        AtomicInteger requests = new AtomicInteger();
        OkHttpClient isolated = new OkHttpClient.Builder().addInterceptor(chain -> {
            requests.incrementAndGet();
            return new Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200)
                    .message("test").body(ResponseBody.create("{\"status\":403}",MediaType.get("application/json"))).build();
        }).build();
        android.content.SharedPreferences prefs = ctx.getSharedPreferences("SmartLockPrefs",0);
        boolean verifyBefore = prefs.getBoolean("open_on_card_verify_success",false);
        try {
            client.set(auth,isolated);
            prefs.edit().putBoolean("open_on_card_verify_success",true).commit();
            SessionManager.getInstance(ctx).startSession(new UserInfo("test","test","测试",UserRole.OPERATOR,"test","session"));
            Method process = NFCLoginManager.class.getDeclaredMethod("processNFCLogin",String.class);
            process.setAccessible(true);
            process.invoke(NFCLoginManager.getInstance(ctx),"12345678");
            Field executor = NetworkAuthService.class.getDeclaredField("executorService");
            executor.setAccessible(true);
            ((ExecutorService)executor.get(auth)).submit(() -> {}).get(5,TimeUnit.SECONDS);
            assertEquals(1,requests.get());
        } finally {
            prefs.edit().putBoolean("open_on_card_verify_success",verifyBefore).commit();
            client.set(auth,previous);
            SessionManager.getInstance(ctx).endSession("测试结束");
        }
    }
}
