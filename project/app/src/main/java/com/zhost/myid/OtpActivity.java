package com.zhost.myid;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.button.MaterialButton;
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
    private String phoneNumber;
    private boolean isRegister;
    private SessionManager sessionManager;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private boolean isVerifying = false;
    private boolean isResending = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_otp);

        sessionManager = new SessionManager(this);
        phoneNumber = getIntent().getStringExtra("phone");
        isRegister = getIntent().getBooleanExtra("isRegister", false);

        tvPhoneDisplay = findViewById(R.id.tvPhoneDisplay);
        btnVerify = findViewById(R.id.btnVerify);
        tvResend = findViewById(R.id.tvResend);

        tvPhoneDisplay.setText(phoneNumber != null ? phoneNumber : "");

        int[] ids = {R.id.otp1, R.id.otp2, R.id.otp3, R.id.otp4, R.id.otp5, R.id.otp6};
        for (int i = 0; i < 6; i++) {
            otpBoxes[i] = findViewById(ids[i]);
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

        String otp = getOtpCode();
        if (otp.length() != 6) {
            snack("OTP ဂဏန်း ၆ လုံး ပြည့်အောင် ထည့်ပါ");
            return;
        }

        isVerifying = true;
        btnVerify.setEnabled(false);
        btnVerify.setText("စစ်ဆေးနေသည်...");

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
    }

    private void snack(String msg) {
        Snackbar.make(findViewById(android.R.id.content), msg, Snackbar.LENGTH_SHORT).show();
    }
}
