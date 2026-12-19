package com.zhost.myid;

import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import com.google.android.material.card.MaterialCardView;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONObject;

public class KongIslandActivity extends AppCompatActivity implements KongIslandService.GameCallback {
    private static final String BASE = "https://kong.mascom.vn";

    private SwipeRefreshLayout swipeRefresh;
    private View contentRank, rankUserFooter;
    private TextView tabPlay, tabRank, btnWeekly, btnMonthly;
    private ProgressBar pbRankLoading;
    private LinearLayout rankList;
    private TextView tvMyRank, tvMyName, tvMyBanana;

    private ImageView ivAvatar;
    private TextView tvProfileName, tvProfilePhone;
    private TextView tvBanana, tvTickets, tvBoxes, tvX2Banana;
    private Button btnShop, btnExchange, btnSpin, btnOpenBox, btnAutoPlay, btnStopPlay;
    private SwitchCompat switchAlwaysLoop;
    private TextView[] countButtons;
    private View cardGamePicker, cardPlaying;
    private TextView tvGameProgress, tvTimer, tvProgressLeft, tvProgressRight, tvInfoBanana;
    private ProgressBar progressGame;

    private SessionManager session;
    private KongIslandService.ServiceBinder binder;
    private boolean bound = false;
    private int selectedCount = 1;
    private boolean alwaysLoopEnabled = false;
    private boolean rankWeeklyActive = true;
    private String loadedAvatarUrl = "";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Handler timerHandler = new Handler(Looper.getMainLooper());
    private final OkHttpClient http = new OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build();
    private ExecutorService exec;
    private Runnable timerRunnable;

    private final int[] countValues = {1, 3, 5, 10, 20, 30};

