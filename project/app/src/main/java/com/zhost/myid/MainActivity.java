package com.zhost.myid;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {

    private Handler handler;
    private Runnable navigateRunnable;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // 1. Crash Log Exception Handler (မူရင်း logic)
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                getSharedPreferences("crash_log", MODE_PRIVATE)
                        .edit()
                        .putString("last_error", throwable.toString())
                        .apply();
            } catch (Exception ignored) {}
            System.exit(1);
        });

        // 2. Initialize ApiClient (မူရင်း logic)
        try {
            ApiClient.init(getApplicationContext());
        } catch (Exception ignored) {}

        // 3. Glasshouse Splash Screen UI ကို တည်ဆောက်ခြင်း
        setContentView(buildSplashUi());

        // 4. 1.8 စက္ကန့်အကြာမှာ Login သို့မဟုတ် Dashboard သို့ သွားခြင်း
        handler = new Handler(Looper.getMainLooper());
        navigateRunnable = this::navigateToNextScreen;
        handler.postDelayed(navigateRunnable, 1800);
    }

    private View buildSplashUi() {
        // နောက်ခံ Dark Glass Gradient
        FrameLayout root = new FrameLayout(this);
        GradientDrawable bgGradient = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{
                        Color.parseColor("#0F172A"),
                        Color.parseColor("#1E293B"),
                        Color.parseColor("#0B1120")
                }
        );
        root.setBackground(bgGradient);

        // Glasshouse အကြည်ရောင် Card အလယ်ကောင်
        LinearLayout glassCard = new LinearLayout(this);
        glassCard.setOrientation(LinearLayout.VERTICAL);
        glassCard.setGravity(Gravity.CENTER);
        glassCard.setPadding(dp(44), dp(40), dp(44), dp(40));

        // မှန်သားအကြည်ရောင် နောက်ခံ + အဖြူရောင် အကြည် ဘောင် (Glassmorphism)
        GradientDrawable glassBg = new GradientDrawable();
        glassBg.setShape(GradientDrawable.RECTANGLE);
        glassBg.setCornerRadius(dp(28));
        glassBg.setColor(Color.parseColor("#26FFFFFF")); // 15% Transparent White Glass
        glassBg.setStroke(dp(1), Color.parseColor("#4DFFFFFF")); // 30% Glass Border
        glassCard.setBackground(glassBg);
        glassCard.setElevation(dp(8));

        // အလယ် Logo Badge (M)
        FrameLayout logoBadge = new FrameLayout(this);
        LinearLayout.LayoutParams badgeParams = new LinearLayout.LayoutParams(dp(88), dp(88));
        badgeParams.bottomMargin = dp(20);
        logoBadge.setLayoutParams(badgeParams);

        GradientDrawable badgeBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{
                        Color.parseColor("#FF8533"),
                        Color.parseColor("#FF6B00")
                }
        );
        badgeBg.setCornerRadius(dp(24));
        logoBadge.setBackground(badgeBg);
        logoBadge.setElevation(dp(6));

        TextView logoLetter = new TextView(this);
        logoLetter.setText("M");
        logoLetter.setTextSize(42);
        logoLetter.setTextColor(Color.WHITE);
        logoLetter.setTypeface(null, Typeface.BOLD);
        logoLetter.setGravity(Gravity.CENTER);
        logoBadge.addView(logoLetter, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));

        // Logo Name: MG Khant Bot
        TextView tvTitle = new TextView(this);
        tvTitle.setText("MG Khant Bot");
        tvTitle.setTextSize(26);
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setGravity(Gravity.CENTER);

        // အောက်ခြေ Subtitle
        TextView tvSub = new TextView(this);
        tvSub.setText("Smart Assistant");
        tvSub.setTextSize(13);
        tvSub.setTextColor(Color.parseColor("#CBD5E1"));
        tvSub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        subParams.topMargin = dp(6);
        tvSub.setLayoutParams(subParams);

        glassCard.addView(logoBadge);
        glassCard.addView(tvTitle);
        glassCard.addView(tvSub);

        FrameLayout.LayoutParams cardParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
        );
        cardParams.gravity = Gravity.CENTER;
        root.addView(glassCard, cardParams);

        // Animation စတင်မည့် ပုံစံ
        glassCard.setAlpha(0f);
        glassCard.setScaleX(0.75f);
        glassCard.setScaleY(0.75f);

        ObjectAnimator fadeIn = ObjectAnimator.ofFloat(glassCard, "alpha", 0f, 1f);
        fadeIn.setDuration(700);
        fadeIn.setInterpolator(new DecelerateInterpolator());

        ObjectAnimator scaleX = ObjectAnimator.ofFloat(glassCard, "scaleX", 0.75f, 1f);
        scaleX.setDuration(900);
        scaleX.setInterpolator(new OvershootInterpolator(1.2f));

        ObjectAnimator scaleY = ObjectAnimator.ofFloat(glassCard, "scaleY", 0.75f, 1f);
        scaleY.setDuration(900);
        scaleY.setInterpolator(new OvershootInterpolator(1.2f));

        AnimatorSet animatorSet = new AnimatorSet();
        animatorSet.playTogether(fadeIn, scaleX, scaleY);
        animatorSet.start();

        return root;
    }

    private void navigateToNextScreen() {
        Intent intent;
        try {
            SessionManager session = new SessionManager(this);
            if (session.isLoggedIn()) {
                intent = new Intent(MainActivity.this, DashboardActivity.class);
            } else {
                intent = new Intent(MainActivity.this, LoginActivity.class);
            }
        } catch (Exception e) {
            intent = new Intent(MainActivity.this, LoginActivity.class);
        }
        startActivity(intent);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (handler != null && navigateRunnable != null) {
            handler.removeCallbacks(navigateRunnable);
        }
    }
}
