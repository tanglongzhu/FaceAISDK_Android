package com.bbh.expo.faceai.ui;

import static com.ai.face.faceSearch.search.SearchProcessTipsCode.ENGINE_INITING;
import static com.ai.face.faceSearch.search.SearchProcessTipsCode.FACE_ANGLE_NOT_FIT;
import static com.ai.face.faceSearch.search.SearchProcessTipsCode.FACE_SIZE_FIT;
import static com.ai.face.faceSearch.search.SearchProcessTipsCode.FACE_TOO_LARGE;
import static com.ai.face.faceSearch.search.SearchProcessTipsCode.FACE_TOO_SMALL;
import static com.ai.face.faceSearch.search.SearchProcessTipsCode.LOCAL_FACE_DATABASE_EMPTY;
import static com.ai.face.faceSearch.search.SearchProcessTipsCode.MASK_DETECTION;
import static com.ai.face.faceSearch.search.SearchProcessTipsCode.NO_LIVE_FACE;
import static com.ai.face.faceSearch.search.SearchProcessTipsCode.NO_MATCHED;
import static com.ai.face.faceSearch.search.SearchProcessTipsCode.SEARCHING;
import static com.ai.face.faceSearch.search.SearchProcessTipsCode.SEARCH_PREPARED;
import static com.ai.face.faceSearch.search.SearchProcessTipsCode.THRESHOLD_ERROR;
import static com.faceAI.demo.FaceAISettingsActivity.FRONT_BACK_CAMERA_FLAG;
import static com.faceAI.demo.FaceAISettingsActivity.SYSTEM_CAMERA_DEGREE;
import static com.faceAI.demo.FaceSDKConfig.CACHE_SEARCH_FACE_DIR;

import android.content.BroadcastReceiver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.speech.tts.TextToSpeech;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageProxy;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.ai.face.base.view.camera.CameraXBuilder;
import com.ai.face.core.utils.FaceAICameraType;
import com.ai.face.faceSearch.search.FaceSearchEngine;
import com.ai.face.faceSearch.search.GraphicOverlay;
import com.ai.face.faceSearch.search.SearchProcessBuilder;
import com.ai.face.faceSearch.search.SearchProcessCallBack;
import com.ai.face.faceSearch.utils.FaceSearchResult;
import com.bbh.expo.faceai.R;
import com.bbh.expo.faceai.db.FaceSyncDatabase;
import com.bbh.expo.faceai.model.FaceSyncRecord;
import com.bbh.expo.faceai.service.FaceSyncService;
import com.bbh.expo.faceai.utils.RecognitionVerifyManager;
import com.faceAI.demo.SysCamera.camera.FaceCameraXFragment;
import com.faceAI.demo.SysCamera.search.ImageToast;
import com.faceAI.demo.base.AbsBaseActivity;
import com.faceAI.demo.base.utils.VoicePlayer;
import com.faceAI.demo.base.view.FaceCoverView;
import com.google.gson.Gson;

import java.io.OutputStream;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Launcher 模块独立实现的 RGB 摄像头活体检测和 1:N 人脸搜索页面。
 */
public class EntryFaceSearchActivity extends AbsBaseActivity {
    public static final String THRESHOLD_KEY = "THRESHOLD_KEY";
    public static final String NEED_FACE_LIVE = "NEED_FACE_LIVE";
    public static final String SEARCH_ONE_TIME = "SEARCH_ONE_TIME";
    public static final String IS_CAMERA_SIZE_HIGH = "IS_CAMERA_SIZE_HIGH";
    public static final String ACTION_START_UPDATE_FACE_DATA = "FACESDK.ACTION_START_UPDATE_FACE_DATA";
    public static final String ACTION_COMPLETE_UPDATE_FACE_DATA = "FACESDK.ACTION_COMPLETE_UPDATE_FACE_DATA";

    private static final String TAG = "BBhFaceSearch1N";
    private static final long SEARCH_WATCHDOG_INTERVAL_MS = 3000L;
    private static final long SEARCH_CALLBACK_TIMEOUT_MS = 9000L;
    private static final long SEARCH_RESTART_MIN_INTERVAL_MS = 12000L;
    private static final long SEARCH_SESSION_MAX_MS = 30000L;
    private static final long SAME_FACE_TIPS_DEBOUNCE_MS = 5000L;

