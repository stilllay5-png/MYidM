package com.zhost.myid;

import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.text.Html;
import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.json.JSONObject;

public class KittyFallService extends Service {
    public static final String BASE = "https://kittyfall.com.mm";
    private static final long MIN_DELAY_MS = 15000L;
    private static final long MAX_DELAY_MS = 25000L;

    private volatile BotCallback callback;
    private ExecutorService executor;
    private volatile boolean running;
    private SessionManager session;

    private static final MediaType JSON = MediaType.parse("application/json; charset=UTF-8");
    private static final Pattern HISTORY_ROW = Pattern.compile(
            "<div class=\"history-row\">\\s*<span><b>([^<]*)</b><small>([^<]*)</small></span>\\s*<span><b>([^<]*)</b><small[^>]*>([^<]*)</small></span>\\s*<span>([^<]*)</span>\\s*<div class=\"history-reward-summary\"[^>]*>\\s*<span class=\"history-reward-value is-data\">\\s*<img[^>]*>\\s*<b>([^<]*)</b>\\s*<small>([^<]*)</small>\\s*</span>\\s*<span class=\"history-reward-value is-score\">\\s*<img[^>]*>\\s*<b>([^<]*)</b>\\s*<small>([^<]*)</small>\\s*</span>\\s*<span class=\"history-reward-value is-loyalty\">\\s*<img[^>]*>\\s*<b>([^<]*)</b>\\s*<small>([^<]*)</small>\\s*</span>",
            Pattern.DOTALL
    );

    private final IBinder binder = new ServiceBinder();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final OkHttpClient http = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build();

    private volatile String mode = "Hard";
    private volatile int currentLevel = 0;
    private volatile int maxLevel = 50;
    private volatile long startedAt = 0;
    private volatile long levelStartedAt = 0;
    private volatile long lastSuccessAt = 0;
    private volatile long levelDelayMs = 0;
    private volatile int score = 0;
    private volatile int points = 0;
    private volatile String loyaltyPoint = "0";
    private volatile String mobileData = "";
    private long pointTotal = 0;
    private double dataTotal = 0.0d;
    private String dataUnit = "";
    private volatile int playTurns = 0;
    private volatile String sessionCookie = "";

    public interface BotCallback {
        void onGameInfoChanged(int score, String loyaltyPoint, String mobileData);
        void onMessage(String message);
        void onResourcesChanged(int points, int playTurns);
        void onStateChanged(boolean running, String mode, int currentLevel, int maxLevel, long startedAt, long levelStartedAt, long lastSuccessAt);
    }

    public interface BuyTurnCallback {
        void onBuyError(String error);
        void onBuySuccess(String message, int totalTurn, int totalPoint);
    }

    public interface HistoryCallback {
        void onHistory(List<HistoryEntry> list);
        void onHistoryError(String error);
    }

    public interface LeaderboardCallback {
        void onLeaderboard(LeaderboardResult result);
        void onLeaderboardError(String error);
    }

    public interface SubscriptionCallback {
        void onSubscriptionError(String error);
        void onSubscriptionSuccess(String message, int totalTurn, int totalPoint);
    }

    public interface UserInfoCallback {
        void onUserInfo(UserInfo userInfo);
        void onUserInfoError(String error);
    }

    public class ServiceBinder extends Binder {
        public KittyFallService getService() {
            return KittyFallService.this;
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_NOT_STICKY;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        this.session = new SessionManager(this);
        this.executor = Executors.newSingleThreadExecutor();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return this.binder;
    }

    @Override
    public void onDestroy() {
        this.running = false;
        if (this.executor != null) {
            this.executor.shutdownNow();
        }
        this.callback = null;
        super.onDestroy();
    }

    public void setCallback(BotCallback botCallback) { this.callback = botCallback; }
    public void clearCallback() { this.callback = null; }
    public boolean isRunning() { return this.running; }
    public String getMode() { return this.mode; }
    public int getCurrentLevel() { return this.currentLevel; }
    public int getMaxLevel() { return this.maxLevel; }
    public long getStartedAt() { return this.startedAt; }
    public long getLastSuccessAt() { return this.lastSuccessAt; }
    public long getLevelDelayMs() { return this.levelDelayMs; }
    public long getLevelStartedAt() { return this.levelStartedAt; }
    public int getScore() { return this.score; }
    public String getLoyaltyPoint() { return this.loyaltyPoint; }
    public String getMobileData() { return this.mobileData; }
    public int getPoints() { return this.points; }
    public int getPlayTurns() { return this.playTurns; }

