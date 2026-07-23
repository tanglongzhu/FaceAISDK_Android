package com.bbh.expo.faceai.ui;

import android.content.Intent;
import android.content.pm.PackageInfo;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import com.bbh.expo.faceai.BuildConfig;
import com.bbh.expo.faceai.R;
import com.bbh.expo.faceai.service.FaceSyncService;
import com.faceAI.demo.FaceAINaviActivity;
import com.faceAI.demo.base.AbsBaseActivity;

public class BBhDebugActivity extends AbsBaseActivity {
    private boolean syncing;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        hideSystemUI();
        setContentView(R.layout.activity_bbh_debug);

        TextView sdkVersion = findViewById(R.id.sdk_version);
        sdkVersion.setText("FaceAISDK " + getVersionName());
        //sdkVersion.setVisibility(BuildConfig.DEBUG ? View.VISIBLE : View.GONE);

    }

    private String getVersionName() {
        try {
            PackageInfo pInfo = getPackageManager().getPackageInfo(getPackageName(), 0);
            return pInfo.versionName;
        } catch (Exception e) {
            return "FaceAISDK";
        }
    }

    public void onFaceAISDK(View view) {
        //启动 FaceAI 页面
        startActivity(new Intent(BBhDebugActivity.this, FaceAINaviActivity.class));
    }

    public void onSycnData(View view) {
        if (syncing) {
            return;
        }

        syncing = true;
        FaceSyncService.startManual(this, true);
        syncing = false;
        Toast.makeText(this, "已触发服务器人脸数据同步", Toast.LENGTH_SHORT).show();
    }

}
