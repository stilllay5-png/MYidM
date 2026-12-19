package com.zhost.myid;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.EditText;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.snackbar.Snackbar;
import java.io.IOException;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.Response;
import org.json.JSONObject;

public class LoginActivity extends AppCompatActivity {
    private EditText etPhone;
    private MaterialButton btnSendOtp;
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

        setContentView(R.layout.activity_login);
        etPhone = findViewById(R.id.etPhone);
        btnSendOtp = findViewById(R.id.btnSendOtp);

        btnSendOtp.setOnClickListener(v -> handleSendOtp());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!isProcessing && btnSendOtp != null) {
            resetBtn();
        }
    }

    private void handleSendOtp() {
        if (isProcessing) return;

        String phone = etPhone.getText().toString().trim();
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
    }

    private void snack(String msg) {
        Snackbar.make(findViewById(android.R.id.content), msg, Snackbar.LENGTH_SHORT).show();
    }
}