    public synchronized void startBot(String selectedMode) {
        if (this.running) return;
        if (this.executor == null || this.executor.isShutdown()) {
            this.executor = Executors.newSingleThreadExecutor();
        }
        this.mode = normalizeMode(selectedMode);
        this.running = true;
        this.currentLevel = 0;
        this.maxLevel = 50;
        this.startedAt = System.currentTimeMillis();
        this.levelStartedAt = 0L;
        this.lastSuccessAt = 0L;
        this.levelDelayMs = 0L;
        this.score = 0;
        this.loyaltyPoint = "0";
        this.mobileData = "";
        this.pointTotal = 0L;
        this.dataTotal = 0.0d;
        this.dataUnit = "";
        this.playTurns = 0;
        this.sessionCookie = "";

        notifyResources(this.points, 0);
        notifyGameInfo(0, "0", "");
        notifyState();

        this.executor.execute(this::runBot);
    }

    public synchronized void stopBot() {
        boolean wasRunning = this.running;
        this.running = false;
        if (this.executor != null) {
            this.executor.shutdownNow();
        }
        if (wasRunning) {
            notifyMessage("Kitty Fall bot ရပ်တန့်လိုက်ပါပြီ။");
        }
        notifyState();
    }

    private void runBot() {
        try {
            String accessToken = this.session.getAccessToken();
            if (!ok(accessToken)) {
                throw new Exception("Login session မတွေ့ပါ။ ပြန်ဝင်ရောက်ပါ။");
            }
            notifyMessage("စတင်နေသည်…");
            loadWebSession(accessToken);

            JSONObject startRes = startSession(accessToken, this.mode);
            if (!startRes.optBoolean("success", false)) {
                throw new Exception(apiMessage(startRes, "StartSession မအောင်မြင်ပါ။"));
            }
            String transId = startRes.optString("transId", "");
            if (!ok(transId)) {
                throw new Exception("StartSession transId မရပါ။");
            }

            this.maxLevel = Math.max(1, startRes.optInt("max_level", 1));
            this.playTurns = optIntAny(startRes, "totalTurn", "playTurns", "play_turns", "turns");
            notifyResources(this.points, this.playTurns);

            this.score = optIntAny(startRes, "score");
            this.pointTotal = 0L;
            this.dataTotal = 0.0d;
            this.dataUnit = "";
            addPoint(optStringAny(startRes, "point", "loyaltyPoint"));
            addData(optStringAny(startRes, "data", "mobileData"));
            notifyGameInfo(this.score, this.loyaltyPoint, this.mobileData);

            this.currentLevel = this.maxLevel;
            this.levelStartedAt = System.currentTimeMillis();
            notifyState();

            while (this.running) {
                long delay = ThreadLocalRandom.current().nextLong(MIN_DELAY_MS, MAX_DELAY_MS + 1);
                this.levelDelayMs = delay;
                this.levelStartedAt = System.currentTimeMillis();
                notifyState();

                long remaining = delay;
                while (this.running && remaining > 0) {
                    long sec = (remaining + 999L) / 1000L;
                    notifyMessage("Level " + this.currentLevel + " ကစားနေသည် • " + sec + "s ကျန်ပါသေးသည်…");
                    long step = Math.min(remaining, 1000L);
                    Thread.sleep(step);
                    remaining -= step;
                }
                if (!this.running) break;

                int playingLevel = this.currentLevel;
                notifyMessage("Level " + playingLevel + " ရလဒ် သိမ်းဆည်းနေသည်…");
                JSONObject saveRes = saveLevelResult(accessToken, transId, playingLevel, this.mode);
                if (!saveRes.optBoolean("success", false)) {
                    throw new Exception(apiMessage(saveRes, "SaveLevelResult မအောင်မြင်ပါ။"));
                }

                this.score += optIntAny(saveRes, "score");
                addPoint(optStringAny(saveRes, "point", "loyaltyPoint"));
                addData(optStringAny(saveRes, "data", "mobileData"));
                notifyGameInfo(this.score, this.loyaltyPoint, this.mobileData);

                this.lastSuccessAt = System.currentTimeMillis();
                this.currentLevel = playingLevel + 1;
                notifyMessage("Level " + playingLevel + " အောင်မြင်ပါပြီ!");
                notifyState();
            }
        } catch (InterruptedException ignored) {
        } catch (Exception e) {
            if (this.running) {
                notifyMessage("Bot ရပ်သွားပါပြီ: " + e.getMessage());
            }
        } finally {
            this.running = false;
            notifyState();
        }
    }

    public static final class BuyTurnPackage {
        public final String priceLabel;
        public final String productCode;
        public final String title;
        public final int turnCount;

        BuyTurnPackage(String productCode, int turnCount, String title, String priceLabel) {
            this.productCode = productCode;
            this.turnCount = turnCount;
            this.title = title;
            this.priceLabel = priceLabel;
        }
    }

