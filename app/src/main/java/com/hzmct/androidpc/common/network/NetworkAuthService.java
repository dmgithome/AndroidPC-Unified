package com.hzmct.androidpc.common.network;

import android.content.Context;
import android.net.ConnectivityManager;
import android.os.Handler;
import android.os.Looper;
import com.hzmct.androidpc.common.log.AppLog;
import com.hzmct.androidpc.common.model.UserInfo;
import org.json.JSONObject;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * 网络认证服务类
 * 负责处理与业务系统的接口认证
 */
public class NetworkAuthService {
    private static final String TAG = "NetworkAuthService";
    private static NetworkAuthService instance;
    
    private Context context;
    private OkHttpClient httpClient;
    private ExecutorService executorService;
    private Handler mainHandler;
    private NetworkConfig networkConfig;
    
    // API配置
    private static final String LOGIN_API = "/api/v1/amis/login";
    private static final String NFC_LOGIN_API = "/api/nfc/loginByNFC";
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    
    // 回调接口
    public interface AuthCallback {
        void onSuccess(UserInfo userInfo, String successMessage);
        void onFailure(String errorMessage);
    }
    
    private NetworkAuthService(Context context) {
        this.context = context.getApplicationContext();
        // 统一从 HttpClientProvider 获取（登录接口无需鉴权头）
        this.httpClient = HttpClientProvider.getInstance(this.context).get(false);
        this.executorService = Executors.newSingleThreadExecutor();
        this.mainHandler = new Handler(Looper.getMainLooper());
        this.networkConfig = NetworkConfig.getInstance(context);
    }
    
    /**
     * 创建配置了超时的OkHttpClient
     */
    // 统一由 HttpClientProvider 提供，无需本地构建
    private OkHttpClient createOkHttpClient() { return HttpClientProvider.getInstance(context).get(false); }
    
    /**
     * 检查网络连接状态
     */
    private boolean isNetworkAvailable() {
        return NetworkStatus.isInternetAvailable(context);
    }
    
    public static synchronized NetworkAuthService getInstance(Context context) {
        if (instance == null) {
            instance = new NetworkAuthService(context);
        }
        return instance;
    }
    
    /**
     * 用户登录
     * @param username 用户名
     * @param password 密码
     * @param callback 回调接口
     */
    public void login(String username, String password, AuthCallback callback) {
        executorService.execute(() -> {
            try {
                LoginResponse response = performLogin(username, password);
                mainHandler.post(() -> callback.onSuccess(response.getUserInfo(), response.getMessage()));
            } catch (Exception e) {
                String errorMessage = e.getMessage();
                mainHandler.post(() -> callback.onFailure(errorMessage));
            }
        });
    }
    
    /**
     * NFC登录
     * @param cardNumber NFC卡号
     * @param deviceIp 设备IP地址
     * @param callback 回调接口
     */
    public void loginByNFC(String cardNumber, String deviceIp, AuthCallback callback) {
        executorService.execute(() -> {
            try {
                LoginResponse response = performNFCLogin(cardNumber, deviceIp);
                mainHandler.post(() -> callback.onSuccess(response.getUserInfo(), response.getMessage()));
            } catch (Exception e) {
                String errorMessage = e.getMessage();
                mainHandler.post(() -> callback.onFailure(errorMessage));
            }
        });
    }
    
    /**
     * 执行登录请求
     * @param username 用户名
     * @param password 密码
     * @return 登录响应对象
     * @throws Exception 登录失败异常
     */
    private LoginResponse performLogin(String username, String password) throws Exception {
        // 检查网络连接状态（内网场景可能无 VALIDATED 标记，此处不做硬拦截）
        if (!isNetworkAvailable()) {
            // 仅记录警告并继续尝试直连目标服务，避免在仅内网可达时被误判为离线
            AppLog.w(TAG, "网络未通过系统验证(VALIDATED/INTERNET)，尝试直连登录服务");
        }
        
        try {
            // 构建请求体
            JSONObject requestBody = new JSONObject();
            requestBody.put("userName", username);
            requestBody.put("password", password);
            
            RequestBody body = RequestBody.create(requestBody.toString(), JSON);
            
            // 构建请求
            String loginUrl = networkConfig.getFullApiUrl(LOGIN_API);
            // 记录目标URL（不包含敏感信息）
            AppLog.d(TAG, "登录URL=" + loginUrl);

            Request request = new Request.Builder()
                    .url(loginUrl)
                    .post(body)
                    .addHeader("Content-Type", "application/json")
                    .build();
            
        AppLog.d(TAG, "发送登录请求: " + username);
            
            // 执行请求
            Response response = httpClient.newCall(request).execute();
            
            if (!response.isSuccessful()) {
                String errorMessage = ErrorMapper.mapHttp(response.code(), response.message());
                throw new Exception(errorMessage);
            }
            
            String responseBody = response.body().string();
            AppLog.d(TAG, "登录响应: " + redact(responseBody));
            
            // 解析响应
            return parseLoginResponse(responseBody, username);
            
        } catch (IOException e) {
            AppLog.e(TAG, "网络请求失败", e);
            throw new Exception(ErrorMapper.mapNetwork(e));
        } catch (Exception e) {
            AppLog.e(TAG, "登录处理失败", e);
            throw e;
        }
    }
    
