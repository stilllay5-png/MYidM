package com.zhost.myid;

import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import java.net.URLDecoder;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import org.json.JSONObject;

public class KongIslandService extends Service {
    static final String BASE = "https://kong.mascom.vn";
    private static final String WS_BASE = "wss://kong.mascom.vn/api/ws/game";
    private static final String START_DATA = "ZbZH3MS3Hdgv6nBzZPOdM07+y9xKB3RF54XeWY4VygUDD4AOykAwXfjylRy/kbT5knHNtqbPjQSiMPszBpB4Ug==";
    private static final String TAG = "KongIslandSvc";

    private static final String[] ALL_MAPS = {
            "62;7;57", "22;34;20", "78;10;42", "82;46;54", "16;55;3",
            "6;38;32", "69;50;28", "28;81;75", "47;11;61", "31;39;69",
            "4;60;55", "59;81;78", "26;81;10", "17;39;62"
    };

    private static final int BANANAS_TICK = 3;
    private static final long BANANA_MS = 30;
    private static final long BETWEEN_GAMES_MS = 5000;
    private static final long GAME_MS = 600000;
    private static final long PROBE_DONE_MS = 3000;
    private static final long SEGMENT_MS = 4000;
    private static final long X2_REFRESH_MS = 10000;

    static volatile KongIslandService instance;

    private final IBinder binder = new ServiceBinder();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final OkHttpClient http = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build();

    private ExecutorService exec;
    private ScheduledExecutorService sched;
    private ScheduledFuture<?> bananaFuture;
    private ScheduledFuture<?> segmentFuture;
    private ScheduledFuture<?> x2Future;
    private SessionManager session;

    volatile String kongToken = null;
    volatile String boundPhone = null;
    volatile boolean running = false;
    volatile boolean stopping = false;
    volatile boolean alwaysLoop = false;

    volatile int totalBanana = 0;
    volatile int totalTickets = 0;
    volatile int totalBoxes = 0;
    volatile int total2xBanana = 0;

    private volatile long serverTotal = 0;
    private volatile long serverMax = 0;
    private volatile long totalAllowed = 0;
    private volatile int mapIdx = 0;
    private volatile WebSocket activeWs = null;
    private volatile GameCallback callback = null;

    volatile int currentGame = 0;
    volatile int totalGames = 0;
    volatile long gameStartMs = 0;
    volatile long currentGameMs = GAME_MS;
    volatile long sessionStartMs = 0;
    volatile long sessionBanana = 0;

    public interface GameCallback {
        void onStatsChanged(int bananas, int tickets, int boxes, int x2Banana);
        void onStateChanged(boolean running, int currentGame, int totalGames, long gameStartMs, long currentGameMs, long sessionStartMs);
        void onBananaProgress(long banana);
        void onSessionEnded(long totalBanana, int gamesPlayed);
        void onMessage(String msg);
        void onProfileUpdated(String name, String phone, String avatar);
        void onOpenBoxResult(String rawJson, int count);
    }

    public class ServiceBinder extends Binder {
        public KongIslandService getService() {
            return KongIslandService.this;
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        session = new SessionManager(this);
        exec = Executors.newCachedThreadPool();
        sched = Executors.newScheduledThreadPool(4);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        instance = null;
        stopping = true;
        cancelScheduled();
        closeWs();
        if (exec != null) exec.shutdownNow();
        if (sched != null) sched.shutdownNow();
    }

    public void setCallback(GameCallback cb) { this.callback = cb; }
    public void clearCallback() { this.callback = null; }
    public boolean isRunning() { return running; }
    public boolean isAlwaysLoop() { return alwaysLoop; }
    public int getCurrentGame() { return currentGame; }
    public int getTotalGames() { return totalGames; }
    public long getGameStartMs() { return gameStartMs; }
    public long getCurrentGameMs() { return currentGameMs; }
    public long getSessionStartMs() { return sessionStartMs; }
    public long getSessionBanana() { return sessionBanana; }
    public int getTotalBanana() { return totalBanana; }
    public int getTotalTickets() { return totalTickets; }
    public int getTotalBoxes() { return totalBoxes; }
    public int getTotal2xBanana() { return total2xBanana; }
    public String getKongToken() { return kongToken; }