    public static final class DailySubscriptionPackage {
        public final String benefitText;
        public final String priceLabel;
        public final String productCode;
        public final String renewalNote;
        public final String title;
        public final int turnCount;

        DailySubscriptionPackage(String productCode, String title, String benefitText, int turnCount, String priceLabel, String renewalNote) {
            this.productCode = productCode;
            this.title = title;
            this.benefitText = benefitText;
            this.turnCount = turnCount;
            this.priceLabel = priceLabel;
            this.renewalNote = renewalNote;
        }
    }

    public static final class UserInfo {
        public final String avatarUrl;
        public final List<BuyTurnPackage> buyTurnPackages;
        public final DailySubscriptionPackage dailySubscriptionPackage;
        public final String fullName;
        public final boolean hasSubscription;
        public final String phone;
        public final String playTurns;
        public final String points;

        UserInfo(String phone, String fullName, String points, String playTurns, String avatarUrl, boolean hasSubscription, List<BuyTurnPackage> buyTurnPackages, DailySubscriptionPackage dailySubscriptionPackage) {
            this.phone = phone;
            this.fullName = fullName;
            this.points = points;
            this.playTurns = playTurns;
            this.avatarUrl = avatarUrl;
            this.hasSubscription = hasSubscription;
            this.buyTurnPackages = buyTurnPackages;
            this.dailySubscriptionPackage = dailySubscriptionPackage;
        }
    }

    public void fetchUserInfo(final UserInfoCallback userInfoCallback) {
        String accessToken = this.session.getAccessToken();
        String phone = this.session.getPhone();
        if (!ok(accessToken)) {
            this.ui.post(() -> userInfoCallback.onUserInfoError("Login session မတွေ့ပါ။"));
            return;
        }
        Request.Builder builder = new Request.Builder()
                .url("https://kittyfall.com.mm/?mcuid=android-app&mcapp=myid")
                .get()
                .addHeader("accept", "text/html,application/xhtml+xml")
                .addHeader("lang", "mu")
                .addHeader("phone-number", ok(phone) ? phone : "")
                .addHeader("access-token", accessToken)
                .addHeader("user-agent", "ZhostMyID-KittyFall/1.0");
        if (ok(this.sessionCookie)) {
            builder.addHeader("cookie", this.sessionCookie);
        }

        this.http.newCall(builder.build()).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                ui.post(() -> userInfoCallback.onUserInfoError(e.getMessage()));
            }

