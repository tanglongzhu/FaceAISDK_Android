package com.bbh.expo.faceai.service;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.exifinterface.media.ExifInterface;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.ai.face.core.engine.FaceAISDKEngine;
import com.ai.face.faceSearch.search.FaceSearchFeature;
import com.ai.face.faceSearch.search.FaceSearchFeatureManger;
import com.ai.face.faceSearch.search.Image2FaceFeature;
import com.bbh.expo.faceai.R;
import com.bbh.expo.faceai.db.FaceSyncDatabase;
import com.bbh.expo.faceai.http.api.AppListFaceSyncDataApi;
import com.bbh.expo.faceai.model.ApiResponse;
import com.bbh.expo.faceai.model.FaceImageInfo;
import com.bbh.expo.faceai.model.FaceSyncRecord;
import com.bbh.expo.faceai.utils.ExhibitionTypeConfig;
import com.bbh.expo.faceai.utils.RecognitionVerifyManager;
import com.faceAI.demo.FaceSDKConfig;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.hjq.http.EasyHttp;
import com.hjq.http.lifecycle.LifecycleService;
import com.hjq.http.listener.OnDownloadListener;
import com.hjq.http.model.HttpMethod;
import com.hjq.http.model.ResponseClass;

import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public final class FaceSyncService extends LifecycleService {
    private static final String TAG = "FaceSyncService";
    private static final long SYNC_INTERVAL_SECONDS = 30L;
    private static final int MAX_IMAGE_SIZE = 1080;
    private static final int MAX_AUTOMATIC_FAILURES = 3;
    private static final String SOURCE_IMAGE_DIR = "FaceAI/SyncSource";
    private static final String FACE_GROUP = "exhibition";

    private static final String ACTION_START = "com.bbh.expo.faceai.action.START_FACE_SYNC";
    private static final String EXTRA_SHOW_PROGRESS = "show_progress";
    private static final String EXTRA_MANUAL_SYNC = "manual_sync";

    public static final String ACTION_SYNC_PROGRESS =
            "com.bbh.expo.faceai.action.FACE_SYNC_PROGRESS";
    public static final String ACTION_SYNC_COMPLETE =
            "com.bbh.expo.faceai.action.FACE_SYNC_COMPLETE";
    public static final String ACTION_FACE_LIBRARY_UPDATED =
            "com.bbh.expo.faceai.action.FACE_LIBRARY_UPDATED";
    public static final String ACTION_SYNC_STATE_UPDATED =
            "com.bbh.expo.faceai.action.FACE_SYNC_STATE_UPDATED";
    public static final String EXTRA_TOTAL = "total";
    public static final String EXTRA_CURRENT = "current";
    public static final String EXTRA_SUCCESS = "success";
    public static final String EXTRA_FAILED = "failed";
    public static final String EXTRA_MESSAGE = "message";
    public static final String EXTRA_FAILURE_DETAILS = "failure_details";

    private final Gson gson = new Gson();
    private final AtomicBoolean syncing = new AtomicBoolean(false);
    private ScheduledExecutorService scheduler;
    private boolean scheduled;

    public static boolean start(Context context, boolean showProgress) {
        return start(context, showProgress, false);
    }

    public static boolean startManual(Context context, boolean showProgress) {
        return start(context, showProgress, true);
    }

    private static boolean start(Context context, boolean showProgress, boolean manualSync) {
        Intent intent = new Intent(context, FaceSyncService.class);
        intent.setAction(ACTION_START);
        intent.putExtra(EXTRA_SHOW_PROGRESS, showProgress);
        intent.putExtra(EXTRA_MANUAL_SYNC, manualSync);
        try {
            context.startService(intent);
            return true;
        } catch (IllegalStateException e) {
            // Android 8+ rejects normal services while the app is backgrounded.
            // Callers can retry after their activity becomes fully foregrounded.
            Log.w(TAG, "Face sync service start deferred until app is foreground", e);
            return false;
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        scheduler = Executors.newSingleThreadScheduledExecutor();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        super.onStartCommand(intent, flags, startId);
        if (!scheduled) {
            scheduled = true;
            scheduler.scheduleWithFixedDelay(
                    () -> runSync(false, false),
                    SYNC_INTERVAL_SECONDS,
                    SYNC_INTERVAL_SECONDS,
                    TimeUnit.SECONDS);
        }
        boolean showProgress = intent != null && intent.getBooleanExtra(EXTRA_SHOW_PROGRESS, false);
        boolean manualSync = intent != null && intent.getBooleanExtra(EXTRA_MANUAL_SYNC, false);
        scheduler.execute(() -> runSync(showProgress, manualSync));
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (scheduler != null) {
            scheduler.shutdownNow();
        }
        super.onDestroy();
    }

    private void runSync(boolean showProgress, boolean manualSync) {
        if (!syncing.compareAndSet(false, true)) {
            if (showProgress) {
                broadcastComplete(0, 0, 0, "同步任务正在进行中",
                        Collections.emptyList());
            }
            return;
        }
        int success = 0;
        int failed = 0;
        int current = 0;
        int total = 0;
        boolean libraryUpdated = false;
        List<String> failureDetails = new ArrayList<>();
        try {
            if (showProgress) {
                broadcastProgress(0, 0, 0, 0, "正在请求服务器数据",
                        failureDetails);
            }
            List<FaceImageInfo> remoteFaces = fetchRemoteFaces();
            if (remoteFaces == null) {
                remoteFaces = Collections.emptyList();
            }
            total = remoteFaces.size();
            if (showProgress) {
                broadcastProgress(total, 0, 0, 0, "开始同步人脸数据",
                        failureDetails);
            }
            FaceSyncDatabase db = FaceSyncDatabase.getInstance(this);
            for (FaceImageInfo item : remoteFaces) {
                current++;
                String validationError = getValidationError(item);
                if (validationError != null) {
                    failed++;
                    failureDetails.add(formatFailureDetail(item, validationError));
                    if (item != null && !TextUtils.isEmpty(item.getFaceID())) {
                        db.markSyncFailed(item.getFaceID(), item.getFaceName(),
                                item.getFaceImgUrl(), validationError);
                    }
                    if (showProgress) {
                        broadcastProgress(total, current, success, failed,
                                "跳过无效数据", failureDetails);
                    }
                    continue;
                }
                try {
                    FaceSyncRecord existing = db.getFace(item.getFaceID());
                    if (!manualSync && shouldSkipAfterRepeatedFailures(item, existing)) {
                        failed++;
                        String skipMessage = getResources().getQuantityString(
                                R.plurals.sync_retry_limit_reached,
                                existing.syncFailureCount,
                                existing.syncFailureCount,
                                displayValue(existing.lastError));
                        failureDetails.add(formatFailureDetail(item, skipMessage));
                        if (showProgress) {
                            broadcastProgress(total, current, success, failed,
                                    getString(R.string.sync_skipping_retry_limit),
                                    failureDetails);
                        }
                        continue;
                    }
                    if (shouldSkip(item, existing)) {
                        db.markSynced(item.getFaceID(), item.getFaceName(), item.getFaceImgUrl(),
                                existing.localImagePath, existing.featureUpdateTime);
                        success++;
                    } else {
                        db.markRemotePending(item);
                        syncOneFace(item, db);
                        success++;
                        libraryUpdated = true;
                    }
                } catch (Exception e) {
                    failed++;
                    String error = getErrorMessage(e);
                    db.markSyncFailed(item.getFaceID(), item.getFaceName(),
                            item.getFaceImgUrl(), error);
                    failureDetails.add(formatFailureDetail(item, error));
                    Log.e(TAG, "Sync face failed: " + item.getFaceID(), e);
                }
                if (showProgress) {
                    broadcastProgress(total, current, success, failed,
                            "正在同步 " + current + "/" + total, failureDetails);
                }
            }
        } catch (Exception e) {
            failed++;
            String error = getErrorMessage(e);
            failureDetails.add(formatFailureDetail(null, error));
            Log.e(TAG, "Face sync failed", e);
            if (showProgress) {
                broadcastProgress(total, current, success, failed, error,
                        failureDetails);
            }
        } finally {
            if (libraryUpdated) {
                LocalBroadcastManager.getInstance(this)
                        .sendBroadcast(new Intent(ACTION_FACE_LIBRARY_UPDATED));
            }
            RecognitionVerifyManager.uploadPending(getApplicationContext());
            LocalBroadcastManager.getInstance(this)
                    .sendBroadcast(new Intent(ACTION_SYNC_STATE_UPDATED));
            if (showProgress) {
                broadcastComplete(total, success, failed, "同步完成",
                        failureDetails);
            }
            syncing.set(false);
        }
    }

    private List<FaceImageInfo> fetchRemoteFaces() throws Exception {
        String json;
        try {
            json = EasyHttp.post(this)
                    .api(new AppListFaceSyncDataApi(ExhibitionTypeConfig.get(this)))
                    .execute(new ResponseClass<String>() {
                    });
        } catch (Throwable throwable) {
            throw new Exception(throwable);
        }
        Type type = new TypeToken<ApiResponse<List<FaceImageInfo>>>() {
        }.getType();
        ApiResponse<List<FaceImageInfo>> response = gson.fromJson(json, type);
        if (response == null || response.getCode() != 200) {
            throw new IOException(response == null ? "Empty response" : response.getMsg());
        }
        return response.getData();
    }

    private boolean shouldSkip(FaceImageInfo item, FaceSyncRecord existing) {
        if (existing == null || !existing.isSynced()) {
            return false;
        }
        if (!TextUtils.equals(existing.faceImgUrl, item.getFaceImgUrl())
                || TextUtils.isEmpty(existing.localImagePath)) {
            return false;
        }
        File localImage = new File(existing.localImagePath);
        return localImage.isFile();
    }

    /**
     * 前 3 次自动同步正常执行。
     * 第 4 次开始跳过下载、feature 提取和入库。
     * URL 改变或同步成功会清零。
     * 手动同步通过 !manualSync 判断绕过上限。
     */
    private boolean shouldSkipAfterRepeatedFailures(
            FaceImageInfo item, FaceSyncRecord existing) {
        return existing != null
                && existing.syncStatus == FaceSyncRecord.SYNC_FAILED
                && existing.syncFailureCount >= MAX_AUTOMATIC_FAILURES
                && TextUtils.equals(existing.faceImgUrl, item.getFaceImgUrl());
//        if (existing == null
//                || existing.syncStatus != FaceSyncRecord.SYNC_FAILED
//                || existing.syncFailureCount < MAX_AUTOMATIC_FAILURES
//                || !TextUtils.equals(existing.faceImgUrl, item.getFaceImgUrl())) {
//            return false;
//        } else if (existing.syncStatus == FaceSyncRecord.SYNC_FAILED
//                && existing.syncFailureCount >= MAX_AUTOMATIC_FAILURES
//                && TextUtils.equals(existing.faceImgUrl, item.getFaceImgUrl())) {
//            return true;
//        }
//
//        try {
//            return FaceSearchFeatureManger.getInstance(this)
//                    .queryFaceFeatureByID(item.getFaceID()) != null;
//        } catch (Exception e) {
//            Log.w(TAG, "Unable to verify existing face feature: "
//                    + item.getFaceID(), e);
//            return false;
//        }
    }

    private void syncOneFace(FaceImageInfo item, FaceSyncDatabase db) throws Exception {
        FaceSyncRecord existing = db.getFace(item.getFaceID());
        if (existing != null && existing.isSynced()
                && !TextUtils.equals(existing.faceImgUrl, item.getFaceImgUrl())) {
            FaceSearchFeatureManger.getInstance(this).deleteFaceFaceFeature(item.getFaceID());
            if (!TextUtils.isEmpty(existing.localImagePath)) {
                // Best effort; the file may have already been replaced by SDK save.
                new File(existing.localImagePath).delete();
            }
        }

        File sourceFile = downloadFaceImage(item);
        Bitmap originBitmap = decodeSampledBitmap(sourceFile, MAX_IMAGE_SIZE, MAX_IMAGE_SIZE);
        if (originBitmap == null) {
            throw new IOException("图片解码失败");
        }

        ExtractResult extractResult = extractFeature(item, originBitmap);
        long updateTime = System.currentTimeMillis();
        FaceSearchFeature feature = new FaceSearchFeature(
                item.getFaceID(),
                item.getFaceName(),
                FACE_GROUP,
                extractResult.faceFeature,
                updateTime);
        int inserted = FaceSearchFeatureManger.getInstance(this)
                .insertFeatures(Collections.singletonList(feature));
        if (inserted <= 0) {
            throw new IOException("人脸特征入库失败");
        }

        FaceAISDKEngine.getInstance(this).saveCroppedFaceImage(
                extractResult.croppedBitmap,
                FaceSDKConfig.CACHE_SEARCH_FACE_DIR,
                item.getFaceID());
        String localPath = FaceSDKConfig.CACHE_SEARCH_FACE_DIR + item.getFaceID();
        db.markSynced(item.getFaceID(), item.getFaceName(), item.getFaceImgUrl(),
                localPath, updateTime);
        recycle(extractResult.croppedBitmap);
    }

    private File downloadFaceImage(FaceImageInfo item) throws Exception {
        File directory = new File(getFilesDir(), SOURCE_IMAGE_DIR);
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IOException("无法创建图片缓存目录");
        }
        File target = new File(directory,
                safeFileName(item.getFaceID()) + findImageExtension(item.getFaceImgUrl()));
        File temp = new File(target.getAbsolutePath() + ".download");
        if (temp.exists() && !temp.delete()) {
            throw new IOException("无法清理临时下载文件");
        }

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Throwable> errorRef = new AtomicReference<>();
        EasyHttp.download(this)
                .method(HttpMethod.GET)
                .url(item.getFaceImgUrl())
                .file(temp)
                .listener(new OnDownloadListener() {
                    @Override
                    public void onDownloadProgressChange(@NonNull File file, int progress) {
                    }

                    @Override
                    public void onDownloadSuccess(@NonNull File file) {
                        latch.countDown();
                    }

                    @Override
                    public void onDownloadFail(@NonNull File file, @NonNull Throwable throwable) {
                        errorRef.set(throwable);
                        latch.countDown();
                    }
                })
                .start();

        if (!latch.await(60, TimeUnit.SECONDS)) {
            throw new IOException("图片下载超时");
        }
        Throwable error = errorRef.get();
        if (error != null) {
            throw new IOException("图片下载失败: " + error.getMessage(), error);
        }
        if (!temp.isFile()) {
            throw new IOException("图片下载文件不存在");
        }
        if (target.exists() && !target.delete()) {
            throw new IOException("无法替换旧图片");
        }
        if (!temp.renameTo(target)) {
            throw new IOException("无法保存下载图片");
        }
        return target;
    }

    private ExtractResult extractFeature(FaceImageInfo item, Bitmap originBitmap) throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<ExtractResult> resultRef = new AtomicReference<>();
        AtomicReference<String> errorRef = new AtomicReference<>();
        Image2FaceFeature.getInstance(this).getFaceFeatureByBitmap(
                originBitmap,
                item.getFaceID(),
                new Image2FaceFeature.Callback() {
                    @Override
                    public void onSuccess(@NotNull Bitmap croppedBitmap,
                                          @NotNull String faceID,
                                          @NotNull String faceFeature) {
                        recycle(originBitmap);
                        resultRef.set(new ExtractResult(croppedBitmap, faceFeature));
                        latch.countDown();
                    }

                    @Override
                    public void onFailed(@NotNull String msg) {
                        recycle(originBitmap);
                        errorRef.set(msg);
                        latch.countDown();
                    }
                });
        if (!latch.await(30, TimeUnit.SECONDS)) {
            recycle(originBitmap);
            throw new IOException("人脸特征提取超时");
        }
        ExtractResult result = resultRef.get();
        if (result == null) {
            throw new IOException("人脸特征提取失败: " + errorRef.get());
        }
        return result;
    }

    private Bitmap decodeSampledBitmap(File file, int reqWidth, int reqHeight) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream input = new FileInputStream(file)) {
            BitmapFactory.decodeStream(input, null, options);
        }
        if (options.outWidth <= 0 || options.outHeight <= 0) {
            return null;
        }
        options.inSampleSize = calculateInSampleSize(options, reqWidth, reqHeight);
        options.inJustDecodeBounds = false;
        options.inPreferredConfig = Bitmap.Config.RGB_565;
        try (InputStream input = new FileInputStream(file)) {
            Bitmap bitmap = BitmapFactory.decodeStream(input, null, options);
            return applyExifOrientation(file, bitmap);
        }
    }

    private Bitmap applyExifOrientation(File file, Bitmap bitmap) throws IOException {
        if (bitmap == null) {
            return null;
        }
        ExifInterface exifInterface = new ExifInterface(file.getAbsolutePath());
        int orientation = exifInterface.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL);
        Matrix matrix = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                matrix.setScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_180:
                matrix.setRotate(180f);
                break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                matrix.setScale(1f, -1f);
                break;
            case ExifInterface.ORIENTATION_TRANSPOSE:
                matrix.setRotate(90f);
                matrix.postScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_90:
                matrix.setRotate(90f);
                break;
            case ExifInterface.ORIENTATION_TRANSVERSE:
                matrix.setRotate(-90f);
                matrix.postScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_270:
                matrix.setRotate(-90f);
                break;
            default:
                return bitmap;
        }
        Bitmap transformed = Bitmap.createBitmap(bitmap, 0, 0,
                bitmap.getWidth(), bitmap.getHeight(), matrix, true);
        if (transformed != bitmap && !bitmap.isRecycled()) {
            bitmap.recycle();
        }
        return transformed;
    }

    private int calculateInSampleSize(BitmapFactory.Options options, int reqWidth, int reqHeight) {
        int inSampleSize = 1;
        int halfHeight = options.outHeight / 2;
        int halfWidth = options.outWidth / 2;
        while (halfHeight / inSampleSize >= reqHeight
                && halfWidth / inSampleSize >= reqWidth) {
            inSampleSize *= 2;
        }
        return inSampleSize;
    }

    private void broadcastProgress(int total, int current, int success,
                                   int failed, String message,
                                   List<String> failureDetails) {
        Intent intent = new Intent(ACTION_SYNC_PROGRESS);
        intent.putExtra(EXTRA_TOTAL, total);
        intent.putExtra(EXTRA_CURRENT, current);
        intent.putExtra(EXTRA_SUCCESS, success);
        intent.putExtra(EXTRA_FAILED, failed);
        intent.putExtra(EXTRA_MESSAGE, message);
        intent.putStringArrayListExtra(EXTRA_FAILURE_DETAILS,
                new ArrayList<>(failureDetails));
        LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
    }

    private void broadcastComplete(int total, int success, int failed, String message,
                                   List<String> failureDetails) {
        Intent intent = new Intent(ACTION_SYNC_COMPLETE);
        intent.putExtra(EXTRA_TOTAL, total);
        intent.putExtra(EXTRA_SUCCESS, success);
        intent.putExtra(EXTRA_FAILED, failed);
        intent.putExtra(EXTRA_MESSAGE, message);
        intent.putStringArrayListExtra(EXTRA_FAILURE_DETAILS,
                new ArrayList<>(failureDetails));
        LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
    }

    private String getValidationError(FaceImageInfo item) {
        if (item == null) {
            return getString(R.string.sync_error_empty_record);
        }
        if (TextUtils.isEmpty(item.getFaceID())) {
            return getString(R.string.sync_error_empty_user_id);
        }
        if (TextUtils.isEmpty(item.getFaceImgUrl())) {
            return getString(R.string.sync_error_empty_image_url);
        }
        return null;
    }

    private String formatFailureDetail(FaceImageInfo item, String error) {
        String faceID = item == null ? null : item.getFaceID();
        String faceName = item == null ? null : item.getFaceName();
        return getString(R.string.sync_failure_detail,
                displayValue(faceID),
                displayValue(faceName),
                displayValue(error));
    }

    private String getErrorMessage(Throwable throwable) {
        if (throwable == null || TextUtils.isEmpty(throwable.getMessage())) {
            return getString(R.string.sync_unknown_error);
        }
        return throwable.getMessage();
    }

    private String displayValue(String value) {
        if (TextUtils.isEmpty(value)) {
            return "-";
        }
        return value.replace('\n', ' ').replace('\r', ' ');
    }

    private String safeFileName(String value) {
        return value == null ? "unknown" : value.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private String findImageExtension(String url) {
        if (url == null) {
            return ".jpg";
        }
        String lowerUrl = url.toLowerCase(Locale.US);
        if (lowerUrl.contains(".png")) {
            return ".png";
        }
        if (lowerUrl.contains(".webp")) {
            return ".webp";
        }
        if (lowerUrl.contains(".jpeg")) {
            return ".jpeg";
        }
        return ".jpg";
    }

    private void recycle(Bitmap bitmap) {
        if (bitmap != null && !bitmap.isRecycled()) {
            bitmap.recycle();
        }
    }

    private static final class ExtractResult {
        final Bitmap croppedBitmap;
        final String faceFeature;

        ExtractResult(Bitmap croppedBitmap, String faceFeature) {
            this.croppedBitmap = croppedBitmap;
            this.faceFeature = faceFeature;
        }
    }
}