    public void setTotal2xBanana(int val) {
        total2xBanana = Math.max(0, val);
        notifyStatsChanged();
    }

    public void initLoad() {
        exec.execute(() -> {
            boundPhone = session != null ? session.getPhone() : null;
            kongToken = resolveKongToken();
            if (ok(kongToken)) {
                fetchUserInfo(kongToken);
            }
        });
    }

    public void startPlay(int count, boolean loop) {
        if (running) return;
        if (!ok(kongToken)) {
            notifyMessage("ဝင်ရောက်မှုမရှိပါ။ Refresh ပြန်လုပ်ပါ");
            initLoad();
            return;
        }
        running = true;
        stopping = false;
        alwaysLoop = loop;
        totalGames = loop ? Integer.MAX_VALUE : count;
        currentGame = 0;
        sessionBanana = 0L;
        sessionStartMs = System.currentTimeMillis();
        gameStartMs = sessionStartMs;
        notifyStateChanged();
        exec.execute(this::playLoop);
    }

    public void stopPlay() {
        stopping = true;
        running = false;
        cancelScheduled();
        final WebSocket ws = activeWs;
        activeWs = null;
        notifyStateChanged();
        exec.execute(() -> {
            if (ws != null) {
                wsend(ws, "{\"type\":\"END_GAME\",\"payload\":{\"complete\":true}}");
                sleep(SEGMENT_MS);
                try { ws.close(1000, null); } catch (Exception ignored) {}
            }
            if (ok(kongToken)) fetchUserInfo(kongToken);
        });
    }

    public void openBox(int count) {
        if (!ok(kongToken) || totalBoxes <= 0 || count <= 0) return;
        final int actual = Math.min(count, totalBoxes);
        exec.execute(() -> {
            HttpResult res = getReq(BASE + "/api/event/open/" + actual, kongToken);
            fetchUserInfo(kongToken);
            final String body = res != null ? res.body : "";
            ui.post(() -> {
                if (callback != null) callback.onOpenBoxResult(body, actual);
            });
        });
    }

    private void playLoop() {
        int played = 0;
        while (!stopping && (alwaysLoop || played < totalGames)) {
            if (ok(kongToken)) {
                try { fetchUserInfo(kongToken); } catch (Exception ignored) {}
            }
            if (totalTickets <= 0) {
                notifyMessage("ကစားကြိမ်ကုန်ပါပြီ");
                break;
            }
            int gameIdx = played + 1;
            currentGame = gameIdx;
            gameStartMs = System.currentTimeMillis();
            notifyStateChanged();

            playOneGame(gameIdx);
            cancelScheduled();
            closeWs();

            played = gameIdx;
            boolean hasMore = alwaysLoop || played < totalGames;
            if (!stopping && hasMore) {
                sleep(BETWEEN_GAMES_MS);
            }
        }

        alwaysLoop = false;
        if (!stopping) {
            final long earned = sessionBanana;
            final int count = currentGame;
            ui.post(() -> {
                running = false;
                notifyStateChanged();
                if (callback != null) callback.onSessionEnded(earned, count);
                exec.execute(() -> {
                    if (ok(kongToken)) fetchUserInfo(kongToken);
                });
            });
        }
    }

    private void playOneGame(int gameIdx) {
        gameStartMs = System.currentTimeMillis();
        long deadline = gameStartMs + currentGameMs;
        serverTotal = 0L;
        serverMax = 0L;
        totalAllowed = 0L;
        mapIdx = ALL_MAPS.length;

        // Strictly 1 WebSocket & 1 START_GAME per game so only 1 ticket is consumed
        runGameWebSocket(gameIdx, deadline);

        cancelScheduled();
        closeWs();
    }

