package com.zhost.myid;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.json.JSONArray;
import org.json.JSONObject;

public class MyIDGoActivity extends AppCompatActivity {
    public static final String GAME_BASE = "https://pubapi-mygov2.mtgmm.co/v1/engine";
    public static final String PREFS_GO = "myid_go_prefs";
    public static final String KEY_GAME_TOKEN = "game_token";
    private static final int REQ_STORE = 1001;

    private SessionManager session;
    private SharedPreferences goPrefs;
    private ExecutorService exec;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private final OkHttpClient http = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .build();

    private final OkHttpClient httpNoRedir = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build();

    private SwipeRefreshLayout swipeRefresh;
    private View contentRank, cardGamePicker, cardPlaying;
    private TextView tabPlay, tabRank, tvAutoPlayStatus;
    private ImageView ivAvatar;
    private TextView tvProfileName, tvProfilePhone;
    private TextView tvTurn, tvJackfruit, tvDiamond, tvHammer, tvMix;
    private MaterialButton btnOpenStore, btnOpenHistory, btnAutoPlay, btnStopPlay;
    private TextView[] countButtons;
    private final int[] countValues = {1, 3, 5, 7, 8, 10};

    private TextView tvGameProgress, tvPlayingBig, tvProgressLeft, tvProgressRight, tvPlayingStatus;
    private ProgressBar progressGame;
    private TextView tvLeaderboardWeek, tvMyRank;
    private ProgressBar pbRankLoading;
    private LinearLayout llLeaderboardRows;

    private volatile boolean running = false;
    private volatile boolean stopping = false;
    private volatile int currentTurns = -1;
    private volatile int selectedMatchCount = 1;
    private String activeGameToken = null;
    private String loadedAvatarUrl = "";
    private Runnable timerRunnable;

    private static class HttpResult {
        final int status;
        final String body;
        final String location;

        HttpResult(int status, String body, String location) {
            this.status = status;
            this.body = body;
            this.location = location;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_myid_go);

        session = new SessionManager(this);
        goPrefs = getSharedPreferences(PREFS_GO, MODE_PRIVATE);
        exec = Executors.newCachedThreadPool();

        bindViews();
        populateProfileFromSession();
        initLoad();
    }

