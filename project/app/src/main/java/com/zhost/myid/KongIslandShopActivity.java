package com.zhost.myid;

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.NestedScrollView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONObject;

public class KongIslandShopActivity extends AppCompatActivity {
    private static final String BASE = "https://kong.mascom.vn";

    private TextView tvTabSubscription, tvTabRetail, tvTabHint, tvEmpty;
    private View tabSubscriptionUnderline, tabRetailUnderline;
    private ProgressBar pbLoading;
    private NestedScrollView svPackages;
    private LinearLayout llPackages;

    private SessionManager session;
    private ExecutorService exec;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final OkHttpClient http = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build();

    private boolean isSubscriptionTab = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_kong_island_shop);

        session = new SessionManager(this);
        exec = Executors.newSingleThreadExecutor();

        tvTabSubscription = findViewById(R.id.tvTabSubscription);
        tvTabRetail = findViewById(R.id.tvTabRetail);
        tabSubscriptionUnderline = findViewById(R.id.tabSubscriptionUnderline);
        tabRetailUnderline = findViewById(R.id.tabRetailUnderline);
        tvTabHint = findViewById(R.id.tvTabHint);
        pbLoading = findViewById(R.id.pbLoading);
        tvEmpty = findViewById(R.id.tvEmpty);
        svPackages = findViewById(R.id.svPackages);
        llPackages = findViewById(R.id.llPackages);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.tabSubscription).setOnClickListener(v -> switchTab(true));
        findViewById(R.id.tabRetail).setOnClickListener(v -> switchTab(false));

        fetchPackages("RENEW");
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (exec != null) exec.shutdownNow();
    }

    private void switchTab(boolean subscribe) {
        if (isSubscriptionTab == subscribe) return;
        isSubscriptionTab = subscribe;
        updateTabBar();
        fetchPackages(subscribe ? "RENEW" : "RETAIL");
    }

    private void updateTabBar() {
        if (isSubscriptionTab) {
            tvTabSubscription.setTextColor(0xFF1976D2);
            tvTabSubscription.setTypeface(null, Typeface.BOLD);
            tabSubscriptionUnderline.setBackgroundColor(0xFF1976D2);

            tvTabRetail.setTextColor(0xFF64748B);
            tvTabRetail.setTypeface(null, Typeface.NORMAL);
            tabRetailUnderline.setBackgroundColor(0x00000000);
        } else {
            tvTabRetail.setTextColor(0xFF1976D2);
            tvTabRetail.setTypeface(null, Typeface.BOLD);
            tabRetailUnderline.setBackgroundColor(0xFF1976D2);

            tvTabSubscription.setTextColor(0xFF64748B);
            tvTabSubscription.setTypeface(null, Typeface.NORMAL);
            tabSubscriptionUnderline.setBackgroundColor(0x00000000);
        }
    }

    private void fetchPackages(final String type) {
        showLoading();
        final String token = session.getKongToken();
        if (!ok(token)) {
            showEmpty("Kong Island ကို အရင်ဖွင့်ပြီး Login ဝင်ပါ။");
            return;
        }
        exec.execute(() -> {
            try {
                Request req = new Request.Builder()
                        .url(BASE + "/api/package/list?type=" + type)
                        .get()
                        .addHeader("Accept", "*/*")
                        .addHeader("Content-Type", "application/json")
                        .addHeader("Authorization", "Bearer " + token)
                        .addHeader("User-Agent", "Mozilla/5.0")
                        .build();
                try (Response resp = http.newCall(req).execute()) {
                    final String body = resp.body() != null ? resp.body().string() : "";
                    if (resp.isSuccessful()) {
                        ui.post(() -> parseAndShow(body, type));
                    } else {
                        showEmpty("Error " + resp.code() + " — Package list ယူ၍ မရပါ။");
                    }
                }
            } catch (Exception e) {
                showEmpty("Network error: " + e.getMessage());
            }
        });
    }

    private void parseAndShow(String rawJson, String type) {
        if (isFinishing() || isDestroyed()) return;
        try {
            JSONObject json = new JSONObject(rawJson);
            if (!json.optBoolean("success", false)) {
                showEmpty(json.optString("message", "Package list ယူ၍ မရပါ။"));
                return;
            }
            JSONObject data = json.optJSONObject("data");
            JSONArray list = data != null ? data.optJSONArray("listPackage") : null;
            if (list == null || list.length() == 0) {
                showEmpty("Package မရှိသေးပါ။");
                return;
            }

            pbLoading.setVisibility(View.GONE);
            tvEmpty.setVisibility(View.GONE);
            llPackages.removeAllViews();

            if ("RENEW".equals(type)) {
                tvTabHint.setText("ကြိုက်သော package ကို subscribe လုပ်ပါ — ဆက်တိုက် auto-renew ဖြစ်သည်");
            } else {
                tvTabHint.setText("တစ်ကြိမ်ဝယ်ပြီး ချက်ချင်းသုံးနိုင်သည် — VIP account လိုသည်");
            }

            for (int i = 0; i < list.length(); i++) {
                JSONObject pkg = list.optJSONObject(i);
                if (pkg != null) addPackageCard(pkg);
            }
            svPackages.setVisibility(View.VISIBLE);
        } catch (Exception e) {
            showEmpty("Parse error: " + e.getMessage());
        }
    }

    private void addPackageCard(JSONObject pkg) {
        final String code = pkg.optString("code", "");
        final String name = pkg.optString("name", "Package");
        double price = pkg.optDouble("price", 0.0d);
        String priceType = pkg.optString("typePrice", "MMK");
        int ticket = pkg.optInt("ticket", 0);
        int banana = pkg.optInt("banana", 0);
        int magnet = pkg.optInt("magnet", 0);
        int protect = pkg.optInt("protect", 0);
        int reborn = pkg.optInt("reborn", 0);
        int x2banana = pkg.optInt("x2banana", 0);
        boolean autoRenew = pkg.optBoolean("autoRenew", false);
        boolean vipRequire = pkg.optBoolean("vipRequire", false);
        boolean alreadyBought = pkg.optBoolean("cancelButton", false);

        MaterialCardView card = new MaterialCardView(this);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardLp.setMargins(0, 0, 0, dp(10));
        card.setLayoutParams(cardLp);
        card.setRadius(dp(16));
        card.setCardElevation(3f);
        card.setCardBackgroundColor(0xFFFFFFFF);
        card.setStrokeColor(0xFFE2E8F0);
        card.setStrokeWidth(dp(1));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(14), dp(14), dp(14));

        // Top Row: Icon + Title/Badge/Price + Buy Button
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        ImageView ivIcon = new ImageView(this);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(44), dp(44));
        iconLp.setMarginEnd(dp(12));
        ivIcon.setLayoutParams(iconLp);
        ivIcon.setBackgroundResource(R.drawable.bg_stat_box_blue);
        ivIcon.setPadding(dp(8), dp(8), dp(8), dp(8));
        ivIcon.setImageResource(R.drawable.ic_game_trophy);
        top.addView(ivIcon);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout nameRow = new LinearLayout(this);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvName = new TextView(this);
        tvName.setText(name);
        tvName.setTextColor(0xFF0F172A);
        tvName.setTextSize(15f);
        tvName.setTypeface(null, Typeface.BOLD);
        nameRow.addView(tvName);

        if (autoRenew || vipRequire) {
            TextView tvBadge = new TextView(this);
            LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            badgeLp.setMarginStart(dp(6));
            tvBadge.setLayoutParams(badgeLp);
            tvBadge.setBackgroundResource(R.drawable.bg_pill_blue_light);
            tvBadge.setPadding(dp(6), dp(2), dp(6), dp(2));
            tvBadge.setText(autoRenew ? "AUTO" : "VIP");
            tvBadge.setTextColor(0xFF0369A1);
            tvBadge.setTextSize(9f);
            tvBadge.setTypeface(null, Typeface.BOLD);
            nameRow.addView(tvBadge);
        }
        titleCol.addView(nameRow);

        TextView tvPrice = new TextView(this);
        tvPrice.setText(String.format(Locale.getDefault(), "%,.0f %s", price, priceType));
        tvPrice.setTextColor(0xFF1976D2);
        tvPrice.setTextSize(13f);
        tvPrice.setTypeface(null, Typeface.BOLD);
        titleCol.addView(tvPrice);

        top.addView(titleCol);

        final MaterialButton btnBuy = new MaterialButton(this);
        btnBuy.setLayoutParams(new LinearLayout.LayoutParams(dp(86), dp(38)));
        btnBuy.setCornerRadius(dp(10));
        btnBuy.setPadding(0, 0, 0, 0);
        btnBuy.setTextSize(12f);
        btnBuy.setTypeface(null, Typeface.BOLD);

        if (alreadyBought) {
            btnBuy.setText("ဝယ်ပြီး");
            btnBuy.setEnabled(false);
            btnBuy.setBackgroundTintList(ColorStateList.valueOf(0xFF10B981));
            btnBuy.setTextColor(0xFFFFFFFF);
        } else {
            btnBuy.setText("ဝယ်မည်");
            btnBuy.setEnabled(true);
            btnBuy.setBackgroundTintList(ColorStateList.valueOf(0xFF1976D2));
            btnBuy.setTextColor(0xFFFFFFFF);
            btnBuy.setOnClickListener(v -> buyPackage(code, name, btnBuy));
        }
        top.addView(btnBuy);
        root.addView(top);

        // Rewards Summary Row
        StringBuilder rewards = new StringBuilder();
        if (ticket > 0) rewards.append("Ticket: ").append(ticket).append("  ");
        if (banana > 0) rewards.append("Banana: ").append(banana).append("  ");
        if (magnet > 0) rewards.append("Magnet: ").append(magnet).append("  ");
        if (protect > 0) rewards.append("Protect: ").append(protect).append("  ");
        if (reborn > 0) rewards.append("Reborn: ").append(reborn).append("  ");
        if (x2banana > 0) rewards.append("2x: ").append(x2banana);

        if (rewards.length() > 0) {
            TextView tvRewards = new TextView(this);
            LinearLayout.LayoutParams rewLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rewLp.topMargin = dp(10);
            tvRewards.setLayoutParams(rewLp);
            tvRewards.setBackgroundResource(R.drawable.bg_console_box);
            tvRewards.setPadding(dp(10), dp(7), dp(10), dp(7));
            tvRewards.setText(rewards.toString().trim());
            tvRewards.setTextColor(0xFF334155);
            tvRewards.setTextSize(11.5f);
            root.addView(tvRewards);
        }

        card.addView(root);
        llPackages.addView(card);
    }

    private void buyPackage(final String code, final String pkgName, final MaterialButton btn) {
        if (!ok(code)) return;
        final String token = session.getKongToken();
        if (!ok(token)) {
            Toast.makeText(this, "Kong Island ကို အရင်ဖွင့်ပြီး Login ဝင်ပါ။", Toast.LENGTH_SHORT).show();
            return;
        }
        btn.setEnabled(false);
        btn.setText("...");

        exec.execute(() -> {
            String msg;
            boolean success = false;
            try {
                JSONObject payload = new JSONObject();
                payload.put("code", code);

                Request req = new Request.Builder()
                        .url(BASE + "/api/package/buy-package")
                        .post(RequestBody.create(MediaType.parse("application/json"), payload.toString()))
                        .addHeader("Accept", "*/*")
                        .addHeader("Content-Type", "application/json")
                        .addHeader("Authorization", "Bearer " + token)
                        .addHeader("Origin", BASE)
                        .addHeader("User-Agent", "Mozilla/5.0")
                        .build();

                try (Response resp = http.newCall(req).execute()) {
                    String body = resp.body() != null ? resp.body().string() : "{}";
                    JSONObject json = new JSONObject(body);
                    if (json.optBoolean("success", false)) {
                        success = true;
                        msg = pkgName + " ဝယ်ယူပြီးပါပြီ!";
                    } else {
                        msg = json.optString("message", "ဝယ်ယူ၍ မရပါ။");
                    }
                }
            } catch (Exception e) {
                msg = "Network error: " + e.getMessage();
            }

            final String finalMsg = msg;
            final boolean finalSuccess = success;
            ui.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                Toast.makeText(KongIslandShopActivity.this, finalMsg, Toast.LENGTH_LONG).show();
                if (finalSuccess) {
                    btn.setText("ဝယ်ပြီး");
                    ui.postDelayed(() -> {
                        if (!isFinishing() && !isDestroyed()) {
                            btn.setEnabled(true);
                            btn.setText("ဝယ်မည်");
                        }
                    }, 1200L);
                } else {
                    btn.setEnabled(true);
                    btn.setText("ဝယ်မည်");
                }
            });
        });
    }

    private void showLoading() {
        ui.post(() -> {
            if (!isFinishing() && !isDestroyed()) {
                pbLoading.setVisibility(View.VISIBLE);
                tvEmpty.setVisibility(View.GONE);
                svPackages.setVisibility(View.GONE);
                llPackages.removeAllViews();
            }
        });
    }

    private void showEmpty(final String msg) {
        ui.post(() -> {
            if (!isFinishing() && !isDestroyed()) {
                pbLoading.setVisibility(View.GONE);
                svPackages.setVisibility(View.GONE);
                tvEmpty.setText(msg);
                tvEmpty.setVisibility(View.VISIBLE);
            }
        });
    }

    private int dp(int val) {
        return Math.round(val * getResources().getDisplayMetrics().density);
    }

    private boolean ok(String s) {
        return s != null && !s.isEmpty();
    }
}