    private void runGameWebSocket(int gameIdx, long deadline) {
        final Object lock = new Object();
        final boolean[] gameDone = {false};
        final boolean[] endedCounted = {false};

        Request req = new Request.Builder()
                .url(WS_BASE + "?authToken=" + kongToken)
                .addHeader("Origin", BASE)
                .addHeader("User-Agent", "Mozilla/5.0")
                .build();

        activeWs = http.newWebSocket(req, new WebSocketListener() {
            @Override
            public void onOpen(WebSocket ws, Response response) {
                wsend(ws, "{\"type\":\"START_GAME\",\"payload\":{\"data\":\"" + START_DATA + "\",\"lang\":\"my\"}}");
                useX2BananaItem(ws);

                cancelBananaSeg();

                x2Future = sched.scheduleAtFixedRate(() -> {
                    if (!stopping && !gameDone[0]) useX2BananaItem(ws);
                }, X2_REFRESH_MS, X2_REFRESH_MS, TimeUnit.MILLISECONDS);

                // Start sending bananas after 500ms so START_GAME & first maps are processed cleanly
                bananaFuture = sched.scheduleAtFixedRate(() -> {
                    if (stopping || gameDone[0]) return;
                    long sec = System.currentTimeMillis() / 1000L;
                    for (int i = 0; i < BANANAS_TICK; i++) {
                        if (!wsend(ws, "{\"type\":\"BANANA_COLLECTED\",\"timestamp\":" + sec + "}")) {
                            cancelBananaSeg();
                            try { ws.close(1000, "send-fail"); } catch (Exception ignored) {}
                            synchronized (lock) { gameDone[0] = true; lock.notifyAll(); }
                            return;
                        }
                    }
                }, 500L, BANANA_MS, TimeUnit.MILLISECONDS);

                for (int i = 0; i < ALL_MAPS.length; i++) {
                    final String map = ALL_MAPS[i];
                    sched.schedule(() -> {
                        if (!stopping && !gameDone[0]) {
                            wsend(ws, "{\"type\":\"GROUND_SELECTED\",\"payload\":{\"mapList\":\"" + map + "\",\"timestamp\":" + (System.currentTimeMillis() / 1000L) + "}}");
                        }
                    }, (i * 100L) + 100L, TimeUnit.MILLISECONDS);
                }

                sched.schedule(() -> {
                    if (!stopping && !gameDone[0]) {
                        startBotLoop(ws, gameDone);
                    }
                }, PROBE_DONE_MS, TimeUnit.MILLISECONDS);

                long remain = Math.max(500L, deadline - System.currentTimeMillis());
                sched.schedule(() -> {
                    if (gameDone[0]) return;
                    wsend(ws, "{\"type\":\"END_GAME\",\"payload\":{\"complete\":true}}");
                    sched.schedule(() -> {
                        cancelScheduled();
                        try { ws.close(1000, null); } catch (Exception ignored) {}
                        synchronized (lock) { gameDone[0] = true; lock.notifyAll(); }
                    }, BETWEEN_GAMES_MS, TimeUnit.MILLISECONDS);
                }, remain, TimeUnit.MILLISECONDS);
            }

            @Override
            public void onMessage(WebSocket ws, String text) {
                try {
                    JSONObject obj = new JSONObject(text);
                    if (!"success".equals(obj.optString("status"))) return;
                    String action = obj.optString("action", "");
                    if ("GROUND_SELECTED".equals(action)) {
                        totalAllowed += obj.optInt("maxBananas", 0);
                        serverMax = totalAllowed;
                    } else if ("BANANA_COLLECTED".equals(action)) {
                        long total = obj.optLong("total", 0L);
                        if (total > serverTotal) serverTotal = total;
                        long maxVal = obj.optLong("max", 0L);
                        if (maxVal != 0) serverMax = maxVal;
                        final long cur = serverTotal;
                        ui.post(() -> {
                            if (callback != null) callback.onBananaProgress(cur);
                        });
                    } else if ("END_GAME".equals(action)) {
                        long wsTotal = obj.optLong("totalBananas", serverTotal);
                        if (!endedCounted[0]) {
                            endedCounted[0] = true;
                            sessionBanana += Math.max(wsTotal, serverTotal);
                        }
                        cancelScheduled();
                        try { ws.close(1000, null); } catch (Exception ignored) {}
                        synchronized (lock) { gameDone[0] = true; lock.notifyAll(); }
                    }
                } catch (Exception e) {
                    Log.w(TAG, "onMessage: " + e.getMessage());
                }
            }

            @Override
            public void onFailure(WebSocket ws, Throwable t, Response response) {
                if (!endedCounted[0] && serverTotal > 0) {
                    endedCounted[0] = true;
                    sessionBanana += serverTotal;
                }
                cancelScheduled();
                synchronized (lock) { gameDone[0] = true; lock.notifyAll(); }
            }

            @Override
            public void onClosed(WebSocket ws, int code, String reason) {
                if (gameDone[0]) return;
                if (!endedCounted[0] && serverTotal > 0) {
                    endedCounted[0] = true;
                    sessionBanana += serverTotal;
                }
                cancelScheduled();
                synchronized (lock) { gameDone[0] = true; lock.notifyAll(); }
            }
        });

        synchronized (lock) {
            while (!gameDone[0] && !stopping) {
                long waitMs = (deadline + 30000L) - System.currentTimeMillis();
                if (waitMs <= 0) break;
                try {
                    lock.wait(Math.min(waitMs, 1000L));
                } catch (InterruptedException ignored) {}
            }
        }

        cancelScheduled();
        closeWs();
    }