    private final ServiceConnection conn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            binder = (KongIslandService.ServiceBinder) service;
            bound = true;
            binder.getService().setCallback(KongIslandActivity.this);
            syncFromService();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            bound = false;
            binder = null;
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_kong_island);

        exec = Executors.newCachedThreadPool();
        session = new SessionManager(this);

        // Tabs & Leaderboard Views
        tabPlay = findViewById(R.id.tabPlay);
        tabRank = findViewById(R.id.tabRank);
        swipeRefresh = findViewById(R.id.swipeRefresh);
        contentRank = findViewById(R.id.contentRank);
        btnWeekly = findViewById(R.id.btnWeekly);
        btnMonthly = findViewById(R.id.btnMonthly);
        pbRankLoading = findViewById(R.id.pbRankLoading);
        rankList = findViewById(R.id.rankList);
        rankUserFooter = findViewById(R.id.rankUserFooter);
        tvMyRank = findViewById(R.id.tvMyRank);
        tvMyName = findViewById(R.id.tvMyName);
        tvMyBanana = findViewById(R.id.tvMyBanana);

        // Play Views
        ivAvatar = findViewById(R.id.ivAvatar);
        tvProfileName = findViewById(R.id.tvProfileName);
        tvProfilePhone = findViewById(R.id.tvProfilePhone);
        tvBanana = findViewById(R.id.tvBanana);
        tvTickets = findViewById(R.id.tvTickets);
        tvBoxes = findViewById(R.id.tvBoxes);
        tvX2Banana = findViewById(R.id.tvX2Banana);
        btnShop = findViewById(R.id.btnShop);
        btnExchange = findViewById(R.id.btnExchange);
        btnSpin = findViewById(R.id.btnSpin);
        btnOpenBox = findViewById(R.id.btnOpenBox);
        btnAutoPlay = findViewById(R.id.btnAutoPlay);
        btnStopPlay = findViewById(R.id.btnStopPlay);
        switchAlwaysLoop = findViewById(R.id.switchAlwaysLoop);
        cardGamePicker = findViewById(R.id.cardGamePicker);
        cardPlaying = findViewById(R.id.cardPlaying);
        tvGameProgress = findViewById(R.id.tvGameProgress);
        tvTimer = findViewById(R.id.tvTimer);
        tvProgressLeft = findViewById(R.id.tvProgressLeft);
        tvProgressRight = findViewById(R.id.tvProgressRight);
        tvInfoBanana = findViewById(R.id.tvInfoBanana);
        progressGame = findViewById(R.id.progressGame);

        countButtons = new TextView[]{
                findViewById(R.id.btnCount1),
                findViewById(R.id.btnCount3),
                findViewById(R.id.btnCount5),
                findViewById(R.id.btnCount10),
                findViewById(R.id.btnCount20),
                findViewById(R.id.btnCount30)
        };

        String pName = session.getKongPlayerName();
        String pPhone = session.getKongPlayerPhone();
        String pAvatar = session.getKongPlayerAvatar();
        tvProfileName.setText(ok(pName) ? pName : "Kong Player");
        tvProfilePhone.setText(ok(pPhone) ? pPhone : (session.getPhone() != null ? session.getPhone() : ""));
        if (ok(pAvatar)) {
            loadAvatarBitmap(pAvatar);
        }

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());

        // Tab Listeners
        tabPlay.setOnClickListener(v -> showPlayTab());
        tabRank.setOnClickListener(v -> showRankTab());
        btnWeekly.setOnClickListener(v -> {
            if (!rankWeeklyActive) switchRankMode(true);
        });
        btnMonthly.setOnClickListener(v -> {
            if (rankWeeklyActive) switchRankMode(false);
        });

        // Action Buttons
        btnShop.setOnClickListener(v ->
                startActivity(new Intent(this, KongIslandShopActivity.class))
        );

        btnExchange.setOnClickListener(v ->
                startActivity(new Intent(this, KongIslandExchangeActivity.class))
        );

        btnSpin.setOnClickListener(v -> openSpinWheel());

        btnOpenBox.setOnClickListener(v -> {
            if (bound && binder != null) {
                KongIslandService svc = binder.getService();
                if (svc.getTotalBoxes() > 0) {
                    svc.openBox(1);
                } else {
                    Toast.makeText(this, "Box မရှိပါ", Toast.LENGTH_SHORT).show();
                }
            }
        });

        swipeRefresh.setColorSchemeColors(0xFF1976D2);
        swipeRefresh.setOnRefreshListener(() -> {
            if (bound && binder != null) {
                exec.execute(() -> {
                    KongIslandService svc = binder.getService();
                    if (!ok(svc.getKongToken())) {
                        svc.initLoad();
                    } else {
                        svc.fetchUserInfo(svc.getKongToken());
                    }
                    ui.post(() -> swipeRefresh.setRefreshing(false));
                });
            } else {
                swipeRefresh.setRefreshing(false);
            }
        });

        for (int i = 0; i < countButtons.length; i++) {
            final int val = countValues[i];
            if (countButtons[i] != null) {
                countButtons[i].setOnClickListener(v -> selectCount(val));
            }
        }
        selectCount(1);

        if (switchAlwaysLoop != null) {
            alwaysLoopEnabled = session.getAlwaysLoop("kong_island");
            switchAlwaysLoop.setChecked(alwaysLoopEnabled);
            setCountEnabled(!alwaysLoopEnabled);
            switchAlwaysLoop.setOnCheckedChangeListener((btn, checked) -> {
                alwaysLoopEnabled = checked;
                session.saveAlwaysLoop("kong_island", checked);
                setCountEnabled(!checked);
            });
        }

        btnAutoPlay.setOnClickListener(v -> {
            if (!bound || binder == null) {
                Toast.makeText(this, "Service ချိတ်ဆက်နေသည်...", Toast.LENGTH_SHORT).show();
                return;
            }
            KongIslandService svc = binder.getService();
            if (svc.isRunning()) {
                svc.stopPlay();
            } else {
                if (!ok(svc.getKongToken())) {
                    Toast.makeText(this, "Kong Token ရယူနေသည်၊ ခဏစောင့်ပါ", Toast.LENGTH_SHORT).show();
                    svc.initLoad();
                    return;
                }
                if (svc.getTotalTickets() <= 0) {
                    Toast.makeText(this, "ကစားကြိမ် (Tickets) မရှိပါ", Toast.LENGTH_SHORT).show();
                    return;
                }
                svc.startPlay(selectedCount, alwaysLoopEnabled);
            }
        });

        btnStopPlay.setOnClickListener(v -> {
            if (bound && binder != null) {
                binder.getService().stopPlay();
            }
        });
    }

    private void openSpinWheel() {
        String token = getActiveKongToken();
        if (!ok(token)) {
            Toast.makeText(this, "Kong Token ရယူနေသည်၊ ခဏစောင့်ပါ", Toast.LENGTH_SHORT).show();
            return;
        }
        long bananas = (bound && binder != null) ? binder.getService().getTotalBanana() : 0L;
        Intent intent = new Intent(this, SpinWheelActivity.class);
        intent.putExtra("kongToken", token);
        intent.putExtra("bananas", bananas);
        startActivity(intent);
    }

    private void showPlayTab() {
        swipeRefresh.setVisibility(View.VISIBLE);
        contentRank.setVisibility(View.GONE);
        tabPlay.setBackgroundResource(R.drawable.bg_badge_blue_solid);
        tabPlay.setTextColor(0xFFFFFFFF);
        tabRank.setBackgroundColor(0x00000000);
        tabRank.setTextColor(0xFFDBEAFE);
    }

    private void showRankTab() {
        swipeRefresh.setVisibility(View.GONE);
        contentRank.setVisibility(View.VISIBLE);
        tabRank.setBackgroundResource(R.drawable.bg_badge_blue_solid);
        tabRank.setTextColor(0xFFFFFFFF);
        tabPlay.setBackgroundColor(0x00000000);
        tabPlay.setTextColor(0xFFDBEAFE);
        if (rankList.getChildCount() == 0) {
            fetchLeaderboard(rankWeeklyActive);
        }
    }

    private void switchRankMode(boolean weekly) {
        rankWeeklyActive = weekly;
        if (weekly) {
            btnWeekly.setBackgroundResource(R.drawable.bg_badge_blue_solid);
            btnWeekly.setTextColor(0xFFFFFFFF);
            btnMonthly.setBackgroundResource(R.drawable.bg_console_box);
            btnMonthly.setTextColor(0xFF475569);
        } else {
            btnMonthly.setBackgroundResource(R.drawable.bg_badge_blue_solid);
            btnMonthly.setTextColor(0xFFFFFFFF);
            btnWeekly.setBackgroundResource(R.drawable.bg_console_box);
            btnWeekly.setTextColor(0xFF475569);
        }
        fetchLeaderboard(weekly);
    }

    private void fetchLeaderboard(final boolean weekly) {
        final String token = getActiveKongToken();
        if (!ok(token)) {
            Toast.makeText(this, "Kong Token မရှိသေးပါ", Toast.LENGTH_SHORT).show();
            return;
        }

        rankList.removeAllViews();
        rankUserFooter.setVisibility(View.GONE);
        pbRankLoading.setVisibility(View.VISIBLE);

        final String url = weekly
                ? BASE + "/api/leaderboard/week?page=1&size=100&preWeek=False"
                : BASE + "/api/leaderboard/month?page=1&size=100&preMonth=False";

        exec.execute(() -> {
            try {
                Request req = new Request.Builder()
                        .url(url)
                        .get()
                        .addHeader("Accept", "*/*")
                        .addHeader("Content-Type", "application/json")
                        .addHeader("Authorization", "Bearer " + token)
                        .addHeader("User-Agent", "Mozilla/5.0")
                        .build();
                try (Response resp = http.newCall(req).execute()) {
                    String body = resp.body() != null ? resp.body().string() : "{}";
                    JSONObject data = new JSONObject(body).optJSONObject("data");
                    final JSONArray ranks = data != null ? data.optJSONArray("ranks") : null;
                    final JSONObject userRank = data != null ? data.optJSONObject("userRank") : null;
                    ui.post(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        pbRankLoading.setVisibility(View.GONE);
                        renderLeaderboard(ranks, userRank);
                    });
                }
            } catch (Exception e) {
                ui.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    pbRankLoading.setVisibility(View.GONE);
                    Toast.makeText(this, "Leaderboard ဖွင့်၍ မရပါ", Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private void renderLeaderboard(JSONArray ranks, JSONObject userRank) {
        rankList.removeAllViews();
        if (ranks != null) {
            for (int i = 0; i < ranks.length(); i++) {
                JSONObject item = ranks.optJSONObject(i);
                if (item == null) continue;
                int order = item.optInt("order", i + 1);
                long banana = item.optLong("banana", 0L);
                String name = item.optString("playerName", "---");
                JSONObject reward = item.optJSONObject("rankReward");

                MaterialCardView card = new MaterialCardView(this);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = dp(8);
                card.setLayoutParams(lp);
                card.setRadius(dp(14));
                card.setCardElevation(2f);
                card.setCardBackgroundColor(order <= 3 ? 0xFFF8FAFC : 0xFFFFFFFF);
                card.setStrokeColor(order <= 3 ? 0xFF93C5FD : 0xFFE2E8F0);
                card.setStrokeWidth(dp(1));

                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(12), dp(10), dp(12), dp(10));

                TextView tvOrder = new TextView(this);
                tvOrder.setLayoutParams(new LinearLayout.LayoutParams(dp(42), LinearLayout.LayoutParams.WRAP_CONTENT));
                tvOrder.setGravity(Gravity.CENTER);
                if (order == 1) tvOrder.setText("🥇");
                else if (order == 2) tvOrder.setText("🥈");
                else if (order == 3) tvOrder.setText("🥉");
                else tvOrder.setText("#" + order);
                tvOrder.setTextColor(order <= 3 ? 0xFF1976D2 : 0xFF64748B);
                tvOrder.setTextSize(order <= 3 ? 16f : 13f);
                tvOrder.setTypeface(null, Typeface.BOLD);
                row.addView(tvOrder);

                LinearLayout mid = new LinearLayout(this);
                mid.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams midLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                midLp.setMarginStart(dp(6));
                mid.setLayoutParams(midLp);

                TextView tvName = new TextView(this);
                tvName.setText(name);
                tvName.setTextColor(0xFF0F172A);
                tvName.setTextSize(14f);
                tvName.setTypeface(null, order <= 3 ? Typeface.BOLD : Typeface.NORMAL);
                mid.addView(tvName);

                if (reward != null) {
                    double amt = reward.optDouble("reward", 0.0d);
                    String rType = reward.optString("rewardType", "LP");
                    TextView tvRew = new TextView(this);
                    tvRew.setText(String.format(Locale.getDefault(), "🎁 %,.0f %s", amt, rType));
                    tvRew.setTextColor(0xFF059669);
                    tvRew.setTextSize(11f);
                    tvRew.setTypeface(null, Typeface.BOLD);
                    mid.addView(tvRew);
                }
                row.addView(mid);

                TextView tvScore = new TextView(this);
                tvScore.setText(String.format(Locale.getDefault(), "%,d 🍌", banana));
                tvScore.setTextColor(order <= 3 ? 0xFFD97706 : 0xFF1E3A8A);
                tvScore.setTextSize(13f);
                tvScore.setTypeface(null, Typeface.BOLD);
                row.addView(tvScore);

                card.addView(row);
                rankList.addView(card);
            }
        }

        if (userRank != null) {
            int myOrder = userRank.optInt("order", 0);
            long myBanana = userRank.optLong("banana", 0L);
            String myName = userRank.optString("playerName", "You");
            tvMyRank.setText(myOrder > 0 ? "#" + myOrder : "--");
            tvMyName.setText(myName + " (ကိုယ်တိုင်)");
            tvMyBanana.setText(String.format(Locale.getDefault(), "%,d 🍌", myBanana));
            rankUserFooter.setVisibility(View.VISIBLE);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        Intent intent = new Intent(this, KongIslandService.class);
        startService(intent);
        bindService(intent, conn, BIND_AUTO_CREATE);
    }

    @Override
    protected void onStop() {
        super.onStop();
        stopTimerUi();
        if (bound && binder != null) {
            binder.getService().clearCallback();
            unbindService(conn);
            bound = false;
            binder = null;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (exec != null) exec.shutdownNow();
    }

    private void syncFromService() {
        if (!bound || binder == null) return;
        KongIslandService svc = binder.getService();
        if (!ok(svc.getKongToken())) {
            svc.initLoad();
        } else {
            exec.execute(() -> svc.fetchUserInfo(svc.getKongToken()));
        }
        onStatsChanged(svc.getTotalBanana(), svc.getTotalTickets(), svc.getTotalBoxes(), svc.getTotal2xBanana());
        onStateChanged(svc.isRunning(), svc.getCurrentGame(), svc.getTotalGames(),
                svc.getGameStartMs(), svc.getCurrentGameMs(), svc.getSessionStartMs());
        onBananaProgress(svc.getSessionBanana());
    }

    private void selectCount(int count) {
        selectedCount = count;
        for (int i = 0; i < countValues.length; i++) {
            TextView tv = countButtons[i];
            if (tv == null) continue;
            if (countValues[i] == count) {
                tv.setBackgroundResource(R.drawable.bg_badge_blue_solid);
                tv.setTextColor(0xFFFFFFFF);
            } else {
                tv.setBackgroundResource(R.drawable.bg_console_box);
                tv.setTextColor(0xFF334155);
            }
        }
    }

    private void setCountEnabled(boolean enabled) {
        float alpha = enabled ? 1.0f : 0.4f;
        for (TextView tv : countButtons) {
            if (tv != null) {
                tv.setEnabled(enabled);
                tv.setAlpha(alpha);
            }
        }
    }

    private void loadAvatarBitmap(String url) {
        if (!ok(url) || url.equals(loadedAvatarUrl)) return;
        loadedAvatarUrl = url;
        Request req = new Request.Builder().url(url).get().build();
        http.newCall(req).enqueue(new Callback() {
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

    @Override
    public void onStatsChanged(int bananas, int tickets, int boxes, int x2Banana) {
        tvBanana.setText(String.format(Locale.getDefault(), "%,d", bananas));
        tvTickets.setText(String.valueOf(tickets));
        tvBoxes.setText(String.valueOf(boxes));
        tvX2Banana.setText(String.valueOf(x2Banana));
        btnOpenBox.setText("🎁  Box (" + boxes + ")");
    }

    @Override
    public void onStateChanged(boolean running, int currentGame, int totalGames,
                               long gameStartMs, long currentGameMs, long sessionStartMs) {
        if (running) {
            cardGamePicker.setVisibility(View.GONE);
            cardPlaying.setVisibility(View.VISIBLE);
            startTimerUi(gameStartMs, currentGameMs);
        } else {
            cardPlaying.setVisibility(View.GONE);
            cardGamePicker.setVisibility(View.VISIBLE);
            stopTimerUi();
        }
    }

    @Override
    public void onBananaProgress(long banana) {
        int cur = (bound && binder != null) ? binder.getService().getCurrentGame() : 1;
        int tot = (bound && binder != null) ? binder.getService().getTotalGames() : 1;
        String totStr = tot >= 1073741823 ? "∞" : String.valueOf(tot);
        tvGameProgress.setText("Game " + cur + "/" + totStr + " — " + banana);
        tvInfoBanana.setText("Session Banana: " + String.format(Locale.getDefault(), "%,d", banana));
    }

    @Override
    public void onSessionEnded(long totalBanana, int gamesPlayed) {
        Toast.makeText(this, "✓ " + gamesPlayed + " ပွဲ ပြီးပါပြီ — " + totalBanana + " banana", Toast.LENGTH_LONG).show();
    }

    @Override
    public void onMessage(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onProfileUpdated(String name, String phone, String avatar) {
        if (ok(name)) tvProfileName.setText(name);
        if (ok(phone)) tvProfilePhone.setText(phone);
        if (ok(avatar)) loadAvatarBitmap(avatar);
    }

    @Override
    public void onOpenBoxResult(String rawJson, int count) {
        Toast.makeText(this, "🎁 Box " + count + " ခု ဖွင့်ပြီးပါပြီ!", Toast.LENGTH_SHORT).show();
    }

    private void startTimerUi(final long startMs, final long durationMs) {
        stopTimerUi();
        timerRunnable = new Runnable() {
            @Override
            public void run() {
                long elapsed = Math.max(0L, System.currentTimeMillis() - startMs);
                long left = Math.max(0L, durationMs - elapsed);
                long leftSec = left / 1000L;
                int pct = (int) Math.min(100L, (elapsed * 100L) / Math.max(1L, durationMs));

                tvTimer.setText(String.format(Locale.getDefault(), "%02d:%02d", leftSec / 60L, leftSec % 60L));
                progressGame.setProgress(pct);
                tvProgressLeft.setText((elapsed / 1000L) + "s / " + (durationMs / 60000L) + "m");
                tvProgressRight.setText(pct + "% • " + (leftSec / 60L) + "m left");

                if (left > 0L) {
                    timerHandler.postDelayed(this, 1000L);
                }
            }
        };
        timerHandler.post(timerRunnable);
    }

    private void stopTimerUi() {
        if (timerRunnable != null) {
            timerHandler.removeCallbacks(timerRunnable);
            timerRunnable = null;
        }
    }

    private String getActiveKongToken() {
        if (bound && binder != null && ok(binder.getService().getKongToken())) {
            return binder.getService().getKongToken();
        }
        return session.getKongToken();
    }

    private int dp(int val) {
        return Math.round(val * getResources().getDisplayMetrics().density);
    }

    private boolean ok(String s) {
        return s != null && !s.isEmpty();
    }
}
