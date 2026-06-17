package com.bbh.expo.faceai.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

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
        FaceSyncService.start(this, true);
        syncing = false;
        Toast.makeText(this, "已触发服务器人脸数据同步", Toast.LENGTH_SHORT).show();
    }

}
