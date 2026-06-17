package com.bbh.expo.faceai;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.os.Bundle;
import android.os.Handler;
import android.widget.Button;
import android.widget.TextView;

import com.bbh.expo.faceai.ui.BBhConfigActivity;
import com.bbh.expo.faceai.ui.BBhFaceSearch1NActivity;
import com.faceAI.demo.FaceAINaviActivity;
import com.faceAI.demo.FaceSDKConfig;
import com.faceAI.demo.base.AbsBaseActivity;
import com.tencent.bugly.crashreport.CrashReport;

/**
 * FaceSDK API Demo in module 「FaceSDKLib」
 *
 * @author FaceAISDK.Service@gmail.com
 * @website https://faceaisdk.github.io/index
 */
public class WelcomeActivity extends AbsBaseActivity {

    private Button btn_open_faceai;
    private Button btn_mgr_faceai;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        hideSystemUI();
        setContentView(R.layout.activity_welcome);
        TextView sdkVersion = findViewById(R.id.sdk_version);
        sdkVersion.setText("FaceAISDK " + getVersionName());
        if (BuildConfig.DEBUG) {
            sdkVersion.setOnClickListener(v -> {
                //启动 FaceAI 页面
                startActivity(new Intent(WelcomeActivity.this, FaceAINaviActivity.class));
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
            startActivity(new Intent(WelcomeActivity.this, BBhFaceSearch1NActivity.class));
        });

        btn_mgr_faceai.setOnClickListener(v -> {
            //帮帮虎后台配置
            startActivity(new Intent(WelcomeActivity.this, BBhConfigActivity.class));
        });

    }

    private String getVersionName() {
        try {
            PackageInfo pInfo = getPackageManager().getPackageInfo(getPackageName(), 0);
            return pInfo.versionName;
        } catch (Exception e) {
            return "FaceAISDK";
        }
    }


}