    private void startBotLoop(final WebSocket ws, final boolean[] gameDone) {
        if (segmentFuture != null) segmentFuture.cancel(false);
        segmentFuture = sched.scheduleAtFixedRate(() -> {
            if (stopping || gameDone[0]) return;
            String map = ALL_MAPS[mapIdx % ALL_MAPS.length];
            mapIdx++;
            wsend(ws, "{\"type\":\"GROUND_SELECTED\",\"payload\":{\"mapList\":\"" + map + "\",\"timestamp\":" + (System.currentTimeMillis() / 1000L) + "}}");
        }, SEGMENT_MS, SEGMENT_MS, TimeUnit.MILLISECONDS);
    }

    private void useX2BananaItem(WebSocket ws) {
        wsend(ws, "{\"type\":\"USE_ITEM\",\"payload\":{\"itemType\":\"X2BANANA\",\"isUserItem\":true}}");
        if (total2xBanana > 0) {
            total2xBanana--;
            notifyStatsChanged();
        }
    }

    private void cancelBananaSeg() {
        if (bananaFuture != null) { bananaFuture.cancel(false); bananaFuture = null; }
        if (segmentFuture != null) { segmentFuture.cancel(false); segmentFuture = null; }
        if (x2Future != null) { x2Future.cancel(false); x2Future = null; }
    }

    private void cancelScheduled() {
        cancelBananaSeg();
    }

    private boolean wsend(WebSocket ws, String msg) {
        if (ws == null) return false;
        try {
            return ws.send(msg);
        } catch (Exception e) {
            Log.w(TAG, "wsend: " + e.getMessage());
            return false;
        }
    }

    private void closeWs() {
        WebSocket ws = activeWs;
        activeWs = null;
        if (ws == null) return;
        try { ws.send("{\"type\":\"END_GAME\",\"payload\":{\"complete\":true}}"); } catch (Exception ignored) {}
        try { ws.close(1000, null); } catch (Exception ignored) {}
        sleep(400L);
    }

