package com.zhost.myid;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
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

public class KongIslandExchangeActivity extends AppCompatActivity {
    private static final String BASE = "https://kong.mascom.vn";

    private TextView tvBananaBalance, tvEmpty;
    private ProgressBar pbLoading;
    private NestedScrollView svItems;
    private LinearLayout llItems;

    private SessionManager session;
    private ExecutorService exec;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final OkHttpClient http = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_kong_island_exchange);

        session = new SessionManager(this);
        exec = Executors.newSingleThreadExecutor();

        tvBananaBalance = findViewById(R.id.tvBananaBalance);
        pbLoading = findViewById(R.id.pbLoading);
        tvEmpty = findViewById(R.id.tvEmpty);
        svItems = findViewById(R.id.svItems);
        llItems = findViewById(R.id.llItems);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());

        loadAll();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (exec != null) exec.shutdownNow();
    }

    private void loadAll() {
        showLoading();
        final String token = session.getKongToken();
        if (!ok(token)) {
            showEmpty("Kong Island ကို အရင်ဖွင့်ပြီး Login ဝင်ပါ။");
            return;
        }
        exec.execute(() -> fetchBananaBalance(token));
        exec.execute(() -> fetchExchangeItems(token));
    }

    private void fetchBananaBalance(String token) {
        try {
            Request req = new Request.Builder()
                    .url(BASE + "/api/user/info")
                    .get()
                    .addHeader("Accept", "*/*")
                    .addHeader("Authorization", "Bearer " + token)
                    .addHeader("User-Agent", "Mozilla/5.0")
                    .build();
            try (Response resp = http.newCall(req).execute()) {
                String body = resp.body() != null ? resp.body().string() : "{}";
                JSONObject json = new JSONObject(body);
                if (json.optBoolean("success", false)) {
                    JSONObject data = json.optJSONObject("data");
                    JSONObject gd = data != null ? data.optJSONObject("gameData") : null;
                    final long banana = gd != null ? gd.optLong("totalBanana", 0L) : 0L;
                    final int x2 = gd != null ? gd.optInt("total2xBanana", 0) : 0;
                    ui.post(() -> {
                        if (!isFinishing() && !isDestroyed()) {
                            tvBananaBalance.setText(String.format(Locale.getDefault(), "%,d", banana));
                            KongIslandService svc = KongIslandService.instance;
                            if (svc != null) svc.setTotal2xBanana(x2);
                        }
                    });
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void fetchExchangeItems(String token) {
        try {
            Request req = new Request.Builder()
                    .url(BASE + "/api/shop/item")
                    .get()
                    .addHeader("Accept", "*/*")
                    .addHeader("Content-Type", "application/json")
                    .addHeader("Authorization", "Bearer " + token)
                    .addHeader("User-Agent", "Mozilla/5.0")
                    .build();
            try (Response resp = http.newCall(req).execute()) {
                final String body = resp.body() != null ? resp.body().string() : "";
                if (resp.isSuccessful()) {
                    ui.post(() -> parseItems(body));
                } else {
                    showEmpty("Error " + resp.code() + " — Item list ယူ၍ မရပါ။");
                }
            }
        } catch (Exception e) {
            showEmpty("Network error: " + e.getMessage());
        }
    }

    private void parseItems(String rawJson) {
        if (isFinishing() || isDestroyed()) return;
        try {
            JSONObject json = new JSONObject(rawJson);
            if (!json.optBoolean("success", false)) {
                showEmpty(json.optString("message", "Item list ယူ၍ မရပါ။"));
                return;
            }
            JSONArray arr = json.optJSONArray("data");
            if (arr == null || arr.length() == 0) {
                showEmpty("လဲလှယ်ရန် Item မရှိသေးပါ။");
                return;
            }

            pbLoading.setVisibility(View.GONE);
            tvEmpty.setVisibility(View.GONE);
            llItems.removeAllViews();

            for (int i = 0; i < arr.length(); i++) {
                JSONObject item = arr.optJSONObject(i);
                if (item != null) addItemCard(item);
            }
            svItems.setVisibility(View.VISIBLE);
        } catch (Exception e) {
            showEmpty("Parse error: " + e.getMessage());
        }
    }

    private void addItemCard(JSONObject item) {
        final int itemId = item.optInt("id", -1);
        final String name = item.optString("name", "Item");
        String typeItem = item.optString("typeItem", "");
        final long unitPrice = item.optLong("price", 0L);
        String desc = item.optString("description", "");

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

        // Top Row: Icon + Name/Desc + Unit Price
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(android.view.Gravity.CENTER_VERTICAL);

        ImageView ivIcon = new ImageView(this);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(44), dp(44));
        iconLp.setMarginEnd(dp(12));
        ivIcon.setLayoutParams(iconLp);
        ivIcon.setBackgroundResource(R.drawable.bg_stat_box_blue);
        ivIcon.setPadding(dp(8), dp(8), dp(8), dp(8));
        ivIcon.setImageResource(iconFor(typeItem));
        topRow.addView(ivIcon);

        LinearLayout infoCol = new LinearLayout(this);
        infoCol.setOrientation(LinearLayout.VERTICAL);
        infoCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvName = new TextView(this);
        tvName.setText(name);
        tvName.setTextColor(0xFF0F172A);
        tvName.setTextSize(15f);
        tvName.setTypeface(null, android.graphics.Typeface.BOLD);
        infoCol.addView(tvName);

        if (!desc.isEmpty()) {
            TextView tvDesc = new TextView(this);
            tvDesc.setText(desc);
            tvDesc.setTextColor(0xFF64748B);
            tvDesc.setTextSize(12f);
            infoCol.addView(tvDesc);
        }
        topRow.addView(infoCol);

        TextView tvUnit = new TextView(this);
        tvUnit.setText(String.format(Locale.getDefault(), "%,d 🍌", unitPrice));
        tvUnit.setTextColor(0xFF1976D2);
        tvUnit.setTextSize(13f);
        tvUnit.setTypeface(null, android.graphics.Typeface.BOLD);
        topRow.addView(tvUnit);

        root.addView(topRow);

        // Bottom Row: Qty (- / EditText / +) + Total + Exchange Button
        LinearLayout bottomRow = new LinearLayout(this);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);
        bottomRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams botLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        botLp.topMargin = dp(12);
        bottomRow.setLayoutParams(botLp);

        final int[] qty = {1};

        TextView btnMinus = new TextView(this);
        btnMinus.setLayoutParams(new LinearLayout.LayoutParams(dp(34), dp(34)));
        btnMinus.setBackgroundResource(R.drawable.bg_console_box);
        btnMinus.setGravity(android.view.Gravity.CENTER);
        btnMinus.setText("−");
        btnMinus.setTextColor(0xFF0F172A);
        btnMinus.setTextSize(16f);
        btnMinus.setTypeface(null, android.graphics.Typeface.BOLD);

        final EditText etQty = new EditText(this);
        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(dp(52), dp(36));
        etLp.setMargins(dp(4), 0, dp(4), 0);
        etQty.setLayoutParams(etLp);
        etQty.setBackgroundResource(R.drawable.bg_console_box);
        etQty.setGravity(android.view.Gravity.CENTER);
        etQty.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        etQty.setText("1");
        etQty.setTextColor(0xFF0F172A);
        etQty.setTextSize(13f);
        etQty.setTypeface(null, android.graphics.Typeface.BOLD);

        TextView btnPlus = new TextView(this);
        btnPlus.setLayoutParams(new LinearLayout.LayoutParams(dp(34), dp(34)));
        btnPlus.setBackgroundResource(R.drawable.bg_console_box);
        btnPlus.setGravity(android.view.Gravity.CENTER);
        btnPlus.setText("+");
        btnPlus.setTextColor(0xFF0F172A);
        btnPlus.setTextSize(16f);
        btnPlus.setTypeface(null, android.graphics.Typeface.BOLD);

        final TextView tvTotalCost = new TextView(this);
        LinearLayout.LayoutParams costLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        costLp.setMarginStart(dp(10));
        tvTotalCost.setLayoutParams(costLp);
        tvTotalCost.setText(String.format(Locale.getDefault(), "%,d 🍌", unitPrice));
        tvTotalCost.setTextColor(0xFF047857);
        tvTotalCost.setTextSize(13f);
        tvTotalCost.setTypeface(null, android.graphics.Typeface.BOLD);

        final Runnable updateCost = () ->
                tvTotalCost.setText(String.format(Locale.getDefault(), "%,d 🍌", unitPrice * Math.max(1, qty[0])));

        etQty.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                String txt = s.toString().trim();
                if (txt.isEmpty()) {
                    qty[0] = 1;
                    updateCost.run();
                    return;
                }
                try {
                    int v = Integer.parseInt(txt);
                    if (v < 1) v = 1;
                    if (v > 9999) v = 9999;
                    qty[0] = v;
                    if (!String.valueOf(v).equals(txt)) {
                        etQty.removeTextChangedListener(this);
                        etQty.setText(String.valueOf(v));
                        etQty.setSelection(etQty.getText().length());
                        etQty.addTextChangedListener(this);
                    }
                } catch (NumberFormatException ignored) {
                    qty[0] = 1;
                }
                updateCost.run();
            }
        });

        btnMinus.setOnClickListener(v -> {
            if (qty[0] > 1) {
                qty[0]--;
                etQty.setText(String.valueOf(qty[0]));
            }
        });

        btnPlus.setOnClickListener(v -> {
            if (qty[0] < 9999) {
                qty[0]++;
                etQty.setText(String.valueOf(qty[0]));
            }
        });

        final MaterialButton btnExchange = new MaterialButton(this);
        btnExchange.setLayoutParams(new LinearLayout.LayoutParams(dp(86), dp(38)));
        btnExchange.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF1976D2));
        btnExchange.setCornerRadius(dp(10));
        btnExchange.setPadding(0, 0, 0, 0);
        btnExchange.setText("လဲမည်");
        btnExchange.setTextColor(0xFFFFFFFF);
        btnExchange.setTextSize(12f);
        btnExchange.setTypeface(null, android.graphics.Typeface.BOLD);

        btnExchange.setOnClickListener(v -> {
            etQty.clearFocus();
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(etQty.getWindowToken(), 0);
            doExchange(itemId, name, Math.max(1, qty[0]), unitPrice, btnExchange);
        });

        bottomRow.addView(btnMinus);
        bottomRow.addView(etQty);
        bottomRow.addView(btnPlus);
        bottomRow.addView(tvTotalCost);
        bottomRow.addView(btnExchange);

        root.addView(bottomRow);
        card.addView(root);
        llItems.addView(card);
    }

    private void doExchange(final int itemId, final String itemName, final int count, final long unitPrice, final MaterialButton btn) {
        if (itemId < 0) return;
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
                payload.put("id", itemId);
                payload.put("value", count);

                Request req = new Request.Builder()
                        .url(BASE + "/api/shop/item")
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
                        msg = itemName + " × " + count + " ရပါပြီ! ("
                                + String.format(Locale.getDefault(), "%,d", unitPrice * count) + " banana)";
                    } else {
                        msg = json.optString("message", "လဲလှယ်၍ မရပါ။");
                    }
                }
            } catch (Exception e) {
                msg = "Network error: " + e.getMessage();
            }

            final String finalMsg = msg;
            final boolean finalSuccess = success;
            ui.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                Toast.makeText(KongIslandExchangeActivity.this, finalMsg, Toast.LENGTH_LONG).show();
                if (finalSuccess) {
                    btn.setText("ရပြီ ✓");
                    exec.execute(() -> fetchBananaBalance(token));
                    ui.postDelayed(() -> {
                        if (!isFinishing() && !isDestroyed()) {
                            btn.setEnabled(true);
                            btn.setText("လဲမည်");
                        }
                    }, 1200L);
                } else {
                    btn.setEnabled(true);
                    btn.setText("လဲမည်");
                }
            });
        });
    }

    private int iconFor(String type) {
        if (type == null) return R.drawable.ic_game_trophy;
        switch (type.toUpperCase(Locale.ROOT)) {
            case "TICKET":
                return R.drawable.ic_game_trophy;
            default:
                return R.drawable.zaw;
        }
    }

    private void showLoading() {
        ui.post(() -> {
            if (!isFinishing() && !isDestroyed()) {
                pbLoading.setVisibility(View.VISIBLE);
                tvEmpty.setVisibility(View.GONE);
                svItems.setVisibility(View.GONE);
                llItems.removeAllViews();
            }
        });
    }

    private void showEmpty(final String msg) {
        ui.post(() -> {
            if (!isFinishing() && !isDestroyed()) {
                pbLoading.setVisibility(View.GONE);
                svItems.setVisibility(View.GONE);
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
