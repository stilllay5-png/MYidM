package com.zhost.myid;

import android.content.SharedPreferences;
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
import androidx.appcompat.app.AppCompatActivity;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import com.google.android.material.card.MaterialCardView;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONObject;

public class GameHistoryActivity extends AppCompatActivity {
    private static final String GAME_BASE = MyIDGoActivity.GAME_BASE;

    private SwipeRefreshLayout swipeRefresh;
    private ScrollView svPrizes;
    private LinearLayout llPrizes, llHistoryError;
    private ProgressBar pbHistoryLoading;
    private TextView tvHistoryError;

    private SharedPreferences goPrefs;
    private ExecutorService exec;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final OkHttpClient http = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .build();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_game_history);

        goPrefs = getSharedPreferences(MyIDGoActivity.PREFS_GO, MODE_PRIVATE);
        exec = Executors.newSingleThreadExecutor();

        swipeRefresh = findViewById(R.id.swipeRefresh);
        svPrizes = findViewById(R.id.svPrizes);
        llPrizes = findViewById(R.id.llPrizes);
        pbHistoryLoading = findViewById(R.id.pbHistoryLoading);
        llHistoryError = findViewById(R.id.llHistoryError);
        tvHistoryError = findViewById(R.id.tvHistoryError);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnHistoryRetry).setOnClickListener(v -> fetchPrizes());

        swipeRefresh.setColorSchemeColors(0xFF1976D2);
        swipeRefresh.setOnRefreshListener(this::fetchPrizes);

        fetchPrizes();
    }

    @Override
    protected void onDestroy() {
        if (exec != null) exec.shutdownNow();
        super.onDestroy();
    }

    private void fetchPrizes() {
        final String token = goPrefs.getString(MyIDGoActivity.KEY_GAME_TOKEN, "");
        if (token == null || token.isEmpty()) {
            showError("MyID GO ကို အရင်ဖွင့်ပြီး Login ဝင်ပေးပါ");
            return;
        }
        showLoading(true);

        exec.execute(() -> {
            String[] urls = {
                    GAME_BASE + "/game/reward/history",
                    GAME_BASE + "/game/history",
                    GAME_BASE + "/user/reward/history"
            };
            String foundBody = null;
            try {
                for (String url : urls) {
                    Request req = new Request.Builder()
                            .url(url)
                            .addHeader("Authorization", "Bearer " + token)
                            .addHeader("Accept", "application/json")
                            .build();
                    try (Response resp = http.newCall(req).execute()) {
                        String body = resp.body() != null ? resp.body().string() : "";
                        if (resp.isSuccessful() && !body.isEmpty()) {
                            foundBody = body;
                            break;
                        }
                    }
                }
                if (foundBody == null) {
                    showError("မှတ်တမ်း ရယူ၍ မရပါ");
                    return;
                }
                JSONObject root = new JSONObject(foundBody);
                JSONArray arr = null;
                JSONObject dataObj = root.optJSONObject("data");
                if (dataObj != null) {
                    arr = dataObj.optJSONArray("data");
                    if (arr == null) arr = dataObj.optJSONArray("items");
                    if (arr == null) arr = dataObj.optJSONArray("rewards");
                }
                if (arr == null) arr = root.optJSONArray("data");
                if (arr == null) arr = root.optJSONArray("items");
                final JSONArray prizes = arr != null ? arr : new JSONArray();

                ui.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    renderPrizes(prizes);
                });
            } catch (Exception e) {
                showError("Network error: " + e.getMessage());
            }
        });
    }

    private void renderPrizes(JSONArray prizes) {
        showLoading(false);
        llHistoryError.setVisibility(View.GONE);
        svPrizes.setVisibility(View.VISIBLE);
        llPrizes.removeAllViews();

        if (prizes.length() == 0) {
            TextView empty = new TextView(this);
            empty.setText("ဆုမှတ်တမ်း မရှိသေးပါ 🎮");
            empty.setTextColor(0xFF64748B);
            empty.setTextSize(15f);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(48), 0, dp(48));
            llPrizes.addView(empty);
            return;
        }

        SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yyyy  hh:mm a", Locale.US);
        for (int i = 0; i < prizes.length(); i++) {
            JSONObject obj = prizes.optJSONObject(i);
            if (obj == null) continue;

            String name = obj.optString("reward_name",
                    obj.optString("rewardName", obj.optString("name", "Reward")));
            String type = obj.optString("reward_type",
                    obj.optString("rewardType", obj.optString("type", "PRIZE"))).toUpperCase(Locale.US);
            int val = obj.optInt("value", obj.optInt("amount", obj.optInt("quantity", 1)));
            long createdAt = obj.optLong("created_at", obj.optLong("createdAt", 0L));
            String dateStr = createdAt > 0 ? sdf.format(new Date(createdAt)) : "--";

            MaterialCardView card = new MaterialCardView(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(8);
            card.setLayoutParams(lp);
            card.setRadius(dp(14));
            card.setCardElevation(4f);
            card.setCardBackgroundColor(0xFFFFFFFF);
            card.setStrokeColor(0xFFCBD5E1);
            card.setStrokeWidth(dp(1));

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(12), dp(14), dp(12));

            TextView tvIcon = new TextView(this);
            tvIcon.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
            tvIcon.setGravity(Gravity.CENTER);
            tvIcon.setBackgroundResource(R.drawable.bg_stat_box_blue);
            tvIcon.setText(emojiForType(type));
            tvIcon.setTextSize(18f);
            row.addView(tvIcon);

            LinearLayout mid = new LinearLayout(this);
            mid.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            mLp.setMarginStart(dp(12));
            mid.setLayoutParams(mLp);

            TextView tvName = new TextView(this);
            tvName.setText(name);
            tvName.setTextColor(0xFF0F172A);
            tvName.setTextSize(14f);
            tvName.setTypeface(null, Typeface.BOLD);
            mid.addView(tvName);

            TextView tvDate = new TextView(this);
            tvDate.setText(dateStr);
            tvDate.setTextColor(0xFF64748B);
            tvDate.setTextSize(11f);
            mid.addView(tvDate);

            row.addView(mid);

            LinearLayout right = new LinearLayout(this);
            right.setOrientation(LinearLayout.VERTICAL);
            right.setGravity(Gravity.END);

            TextView tvVal = new TextView(this);
            tvVal.setText("+" + String.format(Locale.getDefault(), "%,d", val));
            tvVal.setTextColor(0xFF059669);
            tvVal.setTextSize(14f);
            tvVal.setTypeface(null, Typeface.BOLD);
            right.addView(tvVal);

            TextView tvType = new TextView(this);
            tvType.setText(type.isEmpty() ? "PRIZE" : type.replace("_", " "));
            tvType.setTextColor(0xFF1976D2);
            tvType.setTextSize(10f);
            tvType.setTypeface(null, Typeface.BOLD);
            right.addView(tvType);

            row.addView(right);
            card.addView(row);
            llPrizes.addView(card);
        }
    }

    private String emojiForType(String type) {
        switch (type) {
            case "DIAMOND": return "💎";
            case "JACKFRUIT": return "🍈";
            case "TURN_FREE":
            case "TURN_PAID":
            case "TURN": return "⚡";
            case "MB": return "📶";
            case "POINT": return "⭐";
            case "HAMMER": return "🔨";
            case "MIX": return "🔀";
            default: return "🎁";
        }
    }

    private void showLoading(boolean loading) {
        ui.post(() -> {
            pbHistoryLoading.setVisibility(loading ? View.VISIBLE : View.GONE);
            if (loading) {
                llHistoryError.setVisibility(View.GONE);
                svPrizes.setVisibility(View.GONE);
            } else {
                swipeRefresh.setRefreshing(false);
            }
        });
    }

    private void showError(final String msg) {
        ui.post(() -> {
            if (isFinishing() || isDestroyed()) return;
            pbHistoryLoading.setVisibility(View.GONE);
            swipeRefresh.setRefreshing(false);
            svPrizes.setVisibility(View.GONE);
            tvHistoryError.setText(msg);
            llHistoryError.setVisibility(View.VISIBLE);
        });
    }

    private int dp(int val) {
        return Math.round(val * getResources().getDisplayMetrics().density);
    }
}
