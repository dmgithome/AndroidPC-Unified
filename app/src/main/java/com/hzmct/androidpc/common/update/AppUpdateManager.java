package com.hzmct.androidpc.common.update;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;

import com.hzmct.androidpc.common.log.AppLog;
import com.hzmct.androidpc.common.network.HttpClientProvider;
import com.hzmct.androidpc.common.network.NetworkConfig;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * 纯内网应用自更新管理器（AndroidPC-Unified）
 *
 * 更新源约定：<apiBaseUrl>/updates/androidpc/latest.json
 * 安装策略：
 * - 具备 Root 权限且开启自动静默升级时，采用流式 `pm install -r -S` 静默覆盖安装并自动拉起；
 * - 否则自动回退为标准 Android FileProvider 安装确认流程。
 */
public class AppUpdateManager {

    private static final String TAG = "AppUpdateManager";
    private static final String UPDATE_BASE_PATH = "updates/androidpc";
    private static final String MANIFEST_FILE = "latest.json";
    private static final String PREFS_NAME = "app_update_prefs";
    private static final String KEY_AUTO_SILENT = "auto_silent_update";
    private static final String KEY_PENDING_VERSION = "pending_install_version";
    private static final String KEY_LAST_RESULT = "last_install_result";
    private static final long INITIAL_DELAY_SECONDS = 45L;
    private static final long PERIOD_HOURS = 2L;

    private static volatile AppUpdateManager instance;

