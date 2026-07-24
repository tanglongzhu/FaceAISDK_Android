package com.bbh.expo.faceai;

import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.bbh.expo.faceai.ui.BBhDebugActivity;
import com.bbh.expo.faceai.ui.EntryFaceSearchActivity;
import com.bbh.expo.faceai.ui.EntryFaceSearchDataMangerActivity;
import com.bbh.expo.faceai.ui.widget.FaceSyncProgressDialog;
import com.bbh.expo.faceai.service.FaceSyncService;
import com.bbh.expo.faceai.utils.ExhibitionTypeConfig;
import com.faceAI.demo.base.AbsBaseActivity;
import com.tencent.bugly.crashreport.CrashReport;

import androidx.localbroadcastmanager.content.LocalBroadcastManager;

/**
 * FaceSDK API Demo in module 「FaceSDKLib」
 *
 * @author FaceAISDK.Service@gmail.com
 * @website https://faceaisdk.github.io/index
 */
public class WelcomeActivity extends AbsBaseActivity {

    private Button btn_open_faceai;
    private Button btn_mgr_faceai;
    private FaceSyncProgressDialog syncDialog;
    private LocalBroadcastManager broadcastManager;
    private boolean initialSyncRequested;
    private boolean initialSyncRequestPending;
    private final BroadcastReceiver syncReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) {
                return;
            }
            if (FaceSyncService.ACTION_SYNC_PROGRESS.equals(intent.getAction())) {
                showSyncProgress(intent);
            } else if (FaceSyncService.ACTION_SYNC_COMPLETE.equals(intent.getAction())) {
                showSyncComplete(intent);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        hideSystemUI();
        setContentView(R.layout.activity_welcome);
        syncDialog = new FaceSyncProgressDialog(this);
        TextView sdkVersion = findViewById(R.id.sdk_version);
        int exhibitionType = ExhibitionTypeConfig.get(this);
        sdkVersion.setText(getString(
                R.string.activity_type_display,
                ExhibitionTypeConfig.getDisplayName(this, exhibitionType)));
        //sdkVersion.setVisibility(BuildConfig.DEBUG ? View.VISIBLE : View.GONE);
        if (BuildConfig.DEBUG) {
            sdkVersion.setOnClickListener(v -> {
                //启动 FaceAI 页面
                navigateWithPassword(new Intent(WelcomeActivity.this, BBhDebugActivity.class));
            });
        }

        btn_open_faceai = findViewById(R.id.btn_open_faceai);
        btn_mgr_faceai = findViewById(R.id.btn_mgr_faceai);

//        new Handler().postDelayed(() -> {
//            startActivity(new Intent(WelcomeActivity.this, FaceAINaviActivity.class));
//            finish();
//        }, 2222);

        //test delete face data
//        FaceSDKConfig.deleteFaceSearchData(this, "FaceAI");
//        FaceSDKConfig.deleteFaceSearchData(this, "pic");

        if (!BuildConfig.DEBUG) {
            CrashReport.initCrashReport(getApplicationContext(), "36fade54d8", true);

        }

        SharedPreferences sharedPref = getSharedPreferences("FaceAISDK_SP", Context.MODE_PRIVATE);
        sharedPref.edit()
                .putLong("showTipsDialog", System.currentTimeMillis())
                .commit();

        btn_open_faceai.setOnClickListener(v -> {
            //启动 FaceAI 页面
            startActivity(new Intent(WelcomeActivity.this, EntryFaceSearchActivity.class));
        });

        btn_mgr_faceai.setOnClickListener(v -> {
            //数据管理
            navigateWithPassword(new Intent(
                    WelcomeActivity.this,
                    EntryFaceSearchDataMangerActivity.class));
        });

        broadcastManager = LocalBroadcastManager.getInstance(this);
        IntentFilter filter = new IntentFilter();
        filter.addAction(FaceSyncService.ACTION_SYNC_PROGRESS);
        filter.addAction(FaceSyncService.ACTION_SYNC_COMPLETE);
        broadcastManager.registerReceiver(syncReceiver, filter);
    }

    @Override
    protected void onPostResume() {
        super.onPostResume();
        requestInitialSync();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            requestInitialSync();
        }
    }

    private void requestInitialSync() {
        if (initialSyncRequested || initialSyncRequestPending) {
            return;
        }
        initialSyncRequestPending = true;
        // Some Android variants still consider a newly created activity backgrounded
        // until its first resume/focus has completed. Start on the next UI loop and
        // retry when the window later gains focus if the system still rejects it.
        getWindow().getDecorView().post(() -> {
            initialSyncRequestPending = false;
            if (isFinishing() || isDestroyed()) {
                return;
            }
            initialSyncRequested = FaceSyncService.start(this, true);
        });
    }

    private void navigateWithPassword(Intent intent) {
        if (TextUtils.isEmpty(FaceApplication.PASSWORD_FOR_ALERT)) {
            startActivity(intent);
            return;
        }

        EditText passwordInput = new EditText(this);
        passwordInput.setHint(R.string.password_hint);
        passwordInput.setSingleLine(true);
        passwordInput.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_VARIATION_PASSWORD);

        FrameLayout inputContainer = new FrameLayout(this);
        int horizontalPadding = (int) (24 * getResources().getDisplayMetrics().density);
        inputContainer.setPadding(horizontalPadding, 0, horizontalPadding, 0);
        inputContainer.addView(passwordInput, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.password_dialog_title)
                .setView(inputContainer)
                .setPositiveButton(com.faceAI.demo.R.string.confirm, null)
                .setNegativeButton(com.faceAI.demo.R.string.cancel, null)
                .create();
        dialog.setOnShowListener(ignored -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (TextUtils.equals(
                        FaceApplication.PASSWORD_FOR_ALERT,
                        passwordInput.getText().toString())) {
                    dialog.dismiss();
                    startActivity(intent);
                } else {
                    passwordInput.setError(getString(R.string.password_error));
                    passwordInput.selectAll();
                }
            });
            passwordInput.requestFocus();
        });
        dialog.show();
    }

    private void showSyncProgress(Intent intent) {
        syncDialog.update(intent);
    }

    private void showSyncComplete(Intent intent) {
        syncDialog.complete(intent);
    }


    @Override
    protected void onDestroy() {
        if (broadcastManager != null) {
            broadcastManager.unregisterReceiver(syncReceiver);
        }
        if (syncDialog != null) {
            syncDialog.dismiss();
        }
        super.onDestroy();
    }


}
