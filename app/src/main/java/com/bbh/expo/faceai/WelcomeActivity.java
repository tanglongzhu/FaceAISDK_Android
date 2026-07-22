package com.bbh.expo.faceai;

import android.app.AlertDialog;
import android.app.ProgressDialog;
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
    private ProgressDialog syncDialog;
    private LocalBroadcastManager broadcastManager;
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
        FaceSyncService.start(this, true);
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
                .setPositiveButton(R.string.confirm, null)
                .setNegativeButton(R.string.cancel, null)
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
        int total = intent.getIntExtra(FaceSyncService.EXTRA_TOTAL, 0);
        int current = intent.getIntExtra(FaceSyncService.EXTRA_CURRENT, 0);
        int success = intent.getIntExtra(FaceSyncService.EXTRA_SUCCESS, 0);
        int failed = intent.getIntExtra(FaceSyncService.EXTRA_FAILED, 0);
        String message = intent.getStringExtra(FaceSyncService.EXTRA_MESSAGE);
        if (syncDialog == null) {
            syncDialog = new ProgressDialog(this);
            syncDialog.setTitle("同步人脸数据");
            syncDialog.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
            syncDialog.setCancelable(false);
        }
        syncDialog.setIndeterminate(total <= 0);
        syncDialog.setMax(Math.max(total, 1));
        syncDialog.setProgress(Math.min(current, Math.max(total, 1)));
        syncDialog.setMessage((message == null ? "" : message)
                + "\n成功：" + success + "  失败：" + failed);
        if (!isFinishing() && !syncDialog.isShowing()) {
            syncDialog.show();
        }
    }

    private void showSyncComplete(Intent intent) {
        int total = intent.getIntExtra(FaceSyncService.EXTRA_TOTAL, 0);
        int success = intent.getIntExtra(FaceSyncService.EXTRA_SUCCESS, 0);
        int failed = intent.getIntExtra(FaceSyncService.EXTRA_FAILED, 0);
        if (syncDialog != null && syncDialog.isShowing()) {
            syncDialog.setIndeterminate(false);
            syncDialog.setMax(Math.max(total, 1));
            syncDialog.setProgress(Math.max(total, 1));
            syncDialog.setMessage("同步完成\n成功：" + success + "  失败：" + failed);
            syncDialog.dismiss();
        }
    }


    @Override
    protected void onDestroy() {
        if (broadcastManager != null) {
            broadcastManager.unregisterReceiver(syncReceiver);
        }
        if (syncDialog != null && syncDialog.isShowing()) {
            syncDialog.dismiss();
        }
        super.onDestroy();
    }


}
