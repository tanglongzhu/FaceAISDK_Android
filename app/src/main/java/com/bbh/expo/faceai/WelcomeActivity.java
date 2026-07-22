package com.bbh.expo.faceai;

import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import com.bbh.expo.faceai.ui.BBhDebugActivity;
import com.bbh.expo.faceai.ui.EntryFaceSearchActivity;
import com.bbh.expo.faceai.ui.EntryFaceSearchDataMangerActivity;
import com.bbh.expo.faceai.service.FaceSyncService;
import com.bbh.expo.faceai.utils.DataCleanupManager;
import com.bbh.expo.faceai.utils.ExhibitionTypeConfig;
import com.bbh.expo.faceai.utils.ExhibitionTypeDialog;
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
    private TextView tvExhibitionType;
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
        tvExhibitionType = findViewById(R.id.tv_exhibition_type);
        updateExhibitionType(ExhibitionTypeConfig.get(this));
        sdkVersion.setText("FaceAISDK " + getVersionName());
        sdkVersion.setVisibility(BuildConfig.DEBUG ? View.VISIBLE : View.GONE);
        if (BuildConfig.DEBUG) {
            sdkVersion.setOnClickListener(v -> {
                showPasswordDialog(() -> startActivity(
                        new Intent(WelcomeActivity.this, BBhDebugActivity.class)));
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
            showPasswordDialog(() -> startActivity(
                    new Intent(WelcomeActivity.this, EntryFaceSearchDataMangerActivity.class)));
        });

        broadcastManager = LocalBroadcastManager.getInstance(this);
        IntentFilter filter = new IntentFilter();
        filter.addAction(FaceSyncService.ACTION_SYNC_PROGRESS);
        filter.addAction(FaceSyncService.ACTION_SYNC_COMPLETE);
        broadcastManager.registerReceiver(syncReceiver, filter);

        FaceApplication application = (FaceApplication) getApplication();
        if (!application.isWelcomeExhibitionTypeSelected()) {
            ExhibitionTypeDialog.show(this, false, exhibitionType -> {
                DataCleanupManager.clearAll(this);

                application.markWelcomeExhibitionTypeSelected();
                updateExhibitionType(exhibitionType);
                FaceSyncService.resetAndStart(this, exhibitionType, true);
            });
        }
    }

    private void showPasswordDialog(Runnable onSuccess) {
        EditText passwordInput = new EditText(this);
        passwordInput.setHint("请输入密码");
        passwordInput.setSingleLine(true);
        passwordInput.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_VARIATION_PASSWORD);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("密码验证")
                .setView(passwordInput)
                .setPositiveButton("确定", null)
                .setNegativeButton("取消", null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    if (FaceApplication.ACCESS_PASSWORD.contentEquals(passwordInput.getText())) {
                        dialog.dismiss();
                        onSuccess.run();
                        return;
                    }
                    passwordInput.setText("");
                    passwordInput.setError("密码错误，请重新输入");
                    passwordInput.requestFocus();
                }));
        dialog.show();
    }

    private void updateExhibitionType(int exhibitionType) {
        //"展会类型："
        tvExhibitionType.setText(ExhibitionTypeConfig.getDisplayName(exhibitionType));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (tvExhibitionType != null) {
            updateExhibitionType(ExhibitionTypeConfig.get(this));
        }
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

    private String getVersionName() {
        try {
            PackageInfo pInfo = getPackageManager().getPackageInfo(getPackageName(), 0);
            return pInfo.versionName;
        } catch (Exception e) {
            return "FaceAISDK";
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