    String resolveKongToken() {
        String token = session.getKongToken();
        if (ok(token)) {
            String kongPhone = session.getKongPlayerPhone();
            String curPhone = session.getPhone();
            if (ok(kongPhone) && ok(curPhone) && !kongPhone.equals(curPhone)) {
                session.clearKongSession();
                token = null;
                this.kongToken = null;
            }
        }
        if (ok(token)) {
            HttpResult check = getReq(BASE + "/api/user/info", token);
            if (check != null && check.code == 200) {
                return token;
            }
        }
        return loginKongViaGateway();
    }

    private String loginKongViaGateway() {
        String accessToken = session.getAccessToken();
        if (!ok(accessToken)) return null;

        String phone = session.getPhone();
        String avatarUrl = session.getAvatarUrl();
        String fullName = session.getFullName();
        String mcuid = session.getMcuid();

        String gwUrl = "https://telco-gw.mascom.vn/gateway-service/v1/game/super-app/login?game-code=KONG_ONLINE&mcuid="
                + (ok(mcuid) ? mcuid : "") + "&mcapp=myid";

        OkHttpClient noRedirect = http.newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .build();

        String gameToken = null;
        try {
            Request req = new Request.Builder()
                    .url(gwUrl)
                    .get()
                    .addHeader("access-token", accessToken)
                    .addHeader("phone-number", ok(phone) ? phone : "")
                    .addHeader("avatar", ok(avatarUrl) ? avatarUrl : "")
                    .addHeader("username", ok(fullName) ? fullName : "")
                    .addHeader("lang", "mu")
                    .addHeader("Accept", "text/html,application/xhtml+xml,*/*")
                    .addHeader("User-Agent", "Mozilla/5.0 (iPhone; CPU iPhone OS 18_7 like Mac OS X)")
                    .build();
            try (Response resp = noRedirect.newCall(req).execute()) {
                String loc = resp.header("Location");
                if (!ok(loc)) {
                    loc = resp.body() != null ? resp.body().string() : "";
                }
                gameToken = extractTokenFromUrl(loc);
            }
        } catch (Exception e) {
            Log.w(TAG, "gateway: " + e.getMessage());
        }

        if (!ok(gameToken)) return null;

        try {
            JSONObject payload = new JSONObject();
            payload.put("token", gameToken);
            Request loginReq = new Request.Builder()
                    .url(BASE + "/api/auth/login")
                    .post(RequestBody.create(MediaType.parse("application/json"), payload.toString()))
                    .addHeader("accept", "*/*")
                    .addHeader("content-type", "application/json")
                    .addHeader("Origin", BASE)
                    .addHeader("Authorization", "Bearer " + accessToken)
                    .addHeader("User-Agent", "Mozilla/5.0 (iPhone; CPU iPhone OS 18_7 like Mac OS X)")
                    .build();
            try (Response resp = http.newCall(loginReq).execute()) {
                String body = resp.body() != null ? resp.body().string() : "{}";
                JSONObject json = new JSONObject(body);
                if (json.optBoolean("success", false)) {
                    JSONObject data = json.optJSONObject("data");
                    String kToken = data != null ? data.optString("accessToken", null) : null;
                    if (ok(kToken)) {
                        session.saveKongToken(kToken);
                        boundPhone = session.getPhone();
                        return kToken;
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "kongLogin: " + e.getMessage());
        }
        return null;
    }

    private String extractTokenFromUrl(String src) {
        if (!ok(src)) return null;
        try {
            int idx = src.indexOf("token=");
            if (idx == -1) return null;
            String sub = src.substring(idx + 6);
            int amp = sub.indexOf('&');
            if (amp != -1) sub = sub.substring(0, amp);
            return URLDecoder.decode(sub, "UTF-8");
        } catch (Exception ignored) {
            return null;
        }
    }

    void fetchUserInfo(String token) {
        HttpResult res = getReq(BASE + "/api/user/info", token);
        if (res == null) return;
        try {
            JSONObject data = new JSONObject(res.body).optJSONObject("data");
            if (data == null) return;

            String avatar = data.optString("avatar", null);
            String playerName = data.optString("playerName", null);
            String msisdn = data.optString("msisdn", null);

            JSONObject gd = data.optJSONObject("gameData");
            int bananas = gd != null ? gd.optInt("totalBanana", 0) : 0;
            int tickets = gd != null ? gd.optInt("totalTicket", 0) : 0;
            int boxes = gd != null ? gd.optInt("totalBox", 0) : 0;
            int x2 = gd != null ? gd.optInt("total2xBanana", 0) : 0;

            totalBanana = bananas;
            totalTickets = tickets;
            totalBoxes = boxes;
            total2xBanana = x2;

            final String finalName = ok(playerName) ? playerName : session.getKongPlayerName();
            final String finalPhone = ok(msisdn) ? msisdn : session.getKongPlayerPhone();
            final String finalAvatar = ok(avatar) ? avatar : session.getKongPlayerAvatar();

            session.saveKongProfile(finalName, finalPhone, finalAvatar);

            ui.post(() -> {
                if (callback != null) {
                    callback.onStatsChanged(bananas, tickets, boxes, x2);
                    callback.onProfileUpdated(finalName, finalPhone, finalAvatar);
                }
            });
        } catch (Exception e) {
            Log.w(TAG, "fetchUserInfo: " + e.getMessage());
        }
    }

    private void notifyStatsChanged() {
        final int b = totalBanana, t = totalTickets, bx = totalBoxes, x2 = total2xBanana;
        ui.post(() -> {
            if (callback != null) callback.onStatsChanged(b, t, bx, x2);
        });
    }

    private void notifyStateChanged() {
        ui.post(() -> {
            if (callback != null) {
                callback.onStateChanged(running, currentGame, totalGames, gameStartMs, currentGameMs, sessionStartMs);
            }
        });
    }

    private void notifyMessage(final String msg) {
        ui.post(() -> {
            if (callback != null) callback.onMessage(msg);
        });
    }

    static class HttpResult {
        final int code;
        final String body;
        HttpResult(int code, String body) {
            this.code = code;
            this.body = body != null ? body : "";
        }
    }

    HttpResult getReq(String url, String token) {
        try {
            Request.Builder b = new Request.Builder()
                    .url(url)
                    .get()
                    .addHeader("accept", "*/*")
                    .addHeader("content-type", "application/json")
                    .addHeader("user-agent", "Mozilla/5.0");
            if (ok(token)) b.addHeader("Authorization", "Bearer " + token);
            try (Response resp = http.newCall(b.build()).execute()) {
                return new HttpResult(resp.code(), resp.body() != null ? resp.body().string() : "");
            }
        } catch (Exception e) {
            Log.w(TAG, "GET " + url + ": " + e.getMessage());
            return null;
        }
    }

    HttpResult putReq(String url, String jsonBody, String token) {
        try {
            Request.Builder b = new Request.Builder()
                    .url(url)
                    .put(RequestBody.create(MediaType.parse("application/json"), jsonBody))
                    .addHeader("accept", "*/*")
                    .addHeader("content-type", "application/json")
                    .addHeader("user-agent", "Mozilla/5.0");
            if (ok(token)) b.addHeader("Authorization", "Bearer " + token);
            try (Response resp = http.newCall(b.build()).execute()) {
                return new HttpResult(resp.code(), resp.body() != null ? resp.body().string() : "");
            }
        } catch (Exception e) {
            Log.w(TAG, "PUT " + url + ": " + e.getMessage());
            return null;
        }
    }

    private boolean ok(String s) {
        return s != null && !s.isEmpty();
    }

    private void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
    }
}
