package com.bbh.expo.faceai;
import android.app.Application;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.camera.core.CameraXConfig;
import androidx.camera.camera2.Camera2Config;
import com.bbh.expo.faceai.http.AppRequestHandler;
import com.bbh.expo.faceai.http.AppRequestServer;
import com.faceAI.demo.FaceSDKConfig;
import com.hjq.http.EasyConfig;

import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.OkHttpClient;

/**
 * FaceSDKConfig.init(this); in your Application onCreate()
 * FaceSDK API Demo in module 「FaceSDKLib」
 *
 */
public class FaceApplication extends Application implements CameraXConfig.Provider {

    public static final String ACCESS_PASSWORD = "051922";

    private final AtomicBoolean welcomeExhibitionTypeSelected = new AtomicBoolean(false);

    private static final String HOST = BuildConfig.DEBUG
            ? "http://htb-api-test.bangbanghu.com.cn/"
            : "https://htb-api.bangbanghu.com.cn/";

    /**
     * How to speed up camera startup
     * 如何加快摄像头启动
     * 카메라 시작 속도 향상 방법
     * カメラの起動を高速化する方法
     *
     * More：https://developer.android.com/media/camera/camerax/configuration?hl=zh-cn
     * @return CameraXConfig
     */
    @NonNull
    @Override
    public CameraXConfig getCameraXConfig() {
        return CameraXConfig.Builder.fromConfig(Camera2Config.defaultConfig())
//                .setAvailableCamerasLimiter(CameraSelector.DEFAULT_FRONT_CAMERA) //记住上一次选择加快启动
                .setMinimumLoggingLevel(Log.ERROR)
                .build();
    }


    @Override
    public void onCreate() {
        super.onCreate();
        // init Face SDK
        FaceSDKConfig.init(this);
        EasyConfig.with(new OkHttpClient.Builder().build())
                .setLogEnabled(BuildConfig.DEBUG)
                .setServer(new AppRequestServer(HOST))
                .setHandler(new AppRequestHandler())
                .setRetryCount(2)
                .into();
    }

    public boolean isWelcomeExhibitionTypeSelected() {
        return welcomeExhibitionTypeSelected.get();
    }

    public void markWelcomeExhibitionTypeSelected() {
        welcomeExhibitionTypeSelected.set(true);
    }



}
