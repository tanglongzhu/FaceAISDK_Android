package com.bbh.expo.faceai.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import com.bbh.expo.faceai.R;
import com.bbh.expo.faceai.WelcomeActivity;
import com.bbh.expo.faceai.model.FaceImageInfo;
import com.bbh.expo.faceai.utils.FaceImageSyncUtils;
import com.faceAI.demo.FaceAINaviActivity;
import com.faceAI.demo.SysCamera.search.CopyFaceImageUtils;
import com.faceAI.demo.base.AbsBaseActivity;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.InputStreamReader;
import java.io.Reader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.List;

public class BBhDebugActivity extends AbsBaseActivity {
//    private static final String FACE_IMAGE_JSON = "json/demo-faceImg.json";
    private static final String FACE_IMAGE_JSON = "json/bbh-face-data.json";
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

        List<FaceImageInfo> faceImages;
        try (Reader reader = new InputStreamReader(
                getAssets().open(FACE_IMAGE_JSON), StandardCharsets.UTF_8)) {
            Type type = new TypeToken<List<FaceImageInfo>>() {
            }.getType();
            faceImages = new Gson().fromJson(reader, type);
        } catch (Exception e) {
            Toast.makeText(this, "解析人脸数据失败：" + e.getMessage(),
                    Toast.LENGTH_LONG).show();
            return;
        }

        if (faceImages == null || faceImages.isEmpty()) {
            Toast.makeText(this, "没有可同步的人脸数据", Toast.LENGTH_SHORT).show();
            return;
        }

        syncing = true;
        view.setEnabled(false);
        CopyFaceImageUtils.showLoadingFloat(this);
        FaceImageSyncUtils.sync(this, faceImages, (successCount, failureCount) -> {
            syncing = false;
            view.setEnabled(true);
            CopyFaceImageUtils.dismissLoadingFloat();
            Toast.makeText(
                    BBhDebugActivity.this,
                    "同步完成，成功：" + successCount + "，失败：" + failureCount,
                    Toast.LENGTH_LONG
            ).show();
        });
    }

}