    private float searchThreshold = 0.84f;
    private boolean searchOneTime;
    private boolean needFaceLive = true;
    private boolean isCameraSizeHigh;
    private int cameraLensFacing;
    private boolean pauseSearch;

    private FaceCameraXFragment cameraXFragment;
    private GraphicOverlay graphicOverlay;
    private FaceCoverView faceCover;
    private LocalBroadcastManager faceUpdateBroadcastManager;
    private FaceUpdateReceiver faceUpdateReceiver;
    private final Handler refreshHandler = new Handler(Looper.getMainLooper());
    private final Runnable refreshSearchParamsRunnable = this::setParamsThenFaceSearch;
    private volatile long lastAnalyzerFrameAt;
    private volatile long lastSearchCallbackAt;
    private volatile long lastWatchdogRestartAt;
    private volatile long lastSearchParamsRefreshAt;
    private String lastTipsFaceID;
    private long lastTipsAt;
    private TextToSpeech signInTextToSpeech;
    private boolean signInTtsReady;
    private String pendingSignInSpeech;
    private final Runnable searchWatchdogRunnable = new Runnable() {
        @Override
        public void run() {
            checkSearchWatchdog();
            refreshHandler.postDelayed(this, SEARCH_WATCHDOG_INTERVAL_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        hideSystemUI();
        setContentView(R.layout.activity_entry_face_search);

        graphicOverlay = findViewById(R.id.graphicOverlay);
        faceCover = findViewById(R.id.face_cover);
        findViewById(R.id.close).setOnClickListener(v -> finish());

        getIntentParams();

        SharedPreferences sharedPref = getSharedPreferences("FaceAISDK_SP", Context.MODE_PRIVATE);
        cameraLensFacing = sharedPref.getInt(FRONT_BACK_CAMERA_FLAG, 0);
        int degree = sharedPref.getInt(
                SYSTEM_CAMERA_DEGREE,
                getWindowManager().getDefaultDisplay().getRotation()
        );

        CameraXBuilder cameraXBuilder = new CameraXBuilder.Builder()
                .setCameraLensFacing(cameraLensFacing)
                .setLinearZoom(0.01f)
                .setRotation(degree)
                .setCameraSizeHigh(isCameraSizeHigh)
                .create();

        cameraXFragment = FaceCameraXFragment.newInstance(cameraXBuilder);
        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.fragment_camerax, cameraXFragment)
                .commit();

        setParamsThenFaceSearch();
        faceUpdateBroadcastManager = LocalBroadcastManager.getInstance(this);
        initSignInTextToSpeech();
    }

    private void setParamsThenFaceSearch() {
        long now = System.currentTimeMillis();
        lastSearchCallbackAt = now;
        lastSearchParamsRefreshAt = now;
        SearchProcessBuilder faceProcessBuilder = new SearchProcessBuilder.Builder(this)
                .setLifecycleOwner(this)
                .setCameraType(FaceAICameraType.SYSTEM_CAMERA)
                .setNeedFaceLiveness(needFaceLive)
                .setSearchType(SearchProcessBuilder.SearchType.N_SEARCH_1)
                .setThreshold(searchThreshold)
                .setCallBackAllMatch(true)
                .setSearchIntervalTime(1800)
                .setSearchTimeOut(4000)
                .setMirror(cameraLensFacing == CameraSelector.LENS_FACING_FRONT)
                .setProcessCallBack(new SearchProcessCallBack() {
                    @Override
                    public void onFaceMatched(
                            List<FaceSearchResult> matchedResults,
                            Bitmap searchBitmap,
                            float livenessValue
                    ) {
                        markSearchCallback();
                        Log.d(TAG, "符合设定阈值的结果: " + new Gson().toJson(matchedResults));
                    }

                    @Override
                    public void onMostSimilar(
                            String faceID,
                            float score,
                            Bitmap bitmap,
                            float livenessValue
                    ) {
                        markSearchCallback();
                        if (bitmap != null) {
                            RecognitionVerifyManager.verifyFace(
                                    EntryFaceSearchActivity.this,
                                    faceID,
                                    bitmap,
                                    score,
                                    livenessValue);
                        }

                        Bitmap faceBitmap = BitmapFactory.decodeFile(CACHE_SEARCH_FACE_DIR + faceID);
                        String tips = buildSignInTips(faceID);

                        if (shouldShowSignInTips(faceID)) {
//                            speakSignInTips(tips);
//                            if (livenessValue > 0.85) {
//                                VoicePlayer.getInstance().play(com.faceAI.demo.R.raw.ding_success);
//                                new ImageToast().showBitmap(getApplication(), faceBitmap, tips);
//                            } else {
//                                VoicePlayer.getInstance().play(com.faceAI.demo.R.raw.ding_failed);
//                                new ImageToast().showBitmap(getApplication(), faceBitmap, tips, false);
//                            }

                            speakSignInTips("核验成功 请通行");
                            VoicePlayer.getInstance().play(com.faceAI.demo.R.raw.ding_success);
                            new ImageToast().showBitmap(getApplication(), faceBitmap, tips);

                        }
                    }

                    @Override
                    public void onFaceDetected(List<FaceSearchResult> result) {
                        markSearchCallback();
                        graphicOverlay.drawRect(result);
                    }

                    @Override
                    public void onProcessTips(int code) {
                        markSearchCallback();
                        showFaceSearchProcessTips(code);
                    }

                    @Override
                    public void onLog(String log) {
                    }
                })
                .create();

        FaceSearchEngine.Companion.getInstance().initSearchParams(faceProcessBuilder);
        cameraXFragment.setOnAnalyzerListener(new FaceCameraXFragment.onAnalyzeData() {
            @Override
            public void analyze(@NonNull ImageProxy imageProxy) {
                if (!isDestroyed() && !isFinishing() && !pauseSearch) {
                    lastAnalyzerFrameAt = System.currentTimeMillis();
                    FaceSearchEngine.Companion.getInstance()
                            .runSearchWithImageProxy(imageProxy, 0);
                } else {
                    imageProxy.close();
                }
            }

            @Override
            public void backImageSize(int imageWidth, int imageHeight) {
                graphicOverlay.setCameraInfo(
                        imageWidth,
                        imageHeight,
                        cameraXFragment.isFrontCamera()
                );
            }
        });
    }

    private void saveSearchBitmapToAlbum(String faceID, Bitmap bitmap) {
        String safeFaceID = faceID == null
                ? "unknown"
                : faceID.replaceAll("[\\\\/:*?\"<>|]", "_");
        String displayName = safeFaceID + "_" + System.currentTimeMillis() + ".jpg";

        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, displayName);
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES);
            values.put(MediaStore.Images.Media.IS_PENDING, 1);
        }

        Uri imageUri = null;
        try {
            imageUri = getContentResolver()
                    .insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (imageUri == null) {
                Log.e(TAG, "保存搜索图片失败: MediaStore 创建记录失败");
                return;
            }

            try (OutputStream outputStream = getContentResolver().openOutputStream(imageUri)) {
                if (outputStream == null
                        || !bitmap.compress(Bitmap.CompressFormat.JPEG, 95, outputStream)) {
                    throw new IllegalStateException("Bitmap 写入失败");
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues completedValues = new ContentValues();
                completedValues.put(MediaStore.Images.Media.IS_PENDING, 0);
                getContentResolver().update(imageUri, completedValues, null, null);
            }
            Log.d(TAG, "搜索图片已保存到相册: " + displayName);
        } catch (Exception e) {
            Log.e(TAG, "保存搜索图片失败: " + displayName, e);
            if (imageUri != null) {
                getContentResolver().delete(imageUri, null, null);
            }
        }
    }

    private void showFaceSearchProcessTips(int code) {
        switch (code) {
            case NO_MATCHED:
                //Toast.makeText(this, R.string.no_matched_face, Toast.LENGTH_SHORT).show();
                //暂无匹配人脸229
                String tips = "暂未匹配到您的身份信息，请联系工作人员协助入场";
                speakSignInTips(tips);
                VoicePlayer.getInstance().play(com.faceAI.demo.R.raw.ding_failed);
                new ImageToast().showBitmap(getApplication(), null, tips, false);
                break;
            case FACE_ANGLE_NOT_FIT:
                setSecondTips(com.faceAI.demo.R.string.face_angle_not_fit);
                break;
            case LOCAL_FACE_DATABASE_EMPTY:
                setSearchTips(com.faceAI.demo.R.string.local_face_database_empty);
                Toast.makeText(this, com.faceAI.demo.R.string.no_face_data_tips, Toast.LENGTH_LONG).show();
                break;
            case ENGINE_INITING:
                setSecondTips(com.faceAI.demo.R.string.sdk_init);
                break;
            case SEARCH_PREPARED:
                Log.d(TAG, "SEARCH_PREPARED");
                break;
            case SEARCHING:
                setSearchTips(com.faceAI.demo.R.string.keep_face_tips);
                break;
            case NO_LIVE_FACE:
                graphicOverlay.clearRect();
                setSearchTips(com.faceAI.demo.R.string.no_face_detected_tips);
                break;
            case FACE_TOO_SMALL:
                setSecondTips(com.faceAI.demo.R.string.come_closer_tips);
                break;
            case FACE_TOO_LARGE:
                setSecondTips(com.faceAI.demo.R.string.far_away_tips);
                break;
            case FACE_SIZE_FIT:
                setSecondTips(0);
                break;
            case THRESHOLD_ERROR:
                setSearchTips(com.faceAI.demo.R.string.search_threshold_scope_tips);
                break;
            case MASK_DETECTION:
                setSearchTips(com.faceAI.demo.R.string.no_mask_please);
                break;
            default:
                faceCover.setTipsText("Tips Code：" + code);
                break;
        }
    }

    private void setSearchTips(int resId) {
        faceCover.setTipsText(resId);
    }

    private void setSecondTips(int resId) {
        faceCover.setSecondTipsText(resId);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (faceUpdateReceiver != null) {
            return;
        }
        faceUpdateReceiver = new FaceUpdateReceiver();
        IntentFilter filter = new IntentFilter();
        filter.addAction(ACTION_START_UPDATE_FACE_DATA);
        filter.addAction(ACTION_COMPLETE_UPDATE_FACE_DATA);
        filter.addAction(FaceSyncService.ACTION_FACE_LIBRARY_UPDATED);
        faceUpdateBroadcastManager.registerReceiver(faceUpdateReceiver, filter);
    }

    @Override
    protected void onResume() {
        super.onResume();
        pauseSearch = false;
        lastAnalyzerFrameAt = System.currentTimeMillis();
        lastSearchCallbackAt = System.currentTimeMillis();
        refreshHandler.removeCallbacks(searchWatchdogRunnable);
        refreshHandler.postDelayed(searchWatchdogRunnable, SEARCH_WATCHDOG_INTERVAL_MS);
    }

    @Override
    protected void onStop() {
        super.onStop();
        pauseSearch = true;
        refreshHandler.removeCallbacks(searchWatchdogRunnable);
        if (faceUpdateBroadcastManager != null && faceUpdateReceiver != null) {
            faceUpdateBroadcastManager.unregisterReceiver(faceUpdateReceiver);
            faceUpdateReceiver = null;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        refreshHandler.removeCallbacks(refreshSearchParamsRunnable);
        refreshHandler.removeCallbacks(searchWatchdogRunnable);
        releaseSignInTextToSpeech();
        FaceSearchEngine.Companion.getInstance().stopSearchProcess();
        if (faceUpdateBroadcastManager != null && faceUpdateReceiver != null) {
            faceUpdateBroadcastManager.unregisterReceiver(faceUpdateReceiver);
            faceUpdateReceiver = null;
        }
    }

    private void getIntentParams() {
        Intent intent = getIntent();
        if (intent == null) {
            return;
        }
        if (intent.hasExtra(THRESHOLD_KEY)) {
            searchThreshold = intent.getFloatExtra(THRESHOLD_KEY, 0.85f);
        }
        if (intent.hasExtra(SEARCH_ONE_TIME)) {
            searchOneTime = intent.getBooleanExtra(SEARCH_ONE_TIME, false);
        }
        if (intent.hasExtra(IS_CAMERA_SIZE_HIGH)) {
            isCameraSizeHigh = intent.getBooleanExtra(IS_CAMERA_SIZE_HIGH, false);
        }
        if (intent.hasExtra(NEED_FACE_LIVE)) {
            needFaceLive = intent.getBooleanExtra(NEED_FACE_LIVE, false);
        }
    }

    private class FaceUpdateReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) {
                return;
            }
            if (ACTION_START_UPDATE_FACE_DATA.equals(intent.getAction())) {
                pauseSearch = true;
                setSearchTips(com.faceAI.demo.R.string.face_data_update);
            } else if (ACTION_COMPLETE_UPDATE_FACE_DATA.equals(intent.getAction())) {
                pauseSearch = false;
                scheduleSearchParamsRefresh();
            } else if (FaceSyncService.ACTION_FACE_LIBRARY_UPDATED.equals(intent.getAction())) {
                scheduleSearchParamsRefresh();
            }
        }
    }

    private void scheduleSearchParamsRefresh() {
        refreshHandler.removeCallbacks(refreshSearchParamsRunnable);
        refreshHandler.postDelayed(refreshSearchParamsRunnable, 1500L);
    }

    private void markSearchCallback() {
        lastSearchCallbackAt = System.currentTimeMillis();
    }

    private boolean shouldShowSignInTips(String faceID) {
        long now = System.currentTimeMillis();
        if (Objects.equals(lastTipsFaceID, faceID)
                && now - lastTipsAt < SAME_FACE_TIPS_DEBOUNCE_MS) {
            return false;
        }
        lastTipsFaceID = faceID;
        lastTipsAt = now;
        return true;
    }

    private String buildSignInTips(String faceID) {
        FaceSyncRecord record = FaceSyncDatabase.getInstance(this).getFace(faceID);
        String faceName = record == null ? null : record.faceName;
        if (faceName == null || faceName.trim().isEmpty()) {
            faceName = faceID;
        }
//        return faceName + "已签到";
//        return faceName + " 请通行";
        return faceName;
    }

    private void initSignInTextToSpeech() {
        signInTextToSpeech = new TextToSpeech(getApplicationContext(), status -> {
            if (status != TextToSpeech.SUCCESS || signInTextToSpeech == null) {
                Log.e(TAG, "TextToSpeech init failed, status=" + status);
                return;
            }
            int result = signInTextToSpeech.setLanguage(Locale.CHINA);
            signInTtsReady = result != TextToSpeech.LANG_MISSING_DATA
                    && result != TextToSpeech.LANG_NOT_SUPPORTED;
            signInTextToSpeech.setSpeechRate(0.95f);
            signInTextToSpeech.setPitch(1.0f);
            if (signInTtsReady && pendingSignInSpeech != null) {
                String text = pendingSignInSpeech;
                pendingSignInSpeech = null;
                speakSignInTips(text);
            }
        });
    }

    private void speakSignInTips(String tips) {
        if (tips == null || tips.isEmpty()) {
            return;
        }
        if (!signInTtsReady || signInTextToSpeech == null) {
            pendingSignInSpeech = tips;
            return;
        }
        signInTextToSpeech.speak(
                tips,
                TextToSpeech.QUEUE_FLUSH,
                null,
                "sign_in_" + System.currentTimeMillis());
    }

    private void releaseSignInTextToSpeech() {
        pendingSignInSpeech = null;
        signInTtsReady = false;
        if (signInTextToSpeech != null) {
            signInTextToSpeech.stop();
            signInTextToSpeech.shutdown();
            signInTextToSpeech = null;
        }
    }

    private void checkSearchWatchdog() {
        if (isDestroyed() || isFinishing() || pauseSearch) {
            return;
        }
        long now = System.currentTimeMillis();
        boolean cameraFramesActive = now - lastAnalyzerFrameAt < SEARCH_CALLBACK_TIMEOUT_MS;
        boolean callbackTimeout = now - lastSearchCallbackAt > SEARCH_CALLBACK_TIMEOUT_MS;
        boolean sessionExpired = now - lastSearchParamsRefreshAt > SEARCH_SESSION_MAX_MS;
        boolean restartAllowed = now - lastWatchdogRestartAt > SEARCH_RESTART_MIN_INTERVAL_MS;
        if (cameraFramesActive && restartAllowed && (callbackTimeout || sessionExpired)) {
            lastWatchdogRestartAt = now;
            lastSearchCallbackAt = now;
            graphicOverlay.clearRect();
            setSecondTips(0);
            Log.w(TAG, "Face search watchdog refresh, callbackTimeout="
                    + callbackTimeout + ", sessionExpired=" + sessionExpired);
            setParamsThenFaceSearch();
        } else if (callbackTimeout) {
            graphicOverlay.clearRect();
        }
    }
}
