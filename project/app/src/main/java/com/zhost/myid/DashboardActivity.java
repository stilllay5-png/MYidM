package com.zhost.myid;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONObject;

public class DashboardActivity extends AppCompatActivity {
    private SessionManager sessionManager;
    private SwipeRefreshLayout swipeRefresh;
    private ImageView ivAvatar;
    private TextView tvFullName, tvPhone, tvRankName;
    private TextView tvMainBalance, tvData, tvVoice, tvPoints;
    private TextView tvPointUsage, tvMonthlyTotal;
    private ProgressBar progressPoints;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final OkHttpClient imgClient = new OkHttpClient();
    private final AtomicInteger pendingRequests = new AtomicInteger(0);
    private String loadedAvatarUrl = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sessionManager = new SessionManager(this);
        if (!sessionManager.isLoggedIn()) {
            goToLogin();
            return;
        }

        setContentView(R.layout.activity_zhost_hub);

        swipeRefresh = findViewById(R.id.swipeRefresh);
        ivAvatar = findViewById(R.id.ivAvatar);
        tvFullName = findViewById(R.id.tvFullName);
        tvPhone = findViewById(R.id.tvPhone);
        tvRankName = findViewById(R.id.tvRankName);
        tvMainBalance = findViewById(R.id.tvMainBalance);
        tvData = findViewById(R.id.tvData);
        tvVoice = findViewById(R.id.tvVoice);
        tvPoints = findViewById(R.id.tvPoints);
        tvPointUsage = findViewById(R.id.tvPointUsage);
        tvMonthlyTotal = findViewById(R.id.tvMonthlyTotal);
        progressPoints = findViewById(R.id.progressPoints);

        String savedName = sessionManager.getFullName();
        String savedPhone = sessionManager.getPhone();
        String savedAvatar = sessionManager.getAvatarUrl();
        tvFullName.setText(savedName != null && !savedName.isEmpty() ? savedName : "Mytel User");
        tvPhone.setText(savedPhone != null ? savedPhone : "");
        if (savedAvatar != null && !savedAvatar.isEmpty()) {
            loadAvatarImage(savedAvatar);
        }

        swipeRefresh.setColorSchemeColors(0xFF1976D2);
        swipeRefresh.setOnRefreshListener(this::loadAllData);

        findViewById(R.id.cardKittyFall).setOnClickListener(v ->
                startActivity(new Intent(this, KittyFallActivity.class))
        );

        findViewById(R.id.cardKongIsland).setOnClickListener(v ->
                startActivity(new Intent(this, KongIslandActivity.class))
        );

        findViewById(R.id.cardMyIdGo).setOnClickListener(v ->
                startActivity(new Intent(this, MyIDGoActivity.class))
        );

        findViewById(R.id.btnLogout).setOnClickListener(v -> {
            sessionManager.clear();
            goToLogin();
        });

