package com.zhost.myid;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.snackbar.Snackbar;
import java.io.IOException;
import java.io.InputStream;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

public class KittyFallActivity extends AppCompatActivity implements KittyFallService.BotCallback {
    private SessionManager sessionManager;
    private KittyFallService service;
    private boolean serviceBound = false;

    private SwipeRefreshLayout swipeRefresh;
    private View contentRank, rankUserFooter;
    private TextView tabPlay, tabRank;
    private ProgressBar pbRankLoading;
    private LinearLayout rankList;
    private TextView tvMyRank, tvMyName, tvMyScore;

    private ImageView ivAvatar;
    private TextView tvUserName, tvUserPhone, tvPoints, tvTurns;
    private TextView tvBotLevel, tvBotScore, tvEarnedPoint, tvEarnedData, tvBotStatus;
    private TextView btnModeEasy, btnModeMedium, btnModeHard;
    private MaterialButton btnBotToggle, btnBuyTurn, btnSubscribe, btnHistory, btnRefreshInfo;

    private KittyFallService.UserInfo latestUserInfo;
    private String selectedMode = "Hard";
    private String loadedAvatarUrl = "";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final OkHttpClient imgHttp = new OkHttpClient();

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            service = ((KittyFallService.ServiceBinder) binder).getService();
            serviceBound = true;
            service.setCallback(KittyFallActivity.this);
            syncServiceState();
            loadUserInfo();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            serviceBound = false;
            service = null;
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sessionManager = new SessionManager(this);
        if (!sessionManager.isLoggedIn()) {
            goToLogin();
            return;
        }

        setContentView(R.layout.activity_kitty_fall);

        // Tabs & Leaderboard Views
        tabPlay = findViewById(R.id.tabPlay);
        tabRank = findViewById(R.id.tabRank);
        swipeRefresh = findViewById(R.id.swipeRefresh);
        contentRank = findViewById(R.id.contentRank);
        pbRankLoading = findViewById(R.id.pbRankLoading);
        rankList = findViewById(R.id.rankList);
        rankUserFooter = findViewById(R.id.rankUserFooter);
        tvMyRank = findViewById(R.id.tvMyRank);
        tvMyName = findViewById(R.id.tvMyName);
        tvMyScore = findViewById(R.id.tvMyScore);

        // Profile & Stats Views
        ivAvatar = findViewById(R.id.ivAvatar);
        tvUserName = findViewById(R.id.tvUserName);
        tvUserPhone = findViewById(R.id.tvUserPhone);
        tvPoints = findViewById(R.id.tvPoints);
        tvTurns = findViewById(R.id.tvTurns);

        // Bot Views
        tvBotLevel = findViewById(R.id.tvBotLevel);
        tvBotScore = findViewById(R.id.tvBotScore);
        tvEarnedPoint = findViewById(R.id.tvEarnedPoint);
        tvEarnedData = findViewById(R.id.tvEarnedData);
        tvBotStatus = findViewById(R.id.tvBotStatus);

        btnModeEasy = findViewById(R.id.btnModeEasy);
        btnModeMedium = findViewById(R.id.btnModeMedium);
        btnModeHard = findViewById(R.id.btnModeHard);

        btnBotToggle = findViewById(R.id.btnBotToggle);
        btnBuyTurn = findViewById(R.id.btnBuyTurn);
        btnSubscribe = findViewById(R.id.btnSubscribe);
        btnHistory = findViewById(R.id.btnHistory);
        btnRefreshInfo = findViewById(R.id.btnRefreshInfo);