    @Override
    protected void onDestroy() {
        stopping = true;
        stopTimerUi();
        if (exec != null) exec.shutdownNow();
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_STORE && resultCode == RESULT_OK) {
            refreshAll();
        }
    }

    private void bindViews() {
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        tvAutoPlayStatus = findViewById(R.id.tvAutoPlayStatus);
        tabPlay = findViewById(R.id.tabPlay);
        tabRank = findViewById(R.id.tabRank);
        swipeRefresh = findViewById(R.id.swipeRefresh);
        contentRank = findViewById(R.id.contentRank);

        ivAvatar = findViewById(R.id.ivAvatar);
        tvProfileName = findViewById(R.id.tvProfileName);
        tvProfilePhone = findViewById(R.id.tvProfilePhone);
        tvTurn = findViewById(R.id.tvTurn);
        tvJackfruit = findViewById(R.id.tvJackfruit);
        tvDiamond = findViewById(R.id.tvDiamond);
        tvHammer = findViewById(R.id.tvHammer);
        tvMix = findViewById(R.id.tvMix);

        btnOpenStore = findViewById(R.id.btnOpenStore);
        btnOpenHistory = findViewById(R.id.btnOpenHistory);
        cardGamePicker = findViewById(R.id.cardGamePicker);
        cardPlaying = findViewById(R.id.cardPlaying);
        btnAutoPlay = findViewById(R.id.btnAutoPlay);
        btnStopPlay = findViewById(R.id.btnStopPlay);

        tvGameProgress = findViewById(R.id.tvGameProgress);
        tvPlayingBig = findViewById(R.id.tvPlayingBig);
        progressGame = findViewById(R.id.progressGame);
        tvProgressLeft = findViewById(R.id.tvProgressLeft);
        tvProgressRight = findViewById(R.id.tvProgressRight);
        tvPlayingStatus = findViewById(R.id.tvPlayingStatus);

        tvLeaderboardWeek = findViewById(R.id.tvLeaderboardWeek);
        tvMyRank = findViewById(R.id.tvMyRank);
        pbRankLoading = findViewById(R.id.pbRankLoading);
        llLeaderboardRows = findViewById(R.id.llLeaderboardRows);

        countButtons = new TextView[]{
                findViewById(R.id.btnMatchCount1),
                findViewById(R.id.btnMatchCount3),
                findViewById(R.id.btnMatchCount5),
                findViewById(R.id.btnMatchCount7),
                findViewById(R.id.btnMatchCount8),
                findViewById(R.id.btnMatchCount10)
        };

        for (int i = 0; i < countButtons.length; i++) {
            final int val = countValues[i];
            countButtons[i].setOnClickListener(v -> selectMatchCount(val));
        }
        selectMatchCount(1);

        tabPlay.setOnClickListener(v -> showPlayTab());
        tabRank.setOnClickListener(v -> showRankTab());

        swipeRefresh.setColorSchemeColors(0xFF1976D2);
        swipeRefresh.setOnRefreshListener(this::refreshAll);

        btnOpenStore.setOnClickListener(v ->
                startActivityForResult(new Intent(this, GameStoreActivity.class), REQ_STORE)
        );

        btnOpenHistory.setOnClickListener(v ->
                startActivity(new Intent(this, GameHistoryActivity.class))
        );

        btnAutoPlay.setOnClickListener(v -> startPlay());
        btnStopPlay.setOnClickListener(v -> stopPlay());
    }

    private void populateProfileFromSession() {
        String name = session.getFullName();
        String phone = session.getPhone();
        String avatar = session.getAvatarUrl();
        tvProfileName.setText(ok(name) ? name : "MyID GO Player");
        tvProfilePhone.setText(ok(phone) ? phone : "");
        if (ok(avatar)) loadAvatarBitmap(avatar);
    }

    private void loadAvatarBitmap(String url) {
        if (!ok(url) || url.equals(loadedAvatarUrl)) return;
        loadedAvatarUrl = url;
        http.newCall(new Request.Builder().url(url).get().build()).enqueue(new Callback() {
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
        if (ok(activeGameToken)) {
            fetchLeaderboard(activeGameToken);
        }
    }

    private void selectMatchCount(int count) {
        if (running) return;
        selectedMatchCount = count;
        for (int i = 0; i < countValues.length; i++) {
            if (countValues[i] == count) {
                countButtons[i].setBackgroundResource(R.drawable.bg_badge_blue_solid);
                countButtons[i].setTextColor(0xFFFFFFFF);
            } else {
                countButtons[i].setBackgroundResource(R.drawable.bg_console_box);
                countButtons[i].setTextColor(0xFF334155);
            }
        }
    }

    private void initLoad() {
        swipeRefresh.setRefreshing(true);
        exec.execute(() -> {
            String token = resolveGameToken();
            if (ok(token)) {
                activeGameToken = token;
                goPrefs.edit().putString(KEY_GAME_TOKEN, token).apply();
                fetchProfile(token);
                fetchLeaderboard(token);
            } else {
                ui.post(() -> {
                    swipeRefresh.setRefreshing(false);
                    toast("MyID GO login မရသေးပါ");
                });
            }
        });
    }

    private void refreshAll() {
        swipeRefresh.setRefreshing(true);
        exec.execute(() -> {
            if (!ok(activeGameToken)) {
                activeGameToken = resolveGameToken();
            }
            if (ok(activeGameToken)) {
                goPrefs.edit().putString(KEY_GAME_TOKEN, activeGameToken).apply();
                fetchProfile(activeGameToken);
                fetchLeaderboard(activeGameToken);
            } else {
                ui.post(() -> swipeRefresh.setRefreshing(false));
            }
        });
    }

    private String resolveGameToken() {
        String saved = goPrefs.getString(KEY_GAME_TOKEN, "");
        if (ok(saved) && probeToken(saved)) {
            return saved;
        }
        String accessToken = session.getAccessToken();
        String phone = session.getPhone();
        if (!ok(accessToken)) return ok(saved) ? saved : null;

        String sub = "", sessionState = "", jti = "";
        try {
            JSONObject jwt = jwtPayload(accessToken);
            sub = jwt.optString("sub", "").replace("-", "");
            sessionState = jwt.optString("session_state", "").replace("-", "");
            jti = jwt.optString("jti", "").replace("-", "");
        } catch (Exception ignored) {}

        String mcuid = session.getMcuid();
        String uuid = ok(sub) ? sub : (ok(mcuid) ? mcuid : "");
        String displayName = ok(phone) ? phone : "Player";
        String[] candidates = uniqueNonEmpty(mcuid, sessionState, jti,
                ok(phone) ? phone.replaceFirst("^0", "") : "", phone);

        if (ok(uuid)) {
            for (String cand : candidates) {
                if (cand.equals(uuid)) continue;
                String url = GAME_BASE + "/web/bootstrap.html?uuid=" + enc(uuid) + "&mcuid=" + enc(cand) + "&mcapp=myid";
                String tok = tryBootstrap(url, accessToken, phone, GAME_BASE + "/user/avatar/default", displayName);
                if (ok(tok)) return tok;
            }
            String url = GAME_BASE + "/web/bootstrap.html?uuid=" + enc(uuid) + "&mcapp=myid";
            String tok = tryBootstrap(url, accessToken, phone, GAME_BASE + "/user/avatar/default", displayName);
            if (ok(tok)) return tok;
        }
        return ok(saved) ? saved : null;
    }

    private boolean probeToken(String token) {
        HttpResult res = getWithStatus(GAME_BASE + "/user/profile", token);
        return res != null && res.status == 200;
    }

    private String tryBootstrap(String url, String accessToken, String phone, String avatar, String fullname) {
        try {
            Request req = new Request.Builder()
                    .url(url)
                    .addHeader("access-token", accessToken)
                    .addHeader("phone-number", ok(phone) ? phone : "")
                    .addHeader("avatar", avatar)
                    .addHeader("fullname", fullname)
                    .addHeader("Accept", "text/html,application/json")
                    .addHeader("User-Agent", "MyID/1.0.300 (Android)")
                    .build();
            try (Response resp = httpNoRedir.newCall(req).execute()) {
                int code = resp.code();
                String loc = resp.header("Location", "");
                if ((code == 301 || code == 302) && ok(loc)) {
                    return Uri.parse(loc).getQueryParameter("token");
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    private void fetchProfile(String token) {
        http.newCall(gameReq(GAME_BASE + "/user/profile", token)).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                ui.post(() -> swipeRefresh.setRefreshing(false));
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                final String body = consumeBody(response);
                ui.post(() -> {
                    swipeRefresh.setRefreshing(false);
                    parseProfile(body);
                });
            }
        });
    }

    private void parseProfile(String body) {
        try {
            JSONObject obj = new JSONObject(body);
            JSONObject data = obj.optJSONObject("data");
            if (data != null) obj = data;

            String name = obj.optString("display_name", obj.optString("displayName", obj.optString("username", "")));
            if (ok(name)) tvProfileName.setText(name);

            JSONObject wallet = obj.optJSONObject("wallet");
            if (wallet != null) {
                int diamond = walletBalance(wallet, "DIAMOND");
                int hammer = walletBalance(wallet, "HAMMER");
                int jackfruit = walletBalance(wallet, "JACKFRUIT");
                int mix = walletBalance(wallet, "MIX");
                int turns = walletBalance(wallet, "TURN_FREE")
                        + walletBalance(wallet, "TURN_PAID")
                        + walletBalance(wallet, "TURN");

                currentTurns = turns;
                tvDiamond.setText(String.valueOf(diamond));
                tvHammer.setText(String.valueOf(hammer));
                tvJackfruit.setText(String.format(Locale.getDefault(), "%,d", jackfruit));
                tvMix.setText(String.valueOf(mix));
                tvTurn.setText(String.valueOf(turns));
            }
        } catch (Exception ignored) {}
    }

    private int walletBalance(JSONObject wallet, String key) {
        try {
            Object val = wallet.opt(key);
            if (val instanceof JSONObject) {
                JSONObject jo = (JSONObject) val;
                return jo.optInt("balance", jo.optInt("amount", jo.optInt("value", 0)));
            }
            return wallet.optInt(key, 0);
        } catch (Exception ignored) {
            return 0;
        }
    }

    private void fetchLeaderboard(String token) {
        ui.post(() -> {
            pbRankLoading.setVisibility(View.VISIBLE);
            llLeaderboardRows.removeAllViews();
        });
        http.newCall(gameReq(GAME_BASE + "/game/leaderboard/current", token)).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                ui.post(() -> pbRankLoading.setVisibility(View.GONE));
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                final String body = consumeBody(response);
                ui.post(() -> {
                    pbRankLoading.setVisibility(View.GONE);
                    parseLeaderboard(body);
                });
            }
        });
    }

    private void parseLeaderboard(String body) {
        try {
            JSONObject obj = new JSONObject(body);
            JSONObject data = obj.optJSONObject("data");
            if (data != null) obj = data;

            int week = obj.optInt("week_number", obj.optInt("weekNumber", 0));
            int year = obj.optInt("year", 0);
            if (week > 0) {
                tvLeaderboardWeek.setText("Week " + week + (year > 0 ? ", " + year : ""));
            }

            JSONObject myRankObj = obj.optJSONObject("current_player_rank");
            if (myRankObj == null) myRankObj = obj.optJSONObject("currentPlayerRank");
            if (myRankObj != null) {
                int r = myRankObj.optInt("rank", 0);
                tvMyRank.setText("My Rank: " + (r > 0 ? "#" + r : "#-"));
            }

            JSONArray players = obj.optJSONArray("top_players");
            if (players == null) players = obj.optJSONArray("topPlayers");
            if (players == null) players = obj.optJSONArray("players");
            if (players == null) return;

            llLeaderboardRows.removeAllViews();
            int limit = Math.min(players.length(), 30);
            for (int i = 0; i < limit; i++) {
                JSONObject p = players.getJSONObject(i);
                int rank = p.optInt("rank", i + 1);
                String name = p.optString("user_name", p.optString("userName", p.optString("username", "---")));
                int jack = p.optInt("total_jackfruits", p.optInt("totalJackfruits", p.optInt("jackfruits", 0)));
                int prizeMb = p.optInt("reward_amount", p.optInt("rewardAmount", p.optInt("prizeMb", 0)));

                MaterialCardView card = new MaterialCardView(this);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = dp(8);
                card.setLayoutParams(lp);
                card.setRadius(dp(14));
                card.setCardElevation(3f);
                card.setCardBackgroundColor(rank <= 3 ? 0xFFF8FAFC : 0xFFFFFFFF);
                card.setStrokeColor(rank <= 3 ? 0xFF93C5FD : 0xFFCBD5E1);
                card.setStrokeWidth(dp(1));

                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(12), dp(10), dp(12), dp(10));

                TextView tvOrder = new TextView(this);
                tvOrder.setLayoutParams(new LinearLayout.LayoutParams(dp(42), LinearLayout.LayoutParams.WRAP_CONTENT));
                tvOrder.setGravity(Gravity.CENTER);
                if (rank == 1) tvOrder.setText("🥇");
                else if (rank == 2) tvOrder.setText("🥈");
                else if (rank == 3) tvOrder.setText("🥉");
                else tvOrder.setText("#" + rank);
                tvOrder.setTextColor(rank <= 3 ? 0xFF1976D2 : 0xFF64748B);
                tvOrder.setTextSize(rank <= 3 ? 16f : 13f);
                tvOrder.setTypeface(null, Typeface.BOLD);
                row.addView(tvOrder);

                LinearLayout mid = new LinearLayout(this);
                mid.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams midLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                midLp.setMarginStart(dp(6));
                mid.setLayoutParams(midLp);

                TextView tvName = new TextView(this);
                tvName.setText(maskPhone(name));
                tvName.setTextColor(0xFF0F172A);
                tvName.setTextSize(14f);
                tvName.setTypeface(null, rank <= 3 ? Typeface.BOLD : Typeface.NORMAL);
                mid.addView(tvName);

                if (prizeMb > 0) {
                    TextView tvPrize = new TextView(this);
                    tvPrize.setText(String.format(Locale.getDefault(), "🎁 %,d MB", prizeMb));
                    tvPrize.setTextColor(0xFF059669);
                    tvPrize.setTextSize(11f);
                    tvPrize.setTypeface(null, Typeface.BOLD);
                    mid.addView(tvPrize);
                }
                row.addView(mid);

                TextView tvScore = new TextView(this);
                tvScore.setText(String.format(Locale.getDefault(), "%,d 🍈", jack));
                tvScore.setTextColor(rank <= 3 ? 0xFFD97706 : 0xFF1E3A8A);
                tvScore.setTextSize(13f);
                tvScore.setTypeface(null, Typeface.BOLD);
                row.addView(tvScore);

                card.addView(row);
                llLeaderboardRows.addView(card);
            }
        } catch (Exception ignored) {}
    }

    private void startPlay() {
        if (running) return;
        if (currentTurns == 0) {
            toast("ကစားကြိမ် (Turns) မရှိပါ");
            return;
        }
        running = true;
        stopping = false;
        tvAutoPlayStatus.setText("● RUNNING");
        cardGamePicker.setVisibility(View.GONE);
        cardPlaying.setVisibility(View.VISIBLE);
        tvGameProgress.setText("Round 0/" + selectedMatchCount);
        setStatus("Starting automation...");
        exec.execute(this::runAutoPlay);
    }

    private void stopPlay() {
        stopping = true;
        setStatus("Stopping...");
    }

    private void runAutoPlay() {
        String token = ok(activeGameToken) ? activeGameToken : resolveGameToken();
        if (!ok(token)) {
            setStatus("Error: No game token available");
            onDone();
            return;
        }
        activeGameToken = token;
        goPrefs.edit().putString(KEY_GAME_TOKEN, token).apply();
        setStatus("Login success");

        int totalRounds = Math.max(1, selectedMatchCount);
        int[][] levelRanges = {
                {8000, 14000}, {12000, 18000}, {14000, 20000}, {16000, 22000}, {18000, 24000},
                {20000, 26000}, {22000, 28000}, {22000, 28000}, {24000, 30000}, {24000, 30000}
        };

        for (int round = 1; round <= totalRounds && !stopping; round++) {
            if (currentTurns == 0) {
                setStatus("TURN ကုန်သွားပါပြီ");
                break;
            }
            final int rNum = round;
            ui.post(() -> tvGameProgress.setText("Round " + rNum + "/" + totalRounds));

            HttpResult startRes = getWithStatus(GAME_BASE + "/game/start", token);
            if (startRes == null || startRes.status != 200) {
                setStatus("Start failed" + (startRes != null ? " (" + startRes.status + ")" : ""));
                break;
            }
            setStatus("Round " + round + " started...");

            int[] delays = new int[10];
            long roundTotalMs = 0;
            for (int lv = 0; lv < 10; lv++) {
                delays[lv] = levelRanges[lv][0] + (int) ((levelRanges[lv][1] - levelRanges[lv][0]) * Math.random());
                roundTotalMs += delays[lv];
            }

            final long roundStart = System.currentTimeMillis();
            final long dur = roundTotalMs;
            ui.post(() -> startTimerUi(roundStart, dur));

            for (int lv = 0; lv < 10 && !stopping; lv++) {
                sleep(delays[lv]);
                if (stopping) break;
                setStatus("Round " + round + " • Level " + (lv + 1) + "/10 cleared");
                if (lv >= 4 && lv < 9) {
                    getWithStatus(GAME_BASE + "/game/reward?slot_index=" + (lv + 1), token);
                }
            }

            ui.post(this::stopTimerUi);
            if (stopping) break;

            HttpResult stopRes = getWithStatus(GAME_BASE + "/game/stop", token);
            String stopBody = (stopRes != null && ok(stopRes.body)) ? stopRes.body : "{}";
            setStatus("Round " + round + " completed!");

            List<String> rewardLines = new ArrayList<>();
            try {
                JSONArray arr = new JSONObject(stopBody).optJSONArray("data");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject item = arr.optJSONObject(i);
                        if (item != null) rewardLines.add(formatRewardLine(item));
                    }
                }
            } catch (Exception ignored) {}

            if (!rewardLines.isEmpty()) {
                showRewardsSummary(round, rewardLines);
            }
            if (currentTurns > 0) currentTurns--;
        }

        setStatus(stopping ? "Stopped by user" : "Automation complete!");
        onDone();
        ui.postDelayed(this::refreshAll, 1500L);
    }

    private void showRewardsSummary(int round, List<String> lines) {
        StringBuilder sb = new StringBuilder();
        for (String l : lines) {
            sb.append("🎁 ").append(l).append("\n");
        }
        final String msg = sb.toString().trim();
        ui.post(() -> {
            if (isFinishing() || isDestroyed()) return;
            new AlertDialog.Builder(this)
                    .setTitle("Round " + round + " Rewards")
                    .setMessage(msg)
                    .setPositiveButton("OK", null)
                    .show();
        });
    }

    private String formatRewardLine(JSONObject obj) {
        String name = obj.optString("reward_name", obj.optString("rewardName",
                obj.optString("name", obj.optString("reward_type", "Reward"))));
        int amt = obj.optInt("value", obj.optInt("amount", obj.optInt("quantity", 1)));
        return amt + " " + name.replaceAll("^\\d+\\s*", "").trim();
    }

    private void onDone() {
        running = false;
        stopping = false;
        ui.post(() -> {
            stopTimerUi();
            tvAutoPlayStatus.setText("AUTO BOT");
            cardPlaying.setVisibility(View.GONE);
            cardGamePicker.setVisibility(View.VISIBLE);
        });
    }

    private void startTimerUi(final long startMs, final long durationMs) {
        stopTimerUi();
        timerRunnable = new Runnable() {
            @Override
            public void run() {
                long elapsed = Math.max(0L, System.currentTimeMillis() - startMs);
                long left = Math.max(0L, durationMs - elapsed);
                long leftSec = left / 1000L;
                int pct = durationMs > 0 ? (int) Math.min(100L, (elapsed * 100L) / durationMs) : 100;

                tvPlayingBig.setText(String.format(Locale.getDefault(), "%02d:%02d", leftSec / 60L, leftSec % 60L));
                progressGame.setProgress(pct);
                tvProgressLeft.setText((elapsed / 1000L) + "s / " + (durationMs / 1000L) + "s");
                tvProgressRight.setText(pct + "% • " + leftSec + "s left");

                if (left > 0L) {
                    ui.postDelayed(this, 1000L);
                }
            }
        };
        ui.post(timerRunnable);
    }

    private void stopTimerUi() {
        if (timerRunnable != null) {
            ui.removeCallbacks(timerRunnable);
            timerRunnable = null;
        }
    }

    private void setStatus(final String msg) {
        ui.post(() -> {
            if (tvPlayingStatus != null) tvPlayingStatus.setText(msg);
        });
    }

    private Request gameReq(String url, String token) {
        return new Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer " + token)
                .addHeader("Accept", "application/json")
                .build();
    }

    private HttpResult getWithStatus(String url, String token) {
        try (Response resp = http.newCall(gameReq(url, token)).execute()) {
            int code = resp.code();
            String loc = resp.header("Location", "");
            ResponseBody rb = resp.body();
            String body = rb != null ? rb.string() : "";
            return new HttpResult(code, body, loc);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String consumeBody(Response response) throws IOException {
        try (ResponseBody rb = response.body()) {
            return rb != null ? rb.string() : "";
        }
    }

    private JSONObject jwtPayload(String jwt) throws Exception {
        String[] parts = jwt.split("\\.");
        if (parts.length < 2) return new JSONObject();
        int mod = parts[1].length() % 4;
        String b64 = parts[1] + (mod == 0 ? "" : "====".substring(mod));
        return new JSONObject(new String(Base64.decode(b64, Base64.URL_SAFE), "UTF-8"));
    }

    private String maskPhone(String s) {
        if (s == null || s.length() < 8 || s.contains("*")) return s == null ? "" : s;
        return s.substring(0, 4) + "****" + s.substring(s.length() - 3);
    }

    private String[] uniqueNonEmpty(String... arr) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        for (String s : arr) {
            if (ok(s)) set.add(s);
        }
        return set.toArray(new String[0]);
    }

    private String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; }
    }

    private int dp(int val) {
        return Math.round(val * getResources().getDisplayMetrics().density);
    }

    private boolean ok(String s) {
        return s != null && !s.isEmpty();
    }

    private void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
