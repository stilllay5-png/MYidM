package com.zhost.myid;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONObject;

public class GameStoreActivity extends AppCompatActivity {
    private static final String GAME_BASE = MyIDGoActivity.GAME_BASE;

    private TextView tabSub, tabOneTime, tabIngame, tvStoreError;
    private SwipeRefreshLayout swipeRefresh;
    private ScrollView svStore;
    private LinearLayout llStoreItems, llStoreError;
    private ProgressBar pbStoreLoading;

    private SharedPreferences goPrefs;
    private ExecutorService exec;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final OkHttpClient http = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .build();

    private int currentTab = 0;
    private final String[] categoryIds = {null, null, null};
    private final JSONArray[] cachedItems = {null, null, null};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_game_store);

        goPrefs = getSharedPreferences(MyIDGoActivity.PREFS_GO, MODE_PRIVATE);
        exec = Executors.newCachedThreadPool();

        tabSub = findViewById(R.id.tabSub);
        tabOneTime = findViewById(R.id.tabOneTime);
        tabIngame = findViewById(R.id.tabIngame);
        swipeRefresh = findViewById(R.id.swipeRefresh);
        svStore = findViewById(R.id.svStore);
        llStoreItems = findViewById(R.id.llStoreItems);
        pbStoreLoading = findViewById(R.id.pbStoreLoading);
        llStoreError = findViewById(R.id.llStoreError);
        tvStoreError = findViewById(R.id.tvStoreError);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnStoreRetry).setOnClickListener(v -> reloadCurrent());

        tabSub.setOnClickListener(v -> switchTab(0));
        tabOneTime.setOnClickListener(v -> switchTab(1));
        tabIngame.setOnClickListener(v -> switchTab(2));

        swipeRefresh.setColorSchemeColors(0xFF1976D2);
        swipeRefresh.setOnRefreshListener(this::reloadCurrent);

        loadCategories();
    }

    @Override
    protected void onDestroy() {
        if (exec != null) exec.shutdownNow();
        super.onDestroy();
    }

    private void reloadCurrent() {
        cachedItems[currentTab] = null;
        if (categoryIds[currentTab] != null) {
            loadTabItems(currentTab, categoryIds[currentTab]);
        } else {
            loadCategories();
        }
    }

    private void loadCategories() {
        String token = goPrefs.getString(MyIDGoActivity.KEY_GAME_TOKEN, "");
        if (token == null || token.isEmpty()) {
            showError("MyID GO ကို အရင်ဖွင့်ပြီး Login ဝင်ပေးပါ");
            return;
        }
        showLoading(true);
        exec.execute(() -> {
            try {
                Request req = new Request.Builder()
                        .url(GAME_BASE + "/game/store/categories")
                        .addHeader("Authorization", "Bearer " + token)
                        .addHeader("Accept", "application/json")
                        .build();
                try (Response resp = http.newCall(req).execute()) {
                    String body = resp.body() != null ? resp.body().string() : "{}";
                    if (!resp.isSuccessful()) {
                        showError("Store ဖွင့်၍ မရပါ (HTTP " + resp.code() + ")");
                        return;
                    }
                    JSONArray data = new JSONObject(body).optJSONArray("data");
                    if (data == null || data.length() == 0) {
                        showError("Store category မတွေ့ပါ");
                        return;
                    }
                    for (int i = 0; i < data.length(); i++) {
                        JSONObject c = data.getJSONObject(i);
                        int order = c.optInt("display_order", i + 1) - 1;
                        String id = c.optString("id", "");
                        if (order >= 0 && order < 3 && !id.isEmpty()) {
                            categoryIds[order] = id;
                        }
                    }
                    ui.post(() -> switchTab(0));
                }
            } catch (Exception e) {
                showError("Network error: " + e.getMessage());
            }
        });
    }

    private void switchTab(int tab) {
        currentTab = tab;
        applyTabStyle(tabSub, tab == 0);
        applyTabStyle(tabOneTime, tab == 1);
        applyTabStyle(tabIngame, tab == 2);

        if (cachedItems[tab] != null) {
            renderItems(cachedItems[tab]);
            return;
        }
        String catId = categoryIds[tab];
        if (catId == null || catId.isEmpty()) {
            renderItems(new JSONArray());
        } else {
            loadTabItems(tab, catId);
        }
    }

    private void applyTabStyle(TextView tv, boolean active) {
        if (active) {
            tv.setBackgroundResource(R.drawable.bg_badge_blue_solid);
            tv.setTextColor(0xFFFFFFFF);
        } else {
            tv.setBackgroundColor(0x00000000);
            tv.setTextColor(0xFFDBEAFE);
        }
    }

    private void loadTabItems(final int tab, final String catId) {
        final String token = goPrefs.getString(MyIDGoActivity.KEY_GAME_TOKEN, "");
        if (token == null || token.isEmpty()) {
            showError("Game token မရှိပါ");
            return;
        }
        showLoading(true);
        exec.execute(() -> {
            try {
                Request req = new Request.Builder()
                        .url(GAME_BASE + "/game/store/categories/" + catId + "/items")
                        .addHeader("Authorization", "Bearer " + token)
                        .addHeader("Accept", "application/json")
                        .build();
                try (Response resp = http.newCall(req).execute()) {
                    String body = resp.body() != null ? resp.body().string() : "{}";
                    if (!resp.isSuccessful()) {
                        showError("Package ဖွင့်၍ မရပါ (HTTP " + resp.code() + ")");
                        return;
                    }
                    JSONArray arr = new JSONObject(body).optJSONArray("data");
                    final JSONArray items = arr != null ? arr : new JSONArray();
                    cachedItems[tab] = items;
                    ui.post(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        if (currentTab == tab) renderItems(items);
                    });
                }
            } catch (Exception e) {
                showError("Network error: " + e.getMessage());
            }
        });
    }

    private void renderItems(JSONArray items) {
        showLoading(false);
        llStoreError.setVisibility(View.GONE);
        svStore.setVisibility(View.VISIBLE);
        llStoreItems.removeAllViews();

        if (items == null || items.length() == 0) {
            TextView empty = new TextView(this);
            empty.setText("Package မရှိသေးပါ");
            empty.setTextColor(0xFF64748B);
            empty.setTextSize(14f);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(48), 0, dp(48));
            llStoreItems.addView(empty);
            return;
        }

        for (int i = 0; i < items.length(); i++) {
            JSONObject obj = items.optJSONObject(i);
            if (obj != null) addStoreCard(obj);
        }
    }

    private void addStoreCard(final JSONObject obj) {
        final String id = obj.optString("id", "");
        String rawName = obj.optString("name", "Package");
        int price = obj.optInt("price", 0);
        String type = obj.optString("type", "KS");
        String regType = obj.optString("reg_type", "CHARGE");
        boolean subscribed = obj.optBoolean("subscribed", false);
        final boolean isSub = "SUB".equalsIgnoreCase(regType);
        final boolean isDiamond = "DIAMOND".equalsIgnoreCase(type);

        final String name = (isDiamond && rawName.contains("Diamond"))
                ? rawName.replace("Diamond", "Energy") : rawName;
        final String priceLabel = price <= 0 ? "Free"
                : (isDiamond ? String.format(Locale.getDefault(), "%,d 💎", price)
                : String.format(Locale.getDefault(), "%,d Ks", price));
        final String itemsDesc = buildItemsText(obj.optJSONArray("items"));

        MaterialCardView card = new MaterialCardView(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        card.setLayoutParams(lp);
        card.setRadius(dp(16));
        card.setCardElevation(5f);
        card.setCardBackgroundColor(0xFFFFFFFF);
        card.setStrokeColor(0xFFCBD5E1);
        card.setStrokeWidth(dp(1));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(14), dp(14), dp(14));

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvName = new TextView(this);
        tvName.setText(name);
        tvName.setTextColor(0xFF0F172A);
        tvName.setTextSize(15f);
        tvName.setTypeface(null, Typeface.BOLD);
        left.addView(tvName);

        TextView tvTag = new TextView(this);
        tvTag.setText(isSub ? "Subscription • Monthly" : (isDiamond ? "Ingame Purchase" : "One Time"));
        tvTag.setTextColor(isSub ? 0xFFD97706 : (isDiamond ? 0xFF1976D2 : 0xFF059669));
        tvTag.setTextSize(11f);
        tvTag.setTypeface(null, Typeface.BOLD);
        left.addView(tvTag);

        if (!itemsDesc.isEmpty()) {
            TextView tvItems = new TextView(this);
            tvItems.setText(itemsDesc);
            tvItems.setTextColor(0xFF475569);
            tvItems.setTextSize(12f);
            tvItems.setPadding(0, dp(4), 0, 0);
            left.addView(tvItems);
        }

        MaterialButton btnBuy = new MaterialButton(this);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(40));
        bLp.setMarginStart(dp(10));
        btnBuy.setLayoutParams(bLp);
        btnBuy.setInsetTop(0);
        btnBuy.setInsetBottom(0);
        btnBuy.setCornerRadius(dp(10));
        btnBuy.setAllCaps(false);
        btnBuy.setTextSize(12f);
        btnBuy.setTextColor(0xFFFFFFFF);
        btnBuy.setText(subscribed ? "ဝယ်ယူပြီး" : priceLabel);
        btnBuy.setEnabled(!subscribed);
        btnBuy.setBackgroundTintList(ColorStateList.valueOf(subscribed ? 0xFF94A3B8 : 0xFF1976D2));

        if (!subscribed) {
            btnBuy.setOnClickListener(v -> confirmPurchase(id, name, priceLabel, itemsDesc, isSub, btnBuy));
        }

        row.addView(left);
        row.addView(btnBuy);
        card.addView(row);
        llStoreItems.addView(card);
    }

    private void confirmPurchase(String id, String name, String priceLabel, String itemsDesc,
                                 boolean isSub, MaterialButton btnBuy) {
        String msg = name + "\n" + (!itemsDesc.isEmpty() ? itemsDesc + "\n\n" : "\n")
                + "စျေးနှုန်း: " + priceLabel + "\nဝယ်ယူမည်လား?";
        new AlertDialog.Builder(this)
                .setTitle("ဝယ်ယူမှု အတည်ပြုပါ")
                .setMessage(msg)
                .setNegativeButton("မဝယ်ပါ", null)
                .setPositiveButton("ဝယ်ယူမည်", (d, w) -> doPurchase(id, name, priceLabel, isSub, btnBuy))
                .show();
    }

    private void doPurchase(String id, String name, String priceLabel, boolean isSub, MaterialButton btnBuy) {
        final String token = goPrefs.getString(MyIDGoActivity.KEY_GAME_TOKEN, "");
        if (token == null || token.isEmpty()) {
            toast("Game token မရှိပါ");
            return;
        }
        btnBuy.setEnabled(false);
        btnBuy.setText("...");

        exec.execute(() -> {
            try {
                Request req = new Request.Builder()
                        .url(GAME_BASE + "/game/store/" + id + "/subscribe")
                        .get()
                        .addHeader("Authorization", "Bearer " + token)
                        .addHeader("Content-Type", "application/json")
                        .addHeader("Accept", "application/json")
                        .build();
                try (Response resp = http.newCall(req).execute()) {
                    String body = resp.body() != null ? resp.body().string() : "{}";
                    JSONObject json = new JSONObject(body);
                    String code = json.optString("code", "-1");
                    final String msg = json.optString("message", json.optString("error_desc", "Done"));
                    final boolean success = "0".equals(code);
                    final boolean already = "CM_0053".equals(code);

                    ui.post(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        if (success || already) {
                            setResult(RESULT_OK);
                            toast((success ? "✓ " : "ℹ️ ") + name + " — " + msg);
                            btnBuy.setText(isSub ? "ဝယ်ယူပြီး" : priceLabel);
                            btnBuy.setEnabled(false);
                            btnBuy.setBackgroundTintList(ColorStateList.valueOf(0xFF94A3B8));
                            ui.postDelayed(this::reloadCurrent, 1000L);
                        } else {
                            toast("✗ " + msg);
                            btnBuy.setEnabled(true);
                            btnBuy.setText(priceLabel);
                        }
                    });
                }
            } catch (Exception e) {
                ui.post(() -> {
                    toast("Error: " + e.getMessage());
                    btnBuy.setEnabled(true);
                    btnBuy.setText(priceLabel);
                });
            }
        });
    }

    private String buildItemsText(JSONArray arr) {
        if (arr == null || arr.length() == 0) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject item = arr.optJSONObject(i);
            if (item == null) continue;
            int qty = item.optInt("quantity", 1);
            String t = item.optString("type", "").toUpperCase(Locale.US).replace("_", " ");
            if (sb.length() > 0) sb.append("  +  ");
            sb.append(qty).append(" ").append(t);
        }
        return sb.toString();
    }

    private void showLoading(boolean loading) {
        ui.post(() -> {
            pbStoreLoading.setVisibility(loading ? View.VISIBLE : View.GONE);
            if (loading) {
                llStoreError.setVisibility(View.GONE);
                svStore.setVisibility(View.GONE);
            } else {
                swipeRefresh.setRefreshing(false);
            }
        });
    }

    private void showError(final String msg) {
        ui.post(() -> {
            if (isFinishing() || isDestroyed()) return;
            pbStoreLoading.setVisibility(View.GONE);
            swipeRefresh.setRefreshing(false);
            svStore.setVisibility(View.GONE);
            tvStoreError.setText(msg);
            llStoreError.setVisibility(View.VISIBLE);
        });
    }

    private int dp(int val) {
        return Math.round(val * getResources().getDisplayMetrics().density);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
