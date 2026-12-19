package com.zhost.myid;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import java.io.IOException;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.Response;
import org.json.JSONObject;

public class LoginActivity extends AppCompatActivity {
    private TextInputEditText etPhone;
    private MaterialButton btnSendOtp;
    private ProgressBar progressBar;
    private SessionManager sessionManager;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private boolean isProcessing = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sessionManager = new SessionManager(this);

        if (sessionManager.isLoggedIn()) {
            goToDashboard();
            return;
        }

        // XML မလိုဘဲ Modern Material 3 UI ကို တိုက်ရိုက်တည်ဆောက်မည်
        setContentView(buildUi());

        btnSendOtp.setOnClickListener(v -> handleSendOtp());
        etPhone.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_SEND) {
                handleSendOtp();
                return true;
            }
            return false;
        });
    }

    private View buildUi() {
        // Root ScrollView (Gradient နောက်ခံဖြင့်)
        ScrollView scrollView = new ScrollView(this);
        scrollView.setFillViewport(true);
        GradientDrawable bgGradient = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.parseColor("#0F172A"), Color.parseColor("#1E293B")}
        );
        scrollView.setBackground(bgGradient);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(dp(24), dp(48), dp(24), dp(32));
        scrollView.addView(root);

        // App Brand Logo Circle
        FrameLayout logoBadge = new FrameLayout(this);
        LinearLayout.LayoutParams logoParams = new LinearLayout.LayoutParams(dp(76), dp(76));
        logoParams.bottomMargin = dp(20);
        logoBadge.setLayoutParams(logoParams);

        GradientDrawable badgeBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Color.parseColor("#FF6B00"), Color.parseColor("#FF8F00")}
        );
        badgeBg.setCornerRadius(dp(24));
        logoBadge.setBackground(badgeBg);
        logoBadge.setElevation(dp(8));

        TextView logoText = new TextView(this);
        logoText.setText("M");
        logoText.setTextColor(Color.WHITE);
        logoText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 36);
        logoText.setTypeface(null, Typeface.BOLD);
        logoText.setGravity(Gravity.CENTER);
        logoBadge.addView(logoText, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        root.addView(logoBadge);

        // Main Title
        TextView tvTitle = new TextView(this);
        tvTitle.setText("Zhost MyID");
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setGravity(Gravity.CENTER);
        root.addView(tvTitle);

        // Subtitle
        TextView tvSubtitle = new TextView(this);
        tvSubtitle.setText("Mytel ဖုန်းနံပါတ်ဖြင့် အကောင့်ဝင်ရောက်ပါ");
        tvSubtitle.setTextColor(Color.parseColor("#94A3B8"));
        tvSubtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tvSubtitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subParams.topMargin = dp(6);
        subParams.bottomMargin = dp(32);
        root.addView(tvSubtitle, subParams);

        // Main Card Container
        MaterialCardView card = new MaterialCardView(this);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        card.setLayoutParams(cardParams);
        card.setRadius(dp(20));
        card.setCardElevation(dp(10));
        card.setCardBackgroundColor(Color.parseColor("#FFFFFF"));
        card.setStrokeWidth(0);

        LinearLayout cardContent = new LinearLayout(this);
        cardContent.setOrientation(LinearLayout.VERTICAL);
        cardContent.setPadding(dp(24), dp(28), dp(24), dp(28));
        card.addView(cardContent);

        // Field Label
        TextView tvLabel = new TextView(this);
        tvLabel.setText("ဖုန်းနံပါတ်");
        tvLabel.setTextColor(Color.parseColor("#1E293B"));
        tvLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tvLabel.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        labelParams.bottomMargin = dp(10);
        cardContent.addView(tvLabel, labelParams);

        // Phone Input Layout (Outlined Style)
        TextInputLayout inputLayout = new TextInputLayout(this);
        inputLayout.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        inputLayout.setBoxCornerRadii(dp(14), dp(14), dp(14), dp(14));
        inputLayout.setBoxStrokeColor(Color.parseColor("#FF6B00"));
        inputLayout.setDefaultHintTextColor(ColorStateList.valueOf(Color.parseColor("#64748B")));
        inputLayout.setHint("09xxxxxxxxx");
        inputLayout.setHintEnabled(false);

        etPhone = new TextInputEditText(inputLayout.getContext());
        etPhone.setHint("09xxxxxxxxx");
        etPhone.setHintTextColor(Color.parseColor("#94A3B8"));
        etPhone.setTextColor(Color.parseColor("#0F172A"));
        etPhone.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        etPhone.setInputType(InputType.TYPE_CLASS_PHONE);
        etPhone.setImeOptions(EditorInfo.IME_ACTION_DONE);
        etPhone.setFilters(new InputFilter[]{new InputFilter.LengthFilter(11)});
        etPhone.setPadding(dp(16), dp(16), dp(16), dp(16));
        inputLayout.addView(etPhone, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        cardContent.addView(inputLayout);

        // Helper text
        TextView tvHelper = new TextView(this);
        tvHelper.setText("OTP ကုဒ်ကို SMS မှတစ်ဆင့် ပေးပို့ပါမည်");
        tvHelper.setTextColor(Color.parseColor("#64748B"));
        tvHelper.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams helperParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        helperParams.topMargin = dp(8);
        helperParams.bottomMargin = dp(24);
        cardContent.addView(tvHelper, helperParams);

        // Button & Progress Container
        FrameLayout btnContainer = new FrameLayout(this);
        btnContainer.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(54)));

        btnSendOtp = new MaterialButton(this);
        btnSendOtp.setText("OTP ကုဒ်ပို့မည်");
        btnSendOtp.setAllCaps(false);
        btnSendOtp.setTextColor(Color.WHITE);
        btnSendOtp.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        btnSendOtp.setTypeface(null, Typeface.BOLD);
        btnSendOtp.setCornerRadius(dp(14));
        btnSendOtp.setBackgroundTintList(new ColorStateList(
                new int[][]{
                        new int[]{-android.R.attr.state_enabled},
                        new int[]{}
                },
                new int[]{
                        Color.parseColor("#CBD5E1"),
                        Color.parseColor("#FF6B00")
                }
        ));
        btnContainer.addView(btnSendOtp, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        progressBar = new ProgressBar(this);
        progressBar.setIndeterminateTintList(ColorStateList.valueOf(Color.WHITE));
        progressBar.setVisibility(View.GONE);
        FrameLayout.LayoutParams pbParams = new FrameLayout.LayoutParams(dp(24), dp(24));
        pbParams.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        pbParams.rightMargin = dp(20);
        btnContainer.addView(progressBar, pbParams);

        cardContent.addView(btnContainer);
        root.addView(card);

        // Footer Text
        TextView tvFooter = new TextView(this);
        tvFooter.setText("Secure OTP Authentication");
        tvFooter.setTextColor(Color.parseColor("#64748B"));
        tvFooter.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvFooter.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams footerParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        footerParams.topMargin = dp(28);
        root.addView(tvFooter, footerParams);

        return scrollView;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!isProcessing && btnSendOtp != null) {
            resetBtn();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        uiHandler.removeCallbacksAndMessages(null);
    }

    private void handleSendOtp() {
        if (isProcessing) return;

        hideKeyboard();
        String phone = etPhone.getText() != null ? etPhone.getText().toString().trim() : "";
        if (phone.isEmpty()) {
            snack("ဖုန်းနံပါတ် ထည့်သွင်းပါ");
            return;
        }
        if (!phone.startsWith("09") || phone.length() < 10) {
            snack("Mytel ဖုန်းနံပါတ် အမှန်ထည့်ပါ (09xxxxxxxxx)");
            return;
        }

        isProcessing = true;
        btnSendOtp.setEnabled(false);
        btnSendOtp.setText("စစ်ဆေးနေသည်...");
        if (progressBar != null) progressBar.setVisibility(View.VISIBLE);

        ApiClient.checkAccount(phone, new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    resetBtn();
                    snack("Network error: " + e.getMessage());
                });
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                String body = response.body() != null ? response.body().string() : "{}";
                response.close();
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    try {
                        JSONObject json = new JSONObject(body);
                        if (json.optInt("errorCode", -1) != 200) {
                            resetBtn();
                            snack(json.optString("message", "Account check failed"));
                        } else {
                            JSONObject result = json.optJSONObject("result");
                            if (result == null || !result.optBoolean("verify", false)) {
                                doRegisterRequest(phone);
                            } else {
                                // checkAccount မှာတင် OTP ပို့ပြီးသားမို့ doGetOtp ထပ်မခေါ်တော့ပါ
                                isProcessing = false;
                                resetBtn();
                                goToOtp(phone, false, null);
                            }
                        }
                    } catch (Exception e) {
                        resetBtn();
                        snack("Error: " + e.getMessage());
                    }
                });
            }
        });
    }

    private void doRegisterRequest(String phone) {
        btnSendOtp.setText("Register လုပ်နေသည်...");
        if (progressBar != null) progressBar.setVisibility(View.VISIBLE);

        ApiClient.registerRequest(phone, new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    resetBtn();
                    snack("Register failed: " + e.getMessage());
                });
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                String body = response.body() != null ? response.body().string() : "{}";
                response.close();
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    try {
                        JSONObject json = new JSONObject(body);
                        if (json.optInt("errorCode", -1) == 200) {
                            JSONObject result = json.optJSONObject("result");
                            String reqId = result != null ? result.optString("reqId", "") : "";
                            isProcessing = false;
                            resetBtn();
                            goToOtp(phone, true, reqId);
                        } else {
                            resetBtn();
                            snack(json.optString("message", "Register failed"));
                        }
                    } catch (Exception e) {
                        resetBtn();
                        snack("Error: " + e.getMessage());
                    }
                });
            }
        });
    }

    private void goToOtp(String phone, boolean isRegister, String reqId) {
        Intent intent = new Intent(this, OtpActivity.class);
        intent.putExtra("phone", phone);
        intent.putExtra("isRegister", isRegister);
        if (reqId != null && !reqId.isEmpty()) {
            intent.putExtra("reqId", reqId);
        }
        startActivity(intent);
    }

    private void goToDashboard() {
        startActivity(new Intent(this, DashboardActivity.class));
        finish();
    }

    private void resetBtn() {
        isProcessing = false;
        btnSendOtp.setEnabled(true);
        btnSendOtp.setText("OTP ကုဒ်ပို့မည်");
        if (progressBar != null) progressBar.setVisibility(View.GONE);
    }

    private void hideKeyboard() {
        View view = getCurrentFocus();
        if (view != null) {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
            }
        }
    }

    private void snack(String msg) {
        Snackbar.make(findViewById(android.R.id.content), msg, Snackbar.LENGTH_SHORT)
                .setBackgroundTint(Color.parseColor("#1E293B"))
                .setTextColor(Color.WHITE)
                .show();
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
    }
}
