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
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.snackbar.Snackbar;
import java.io.IOException;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.Response;
import org.json.JSONObject;

public class OtpActivity extends AppCompatActivity {
    private final EditText[] otpBoxes = new EditText[6];
    private MaterialButton btnVerify;
    private TextView tvResend, tvPhoneDisplay;
    private ProgressBar progressBar;
    private String phoneNumber;
    private boolean isRegister;
    private SessionManager sessionManager;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private boolean isVerifying = false;
    private boolean isResending = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        sessionManager = new SessionManager(this);
        phoneNumber = getIntent().getStringExtra("phone");
        isRegister = getIntent().getBooleanExtra("isRegister", false);

        // XML မလိုဘဲ LoginActivity နှင့် တစ်သားတည်းကျသော Modern Material 3 UI တည်ဆောက်မည်
        setContentView(buildUi());

        tvPhoneDisplay.setText(phoneNumber != null ? phoneNumber : "");

        for (int i = 0; i < 6; i++) {
            setupOtpBox(i);
        }

        otpBoxes[0].post(() -> {
            otpBoxes[0].requestFocus();
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(otpBoxes[0], InputMethodManager.SHOW_IMPLICIT);
            }
        });

        btnVerify.setOnClickListener(v -> handleVerify());
        tvResend.setOnClickListener(v -> handleResend());
    }

    private View buildUi() {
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
        root.setPadding(dp(24), dp(40), dp(24), dp(32));
        scrollView.addView(root);

        // OTP Brand Badge
        FrameLayout iconBadge = new FrameLayout(this);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(72), dp(72));
        iconParams.bottomMargin = dp(20);
        iconBadge.setLayoutParams(iconParams);

        GradientDrawable badgeBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Color.parseColor("#FF6B00"), Color.parseColor("#FF8F00")}
        );
        badgeBg.setCornerRadius(dp(22));
        iconBadge.setBackground(badgeBg);
        iconBadge.setElevation(dp(8));

        TextView iconText = new TextView(this);
        iconText.setText("OTP");
        iconText.setTextColor(Color.WHITE);
        iconText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        iconText.setTypeface(null, Typeface.BOLD);
        iconText.setGravity(Gravity.CENTER);
        iconBadge.addView(iconText, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        root.addView(iconBadge);

        // Title
        TextView tvTitle = new TextView(this);
        tvTitle.setText("OTP အတည်ပြုပါ");
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setGravity(Gravity.CENTER);
        root.addView(tvTitle);

        // Phone Subtitle Container
        LinearLayout subRow = new LinearLayout(this);
        subRow.setOrientation(LinearLayout.HORIZONTAL);
        subRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subRowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subRowParams.topMargin = dp(8);
        subRowParams.bottomMargin = dp(28);

        tvPhoneDisplay = new TextView(this);
        tvPhoneDisplay.setTextColor(Color.parseColor("#FF8F00"));
        tvPhoneDisplay.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tvPhoneDisplay.setTypeface(null, Typeface.BOLD);
        subRow.addView(tvPhoneDisplay);

        TextView tvSubHint = new TextView(this);
        tvSubHint.setText(" သို့ ပို့လိုက်သော ကုဒ် ၆ လုံးထည့်ပါ");
        tvSubHint.setTextColor(Color.parseColor("#94A3B8"));
        tvSubHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        subRow.addView(tvSubHint);

        root.addView(subRow, subRowParams);

        // Main White Card
        MaterialCardView card = new MaterialCardView(this);
        card.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        card.setRadius(dp(20));
        card.setCardElevation(dp(10));
        card.setCardBackgroundColor(Color.WHITE);
        card.setStrokeWidth(0);

        LinearLayout cardContent = new LinearLayout(this);
        cardContent.setOrientation(LinearLayout.VERTICAL);
        cardContent.setPadding(dp(20), dp(28), dp(20), dp(28));
        card.addView(cardContent);

        // 6-Box OTP Row
        LinearLayout otpRow = new LinearLayout(this);
        otpRow.setOrientation(LinearLayout.HORIZONTAL);
        otpRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowParams.bottomMargin = dp(20);
        cardContent.addView(otpRow, rowParams);

        for (int i = 0; i < 6; i++) {
            EditText box = new EditText(this);
            LinearLayout.LayoutParams boxParams = new LinearLayout.LayoutParams(0, dp(54), 1f);
            if (i < 5) boxParams.rightMargin = dp(6);
            box.setLayoutParams(boxParams);

            box.setGravity(Gravity.CENTER);
            box.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
            box.setTypeface(null, Typeface.BOLD);
            box.setTextColor(Color.parseColor("#0F172A"));
            box.setInputType(InputType.TYPE_CLASS_NUMBER);
            box.setFilters(new InputFilter[]{new InputFilter.LengthFilter(1)});
            box.setBackground(createOtpBoxBackground(false));
            box.setPadding(0, 0, 0, 0);
            box.setImeOptions(i == 5 ? EditorInfo.IME_ACTION_DONE : EditorInfo.IME_ACTION_NEXT);

            box.setOnFocusChangeListener((v, hasFocus) ->
                    v.setBackground(createOtpBoxBackground(hasFocus)));

            otpBoxes[i] = box;
            otpRow.addView(box);
        }

        // Resend Link
        tvResend = new TextView(this);
        tvResend.setText("OTP ကုဒ် ပြန်ပို့မည်");
        tvResend.setTextColor(Color.parseColor("#FF6B00"));
        tvResend.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tvResend.setTypeface(null, Typeface.BOLD);
        tvResend.setPadding(dp(8), dp(8), dp(8), dp(8));
        LinearLayout.LayoutParams resendParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        resendParams.gravity = Gravity.CENTER_HORIZONTAL;
        resendParams.bottomMargin = dp(20);
        cardContent.addView(tvResend, resendParams);

        // Verify Button & ProgressBar
        FrameLayout btnContainer = new FrameLayout(this);
        btnContainer.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(54)));

        btnVerify = new MaterialButton(this);
        btnVerify.setText("အတည်ပြုပြီး ဝင်မည်");
        btnVerify.setAllCaps(false);
        btnVerify.setTextColor(Color.WHITE);
        btnVerify.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        btnVerify.setTypeface(null, Typeface.BOLD);
        btnVerify.setCornerRadius(dp(14));
        btnVerify.setBackgroundTintList(new ColorStateList(
                new int[][]{
                        new int[]{-android.R.attr.state_enabled},
                        new int[]{}
                },
                new int[]{
                        Color.parseColor("#CBD5E1"),
                        Color.parseColor("#FF6B00")
                }
        ));
        btnContainer.addView(btnVerify, new FrameLayout.LayoutParams(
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

        // Back to Login Link
        TextView tvBack = new TextView(this);
        tvBack.setText("← ဖုန်းနံပါတ် ပြန်ပြင်မည်");
        tvBack.setTextColor(Color.parseColor("#94A3B8"));
        tvBack.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tvBack.setPadding(dp(12), dp(12), dp(12), dp(12));
        tvBack.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        backParams.topMargin = dp(20);
        root.addView(tvBack, backParams);

        return scrollView;
    }

    private GradientDrawable createOtpBoxBackground(boolean focused) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(focused ? Color.parseColor("#FFF7ED") : Color.parseColor("#F8FAFC"));
        gd.setCornerRadius(dp(12));
        gd.setStroke(dp(focused ? 2 : 1),
                focused ? Color.parseColor("#FF6B00") : Color.parseColor("#CBD5E1"));
        return gd;
    }

    private void setupOtpBox(final int index) {
        final EditText currentBox = otpBoxes[index];
        currentBox.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (s.length() == 1 && before == 0 && index < 5) {
                    otpBoxes[index + 1].requestFocus();
                }
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        currentBox.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_DEL && event.getAction() == KeyEvent.ACTION_DOWN) {
                if (currentBox.getText().toString().isEmpty() && index > 0) {
                    otpBoxes[index - 1].setText("");
                    otpBoxes[index - 1].requestFocus();
                    return true;
                }
            }
            return false;
        });

        if (index == 5) {
            currentBox.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    handleVerify();
                    return true;
                }
                return false;
            });
        }
    }

    private String getOtpCode() {
        StringBuilder sb = new StringBuilder();
        for (EditText box : otpBoxes) {
            sb.append(box.getText().toString().trim());
        }
        return sb.toString();
    }

    private void handleVerify() {
        if (isVerifying) return;

        hideKeyboard();
        String otp = getOtpCode();
        if (otp.length() != 6) {
            snack("OTP ဂဏန်း ၆ လုံး ပြည့်အောင် ထည့်ပါ");
            return;
        }

        isVerifying = true;
        btnVerify.setEnabled(false);
        btnVerify.setText("စစ်ဆေးနေသည်...");
        if (progressBar != null) progressBar.setVisibility(View.VISIBLE);

        ApiClient.validateOtp(phoneNumber, otp, sessionManager.getDeviceId(), new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    resetVerifyBtn();
                    snack("Network error: " + e.getMessage());
                });
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                final int code = response.code();
                final String body = response.body() != null ? response.body().string() : "";
                response.close();

                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    String trimmed = body.trim();
                    if (!trimmed.startsWith("{")) {
                        resetVerifyBtn();
                        snack("Server Error (HTTP " + code + ") - ခဏနေမှ ပြန်စမ်းပါ");
                        return;
                    }
                    try {
                        JSONObject json = new JSONObject(trimmed);
                        if (json.optInt("errorCode", -1) == 200) {
                            JSONObject result = json.getJSONObject("result");
                            String accessToken = result.getString("access_token");
                            String refreshToken = result.optString("refresh_token", "");
                            long expiresIn = result.optLong("expires_in", 2678400L);

                            sessionManager.saveTokens(accessToken, refreshToken, expiresIn);
                            sessionManager.saveUserInfo(phoneNumber, "", "");
                            fetchProfileAndGo(accessToken);
                        } else {
                            resetVerifyBtn();
                            snack(json.optString("message", "OTP မှားယွင်းနေပါသည်"));
                        }
                    } catch (Exception e) {
                        resetVerifyBtn();
                        snack("Error (HTTP " + code + "): " + e.getMessage());
                    }
                });
            }
        });
    }

    private void fetchProfileAndGo(String accessToken) {
        ApiClient.getCustomer(accessToken, new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                uiHandler.post(() -> goToDashboard());
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                String body = response.body() != null ? response.body().string() : "{}";
                response.close();
                uiHandler.post(() -> {
                    try {
                        if (body.trim().startsWith("{")) {
                            JSONObject result = new JSONObject(body).optJSONObject("result");
                            if (result != null) {
                                String fullName = result.optString("fullName", "");
                                sessionManager.saveUserInfo(phoneNumber, fullName, "");
                            }
                        }
                    } catch (Exception ignored) {}
                    goToDashboard();
                });
            }
        });
    }

    private void goToDashboard() {
        Intent intent = new Intent(this, DashboardActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void handleResend() {
        if (isResending) return;
        isResending = true;
        tvResend.setEnabled(false);
        tvResend.setAlpha(0.5f);
        for (EditText box : otpBoxes) {
            box.setText("");
        }
        otpBoxes[0].requestFocus();

        Callback cb = new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    isResending = false;
                    tvResend.setEnabled(true);
                    tvResend.setAlpha(1.0f);
                    snack("ပြန်ပို့မရပါ: " + e.getMessage());
                });
            }

            @Override
            public void onResponse(Call call, Response response) {
                response.close();
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    isResending = false;
                    tvResend.setEnabled(true);
                    tvResend.setAlpha(1.0f);
                    snack("OTP ကုဒ် ပြန်ပို့ပြီးပါပြီ");
                });
            }
        };

        if (isRegister) {
            ApiClient.registerRequest(phoneNumber, cb);
        } else {
            ApiClient.getOtp(phoneNumber, cb);
        }
    }

    private void resetVerifyBtn() {
        isVerifying = false;
        btnVerify.setEnabled(true);
        btnVerify.setText("အတည်ပြုပြီး ဝင်မည်");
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

    @Override
    protected void onDestroy() {
        super.onDestroy();
        uiHandler.removeCallbacksAndMessages(null);
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
    }
}
