package com.zhost.myid;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.IBinder;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import com.google.android.material.button.MaterialButton;
import java.util.List;

public class KittyFallHistoryActivity extends AppCompatActivity {
    private KittyFallService service;
    private boolean serviceBound;

    private LinearLayout llLoading;
    private LinearLayout llError;
    private LinearLayout llRows;
    private ScrollView svRows;
    private SwipeRefreshLayout swipeRefresh;
    private TextView tvError;

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            service = ((KittyFallService.ServiceBinder) binder).getService();
            serviceBound = true;
            loadHistory();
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
        setContentView(R.layout.activity_kitty_fall_history);

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        if (toolbar != null) {
            toolbar.setNavigationOnClickListener(v -> finish());
        }

        llLoading = findViewById(R.id.llKittyHistLoading);
        llError = findViewById(R.id.llKittyHistError);
        tvError = findViewById(R.id.tvKittyHistError);
        svRows = findViewById(R.id.svKittyHist);
        llRows = findViewById(R.id.llKittyHistRows);

        MaterialButton btnRetry = findViewById(R.id.btnKittyHistRetry);
        if (btnRetry != null) {
            btnRetry.setOnClickListener(v -> loadHistory());
        }

        swipeRefresh = findViewById(R.id.swipeRefresh);
        if (swipeRefresh != null) {
            swipeRefresh.setColorSchemeColors(0xFF1976D2);
            swipeRefresh.setOnChildScrollUpCallback((parent, child) ->
                    svRows != null && svRows.getVisibility() == View.VISIBLE && svRows.canScrollVertically(-1)
            );
            swipeRefresh.setOnRefreshListener(this::loadHistory);
        }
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
        if (serviceBound) {
            unbindService(connection);
            serviceBound = false;
        }
        if (service == null || !service.isRunning()) {
            stopService(new Intent(this, KittyFallService.class));
        }
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    private void loadHistory() {
        if (service == null) {
            showError("ခဏစောင့်ပေးပါ, ပြန်ကြိုးစားပါ");
            return;
        }
        startLoading();
        llError.setVisibility(View.GONE);
        service.fetchHistory(new KittyFallService.HistoryCallback() {
            @Override
            public void onHistory(List<KittyFallService.HistoryEntry> list) {
                stopLoading();
                llRows.removeAllViews();
                if (list == null || list.isEmpty()) {
                    addEmptyView("မှတ်တမ်း မရှိသေးပါ");
                } else {
                    for (KittyFallService.HistoryEntry entry : list) {
                        addRow(entry);
                    }
                }
                svRows.setVisibility(View.VISIBLE);
            }

            @Override
            public void onHistoryError(String error) {
                showError(ok(error) ? error : "History ဖွင့်၍ မရပါ");
            }
        });
    }

    private void addRow(KittyFallService.HistoryEntry entry) {
        View row = LayoutInflater.from(this).inflate(R.layout.item_kitty_history_row, llRows, false);
        ((TextView) row.findViewById(R.id.tvKittyHistDate)).setText(entry.date);
        ((TextView) row.findViewById(R.id.tvKittyHistTime)).setText(entry.time);
        ((TextView) row.findViewById(R.id.tvKittyHistTitle)).setText(entry.title);
        ((TextView) row.findViewById(R.id.tvKittyHistDifficulty)).setText(entry.difficulty);
        ((TextView) row.findViewById(R.id.tvKittyHistDesc)).setText(entry.description);
        ((TextView) row.findViewById(R.id.tvKittyHistMb)).setText(entry.mbValue);
        ((TextView) row.findViewById(R.id.tvKittyHistMbUnit)).setText(" " + entry.mbUnit);
        ((TextView) row.findViewById(R.id.tvKittyHistScore)).setText(entry.scoreValue);
        ((TextView) row.findViewById(R.id.tvKittyHistScoreUnit)).setText(" " + entry.scoreUnit);
        ((TextView) row.findViewById(R.id.tvKittyHistLoyalty)).setText(entry.loyaltyValue);
        ((TextView) row.findViewById(R.id.tvKittyHistLoyaltyUnit)).setText(" " + entry.loyaltyUnit);
        llRows.addView(row);
    }

    private void addEmptyView(String msg) {
        TextView tv = new TextView(this);
        tv.setText(msg);
        tv.setTextColor(0xFF64748B);
        tv.setTextSize(15f);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(24, 120, 24, 120);
        llRows.addView(tv);
    }

    private void showError(String msg) {
        stopLoading();
        svRows.setVisibility(View.GONE);
        tvError.setText(msg);
        llError.setVisibility(View.VISIBLE);
    }

    private void startLoading() {
        if (svRows != null) svRows.setVisibility(View.GONE);
        if (llLoading != null) llLoading.setVisibility(View.VISIBLE);
    }

    private void stopLoading() {
        if (llLoading != null) llLoading.setVisibility(View.GONE);
        if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
    }

    private static boolean ok(String str) {
        return str != null && !str.trim().isEmpty();
    }
}