        findViewById(R.id.tvTelegramFooter).setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/ZhostTech")));
            } catch (Exception ignored) {}
        });

        loadAllData();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (sessionManager != null && sessionManager.isLoggedIn()) {
            loadAllData();
        }
    }

    private void loadAllData() {
        String token = sessionManager.getAccessToken();
        String phone = sessionManager.getPhone();
        String deviceId = sessionManager.getDeviceId();
        if (token == null || token.isEmpty()) {
            swipeRefresh.setRefreshing(false);
            return;
        }

        swipeRefresh.setRefreshing(true);
        pendingRequests.set(4);

        fetchCustomer(token);
        fetchLoyaltyInquiry(phone, token, deviceId);
        fetchLoyaltyCsm(token, deviceId);
        fetchAccountDetail(phone, token, deviceId);
    }

    private void onRequestDone() {
        if (pendingRequests.decrementAndGet() <= 0) {
            ui.post(() -> swipeRefresh.setRefreshing(false));
        }
    }

    private void loadAvatarImage(String url) {
        if (url == null || url.isEmpty() || url.equals(loadedAvatarUrl)) return;
        loadedAvatarUrl = url;
        Request req = new Request.Builder().url(url).get().build();
        imgClient.newCall(req).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                loadedAvatarUrl = "";
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                if (response.isSuccessful() && response.body() != null) {
                    InputStream is = response.body().byteStream();
                    final Bitmap bmp = BitmapFactory.decodeStream(is);
                    if (bmp != null) {
                        ui.post(() -> {
                            if (ivAvatar != null && !isFinishing()) {
                                ivAvatar.setImageBitmap(bmp);
                            }
                        });
                    }
                }
            }
        });
    }

    private void fetchCustomer(String token) {
        ApiClient.getCustomer(token, new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                onRequestDone();
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                final String body = response.body() != null ? response.body().string() : "{}";
                ui.post(() -> {
                    try {
                        JSONObject result = new JSONObject(body).optJSONObject("result");
                        if (result != null) {
                            String fullName = result.optString("fullName", "");
                            String avatarUrl = sessionManager.getAvatarUrl();

                            JSONArray refs = result.optJSONArray("externalRefs");
                            if (refs != null) {
                                for (int i = 0; i < refs.length(); i++) {
                                    JSONObject ref = refs.getJSONObject(i);
                                    if ("avatar_img".equals(ref.optString("type"))) {
                                        avatarUrl = ref.optString("href", "");
                                        break;
                                    }
                                }
                            }

                            if (!fullName.isEmpty()) {
                                tvFullName.setText(fullName);
                            }
                            sessionManager.saveUserInfo(
                                    sessionManager.getPhone(),
                                    !fullName.isEmpty() ? fullName : sessionManager.getFullName(),
                                    avatarUrl != null ? avatarUrl : ""
                            );
                            if (avatarUrl != null && !avatarUrl.isEmpty()) {
                                loadAvatarImage(avatarUrl);
                            }
                        }
                    } catch (Exception ignored) {}
                    onRequestDone();
                });
            }
        });
    }

    private void fetchLoyaltyInquiry(String phone, String token, String deviceId) {
        ApiClient.getLoyaltyInquiry(phone, token, deviceId, new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                onRequestDone();
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                final String body = response.body() != null ? response.body().string() : "{}";
                ui.post(() -> {
                    try {
                        JSONObject result = new JSONObject(body).optJSONObject("result");
                        if (result != null) {
                            String rank = result.optString("rankName", "--");
                            int pts = result.optInt("exchangePoints", 0);
                            tvRankName.setText(rank);
                            tvPoints.setText(String.valueOf(pts));

                            JSONObject ext = result.optJSONObject("extendInfo");
                            int used = 0;
                            int limit = 10000;
                            if (ext != null) {
                                used = ext.optInt("exchanged", 0);
                                int curLim = ext.optInt("currentLimit", 0);
                                if (curLim <= 0) curLim = ext.optInt("monthlyLimit", 10000);
                                if (curLim > 0) limit = curLim;
                            }
                            tvPointUsage.setText(used + " used");
                            tvMonthlyTotal.setText(String.format(Locale.getDefault(), "%,d/%,d Total", used, limit));
                            progressPoints.setMax(limit);
                            progressPoints.setProgress(used);
                        }
                    } catch (Exception ignored) {}
                    onRequestDone();
                });
            }
        });
    }

    private void fetchLoyaltyCsm(String token, String deviceId) {
        ApiClient.getLoyaltyCsm(token, deviceId, new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                onRequestDone();
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                final String body = response.body() != null ? response.body().string() : "{}";
                ui.post(() -> {
                    try {
                        JSONObject result = new JSONObject(body).optJSONObject("result");
                        if (result != null) {
                            String name = result.optString("name", "");
                            if (!name.isEmpty()) tvRankName.setText(name);
                            JSONArray balances = result.optJSONArray("balances");
                            if (balances != null) {
                                for (int i = 0; i < balances.length(); i++) {
                                    JSONObject b = balances.getJSONObject(i);
                                    if ("TELCO_EXCHANGEABLE_POINTS".equals(b.optString("loyaltyBalanceCode"))) {
                                        tvPoints.setText(String.valueOf(b.optInt("balance", 0)));
                                    }
                                }
                            }
                        }
                    } catch (Exception ignored) {}
                    onRequestDone();
                });
            }
        });
    }

    private void fetchAccountDetail(String phone, String token, String deviceId) {
        ApiClient.getAccountDetail(phone, token, deviceId, new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                onRequestDone();
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                final String body = response.body() != null ? response.body().string() : "{}";
                ui.post(() -> {
                    try {
                        JSONArray arr = new JSONObject(body).optJSONArray("result");
                        if (arr != null && arr.length() > 0) {
                            JSONObject item = null;
                            for (int i = 0; i < arr.length(); i++) {
                                JSONObject obj = arr.getJSONObject(i);
                                if (obj.optBoolean("mytel", false)) {
                                    item = obj;
                                    break;
                                }
                            }
                            if (item == null) item = arr.getJSONObject(0);
                            JSONObject mainBal = item.optJSONObject("mainBalance");
                            if (mainBal != null) {
                                JSONObject main = mainBal.optJSONObject("main");
                                JSONObject data = mainBal.optJSONObject("data");
                                JSONObject voice = mainBal.optJSONObject("voice");
                                if (main != null) {
                                    tvMainBalance.setText(main.optInt("amount", 0) + " " + main.optString("unit", "Ks"));
                                }
                                if (data != null) {
                                    tvData.setText(data.optInt("amount", 0) + " " + data.optString("unit", "MB"));
                                }
                                if (voice != null) {
                                    tvVoice.setText(voice.optInt("amount", 0) + " " + voice.optString("unit", "Min"));
                                }
                            }
                        }
                    } catch (Exception ignored) {}
                    onRequestDone();
                });
            }
        });
    }

    private void goToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
