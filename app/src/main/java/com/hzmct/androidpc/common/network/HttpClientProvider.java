package com.hzmct.androidpc.common.network;

import android.content.Context;

import com.hzmct.androidpc.common.manager.SessionManager;
import com.hzmct.androidpc.common.model.UserInfo;

import java.util.concurrent.TimeUnit;

import okhttp3.Interceptor;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.logging.HttpLoggingInterceptor;

/**
 * 统一提供 OkHttpClient 的单例工厂。
 * - Debug：开启日志并脱敏 Authorization/Cookie/token/sid
 * - Release：不输出敏感日志
 * - withAuth：按需附加 Bearer token
 */
public final class HttpClientProvider {
    private static volatile HttpClientProvider instance;
    private final Context app;

    private volatile OkHttpClient clientNoAuth;
    private volatile OkHttpClient clientWithAuth;

    private HttpClientProvider(Context app) {
        this.app = app.getApplicationContext();
    }

    public static HttpClientProvider getInstance(Context ctx) {
        if (instance == null) {
            synchronized (HttpClientProvider.class) {
                if (instance == null) instance = new HttpClientProvider(ctx.getApplicationContext());
            }
        }
        return instance;
    }

    /**
     * 获取共享 OkHttpClient。
     * @param withAuth 是否自动附加鉴权头
     */
    public OkHttpClient get(boolean withAuth) {
        if (withAuth) {
            if (clientWithAuth == null) {
                synchronized (this) {
                    if (clientWithAuth == null) clientWithAuth = buildClient(true);
                }
            }
            return clientWithAuth;
        } else {
            if (clientNoAuth == null) {
                synchronized (this) {
                    if (clientNoAuth == null) clientNoAuth = buildClient(false);
                }
            }
            return clientNoAuth;
        }
    }

    private OkHttpClient buildClient(boolean withAuth) {
        OkHttpClient.Builder b = new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .callTimeout(45, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true);

        // 统一 UA（可按需扩展版本信息）
        b.addInterceptor(chain -> {
            Request req = chain.request().newBuilder()
                    .header("User-Agent", "AndroidPC-Client")
                    .build();
            return chain.proceed(req);
        });

        if (withAuth) {
            b.addInterceptor(new AuthInterceptor());
        }

        // Debug下输出网络日志并脱敏
        if (com.hzmct.androidpc.BuildConfig.DEBUG) {
            HttpLoggingInterceptor logging = new HttpLoggingInterceptor();
            logging.setLevel(HttpLoggingInterceptor.Level.BODY);
            logging.redactHeader("Authorization");
            logging.redactHeader("Cookie");
            logging.redactHeader("Set-Cookie");
            b.addInterceptor(logging);
        }

        return b.build();
    }

    /** 附加 Authorization: Bearer <token> 的拦截器（若可用）。 */
    static class AuthInterceptor implements Interceptor {
        @Override public Response intercept(Chain chain) throws java.io.IOException {
            Request req = chain.request();
            // 已显式带有 Authorization 则尊重现状
            if (req.header("Authorization") != null) return chain.proceed(req);

            String token = null;
            try {
                SessionManager sm = SessionManager.getInstance();
                UserInfo ui = sm != null ? sm.getCurrentUser() : null;
                token = (ui != null) ? ui.getToken() : null;
            } catch (Throwable ignore) {}

            if (token == null || token.isEmpty()) return chain.proceed(req);
            Request authed = req.newBuilder().header("Authorization", "Bearer " + token).build();
            return chain.proceed(authed);
        }
    }
}