    private final Context appContext;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService workerExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "androidpc-updater");
        t.setDaemon(true);
        return t;
    });
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "androidpc-updater-timer");
        t.setDaemon(true);
        return t;
    });
    private final AtomicBoolean periodicStarted = new AtomicBoolean(false);
    private final AtomicBoolean taskRunning = new AtomicBoolean(false);

    public static class UpdateManifest {
        public final String app;
        public final long versionCode;
        public final String versionName;
        public final String file;
        public final String sha256;
        public final long size;
        public final boolean force;
        public final String notes;
        public final String publishedAt;

        private UpdateManifest(
                String app,
                long versionCode,
                String versionName,
                String file,
                String sha256,
                long size,
                boolean force,
                String notes,
                String publishedAt
        ) {
            this.app = app;
            this.versionCode = versionCode;
            this.versionName = versionName;
            this.file = file;
            this.sha256 = sha256;
            this.size = size;
            this.force = force;
            this.notes = notes;
            this.publishedAt = publishedAt;
        }
    }

    public interface CheckCallback {
        void onUpdateAvailable(@NonNull UpdateManifest manifest);
        void onUpToDate(@NonNull String currentVersionName, long currentVersionCode);
        void onError(@NonNull String message);
    }

    public interface DownloadInstallCallback {
        void onProgress(int percent, long downloadedBytes, long totalBytes);
        void onSilentInstallConfirmed();
        void onPromptInstall(@NonNull File apkFile, boolean needsPermissionSetting);
        void onError(@NonNull String message);
    }

    private AppUpdateManager(Context context) {
        this.appContext = context.getApplicationContext();
    }

    public static AppUpdateManager getInstance(Context context) {
        if (instance == null) {
            synchronized (AppUpdateManager.class) {
                if (instance == null) {
                    instance = new AppUpdateManager(context);
                }
            }
        }
        return instance;
    }

    public boolean isAutoSilentEnabled() {
        SharedPreferences sp = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return sp.getBoolean(KEY_AUTO_SILENT, false);
    }

    public void setAutoSilentEnabled(boolean enabled) {
        SharedPreferences sp = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        sp.edit().putBoolean(KEY_AUTO_SILENT, enabled).apply();
    }

    public long getCurrentVersionCode() {
        try {
            PackageInfo info = appContext.getPackageManager().getPackageInfo(appContext.getPackageName(), 0);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                return info.getLongVersionCode();
            }
            @SuppressWarnings("deprecation")
            long legacy = info.versionCode;
            return legacy;
        } catch (Throwable t) {
            return 1L;
        }
    }

    public String getCurrentVersionName() {
        try {
            PackageInfo info = appContext.getPackageManager().getPackageInfo(appContext.getPackageName(), 0);
            return info.versionName != null ? info.versionName : "1.0.0";
        } catch (Throwable t) {
            return "1.0.0";
        }
    }

    @Nullable
    public String getManifestUrl() {
        NetworkConfig config = NetworkConfig.getInstance(appContext);
        if (!config.isValidConfig()) {
            return null;
        }
        return config.getFullApiUrl(UPDATE_BASE_PATH + "/" + MANIFEST_FILE);
    }

    private String buildApkUrl(String file) {
        return NetworkConfig.getInstance(appContext).getFullApiUrl(UPDATE_BASE_PATH + "/" + file);
    }

    /**
     * 启动后台定期静默检查（延迟 45 秒首次检查，此后每 2 小时检查一次）
     */
    public void startPeriodicCheck() {
        if (!periodicStarted.compareAndSet(false, true)) {
            return;
        }
        // 覆盖安装通常会结束旧进程。新进程从 PackageManager 核对实际结果。
        workerExecutor.execute(this::reconcileInstall);
        scheduler.scheduleWithFixedDelay(() -> {
            try {
                runBackgroundSilentCheck();
            } catch (Throwable t) {
                AppLog.w(TAG, "Background update check failed: " + t.getMessage());
            }
        }, INITIAL_DELAY_SECONDS, TimeUnit.HOURS.toSeconds(PERIOD_HOURS), TimeUnit.SECONDS);
        AppLog.i(TAG, "Intranet periodic update checker scheduled");
    }

    private void runBackgroundSilentCheck() {
        if (!isAutoSilentEnabled()) {
            return;
        }
        String manifestUrl = getManifestUrl();
        if (TextUtils.isEmpty(manifestUrl)) {
            return;
        }
        if (!taskRunning.compareAndSet(false, true)) {
            return;
        }
        try {
            UpdateManifest manifest = fetchManifestSync(manifestUrl);
            long currentCode = getCurrentVersionCode();
            if (manifest.versionCode <= currentCode) {
                return;
            }
            if (!canRunRootSu()) {
                AppLog.i(TAG, "New version found (" + manifest.versionName + "/" + manifest.versionCode
                        + "), but root su unavailable; wait for manual update in Settings.");
                return;
            }
            AppLog.i(TAG, "Background silent update triggered: " + currentCode + " -> " + manifest.versionCode);
            File apkFile = downloadAndVerifySync(manifest, null);
            if (!isAutoSilentEnabled()) return;
            boolean launched = triggerRootSilentInstall(apkFile, manifest.versionCode);
            if (!launched) {
                AppLog.w(TAG, "Root silent install failed for " + apkFile.getAbsolutePath());
            }
        } catch (Throwable t) {
            AppLog.w(TAG, "Silent update check skipped: " + t.getMessage());
        } finally {
            taskRunning.set(false);
        }
    }

    /**
     * 手动检查内网更新（设置页调用）
     */
    public void checkForUpdate(@NonNull CheckCallback callback) {
        String manifestUrl = getManifestUrl();
        if (TextUtils.isEmpty(manifestUrl)) {
            post(() -> callback.onError("请先在「网络配置」中设置后端服务器地址"));
            return;
        }
        if (!taskRunning.compareAndSet(false, true)) {
            post(() -> callback.onError("已有更新任务正在进行，请稍候"));
            return;
        }
        workerExecutor.execute(() -> {
            try {
                UpdateManifest manifest = fetchManifestSync(manifestUrl);
                long currentCode = getCurrentVersionCode();
                String currentName = getCurrentVersionName();
                if (manifest.versionCode > currentCode) {
                    post(() -> callback.onUpdateAvailable(manifest));
                } else {
                    post(() -> callback.onUpToDate(currentName, currentCode));
                }
            } catch (Throwable t) {
                String msg = t.getMessage() != null ? t.getMessage() : "未知错误";
                post(() -> callback.onError("检查更新失败: " + msg));
            } finally {
                taskRunning.set(false);
            }
        });
    }

    /**
     * 下载校验并安装指定版本
     */
    public void downloadAndInstall(
            @NonNull UpdateManifest manifest,
            boolean trySilentIfRoot,
            @NonNull DownloadInstallCallback callback
    ) {
        if (!taskRunning.compareAndSet(false, true)) {
            post(() -> callback.onError("已有更新任务正在进行，请稍候"));
            return;
        }
        workerExecutor.execute(() -> {
            try {
                File apkFile = downloadAndVerifySync(manifest, callback);
                if (trySilentIfRoot && isAutoSilentEnabled() && canRunRootSu()) {
                    boolean ok = triggerRootSilentInstall(apkFile, manifest.versionCode);
                    if (ok) {
                        post(callback::onSilentInstallConfirmed);
                        return;
                    }
                    AppLog.w(TAG, "Silent install unavailable, falling back to system installer");
                }
                boolean needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                        && !appContext.getPackageManager().canRequestPackageInstalls();
                post(() -> callback.onPromptInstall(apkFile, needsPermission));
            } catch (Throwable t) {
                String msg = t.getMessage() != null ? t.getMessage() : "未知错误";
                post(() -> callback.onError("更新失败: " + msg));
            } finally {
                taskRunning.set(false);
            }
        });
    }

    /**
     * 唤起系统安装器（或首次引导开启未知来源安装权限）
     */
    public boolean launchSystemInstaller(@NonNull Context context, @NonNull File apkFile) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !context.getPackageManager().canRequestPackageInstalls()) {
            Intent permIntent = new Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + context.getPackageName())
            );
            permIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(permIntent);
            return false;
        }
        Uri apkUri = FileProvider.getUriForFile(
                context,
                context.getPackageName() + ".fileprovider",
                apkFile
        );
        Intent installIntent = new Intent(Intent.ACTION_VIEW);
        installIntent.setDataAndType(apkUri, "application/vnd.android.package-archive");
        installIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(installIntent);
        return true;
    }

    private UpdateManifest fetchManifestSync(String manifestUrl) throws Exception {
        String urlWithTs = manifestUrl + (manifestUrl.contains("?") ? "&" : "?") + "t=" + System.currentTimeMillis();
        OkHttpClient client = HttpClientProvider.getInstance(appContext).get(false);
        Request request = new Request.Builder()
                .url(urlWithTs)
                .header("Cache-Control", "no-cache")
                .get()
                .build();

        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IllegalStateException("HTTP " + response.code());
            }
            ResponseBody body = response.body();
            if (body == null) {
                throw new IllegalStateException("更新清单响应为空");
            }
            JSONObject obj = UpdateVerifier.verifyManifest(body.string());
            return new UpdateManifest(
                    obj.getString("app"),
                    obj.getLong("versionCode"),
                    obj.getString("versionName"),
                    obj.getString("file"),
                    obj.getString("sha256"),
                    obj.getLong("size"),
                    obj.optBoolean("force", false),
                    obj.optString("notes", ""),
                    obj.optString("publishedAt", "")
            );
        }
    }

    private File downloadAndVerifySync(
            @NonNull UpdateManifest manifest,
            @Nullable DownloadInstallCallback callback
    ) throws Exception {
        File updatesDir = getUpdatesDir();
        cleanupOldApks(updatesDir);

        File tmpFile = new File(updatesDir, "androidpc-" + manifest.versionCode + ".apk.tmp");
        File targetFile = new File(updatesDir, "androidpc-" + manifest.versionCode + ".apk");
        if (tmpFile.exists()) {
            //noinspection ResultOfMethodCallIgnored
            tmpFile.delete();
        }

        // 若本地已有同名且 SHA-256 校验通过的 APK，直接复用避免重复下载
        if (targetFile.isFile() && targetFile.length() == manifest.size) {
            String existingHash = computeSha256(targetFile);
            if (manifest.sha256.equalsIgnoreCase(existingHash)) {
                if (callback != null) {
                    long len = targetFile.length();
                    post(() -> callback.onProgress(100, len, len));
                }
                UpdateVerifier.verifyApk(appContext, targetFile, manifest);
                return targetFile;
            }
            //noinspection ResultOfMethodCallIgnored
            targetFile.delete();
        }

        String apkUrl = buildApkUrl(manifest.file);
        OkHttpClient downloadClient = HttpClientProvider.getInstance(appContext).get(false)
                .newBuilder()
                .readTimeout(120, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .build();

        Request request = new Request.Builder()
                .url(apkUrl)
                .header("Cache-Control", "no-cache")
                .get()
                .build();

        try (Response response = downloadClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IllegalStateException("下载失败 HTTP " + response.code());
            }
            ResponseBody body = response.body();
            if (body == null) {
                throw new IllegalStateException("下载响应体为空");
            }
            long totalBytes = manifest.size;
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            long downloaded = 0L;
            int lastPercent = -1;

            try (InputStream in = body.byteStream();
                 FileOutputStream out = new FileOutputStream(tmpFile)) {
                byte[] buffer = new byte[16 * 1024];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    if (downloaded + read > manifest.size) throw new SecurityException("安装包超出清单大小");
                    out.write(buffer, 0, read);
                    digest.update(buffer, 0, read);
                    downloaded += read;
                    if (callback != null && totalBytes > 0) {
                        int percent = (int) Math.min(100L, (downloaded * 100L) / totalBytes);
                        if (percent != lastPercent) {
                            lastPercent = percent;
                            final long d = downloaded;
                            final long t = totalBytes;
                            final int p = percent;
                            post(() -> callback.onProgress(p, d, t));
                        }
                    }
                }
                out.flush();
            }

            String actualSha256 = toHex(digest.digest());
            if (downloaded != manifest.size || !manifest.sha256.equals(actualSha256)) {
                //noinspection ResultOfMethodCallIgnored
                tmpFile.delete();
                throw new IllegalStateException("APK SHA-256 校验失败，已丢弃损坏文件");
            }

            if (targetFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                targetFile.delete();
            }
            if (!tmpFile.renameTo(targetFile)) {
                throw new IllegalStateException("无法保存已校验的更新文件");
            }
            UpdateVerifier.verifyApk(appContext, targetFile, manifest);
            return targetFile;
        }
    }

    private File getUpdatesDir() {
        File dir = new File(appContext.getFilesDir(), "updates");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IllegalStateException("无法创建应用私有更新目录");
        return dir;
    }

    private void cleanupOldApks(File updatesDir) {
        File[] files = updatesDir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isFile() && f.getName().endsWith(".tmp")) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }

    /**
     * 检测设备是否具备 Root su 执行能力（仅做只读 id 检查）
     */
    public boolean canRunRootSu() {
        File su1 = new File("/system/xbin/su");
        File su2 = new File("/system/bin/su");
        if (!su1.exists() && !su2.exists()) {
            return false;
        }
        Process process = null;
        try {
            process = new ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start();
            boolean finished = process.waitFor(3, TimeUnit.SECONDS);
            if (!finished) {
                process.destroy();
                return false;
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line = reader.readLine();
                return process.exitValue() == 0 && line != null && line.contains("uid=0");
            }
        } catch (Throwable t) {
            return false;
        } finally {
            if (process != null) {
                try { process.destroy(); } catch (Throwable ignored) {}
            }
        }
    }

    public String getLastInstallResult() {
        return appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_LAST_RESULT, "");
    }

    private boolean reconcileInstall() {
        SharedPreferences state = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        long expected = state.getLong(KEY_PENDING_VERSION, 0);
        if (expected == 0) return false;
        long installed = getCurrentVersionCode();
        boolean confirmed = expected == installed;
        String result = confirmed ? "已确认升级至 " + installed
                : "静默升级未确认，目标 " + expected + "，当前 " + installed;
        state.edit().remove(KEY_PENDING_VERSION).putString(KEY_LAST_RESULT, result).commit();
        AppLog.i(TAG, result);
        return confirmed;
    }

    private boolean triggerRootSilentInstall(@NonNull File apkFile, long target) throws Exception {
        SharedPreferences state = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (!state.edit().putLong(KEY_PENDING_VERSION, target)
                .putString(KEY_LAST_RESULT, "等待确认升级至 " + target).commit()) {
            throw new IllegalStateException("无法保存升级状态");
        }

        // 前台等待实际安装命令。安装成功导致进程被替换时由新进程确认。
        String path = apkFile.getAbsolutePath().replace("'", "'\\''");
        String cmd = "cat '" + path + "' | pm install -r -S " + apkFile.length()
                + " >/dev/null 2>&1 && am start -n " + appContext.getPackageName()
                + "/.login.SplashLoginActivity >/dev/null 2>&1";
        Process proc;
        try {
            proc = new ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start();
        } catch (java.io.IOException e) {
            reconcileInstall();
            AppLog.w(TAG, "无法启动静默安装", e);
            return false;
        }
        if (!proc.waitFor(120, TimeUnit.SECONDS)) {
            proc.destroy();
            if (reconcileInstall()) return true;
            throw new IllegalStateException("静默安装超时，请核对当前版本");
        }
        int exitCode = proc.exitValue();
        boolean confirmed = reconcileInstall();
        if (!confirmed) AppLog.w(TAG, "静默安装未生效，退出码 " + exitCode);
        return confirmed;
    }

    private static String computeSha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) {
                digest.update(buf, 0, n);
            }
        }
        return toHex(digest.digest());
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format(Locale.US, "%02x", b));
        }
        return sb.toString();
    }

    private void post(Runnable r) {
        mainHandler.post(r);
    }
}
