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

import okhttp3.OkHttpClient;

/**
 * FaceSDKConfig.init(this); in your Application onCreate()
 * FaceSDK API Demo in module 「FaceSDKLib」
 *
 */
public class FaceApplication extends Application implements CameraXConfig.Provider {

    public static final String PASSWORD_FOR_ALERT = "051922"; // 051922 默认-051922。 管理员密码 (管理人脸数据) 如果为空就不展示弹窗
    //private static final String HOST = BuildConfig.DEBUG ? "http://htb-api-test.bangbanghu.com.cn/" : "https://htb-api.bangbanghu.com.cn/";
    private static final String HOST = "https://htb-api.bangbanghu.com.cn/";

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


}
