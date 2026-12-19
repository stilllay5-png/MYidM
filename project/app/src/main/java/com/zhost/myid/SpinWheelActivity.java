package com.zhost.myid;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.button.MaterialButton;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONObject;

public class SpinWheelActivity extends AppCompatActivity {
    private static final String BASE = "https://kong.mascom.vn";

    private TextView tvBananaBalance, tvFreeSpins, tvSpinPrice, tvSpinLog;
    private MaterialButton btnAutoSpin;
    private TextView[] chips;
    private final int[] chipValues = {1, 5, 10, 20, 50};

    private String kongToken;
    private int turnFree = 0;
    private int spinPrice = 0;
    private long bananas = 0;
    private int selectedCount = 1;
    private int remaining = 0;
    private volatile boolean isSpinning = false;
    private final StringBuilder logBuilder = new StringBuilder();

    private final ExecutorService exec = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final OkHttpClient http = new OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_spin_wheel);

        SessionManager session = new SessionManager(this);
        kongToken = getIntent().getStringExtra("kongToken");
        if (kongToken == null || kongToken.isEmpty()) {
            kongToken = session.getKongToken();
        }
        bananas = getIntent().getLongExtra("bananas", 0L);

        tvBananaBalance = findViewById(R.id.tvBananaBalance);
        tvFreeSpins = findViewById(R.id.tvFreeSpins);
        tvSpinPrice = findViewById(R.id.tvSpinPrice);
        tvSpinLog = findViewById(R.id.tvSpinLog);
        btnAutoSpin = findViewById(R.id.btnAutoSpin);

        chips = new TextView[]{
                findViewById(R.id.chip1),
                findViewById(R.id.chip5),
                findViewById(R.id.chip10),
                findViewById(R.id.chip20),
                findViewById(R.id.chip50)
        };

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());

        for (int i = 0; i < chips.length; i++) {
            final int val = chipValues[i];
            chips[i].setOnClickListener(v -> {
                if (!isSpinning) selectCount(val);
            });
        }

        btnAutoSpin.setOnClickListener(v -> {
            if (isSpinning) {
                stopSpin();
            } else {
                startSpin();
            }
        });

        updateBananaDisplay();
        selectCount(1);
        fetchSpinList();
    }

    @Override
    protected void onDestroy() {
        isSpinning = false;
        ui.removeCallbacksAndMessages(null);
        exec.shutdownNow();
        super.onDestroy();
    }

    private void selectCount(int count) {
        selectedCount = count;
        for (int i = 0; i < chipValues.length; i++) {
            if (chipValues[i] == count) {
                chips[i].setBackgroundResource(R.drawable.bg_badge_blue_solid);
                chips[i].setTextColor(0xFFFFFFFF);
            } else {
                chips[i].setBackgroundResource(R.drawable.bg_console_box);
                chips[i].setTextColor(0xFF334155);
            }
        }
        updateSpinButton();
    }

    private void fetchSpinList() {
        if (kongToken == null || kongToken.isEmpty()) {
            toast("Kong Token မရှိပါ");
            return;
        }
        btnAutoSpin.setEnabled(false);
        btnAutoSpin.setText("Loading...");

        exec.execute(() -> {
            try {
                Request req = new Request.Builder()
                        .url(BASE + "/api/luckSpin/list")
                        .get()
                        .addHeader("Authorization", "Bearer " + kongToken)
                        .addHeader("Content-Type", "application/json")
                        .build();
                try (Response resp = http.newCall(req).execute()) {
                    String body = resp.body() != null ? resp.body().string() : "{}";
                    JSONObject data = new JSONObject(body).optJSONObject("data");
                    final int free = data != null ? data.optInt("turnFree", 0) : 0;
                    final int price = data != null ? data.optInt("price", 0) : 0;
                    ui.post(() -> {
                        turnFree = free;
                        spinPrice = price;
                        tvFreeSpins.setText(String.valueOf(turnFree));
                        tvSpinPrice.setText(String.format(Locale.getDefault(), "%,d", spinPrice));
                        updateSpinButton();
                    });
                }
            } catch (Exception e) {
                ui.post(() -> {
                    btnAutoSpin.setText("Retry");
                    btnAutoSpin.setEnabled(true);
                    toast("Spin list မရပါ: " + e.getMessage());
                });
            }
        });
    }

    private void startSpin() {
        if (turnFree <= 0 && bananas < spinPrice) {
            toast("Banana မလောက်ပါ");
            return;
        }
        isSpinning = true;
        remaining = selectedCount;
        btnAutoSpin.setBackgroundTintList(ColorStateList.valueOf(0xFFDC2626));
        btnAutoSpin.setText("■ STOP (" + remaining + " left)");
        doOneSpin();
    }

    private void stopSpin() {
        isSpinning = false;
        remaining = 0;
        btnAutoSpin.setBackgroundTintList(ColorStateList.valueOf(0xFF1976D2));
        updateSpinButton();
    }

    private void doOneSpin() {
        if (!isSpinning || remaining <= 0) {
            stopSpin();
            return;
        }
        if (turnFree <= 0 && bananas < spinPrice) {
            toast("Banana ကုန်သွားပါပြီ");
            stopSpin();
            return;
        }

        exec.execute(() -> {
            try {
                Request req = new Request.Builder()
                        .url(BASE + "/api/luckSpin/spin")
                        .get()
                        .addHeader("Authorization", "Bearer " + kongToken)
                        .addHeader("Content-Type", "application/json")
                        .build();
                try (Response resp = http.newCall(req).execute()) {
                    String body = resp.body() != null ? resp.body().string() : "{}";
                    if (!resp.isSuccessful()) {
                        ui.post(() -> {
                            toast("Spin မအောင်မြင်ပါ (" + resp.code() + ")");
                            stopSpin();
                        });
                        return;
                    }
                    JSONObject data = new JSONObject(body).optJSONObject("data");
                    String desc = data != null ? data.optString("description", "Prize") : "Prize";
                    int val = 0;
                    String type = desc;
                    if (data != null) {
                        JSONArray rewards = data.optJSONArray("rewards");
                        if (rewards != null && rewards.length() > 0) {
                            JSONObject r0 = rewards.getJSONObject(0);
                            val = r0.optInt("value", 0);
                            type = r0.optString("typeItem", desc);
                        }
                    }

                    if (turnFree > 0) {
                        turnFree--;
                    } else {
                        bananas = Math.max(0L, bananas - spinPrice);
                    }
                    if ("BANANA".equalsIgnoreCase(type)) {
                        bananas += val;
                    }

                    final String line = "• " + rewardName(type) + (val > 0 ? " +" + val : "");
                    ui.post(() -> {
                        remaining--;
                        tvFreeSpins.setText(String.valueOf(turnFree));
                        updateBananaDisplay();
                        appendLog(line);

                        if (isSpinning && remaining > 0) {
                            btnAutoSpin.setText("■ STOP (" + remaining + " left)");
                            ui.postDelayed(this::doOneSpin, 600L);
                        } else {
                            stopSpin();
                            toast("Spin ပြီးဆုံးပါပြီ!");
                        }
                    });
                }
            } catch (Exception e) {
                ui.post(() -> {
                    toast("Error: " + e.getMessage());
                    stopSpin();
                });
            }
        });
    }

    private void updateSpinButton() {
        if (isSpinning) return;
        int freeUse = Math.min(turnFree, selectedCount);
        int paidUse = selectedCount - freeUse;
        long cost = (long) paidUse * spinPrice;

        if (freeUse > 0 && paidUse > 0) {
            btnAutoSpin.setText(String.format(Locale.getDefault(), "SPIN (%d Free + %,d 🍌)", freeUse, cost));
        } else if (freeUse > 0) {
            btnAutoSpin.setText("SPIN (" + freeUse + " Free)");
        } else {
            btnAutoSpin.setText(String.format(Locale.getDefault(), "SPIN (%,d 🍌)", cost));
        }
        boolean canSpin = freeUse > 0 || bananas >= cost;
        btnAutoSpin.setEnabled(canSpin);
        btnAutoSpin.setAlpha(canSpin ? 1.0f : 0.5f);
    }

    private void updateBananaDisplay() {
        tvBananaBalance.setText(String.format(Locale.getDefault(), "%,d", bananas));
    }

    private void appendLog(String line) {
        if (logBuilder.length() > 0) logBuilder.insert(0, "\n");
        logBuilder.insert(0, line);
        tvSpinLog.setText(logBuilder.toString());
    }

    private String rewardName(String type) {
        if (type == null) return "Prize";
        switch (type.toUpperCase(Locale.ROOT)) {
            case "TURN_LUCKY_SPIN": return "Extra Lucky Spin";
            case "MAGNET": return "Magnet";
            case "REBORN": return "Reborn";
            case "TICKET": return "Ticket";
            case "GOOD_LUCK": return "Good Luck";
            case "PROTECT": return "Shield Protect";
            case "BANANA": return "Bananas";
            case "X2BANANA": return "×2 Banana Boost";
            default: return type;
        }
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
