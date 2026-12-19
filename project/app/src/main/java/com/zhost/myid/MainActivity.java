package com.zhost.myid;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            String err = Log.getStackTraceString(throwable);
            getSharedPreferences("crash_log", MODE_PRIVATE).edit().putString("last_err", err).apply();
            android.os.Process.killProcess(android.os.Process.myPid());
            System.exit(1);
        });

        super.onCreate(savedInstanceState);
        ApiClient.init(this);

        String lastErr = getSharedPreferences("crash_log", MODE_PRIVATE).getString("last_err", "");
        if (!lastErr.isEmpty()) {
            getSharedPreferences("crash_log", MODE_PRIVATE).edit().remove("last_err").apply();
            new AlertDialog.Builder(this)
                    .setTitle("Crash Error Log")
                    .setMessage(lastErr)
                    .setPositiveButton("ဆက်သွားမည်", (d, w) -> proceed())
                    .setCancelable(false)
                    .show();
            return;
        }

        proceed();
    }

    private void proceed() {
        SessionManager session = new SessionManager(this);
        if (session.isLoggedIn()) {
            startActivity(new Intent(this, DashboardActivity.class));
        } else {
            startActivity(new Intent(this, LoginActivity.class));
        }
        finish();
    }
}