            @Override
            public void onResponse(Call call, Response response) {
                try (Response res = response) {
                    captureCookies(res);
                    if (res.isSuccessful() && res.body() != null) {
                        UserInfo info = extractUserInfo(res.body().string());
                        if (info == null) {
                            ui.post(() -> userInfoCallback.onUserInfoError("Login session မတွေ့ပါ (token expired)"));
                        } else {
                            try {
                                points = Integer.parseInt(info.points.replaceAll("[^0-9]", ""));
                            } catch (Exception ignored) {}
                            try {
                                playTurns = Integer.parseInt(info.playTurns.replaceAll("[^0-9]", ""));
                            } catch (Exception ignored) {}
                            ui.post(() -> userInfoCallback.onUserInfo(info));
                        }
                    } else {
                        ui.post(() -> userInfoCallback.onUserInfoError("HTTP " + res.code()));
                    }
                } catch (Exception e) {
                    ui.post(() -> userInfoCallback.onUserInfoError(e.getMessage()));
                }
            }
        });
    }

    public static final class RankEntry {
        public final int order;
        public final String phone;
        public final String score;

        RankEntry(int order, String phone, String score) {
            this.order = order;
            this.phone = phone;
            this.score = score;
        }
    }

    public static final class LeaderboardResult {
        public final List<RankEntry> entries;
        public final RankEntry me;

        LeaderboardResult(List<RankEntry> entries, RankEntry me) {
            this.entries = entries;
            this.me = me;
        }
    }

    public void fetchLeaderboard(final LeaderboardCallback leaderboardCallback) {
        final String accessToken = this.session.getAccessToken();
        final String phone = this.session.getPhone();
        if (!ok(accessToken)) {
            this.ui.post(() -> leaderboardCallback.onLeaderboardError("Login session မတွေ့ပါ။"));
            return;
        }
        new Thread(() -> {
            try {
                if (!ok(this.sessionCookie)) {
                    try { loadWebSession(accessToken); } catch (Exception ignored) {}
                }
                List<RankEntry> entries = new ArrayList<>();
                RankEntry me = null;
                int maxPage = 1;
                for (int page = 1; page <= maxPage && page <= 10; page++) {
                    String html = getLeaderboardPage(accessToken, phone, page);
                    if (page == 1) {
                        maxPage = Math.max(1, maxLeaderboardPage(html));
                        me = parseMyRank(html);
                    }
                    parseRankRows(html, entries);
                }
                if (entries.isEmpty()) {
                    throw new Exception("Leaderboard မတွေ့ပါ");
                }
                LeaderboardResult result = new LeaderboardResult(entries, me);
                this.ui.post(() -> leaderboardCallback.onLeaderboard(result));
            } catch (Exception e) {
                String msg = e.getMessage() != null ? e.getMessage() : "Leaderboard error";
                this.ui.post(() -> leaderboardCallback.onLeaderboardError(msg));
            }
        }, "kitty-leaderboard").start();
    }

    private String getLeaderboardPage(String token, String phone, int page) throws Exception {
        Request.Builder builder = new Request.Builder()
                .url("https://kittyfall.com.mm/Leaderboard?pageNumber=" + page)
                .get()
                .addHeader("accept", "text/html,application/xhtml+xml")
                .addHeader("lang", "mu")
                .addHeader("phone-number", ok(phone) ? phone : "")
                .addHeader("access-token", token)
                .addHeader("referer", "https://kittyfall.com.mm/?mcuid=android-app&mcapp=myid")
                .addHeader("user-agent", "ZhostMyID-KittyFall/1.0");
        if (ok(this.sessionCookie)) {
            builder.addHeader("cookie", this.sessionCookie);
        }
        try (Response res = this.http.newCall(builder.build()).execute()) {
            if (!res.isSuccessful() || res.body() == null) {
                throw new Exception("Leaderboard HTTP " + res.code());
            }
            return res.body().string();
        }
    }

    private static int maxLeaderboardPage(String html) {
        Matcher m = Pattern.compile("href=[\"']/Leaderboard\\?pageNumber=(\\d+)[\"']").matcher(html);
        int max = 1;
        while (m.find()) {
            try {
                max = Math.max(max, Integer.parseInt(m.group(1)));
            } catch (Exception ignored) {}
        }
        return max;
    }

    private static void parseRankRows(String html, List<RankEntry> list) {
        Matcher m = Pattern.compile("data-rank-row=[\"'](\\d+)[\"'][\\s\\S]*?class=[\"']leaderboard-phone[\"']>\\s*([^<]+?)\\s*</span>[\\s\\S]*?<b>\\s*([^<]+?)\\s*</b>").matcher(html);
        while (m.find()) {
            try {
                list.add(new RankEntry(Integer.parseInt(m.group(1)), decodeHtml(m.group(2)), decodeHtml(m.group(3))));
            } catch (Exception ignored) {}
        }
    }

    private static RankEntry parseMyRank(String html) {
        Matcher m = Pattern.compile("leaderboard-my-badge[\\s\\S]*?<b>\\s*([^<]+?)\\s*</b>\\s*</div>\\s*<span>\\s*([^<]+?)\\s*</span>\\s*<strong>[\\s\\S]*?<b>\\s*([^<]+?)\\s*</b>").matcher(html);
        if (m.find()) {
            try {
                return new RankEntry(Integer.parseInt(m.group(1).trim()), decodeHtml(m.group(2)), decodeHtml(m.group(3)));
            } catch (Exception ignored) {}
        }
        return null;
    }

    public void registerDailySubscription(final String productCode, final SubscriptionCallback callback) {
        final String token = this.session.getAccessToken();
        if (!ok(token)) {
            this.ui.post(() -> callback.onSubscriptionError("Login session မတွေ့ပါ။"));
            return;
        }
        if (!ok(productCode)) {
            this.ui.post(() -> callback.onSubscriptionError("စာရင်းသွင်းမှု အထုပ်အချက်အလက် မရရှိပါ။"));
            return;
        }
        new Thread(() -> {
            try {
                if (!ok(this.sessionCookie)) {
                    try { loadWebSession(token); } catch (Exception ignored) {}
                }
                JSONObject res = postFormAction("https://kittyfall.com.mm/Home/RegisterQAction", productCode);
                int code = res.optInt("errorCode", -1);
                String msg = res.optString("message", "");
                int turns = res.optInt("totalTurn", -1);
                int pts = res.optInt("totalPoint", -1);
                if (code == 0) {
                    if (turns >= 0) this.playTurns = turns;
                    if (pts >= 0) this.points = pts;
                    notifyResources(this.points, this.playTurns);
                    this.ui.post(() -> callback.onSubscriptionSuccess(msg, turns, pts));
                } else {
                    String err = ok(msg) ? msg : "စာရင်းသွင်းမှု မအောင်မြင်ပါ (Error " + code + ")";
                    this.ui.post(() -> callback.onSubscriptionError(err));
                }
            } catch (Exception e) {
                String msg = e.getMessage() != null ? e.getMessage() : "Network error";
                this.ui.post(() -> callback.onSubscriptionError(msg));
            }
        }, "kitty-subscription").start();
    }

    public void buyTurn(final String productCode, final BuyTurnCallback callback) {
        final String token = this.session.getAccessToken();
        if (!ok(token)) {
            this.ui.post(() -> callback.onBuyError("Login session မတွေ့ပါ။"));
            return;
        }
        new Thread(() -> {
            try {
                if (!ok(this.sessionCookie)) {
                    try { loadWebSession(token); } catch (Exception ignored) {}
                }
                JSONObject res = postFormAction("https://kittyfall.com.mm/Home/BuyTurnQAction", productCode);
                int code = res.optInt("errorCode", -1);
                String msg = res.optString("message", "");
                int turns = res.optInt("totalTurn", -1);
                int pts = res.optInt("totalPoint", -1);
                if (code == 0) {
                    if (turns >= 0) this.playTurns = turns;
                    if (pts >= 0) this.points = pts;
                    notifyResources(this.points, this.playTurns);
                    this.ui.post(() -> callback.onBuySuccess(msg, turns, pts));
                } else {
                    String err = ok(msg) ? msg : "ဝယ်ယူမှု မအောင်မြင်ပါ (Error " + code + ")";
                    this.ui.post(() -> callback.onBuyError(err));
                }
            } catch (Exception e) {
                String msg = e.getMessage() != null ? e.getMessage() : "Network error";
                this.ui.post(() -> callback.onBuyError(msg));
            }
        }, "kitty-buyturn").start();
    }

    private JSONObject postFormAction(String url, String productName) throws Exception {
        MediaType formType = MediaType.parse("application/x-www-form-urlencoded; charset=UTF-8");
        Request.Builder builder = new Request.Builder()
                .url(url)
                .post(RequestBody.create(formType, "productName=" + productName))
                .addHeader("accept", "*/*")
                .addHeader("origin", BASE)
                .addHeader("referer", "https://kittyfall.com.mm/?mcuid=android-app&mcapp=myid")
                .addHeader("x-requested-with", "XMLHttpRequest")
                .addHeader("user-agent", "ZhostMyID-KittyFall/1.0");
        if (ok(this.sessionCookie)) {
            builder.addHeader("cookie", this.sessionCookie);
        }
        try (Response res = this.http.newCall(builder.build()).execute()) {
            String body = res.body() != null ? res.body().string() : "{}";
            if (!res.isSuccessful()) throw new Exception("HTTP " + res.code());
            return new JSONObject(body);
        }
    }

    public static final class HistoryEntry {
        public final String date, description, difficulty, loyaltyUnit, loyaltyValue, mbUnit, mbValue, scoreUnit, scoreValue, time, title;

        HistoryEntry(String date, String time, String title, String difficulty, String description, String mbValue, String mbUnit, String scoreValue, String scoreUnit, String loyaltyValue, String loyaltyUnit) {
            this.date = date;
            this.time = time;
            this.title = title;
            this.difficulty = difficulty;
            this.description = description;
            this.mbValue = mbValue;
            this.mbUnit = mbUnit;
            this.scoreValue = scoreValue;
            this.scoreUnit = scoreUnit;
            this.loyaltyValue = loyaltyValue;
            this.loyaltyUnit = loyaltyUnit;
        }
    }

    public void fetchHistory(final HistoryCallback callback) {
        final String token = this.session.getAccessToken();
        if (!ok(token)) {
            this.ui.post(() -> callback.onHistoryError("Login session မတွေ့ပါ။"));
            return;
        }
        new Thread(() -> {
            try {
                if (!ok(this.sessionCookie)) {
                    try { loadWebSession(token); } catch (Exception ignored) {}
                }
                List<HistoryEntry> rows = parseHistoryRows(getHistoryPage(token));
                this.ui.post(() -> callback.onHistory(rows));
            } catch (Exception e) {
                String msg = e.getMessage() != null ? e.getMessage() : "History error";
                this.ui.post(() -> callback.onHistoryError(msg));
            }
        }, "kitty-history").start();
    }

    private String getHistoryPage(String token) throws Exception {
        String phone = this.session.getPhone();
        Request.Builder builder = new Request.Builder()
                .url("https://kittyfall.com.mm/History")
                .get()
                .addHeader("accept", "text/html,application/xhtml+xml")
                .addHeader("lang", "mu")
                .addHeader("phone-number", ok(phone) ? phone : "")
                .addHeader("access-token", token)
                .addHeader("referer", "https://kittyfall.com.mm/?mcuid=android-app&mcapp=myid")
                .addHeader("user-agent", "ZhostMyID-KittyFall/1.0");
        if (ok(this.sessionCookie)) {
            builder.addHeader("cookie", this.sessionCookie);
        }
        try (Response res = this.http.newCall(builder.build()).execute()) {
            if (!res.isSuccessful() || res.body() == null) throw new Exception("History HTTP " + res.code());
            return res.body().string();
        }
    }

    private static List<HistoryEntry> parseHistoryRows(String html) {
        List<HistoryEntry> list = new ArrayList<>();
        if (html == null) return list;
        Matcher m = HISTORY_ROW.matcher(html);
        while (m.find()) {
            list.add(new HistoryEntry(
                    decodeHtml(m.group(1)), decodeHtml(m.group(2)), decodeHtml(m.group(3)),
                    decodeHtml(m.group(4)), decodeHtml(m.group(5)), decodeHtml(m.group(6)),
                    decodeHtml(m.group(7)), decodeHtml(m.group(8)), decodeHtml(m.group(9)),
                    decodeHtml(m.group(10)), decodeHtml(m.group(11))
            ));
        }
        return list;
    }

    private static UserInfo extractUserInfo(String html) {
        String phone = firstMatch(html, "class=[\"'][^\"']*profile-copy[^\"']*[\"'][\\s\\S]*?<span>\\s*<span>([^<]+)</span>", "<span>\\s*(9\\d{8,14})\\s*</span>");
        String fullName = firstMatch(html, "class=[\"'][^\"']*profile-full-name[^\"']*[\"']>([^<]*)<");
        String points = firstMatch(html, "class=[\"'][^\"']*points[^\"']*[\"']>\\s*([^<]+)<");
        String turns = firstMatch(html, "class=[\"'][^\"']*turns[^\"']*[\"']>\\s*([^<]+)<", "data-play-total-turn[^>]*>\\s*([^<]+)<", "data-total-turn=[\"']([^\"']+)[\"']");
        String avatar = resolveAvatarUrl(firstMatch(html, "class=[\"'][^\"']*profile-avatar[^\"']*[\"'][^>]*src=[\"']([^\"']+)[\"']", "src=[\"']([^\"']+)[\"'][^>]*class=[\"'][^\"']*profile-avatar[^\"']*[\"']"));
        boolean hasSub = Pattern.compile("<button[^>]*\\bdata-open-buy-turn\\b[^>]*>", Pattern.CASE_INSENSITIVE).matcher(html).find();
        List<BuyTurnPackage> buyTurnPkgs = parseBuyTurnPackages(html);
        DailySubscriptionPackage dailySubPkg = parseDailySubscriptionPackage(html);
        if (phone == null && fullName == null && points == null && turns == null) return null;
        return new UserInfo(phone, fullName, points, turns, avatar, hasSub, buyTurnPkgs, dailySubPkg);
    }

    private static DailySubscriptionPackage parseDailySubscriptionPackage(String html) {
        if (html == null) return null;
        String code = firstMatch(html, "<button\\b(?=[^>]*\\bdata-open-subscription\\b)[^>]*\\bdata-product-name\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>");
        String title = firstMatch(html, "<div\\b[^>]*class=[\"'][^\"']*\\bpackage-title\\b[^\"']*[\"'][^>]*>[\\s\\S]*?<h2[^>]*>([\\s\\S]*?)</h2>");
        String benefit = firstMatch(html, "<div\\b[^>]*class=[\"'][^\"']*\\bpackage-copy\\b[^\"']*[\"'][^>]*>[\\s\\S]*?<p[^>]*>([\\s\\S]*?)</p>");
        String renewal = firstMatch(html, "<div\\b[^>]*class=[\"'][^\"']*\\bpackage-copy\\b[^\"']*[\"'][^>]*>[\\s\\S]*?<p[^>]*>[\\s\\S]*?</p>\\s*<p[^>]*>([\\s\\S]*?)</p>");
        String price = firstMatch(html, "<div\\b[^>]*class=[\"'][^\"']*\\bpackage-action\\b[^\"']*[\"'][^>]*>\\s*<p[^>]*>([\\s\\S]*?)</p>");
        String turnStr = firstMatch(html, "<div\\b[^>]*class=[\"'][^\"']*\\bconfirm-price\\b[^\"']*[\"'][^>]*>\\s*<strong[^>]*>[^<]*</strong>\\s*<span[^>]*>[^<]*?/(\\d+)\\s*Turns?[^<]*</span>");
        if (ok(code) && ok(title) && ok(benefit) && ok(price) && ok(turnStr)) {
            try {
                int turns = Integer.parseInt(turnStr);
                if (turns >= 1) return new DailySubscriptionPackage(code, title, benefit, turns, price, renewal);
            } catch (NumberFormatException ignored) {}
        }
        return null;
    }

    private static List<BuyTurnPackage> parseBuyTurnPackages(String html) {
        List<BuyTurnPackage> list = new ArrayList<>();
        if (html == null) return list;
        Matcher m = Pattern.compile("<button\\b(?=[^>]*\\bdata-select-buy-turn-package\\b)([^>]*)>([\\s\\S]*?)</button>", Pattern.CASE_INSENSITIVE).matcher(html);
        while (m.find()) {
            String attrs = m.group(1);
            String body = m.group(2);
            String code = firstMatch(attrs, "\\bdata-product-name\\s*=\\s*[\"']([^\"']+)[\"']");
            String turnStr = firstMatch(attrs, "\\bdata-turn-count\\s*=\\s*[\"'](\\d+)[\"']");
            String fee = firstMatch(attrs, "\\bdata-turn-fee\\s*=\\s*[\"']([\\d.,]+)[\"']");
            String title = firstMatch(body, "<strong[^>]*>([\\s\\S]*?)</strong>");
            String unitRaw = firstMatch(body, "<b[^>]*>([\\s\\S]*?)</b>");
            if (ok(code) && ok(turnStr) && ok(fee) && ok(title) && ok(unitRaw)) {
                try {
                    int turns = Integer.parseInt(turnStr);
                    if (turns >= 1) {
                        String unit = unitRaw.replaceFirst("^[\\s\\d.,]+", "").trim();
                        String priceLabel = fee + (unit.isEmpty() ? "" : " " + unit);
                        list.add(new BuyTurnPackage(code, turns, title, priceLabel));
                    }
                } catch (NumberFormatException ignored) {}
            }
        }
        return list;
    }

    private static String resolveAvatarUrl(String url) {
        if (url == null || url.isEmpty()) return null;
        try {
            return new URL(new URL(BASE), url).toString();
        } catch (Exception e) {
            return url;
        }
    }

    private static String firstMatch(String text, String... patterns) {
        if (text == null) return null;
        for (String p : patterns) {
            Matcher m = Pattern.compile(p, Pattern.CASE_INSENSITIVE).matcher(text);
            if (m.find() && m.groupCount() >= 1) {
                return decodeHtml(m.group(1).trim());
            }
        }
        return null;
    }

    private static String decodeHtml(String str) {
        if (str == null || str.isEmpty()) return "";
        for (int i = 0; i < 3; i++) {
            String decoded = Build.VERSION.SDK_INT >= 24
                    ? Html.fromHtml(str, Html.FROM_HTML_MODE_LEGACY).toString()
                    : Html.fromHtml(str).toString();
            if (decoded.equals(str)) break;
            str = decoded;
        }
        return str.replace('\u00A0', ' ').trim();
    }

    private void loadWebSession(String token) throws Exception {
        String phone = this.session.getPhone();
        Request request = new Request.Builder()
                .url("https://kittyfall.com.mm/?mcuid=android-app&mcapp=myid")
                .get()
                .addHeader("accept", "text/html,application/xhtml+xml")
                .addHeader("lang", "mu")
                .addHeader("phone-number", ok(phone) ? phone : "")
                .addHeader("access-token", token)
                .addHeader("user-agent", "ZhostMyID-KittyFall/1.0")
                .build();
        try (Response res = this.http.newCall(request).execute()) {
            captureCookies(res);
            if (!res.isSuccessful()) throw new Exception("Profile request HTTP " + res.code());
        }
    }

    private JSONObject startSession(String token, String gameType) throws Exception {
        JSONObject body = new JSONObject();
        body.put("msisdn", toMsisdn(this.session.getPhone()));
        body.put("token", token);
        body.put("transId", UUID.randomUUID().toString().replace("-", ""));
        body.put("gameType", gameType);
        body.put("level", 1);
        body.put("score", 0);
        body.put("gameOver", 0);
        return postJson("https://kittyfall.com.mm/Game/StartSession", body.toString(), true, "https://kittyfall.com.mm/Play");
    }

    private JSONObject saveLevelResult(String token, String transId, int level, String gameType) throws Exception {
        JSONObject body = new JSONObject();
        body.put("token", token);
        body.put("msisdn", toMsisdn(this.session.getPhone()));
        body.put("transId", transId);
        body.put("level", level);
        body.put("score", 0);
        body.put("gameType", gameType);
        body.put("gameOver", 0);
        return postJson("https://kittyfall.com.mm/Game/SaveLevelResult", body.toString(), true, "https://kittyfall.com.mm/catpuzzle/index.html");
    }

    private JSONObject postJson(String url, String jsonBody, boolean withCookie, String referer) throws Exception {
        Request.Builder builder = new Request.Builder()
                .url(url)
                .post(RequestBody.create(JSON, jsonBody))
                .addHeader("accept", "*/*")
                .addHeader("content-type", "application/json")
                .addHeader("origin", BASE)
                .addHeader("referer", referer)
                .addHeader("user-agent", "ZhostMyID-KittyFall/1.0");
        if (withCookie && ok(this.sessionCookie)) {
            builder.addHeader("cookie", this.sessionCookie);
        }
        try (Response res = this.http.newCall(builder.build()).execute()) {
            String str = res.body() != null ? res.body().string() : "{}";
            if (!res.isSuccessful()) throw new Exception("HTTP " + res.code());
            return new JSONObject(str);
        }
    }

    private void captureCookies(Response response) {
        StringBuilder sb = new StringBuilder();
        for (String header : response.headers("Set-Cookie")) {
            int semi = header.indexOf(';');
            if (semi >= 0) header = header.substring(0, semi);
            if (sb.length() > 0) sb.append("; ");
            sb.append(header);
        }
        if (sb.length() > 0) {
            this.sessionCookie = sb.toString();
        }
    }

    private void notifyState() {
        this.ui.post(() -> {
            if (callback != null) {
                callback.onStateChanged(running, mode, currentLevel, maxLevel, startedAt, levelStartedAt, lastSuccessAt);
            }
        });
    }

    private void notifyResources(int pts, int turns) {
        this.ui.post(() -> {
            if (callback != null) {
                callback.onResourcesChanged(Math.max(0, pts), Math.max(0, turns));
            }
        });
    }

    private void notifyGameInfo(int sc, String lp, String md) {
        this.ui.post(() -> {
            if (callback != null) {
                callback.onGameInfoChanged(Math.max(0, sc), lp, md);
            }
        });
    }

    private void notifyMessage(String msg) {
        this.ui.post(() -> {
            if (callback != null) {
                callback.onMessage(msg);
            }
        });
    }

    private void addPoint(String str) {
        if (ok(str)) {
            try { this.pointTotal += (long) Double.parseDouble(str.trim()); } catch (NumberFormatException ignored) {}
        }
        this.loyaltyPoint = String.valueOf(this.pointTotal);
    }

    private void addData(String str) {
        if (ok(str)) {
            Matcher m = Pattern.compile("^\\s*([0-9]+(?:\\.[0-9]+)?)\\s*(.*)$").matcher(str);
            if (m.matches()) {
                this.dataTotal += Double.parseDouble(m.group(1));
                String unit = m.group(2).trim();
                if (!unit.isEmpty()) this.dataUnit = unit;
            }
        }
        if (this.dataTotal <= 0.0d) {
            this.mobileData = "";
            return;
        }
        String val = (this.dataTotal == Math.rint(this.dataTotal))
                ? String.valueOf((long) this.dataTotal)
                : String.valueOf(this.dataTotal);
        this.mobileData = this.dataUnit.isEmpty() ? val : val + " " + this.dataUnit;
    }

    private static String apiMessage(JSONObject json, String fallback) {
        String msg = json.optString("message", "");
        return ok(msg) ? msg : fallback;
    }

    private static int optIntAny(JSONObject json, String... keys) {
        JSONObject[] targets = {json, json.optJSONObject("data"), json.optJSONObject("result")};
        for (JSONObject target : targets) {
            if (target == null) continue;
            for (String key : keys) {
                if (target.has(key) && !target.isNull(key)) {
                    Object val = target.opt(key);
                    if (val instanceof Number) return ((Number) val).intValue();
                    try { return Integer.parseInt(String.valueOf(val)); } catch (Exception ignored) {}
                }
            }
        }
        return 0;
    }

    private static String optStringAny(JSONObject json, String... keys) {
        JSONObject[] targets = {json, json.optJSONObject("data"), json.optJSONObject("result")};
        for (JSONObject target : targets) {
            if (target == null) continue;
            for (String key : keys) {
                if (target.has(key) && !target.isNull(key)) {
                    String val = target.optString(key, "");
                    if (ok(val)) return val;
                }
            }
        }
        return "";
    }

    private static String normalizeMode(String str) {
        if ("Easy".equalsIgnoreCase(str)) return "Easy";
        if ("Medium".equalsIgnoreCase(str)) return "Medium";
        return "Hard";
    }

    private static String toMsisdn(String phone) {
        if (phone == null) return "";
        String digits = phone.replaceAll("\\D", "");
        if (digits.startsWith("95") || !digits.startsWith("0")) return digits;
        return "95" + digits.substring(1);
    }

    private static boolean ok(String str) {
        return str != null && !str.trim().isEmpty();
    }
}
