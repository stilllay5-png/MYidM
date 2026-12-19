package com.zhost.myid;

import android.content.Context;
import java.util.concurrent.TimeUnit;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import org.json.JSONObject;

public class ApiClient {
    private static final MediaType JSON = MediaType.parse("application/json; charset=UTF-8");
    private static volatile String appVersion = "1.0.300";
    private static final OkHttpClient client = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build();

    public static void init(Context context) {
        try {
            String ver = context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName;
            if (ver != null && ver.trim().startsWith("1.0.")) {
                appVersion = ver.trim();
            }
        } catch (Exception ignored) {
        }
    }

    // --- Auth & Login APIs ---

    public static void checkAccount(String phone, Callback callback) {
        Request req = new Request.Builder()
                .url("https://apis.mytel.com.mm/myid/authen/v1.0/v2/login/action/check-account?phoneNumber=" + phone)
                .get()
                .addHeader("accept", "application/json")
                .addHeader("accept-language", "en")
                .addHeader("user-agent", "okhttp/4.12.0")
                .build();
        client.newCall(req).enqueue(callback);
    }

    public static void getOtp(String phone, Callback callback) {
        Request req = new Request.Builder()
                .url("https://apis.mytel.com.mm/myid/authen/v1.0/login/method/otp/get-otp?phoneNumber=" + phone)
                .get()
                .addHeader("accept", "application/json")
                .addHeader("accept-language", "my")
                .addHeader("user-agent", "okhttp/4.12.0")
                .build();
        client.newCall(req).enqueue(callback);
    }

    public static void registerRequest(String phone, Callback callback) {
        String bodyStr;
        try {
            JSONObject obj = new JSONObject();
            obj.put("msisdn", phone);
            bodyStr = obj.toString();
        } catch (Exception e) {
            bodyStr = "{\"msisdn\":\"" + phone + "\"}";
        }
        Request req = new Request.Builder()
                .url("https://apis.mytel.com.mm/myid/authen/v1.0/v2/register/request")
                .post(RequestBody.create(JSON, bodyStr))
                .addHeader("accept", "application/json")
                .addHeader("accept-language", "my")
                .addHeader("content-type", "application/json; charset=UTF-8")
                .addHeader("user-agent", "okhttp/4.12.0")
                .build();
        client.newCall(req).enqueue(callback);
    }

    public static void validateOtp(String phone, String otp, String deviceId, Callback callback) {
        String dev = deviceId != null ? deviceId : "";
        String bodyStr;
        try {
            JSONObject obj = new JSONObject();
            obj.put("appVersion", appVersion);
            obj.put("buildVersionApp", "300");
            obj.put("deviceId", dev);
            obj.put("imei", dev);
            obj.put("os", "ANDROID Redmi Redmi K30 5G");
            obj.put("osApp", "ANDROID");
            obj.put("password", otp);
            obj.put("phoneNumber", phone);
            obj.put("version", "12");
            bodyStr = obj.toString();
        } catch (Exception e) {
            bodyStr = "{\"appVersion\":\"" + appVersion
                    + "\",\"buildVersionApp\":\"300\",\"deviceId\":\"" + dev
                    + "\",\"imei\":\"" + dev
                    + "\",\"os\":\"ANDROID Redmi Redmi K30 5G\",\"osApp\":\"ANDROID\",\"password\":\"" + otp
                    + "\",\"phoneNumber\":\"" + phone + "\",\"version\":\"12\"}";
        }
        Request req = new Request.Builder()
                .url("https://apis.mytel.com.mm/myid/authen/v1.0/login/method/otp/validate-otp")
                .post(RequestBody.create(JSON, bodyStr))
                .addHeader("accept", "application/json")
                .addHeader("accept-language", "en")
                .addHeader("content-type", "application/json; charset=UTF-8")
                .addHeader("user-agent", "okhttp/4.12.0")
                .build();
        client.newCall(req).enqueue(callback);
    }

    // --- Dashboard APIs ---

    public static void getCustomer(String accessToken, Callback callback) {
        Request req = new Request.Builder()
                .url("https://apis.mytel.com.mm/cpm/v1.0/api/customer")
                .get()
                .addHeader("accept", "application/json")
                .addHeader("Authorization", "Bearer " + accessToken)
                .addHeader("user-agent", "okhttp/4.12.0")
                .build();
        client.newCall(req).enqueue(callback);
    }

    public static void getLoyaltyInquiry(String phone, String accessToken, String deviceId, Callback callback) {
        Request req = new Request.Builder()
                .url("https://apis.mytel.com.mm/loyalty/api/v3.1/customer/inquiry?phoneNo=" + phone)
                .get()
                .addHeader("accept", "application/json")
                .addHeader("Authorization", "Bearer " + accessToken)
                .addHeader("device_id", deviceId != null ? deviceId : "")
                .addHeader("client_type", "1")
                .addHeader("local_code", "95")
                .addHeader("version", appVersion)
                .addHeader("revision", "300")
                .addHeader("session_token", "")
                .addHeader("language_code", "en")
                .addHeader("country_code", "VN")
                .addHeader("user_id", "0")
                .addHeader("Accept-Language", "EN")
                .addHeader("msisdn", "")
                .addHeader("user-agent", "Dalvik/2.1.0 (Linux; U; Android 12; Redmi K30 5G Build/SKQ1.211006.001)")
                .build();
        client.newCall(req).enqueue(callback);
    }

    public static void getLoyaltyCsm(String accessToken, String deviceId, Callback callback) {
        Request req = new Request.Builder()
                .url("https://apis.mytel.com.mm/csm/v1.0/api/loyalty")
                .get()
                .addHeader("accept", "application/json")
                .addHeader("Authorization", "Bearer " + accessToken)
                .addHeader("session_token", "")
                .addHeader("device_id", deviceId != null ? deviceId : "")
                .addHeader("client_type", "1")
                .addHeader("local_code", "95")
                .addHeader("version", appVersion)
                .addHeader("revision", "300")
                .addHeader("language_code", "en")
                .addHeader("country_code", "VN")
                .addHeader("user_id", "0")
                .addHeader("msisdn", "")
                .addHeader("user-agent", "Dalvik/2.1.0 (Linux; U; Android 12; Redmi K30 5G Build/SKQ1.211006.001)")
                .build();
        client.newCall(req).enqueue(callback);
    }

    public static void getAccountDetail(String phone, String accessToken, String deviceId, Callback callback) {
        String cleanPhone = phone != null ? phone.replaceFirst("^0", "") : "";
        String encodedIsdn = "%2B95" + cleanPhone;
        Request req = new Request.Builder()
                .url("https://apis.mytel.com.mm/account-detail/api/v1.2/individual/account-main?isdn=" + encodedIsdn + "&language=en")
                .get()
                .addHeader("accept", "application/json")
                .addHeader("Authorization", "Bearer " + accessToken)
                .addHeader("device_id", deviceId != null ? deviceId : "")
                .addHeader("client_type", "1")
                .addHeader("local_code", "95")
                .addHeader("msisdn", "+95" + cleanPhone)
                .addHeader("version", appVersion)
                .addHeader("revision", "300")
                .addHeader("language_code", "en")
                .addHeader("country_code", "MM")
                .addHeader("user-agent", "okhttp/4.12.0")
                .build();
        client.newCall(req).enqueue(callback);
    }
}