        String savedName = sessionManager.getFullName();
        String savedPhone = sessionManager.getPhone();
        String savedAvatar = sessionManager.getAvatarUrl();
        tvUserName.setText(savedName != null && !savedName.isEmpty() ? savedName : "Mytel User");
        tvUserPhone.setText(savedPhone != null ? savedPhone : "");
        if (savedAvatar != null && !savedAvatar.isEmpty()) {
            loadAvatarBitmap(savedAvatar);
        }

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnLogout).setOnClickListener(v -> confirmLogout());

        // Tabs
        tabPlay.setOnClickListener(v -> showPlayTab());
        tabRank.setOnClickListener(v -> showRankTab());

        // Swipe Refresh
        swipeRefresh.setColorSchemeColors(0xFF1976D2);
        swipeRefresh.setOnRefreshListener(this::loadUserInfo);

        // Mode Pills
        btnModeEasy.setOnClickListener(v -> selectMode("Easy"));
        btnModeMedium.setOnClickListener(v -> selectMode("Medium"));
        btnModeHard.setOnClickListener(v -> selectMode("Hard"));
        selectMode("Hard");

        // Action Buttons
        btnBuyTurn.setOnClickListener(v -> openBuyTurnDialog());
        btnSubscribe.setOnClickListener(v -> openSubscribeDialog());
        btnHistory.setOnClickListener(v ->
                startActivity(new Intent(this, KittyFallHistoryActivity.class))
        );
        btnRefreshInfo.setOnClickListener(v -> loadUserInfo());

        btnBotToggle.setOnClickListener(v -> {
            if (service == null) return;
            if (service.isRunning()) {
                service.stopBot();
            } else {
                service.startBot(selectedMode);
            }
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        Intent intent = new Intent(this, KittyFallService.class);
        startService(intent);
        bindService(intent, connection, Context.BIND_AUTO_CREATE);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (service != null) {
            service.clearCallback();
        }
        if (serviceBound) {
            unbindService(connection);
            serviceBound = false;
        }
        if (service == null || !service.isRunning()) {
            stopService(new Intent(this, KittyFallService.class));
        }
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
        loadLeaderboardTab();
    }

    private void selectMode(String mode) {
        if (service != null && service.isRunning()) return;
        selectedMode = mode;
        applyModeStyle(btnModeEasy, "Easy".equals(mode));
        applyModeStyle(btnModeMedium, "Medium".equals(mode));
        applyModeStyle(btnModeHard, "Hard".equals(mode));
    }

    private void applyModeStyle(TextView tv, boolean active) {
        if (active) {
            tv.setBackgroundResource(R.drawable.bg_badge_blue_solid);
            tv.setTextColor(0xFFFFFFFF);
        } else {
            tv.setBackgroundResource(R.drawable.bg_console_box);
            tv.setTextColor(0xFF334155);
        }
    }

    private void setModesEnabled(boolean enabled) {
        float alpha = enabled ? 1.0f : 0.45f;
        TextView[] modes = {btnModeEasy, btnModeMedium, btnModeHard};
        for (TextView tv : modes) {
            tv.setEnabled(enabled);
            tv.setAlpha(alpha);
        }
    }

    private void loadAvatarBitmap(String url) {
        if (url == null || url.isEmpty() || url.equals(loadedAvatarUrl)) return;
        loadedAvatarUrl = url;
        Request req = new Request.Builder().url(url).get().build();
        imgHttp.newCall(req).enqueue(new Callback() {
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

    private void syncServiceState() {
        if (service == null) return;
        updateBotUi(service.isRunning(), service.getCurrentLevel(), service.getScore(),
                service.getLoyaltyPoint(), service.getMobileData());
        if (service.getPoints() > 0) tvPoints.setText(String.valueOf(service.getPoints()));
        if (service.getPlayTurns() > 0) tvTurns.setText(String.valueOf(service.getPlayTurns()));
    }

    private void loadUserInfo() {
        if (service == null) {
            swipeRefresh.setRefreshing(false);
            return;
        }
        swipeRefresh.setRefreshing(true);
        service.fetchUserInfo(new KittyFallService.UserInfoCallback() {
            @Override
            public void onUserInfo(KittyFallService.UserInfo info) {
                swipeRefresh.setRefreshing(false);
                latestUserInfo = info;
                if (info.fullName != null && !info.fullName.isEmpty()) {
                    tvUserName.setText(info.fullName);
                }
                if (info.phone != null && !info.phone.isEmpty()) {
                    tvUserPhone.setText(info.phone);
                }
                if (info.points != null) tvPoints.setText(info.points);
                if (info.playTurns != null) tvTurns.setText(info.playTurns);
            }

            @Override
            public void onUserInfoError(String error) {
                swipeRefresh.setRefreshing(false);
                snack(error != null ? error : "အချက်အလက် ရယူမရပါ");
            }
        });
    }

    private void loadLeaderboardTab() {
        if (service == null) return;
        rankList.removeAllViews();
        rankUserFooter.setVisibility(View.GONE);
        pbRankLoading.setVisibility(View.VISIBLE);

        service.fetchLeaderboard(new KittyFallService.LeaderboardCallback() {
            @Override
            public void onLeaderboard(KittyFallService.LeaderboardResult result) {
                if (isFinishing() || isDestroyed()) return;
                pbRankLoading.setVisibility(View.GONE);

                if (result.me != null) {
                    tvMyRank.setText("#" + result.me.order);
                    tvMyName.setText(result.me.phone + " (ကိုယ်တိုင်)");
                    tvMyScore.setText(result.me.score + " pts");
                    rankUserFooter.setVisibility(View.VISIBLE);
                }

                int limit = Math.min(50, result.entries.size());
                for (int i = 0; i < limit; i++) {
                    KittyFallService.RankEntry e = result.entries.get(i);

                    MaterialCardView card = new MaterialCardView(KittyFallActivity.this);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    lp.bottomMargin = dp(8);
                    card.setLayoutParams(lp);
                    card.setRadius(dp(14));
                    card.setCardElevation(2f);
                    card.setCardBackgroundColor(e.order <= 3 ? 0xFFF8FAFC : 0xFFFFFFFF);
                    card.setStrokeColor(e.order <= 3 ? 0xFF93C5FD : 0xFFE2E8F0);
                    card.setStrokeWidth(dp(1));

                    LinearLayout row = new LinearLayout(KittyFallActivity.this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(dp(12), dp(10), dp(12), dp(10));

                    TextView tvOrder = new TextView(KittyFallActivity.this);
                    tvOrder.setLayoutParams(new LinearLayout.LayoutParams(dp(42), LinearLayout.LayoutParams.WRAP_CONTENT));
                    tvOrder.setGravity(Gravity.CENTER);
                    if (e.order == 1) tvOrder.setText("🥇");
                    else if (e.order == 2) tvOrder.setText("🥈");
                    else if (e.order == 3) tvOrder.setText("🥉");
                    else tvOrder.setText("#" + e.order);
                    tvOrder.setTextColor(e.order <= 3 ? 0xFF1976D2 : 0xFF64748B);
                    tvOrder.setTextSize(e.order <= 3 ? 16f : 13f);
                    tvOrder.setTypeface(null, Typeface.BOLD);

                    TextView tvPhone = new TextView(KittyFallActivity.this);
                    LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                    pLp.setMarginStart(dp(6));
                    tvPhone.setLayoutParams(pLp);
                    tvPhone.setText(e.phone);
                    tvPhone.setTextColor(0xFF0F172A);
                    tvPhone.setTextSize(14f);
                    tvPhone.setTypeface(null, e.order <= 3 ? Typeface.BOLD : Typeface.NORMAL);

                    TextView tvScore = new TextView(KittyFallActivity.this);
                    tvScore.setText(e.score + " pts");
                    tvScore.setTextColor(e.order <= 3 ? 0xFFD97706 : 0xFF1976D2);
                    tvScore.setTextSize(13f);
                    tvScore.setTypeface(null, Typeface.BOLD);

                    row.addView(tvOrder);
                    row.addView(tvPhone);
                    row.addView(tvScore);
                    card.addView(row);
                    rankList.addView(card);
                }
            }

            @Override
            public void onLeaderboardError(String error) {
                if (isFinishing() || isDestroyed()) return;
                pbRankLoading.setVisibility(View.GONE);
                snack(error != null ? error : "Leaderboard ဖွင့်၍ မရပါ");
            }
        });
    }

    private void openBuyTurnDialog() {
        if (latestUserInfo == null || latestUserInfo.buyTurnPackages == null || latestUserInfo.buyTurnPackages.isEmpty()) {
            snack("Turn Package စာရင်း မတွေ့သေးပါ။ Refresh လုပ်ပါ။");
            return;
        }
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View view = getLayoutInflater().inflate(R.layout.dialog_buy_turn, null);
        LinearLayout container = view.findViewById(R.id.llTurnPackages);

        for (KittyFallService.BuyTurnPackage pkg : latestUserInfo.buyTurnPackages) {
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setBackgroundResource(R.drawable.bg_stat_box_blue);
            int pad = dp(14);
            item.setPadding(pad, pad, pad, pad);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(10);
            item.setLayoutParams(lp);

            LinearLayout left = new LinearLayout(this);
            left.setOrientation(LinearLayout.VERTICAL);
            left.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvTitle = new TextView(this);
            tvTitle.setText(pkg.title);
            tvTitle.setTextColor(0xFF0F172A);
            tvTitle.setTextSize(15f);
            tvTitle.setTypeface(null, Typeface.BOLD);

            TextView tvSub = new TextView(this);
            tvSub.setText(pkg.turnCount + " Play Turns ရရှိမည်");
            tvSub.setTextColor(0xFF64748B);
            tvSub.setTextSize(12f);

            left.addView(tvTitle);
            left.addView(tvSub);

            TextView tvPrice = new TextView(this);
            tvPrice.setText(pkg.priceLabel);
            tvPrice.setTextColor(0xFFFFFFFF);
            tvPrice.setTextSize(12f);
            tvPrice.setTypeface(null, Typeface.BOLD);
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setColor(0xFF1976D2);
            badgeBg.setCornerRadius(dp(12));
            tvPrice.setBackground(badgeBg);
            tvPrice.setPadding(dp(14), dp(7), dp(14), dp(7));

            item.addView(left);
            item.addView(tvPrice);

            item.setOnClickListener(v -> {
                dialog.dismiss();
                service.buyTurn(pkg.productCode, new KittyFallService.BuyTurnCallback() {
                    @Override
                    public void onBuySuccess(String message, int totalTurn, int totalPoint) {
                        snack(message != null && !message.isEmpty() ? message : "Turn ဝယ်ယူပြီးပါပြီ");
                        loadUserInfo();
                    }

                    @Override
                    public void onBuyError(String error) {
                        snack(error);
                    }
                });
            });

            container.addView(item);
        }

        view.findViewById(R.id.btnCloseDialog).setOnClickListener(v -> dialog.dismiss());
        dialog.setContentView(view);
        makeTransparentSheet(dialog);
        dialog.show();
    }

    private void openSubscribeDialog() {
        if (latestUserInfo == null || latestUserInfo.dailySubscriptionPackage == null) {
            snack("Daily Package မတွေ့ပါ (သို့မဟုတ်) စာရင်းသွင်းပြီးသား ဖြစ်နိုင်ပါသည်။");
            return;
        }
        KittyFallService.DailySubscriptionPackage sub = latestUserInfo.dailySubscriptionPackage;
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View view = getLayoutInflater().inflate(R.layout.dialog_daily_package, null);

        ((TextView) view.findViewById(R.id.tvSubTitle)).setText(sub.title);
        TextView tvPrice = view.findViewById(R.id.tvSubPrice);
        tvPrice.setText(sub.priceLabel);
        GradientDrawable subBg = new GradientDrawable();
        subBg.setColor(0xFFDCFCE7);
        subBg.setCornerRadius(dp(10));
        tvPrice.setBackground(subBg);

        ((TextView) view.findViewById(R.id.tvSubBenefit)).setText(sub.benefitText);
        TextView tvNote = view.findViewById(R.id.tvSubNote);
        if (sub.renewalNote != null && !sub.renewalNote.isEmpty()) {
            tvNote.setText(sub.renewalNote);
        } else {
            tvNote.setVisibility(View.GONE);
        }

        view.findViewById(R.id.btnSubCancel).setOnClickListener(v -> dialog.dismiss());
        view.findViewById(R.id.btnSubConfirm).setOnClickListener(v -> {
            dialog.dismiss();
            service.registerDailySubscription(sub.productCode, new KittyFallService.SubscriptionCallback() {
                @Override
                public void onSubscriptionSuccess(String message, int totalTurn, int totalPoint) {
                    snack(message != null && !message.isEmpty() ? message : "စာရင်းသွင်းပြီးပါပြီ");
                    loadUserInfo();
                }

                @Override
                public void onSubscriptionError(String error) {
                    snack(error);
                }
            });
        });

        dialog.setContentView(view);
        makeTransparentSheet(dialog);
        dialog.show();
    }

    private void confirmLogout() {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View view = getLayoutInflater().inflate(R.layout.dialog_daily_package, null);

        ((TextView) view.findViewById(R.id.tvSubTitle)).setText("အကောင့်မှ ထွက်မည်လား?");
        TextView badge = view.findViewById(R.id.tvSubPrice);
        badge.setText("LOGOUT");
        GradientDrawable logoutBg = new GradientDrawable();
        logoutBg.setColor(0xFFFEE2E2);
        logoutBg.setCornerRadius(dp(10));
        badge.setBackground(logoutBg);
        badge.setTextColor(0xFFDC2626);

        ((TextView) view.findViewById(R.id.tvSubBenefit)).setText("လက်ရှိ Login session ကို ပိတ်သိမ်းပါမည်");
        ((TextView) view.findViewById(R.id.tvSubNote)).setText("ပြန်ဝင်ရောက်လိုပါက ဖုန်းနံပါတ်နှင့် OTP ဖြင့် ပြန်ဝင်နိုင်ပါသည်။");

        MaterialButton btnCancel = view.findViewById(R.id.btnSubCancel);
        btnCancel.setText("မထွက်ပါ");
        btnCancel.setOnClickListener(v -> dialog.dismiss());

        MaterialButton btnConfirm = view.findViewById(R.id.btnSubConfirm);
        btnConfirm.setText("ထွက်မည်");
        btnConfirm.setBackgroundTintList(ColorStateList.valueOf(0xFFDC2626));
        btnConfirm.setOnClickListener(v -> {
            dialog.dismiss();
            if (service != null && service.isRunning()) service.stopBot();
            sessionManager.clear();
            goToLogin();
        });

        dialog.setContentView(view);
        makeTransparentSheet(dialog);
        dialog.show();
    }

    private void makeTransparentSheet(BottomSheetDialog dialog) {
        dialog.setOnShowListener(d -> {
            View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) {
                sheet.setBackgroundColor(Color.TRANSPARENT);
            }
        });
    }

    private int dp(int val) {
        return Math.round(val * getResources().getDisplayMetrics().density);
    }

    private void goToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void updateBotUi(boolean running, int level, int score, String loyalty, String data) {
        if (running) {
            btnBotToggle.setText("■  Bot ရပ်တန့်မည် (Stop)");
            btnBotToggle.setBackgroundTintList(ColorStateList.valueOf(0xFFDC2626));
            setModesEnabled(false);
        } else {
            btnBotToggle.setText("Bot စတင်မည် (Start)");
            btnBotToggle.setBackgroundTintList(ColorStateList.valueOf(0xFF1976D2));
            setModesEnabled(true);
        }
        tvBotLevel.setText("Level: " + level);
        tvBotScore.setText("Score: " + score);
        tvEarnedPoint.setText("ရရှိ Point: " + (loyalty != null ? loyalty : "0"));
        tvEarnedData.setText("ရရှိ Data: " + (data != null && !data.isEmpty() ? data : "-"));
    }

    @Override
    public void onStateChanged(boolean running, String mode, int currentLevel, int maxLevel,
                               long startedAt, long levelStartedAt, long lastSuccessAt) {
        updateBotUi(running, currentLevel, service != null ? service.getScore() : 0,
                service != null ? service.getLoyaltyPoint() : "0",
                service != null ? service.getMobileData() : "");
    }

    @Override
    public void onResourcesChanged(int points, int playTurns) {
        tvPoints.setText(String.valueOf(points));
        tvTurns.setText(String.valueOf(playTurns));
    }

    @Override
    public void onGameInfoChanged(int score, String loyaltyPoint, String mobileData) {
        tvBotScore.setText("Score: " + score);
        tvEarnedPoint.setText("ရရှိ Point: " + (loyaltyPoint != null ? loyaltyPoint : "0"));
        tvEarnedData.setText("ရရှိ Data: " + (mobileData != null && !mobileData.isEmpty() ? mobileData : "-"));
    }

    @Override
    public void onMessage(String message) {
        if (message != null && !message.isEmpty()) {
            tvBotStatus.setText(message);
        }
    }

    private void snack(String msg) {
        Snackbar.make(findViewById(android.R.id.content), msg, Snackbar.LENGTH_SHORT).show();
    }
}