    /**
     * 执行NFC登录请求
     * @param cardNumber NFC卡号
     * @param deviceIp 设备IP地址
     * @return 登录响应对象
     * @throws Exception 登录失败异常
     */
    private LoginResponse performNFCLogin(String cardNumber, String deviceIp) throws Exception {
        // 检查网络连接状态（内网场景可能无 VALIDATED 标记，此处不做硬拦截）
        if (!isNetworkAvailable()) {
            // 仅记录警告并继续尝试直连目标服务，避免在仅内网可达时被误判为离线
            AppLog.w(TAG, "网络未通过系统验证(VALIDATED/INTERNET)，尝试直连NFC登录服务");
        }
        
        try {
            // 构建请求体
            JSONObject requestBody = new JSONObject();
            requestBody.put("cardNumber", cardNumber);
            requestBody.put("IP", deviceIp);
            
            RequestBody body = RequestBody.create(requestBody.toString(), JSON);
            
            // 构建请求
            String nfcLoginUrl = networkConfig.getFullApiUrl(NFC_LOGIN_API);
            AppLog.d(TAG, "NFC登录URL=" + nfcLoginUrl);
            Request request = new Request.Builder()
                    .url(nfcLoginUrl)
                    .post(body)
                    .addHeader("Content-Type", "application/json")
                    .build();
            
        AppLog.d(TAG, "发送NFC登录请求: " + cardNumber);
            
            // 执行请求
            Response response = httpClient.newCall(request).execute();
            
            if (!response.isSuccessful()) {
                String errorMessage = ErrorMapper.mapHttp(response.code(), response.message());
                throw new Exception(errorMessage);
            }
            
            String responseBody = response.body().string();
            AppLog.d(TAG, "NFC登录响应: " + redact(responseBody));
            
            // 解析响应
            return parseLoginResponse(responseBody, cardNumber);
            
        } catch (IOException e) {
            AppLog.e(TAG, "网络请求失败", e);
            throw new Exception(ErrorMapper.mapNetwork(e));
        } catch (Exception e) {
            AppLog.e(TAG, "NFC登录处理失败", e);
            throw e;
        }
    }
    
    /**
     * 解析登录响应
     * @param responseBody 响应体
     * @param username 用户名
     * @return 登录响应对象，包含用户信息和成功消息
     * @throws Exception 解析失败异常
     */
    private LoginResponse parseLoginResponse(String responseBody, String username) throws Exception {
        try {
            JSONObject jsonResponse = new JSONObject(responseBody);
            
            // 检查响应状态
            int status = jsonResponse.optInt("status", -1);
            if (status != 200) {
                String message = jsonResponse.optString("message", "登录失败");
                throw new Exception(message);
            }
            
            // 解析数据
            JSONObject data = jsonResponse.getJSONObject("data");
            String token = data.getString("token");
            String sessionId = data.getString("sid");
            
            // 解析用户信息
            JSONObject user = data.getJSONObject("user");
            String userId = String.valueOf(user.optInt("id", 0));
            String realName = user.optString("name", username);
            String department = user.optString("deptName", "");
            String userRole = user.optString("role", "USER"); // 从接口获取角色信息
            
            // 获取成功消息
            String successMessage = jsonResponse.optString("message", "登录成功");
            
            // 创建用户信息对象
            UserInfo userInfo = UserInfo.createFromApiResponse(
                    userId, username, realName, department, userRole, token, sessionId);
            
            // 避免把 token/sid 暴露到日志
            AppLog.d(TAG, "登录成功: user=" + userInfo.getUsername());
            return new LoginResponse(userInfo, successMessage);
            
        } catch (Exception e) {
            AppLog.e(TAG, "解析登录响应失败", e);
            throw new Exception("登录响应解析失败");
        }
    }
    
    /**
     * 登录响应对象，包含用户信息和消息
     */
    public static class LoginResponse {
        private UserInfo userInfo;
        private String message;
        
        public LoginResponse(UserInfo userInfo, String message) {
            this.userInfo = userInfo;
            this.message = message;
        }
        
        public UserInfo getUserInfo() {
            return userInfo;
        }
        
        public String getMessage() {
            return message;
        }
    }
    
    /**
     * 验证Token有效性
     * @param token 认证令牌
     * @return 是否有效
     */
    public boolean validateToken(String token) {
        // 这里可以实现token验证逻辑
        // 简化版：暂时认为token有效
        return token != null && !token.isEmpty();
    }
    
    /**
     * 处理HTTP错误码
     * @param statusCode HTTP状态码
     * @param message 错误消息
     * @return 用户友好的错误信息
     */
    private String handleHttpError(int statusCode, String message) { return ErrorMapper.mapHttp(statusCode, message); }
    
    /**
     * 处理网络异常
     * @param e 网络异常
     * @return 用户友好的错误信息
     */
    private String handleNetworkException(IOException e) { return ErrorMapper.mapNetwork(e); }
    
    /**
     * 获取当前认证的头信息
     * @param token 认证令牌
     * @return 头信息字符串
     */
    public String getAuthHeader(String token) {
        return "Bearer " + token;
    }

    /**
     * 对响应体中的敏感字段进行脱敏处理（仅用于日志打印）。
     */
    private static String redact(String body) {
        if (body == null) return null;
        try {
            String s = body;
            // 粗粒度正则脱敏：token/sid/Authorization/Set-Cookie 等常见字段
            s = s.replaceAll("\"token\"\\s*:\\s*\"[^\"]*\"", "\"token\":\"****\"");
            s = s.replaceAll("\"sid\"\\s*:\\s*\"[^\"]*\"", "\"sid\":\"****\"");
            s = s.replaceAll("Authorization\\s*:\\s*Bearer\\s+[^\\\\\"]+", "Authorization: Bearer ****");
            s = s.replaceAll("Set-Cookie\\s*:\\s*[^;\\r\\n]+", "Set-Cookie: ****");
            return s;
        } catch (Throwable ignore) {
            return body;
        }
    }
    
    /**
     * 清理资源
     */
    public void cleanup() {
        if (executorService != null) {
            executorService.shutdown();
        }
    }
}
