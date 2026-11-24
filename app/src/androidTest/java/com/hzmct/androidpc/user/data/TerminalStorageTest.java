package com.hzmct.androidpc.user.data;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.hzmct.androidpc.common.manager.SessionManager;
import com.hzmct.androidpc.common.model.UserInfo;
import com.hzmct.androidpc.common.model.UserRole;
import com.hzmct.androidpc.rfid.data.AbnormalLogRepository;
import com.hzmct.androidpc.rfid.data.AbnormalRecord;
import com.hzmct.androidpc.rfid.settings.RfidSettings;
import com.hzmct.androidpc.smartlock.util.OnlineEventLogger;
import com.hzmct.androidpc.user.model.LocalUser;
import com.hzmct.androidpc.user.model.LocalUser.Grant;
import com.hzmct.androidpc.user.model.LocalUser.Kind;
import java.io.File;
import java.nio.file.Files;
import java.util.concurrent.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class TerminalStorageTest {
    // 每次运行使用独立的测试文件、数据库和首选项。
    private final Context ctx = new android.content.ContextWrapper(
            InstrumentationRegistry.getInstrumentation().getTargetContext()) {
        private final String prefix = "regression_" + java.util.UUID.randomUUID() + "_";
        @Override public Context getApplicationContext() { return this; }
        @Override public SharedPreferences getSharedPreferences(String name, int mode) {
            return super.getSharedPreferences(prefix + name, mode);
        }
        @Override public File getDatabasePath(String name) { return super.getDatabasePath(prefix + name); }
        @Override public File getFilesDir() {
            File dir = new File(super.getCacheDir(),prefix);
            dir.mkdirs();
            return dir;
        }
    };

    @Test public void pendingRevocationSurvivesPartialConfirmationAndRebinding() throws Exception {
        SharedPreferences binding = ctx.getSharedPreferences("SmartLockPrefs",0);
        binding.edit().putString("gateway_id","G").putString("lock_id","L").commit();
        ctx.getSharedPreferences("LocalUsersPrefs",0).edit().putString("users_json",
                "[{\"id\":\"old\",\"nfcCardHex\":\"00000001\",\"fingerUserHex\":\"00000002\",\"nfcOnLock\":0}]").commit();
        java.lang.reflect.Constructor<LocalUserRepository> ctor = LocalUserRepository.class.getDeclaredConstructor(Context.class);
        ctor.setAccessible(true);
        LocalUserRepository users = ctor.newInstance(ctx);
        Grant newer = new Grant("G2","L2",Kind.CARD,"00000001");
        users.rememberGrant("old",newer);
        binding.edit().putString("lock_id","changed").commit();
        LocalUser row = users.beginDeletion("old");
        assertEquals(3,row.grants.size());
        assertTrue(new LocalUserStore(ctx).loadAll().get(0).deleting);
        users.confirm("old",new Grant("G","L",Kind.CARD,"00000001"),false);
        assertEquals(2,new LocalUserStore(ctx).loadAll().get(0).grants.size());
        try { users.rememberGrant("old",newer); fail(); } catch (IllegalStateException expected) {}
        users.confirm("old",newer,false);
        assertEquals(1,users.beginDeletion("old").grants.size());
        users.confirm("old",new Grant("G","L",Kind.FINGER,"00000002"),false);
        assertTrue(new LocalUserStore(ctx).loadAll().isEmpty());
    }

    @Test public void editingAnOpenProfilePreservesTheCaptureForItsSelectedUser() throws Exception {
        java.lang.reflect.Constructor<LocalUserRepository> ctor = LocalUserRepository.class.getDeclaredConstructor(Context.class);
        ctor.setAccessible(true);
        LocalUserRepository users = ctor.newInstance(ctx);
        users.saveProfile(null,"甲","OPERATOR",null,"00000001",null,true);
        users.saveProfile(null,"乙","OPERATOR",null,"00000002",null,true);
        String first = users.list().get(0).id, second = users.list().get(1).id;
        String feature = new String(new char[1024]).replace((char)0,'A');
        users.saveCapture(first,feature);
        users.saveProfile(first,"新名字","OPERATOR",null,"00000001",null,false);
        assertEquals(feature,new LocalUserStore(ctx).loadAll().get(0).fingerFeatureHex);
        assertNull(users.getUser(second).fingerFeatureHex);
    }

    @Test public void migratedLogsSurviveConcurrentInsertAndMarkRead() throws Exception {
        // 首页测试也会打开应用数据库。为此迁移用例单独构造文件目录和数据库实例。
        java.lang.reflect.Field singleton = Class.forName(AbnormalLogRepository.class.getName() + "$Database")
                .getDeclaredField("instance");
        singleton.setAccessible(true);
        Object appDatabase = singleton.get(null);
        singleton.set(null, null);
        try {
            checkLogMigration();
        } finally {
            android.database.sqlite.SQLiteOpenHelper database =
                    (android.database.sqlite.SQLiteOpenHelper) singleton.get(null);
            singleton.set(null, appDatabase);
            if (database != null) database.close();
        }
    }

    private void checkLogMigration() throws Exception {
        File legacy = new File(ctx.getFilesDir(),"abnormal/records.json");
        legacy.getParentFile().mkdirs();
        Files.write(legacy.toPath(), "[{\"id\":\"old\",\"batchId\":1,\"unread\":true}]".getBytes("UTF-8"));
        AbnormalLogRepository service = new AbnormalLogRepository(ctx), ui = new AbnormalLogRepository(ctx);
        assertEquals(1,ui.listByBatch(1).size());
        ExecutorService pool = Executors.newFixedThreadPool(3);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<?>[] workers = new Future<?>[2];
            for(int j=0;j<2;j++) workers[j]=pool.submit(() -> {
                start.await();
                for(int i=0;i<60;i++) {
                    AbnormalRecord r=new AbnormalRecord(); r.batchId=2; r.timestamp=System.currentTimeMillis();
                    service.add(r);
                }
                return null;
            });
            Future<?> mark = pool.submit(() -> {start.await(); for(int i=0;i<60;i++) ui.markBatchRead(1); return null;});
            start.countDown();
            for(Future<?> worker:workers) worker.get(15, TimeUnit.SECONDS);
            mark.get(15,TimeUnit.SECONDS);
            assertEquals(121,ui.getTotalCount());
            assertEquals(120,ui.unreadCount());
        } finally { pool.shutdownNow(); }
    }

    @Test public void eachOfflineTransitionGetsItsOwnSequence() throws Exception {
        SharedPreferences state = ctx.getSharedPreferences("OnlineStatePrefs",0);
        state.edit().clear().commit();
        new RfidSettings(ctx).setMonitorEnabled(false);
        java.lang.reflect.Constructor<OnlineEventLogger> ctor = OnlineEventLogger.class.getDeclaredConstructor(Context.class);
        ctor.setAccessible(true);
        OnlineEventLogger events = ctor.newInstance(ctx);
        events.logMqtt(true,"test"); events.logLock(true,"test","G","L");
        events.logGateway(true,"test","G","L");
        assertFalse(events.isAnyOffline());
        long before = state.getLong("offline_event_seq",0);
        for(int i=1;i<=2;i++) {
            events.logGateway(false,"timeout","G","L"); events.logGateway(false,"timeout","G","L");
            assertEquals(before+i,state.getLong("offline_event_seq",-1));
            events.logGateway(true,"recovery","G","L");
        }
    }

    @Test public void authenticatedProfileRestoresWithItsRealRoleAndDepartment() throws Exception {
        UserInfo u = new UserInfo("test-user","test","测试用户",UserRole.ADMIN,"test-session-token","test-session");
        u.setDepartment("器材科");
        java.lang.reflect.Constructor<SessionManager> constructor = SessionManager.class.getDeclaredConstructor(Context.class);
        constructor.setAccessible(true);
        constructor.newInstance(ctx).startSession(u);
        SessionManager restored = constructor.newInstance(ctx);
        assertTrue(restored.isSessionActive());
        assertEquals(UserRole.ADMIN,restored.getCurrentUser().getRole());
        assertEquals("器材科",restored.getCurrentUser().getDepartment());
        assertEquals("测试用户",restored.getCurrentUser().getRealName());
    }
}
