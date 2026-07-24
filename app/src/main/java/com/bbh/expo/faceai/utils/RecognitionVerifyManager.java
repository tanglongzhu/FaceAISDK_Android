package com.bbh.expo.faceai.utils;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.text.TextUtils;
import android.util.Log;

import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.bbh.expo.faceai.db.FaceSyncDatabase;
import com.bbh.expo.faceai.http.api.VerifyRecordApi;
import com.bbh.expo.faceai.model.VerifyQueueRecord;
import com.faceAI.demo.base.utils.BitmapUtils;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hjq.http.EasyHttp;
import com.hjq.http.lifecycle.ApplicationLifecycle;
import com.hjq.http.model.ResponseClass;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class RecognitionVerifyManager {
    public static final String ACTION_VERIFY_UPDATED =
            "com.bbh.expo.faceai.action.VERIFY_UPDATED";
    private static final String TAG = "RecognitionVerify";
    private static final String DEVICE_ID = "bbh_exhibition_app";
    private static final int PASS_STATUS = 0;
    private static final int CAPTURE_MAX_WIDTH = 480;
    private static final int CAPTURE_JPEG_QUALITY = 50;

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean uploading = new AtomicBoolean(false);
    private static final Set<String> inFlightFaces =
            Collections.newSetFromMap(new ConcurrentHashMap<>());

    private RecognitionVerifyManager() {
    }

    public static void verifyFace(Context context, String faceID, Bitmap sceneBitmap,
                                  float score, float liveness) {
        if (TextUtils.isEmpty(faceID) || sceneBitmap == null || sceneBitmap.isRecycled()) {
            return;
        }
        Context appContext = context.getApplicationContext();
        FaceSyncDatabase db = FaceSyncDatabase.getInstance(appContext);
        if (db.isVerified(faceID) || db.hasActiveVerify(faceID) || !inFlightFaces.add(faceID)) {
            return;
        }
        Bitmap captureSource = sceneBitmap.copy(Bitmap.Config.RGB_565, false);
        EXECUTOR.execute(() -> {
            try {
                long timestamp = System.currentTimeMillis();
                File capture = saveLowQualityCapture(appContext, faceID, captureSource, timestamp);
                db.enqueueVerify(faceID, capture.getAbsolutePath(), timestamp,
                        PASS_STATUS, DEVICE_ID, score, liveness);
                uploadPending(appContext);
            } catch (Exception e) {
                inFlightFaces.remove(faceID);
                Log.e(TAG, "Queue verify failed: " + faceID, e);
            } finally {
                if (!captureSource.isRecycled()) {
                    captureSource.recycle();
                }
            }
        });
    }

    public static void uploadPending(Context context) {
        Context appContext = context.getApplicationContext();
        if (!uploading.compareAndSet(false, true)) {
            return;
        }
        EXECUTOR.execute(() -> {
            try {
                FaceSyncDatabase db = FaceSyncDatabase.getInstance(appContext);
                List<VerifyQueueRecord> records =
                        db.getPendingVerifyRecords(System.currentTimeMillis(), 10);
                for (VerifyQueueRecord record : records) {
                    uploadOne(appContext, db, record);
                }
            } finally {
                uploading.set(false);
            }
        });
    }

    private static void uploadOne(Context context, FaceSyncDatabase db,
                                  VerifyQueueRecord record) {
        db.markUploading(record.id);
        try {
            String base64 = stripDataUrlPrefix(BitmapUtils.bitmapToBase64(record.captureImagePath));
            if (TextUtils.isEmpty(base64)) {
                throw new IllegalStateException("抓拍图 Base64 为空");
            }
            String responseJson = EasyHttp.post(ApplicationLifecycle.getInstance())
                    .api(new VerifyRecordApi(
                            record.faceID,
                            base64,
                            record.timestamp,
                            record.passStatus,
                            record.deviceId))
                    .execute(new ResponseClass<String>() {});
            JsonObject object = JsonParser.parseString(responseJson).getAsJsonObject();
            int code = object.has("code") ? object.get("code").getAsInt() : -1;
            if (code != 0) {
                throw new IllegalStateException("核销失败 code=" + code);
            }
            db.markUploadSuccess(record.id, record.faceID, System.currentTimeMillis());
            inFlightFaces.remove(record.faceID);
            new File(record.captureImagePath).delete();
            LocalBroadcastManager.getInstance(context)
                    .sendBroadcast(new Intent(ACTION_VERIFY_UPDATED));
        } catch (Throwable throwable) {
            db.markUploadFailed(record.id, record.retryCount + 1, throwable.getMessage());
            inFlightFaces.remove(record.faceID);
            Log.e(TAG, "Verify upload failed: " + record.faceID, throwable);
        }
    }

    private static File saveLowQualityCapture(Context context, String faceID,
                                              Bitmap bitmap, long timestamp) throws Exception {
        File directory = new File(context.getFilesDir(), "FaceAI/Captures");
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IllegalStateException("无法创建抓拍目录");
        }
        File file = new File(directory, safeFileName(faceID) + "_" + timestamp + ".jpg");
        Bitmap scaled = scaleBitmap(bitmap, CAPTURE_MAX_WIDTH);
        try (FileOutputStream output = new FileOutputStream(file)) {
            if (!scaled.compress(Bitmap.CompressFormat.JPEG, CAPTURE_JPEG_QUALITY, output)) {
                throw new IllegalStateException("抓拍图压缩失败");
            }
        } finally {
            if (scaled != bitmap && !scaled.isRecycled()) {
                scaled.recycle();
            }
        }
        return file;
    }

    private static Bitmap scaleBitmap(Bitmap bitmap, int maxWidth) {
        if (bitmap.getWidth() <= maxWidth) {
            return bitmap;
        }
        float scale = maxWidth / (float) bitmap.getWidth();
        Matrix matrix = new Matrix();
        matrix.postScale(scale, scale);
        return Bitmap.createBitmap(bitmap, 0, 0,
                bitmap.getWidth(), bitmap.getHeight(), matrix, true);
    }

    private static String safeFileName(String value) {
        return value == null ? "unknown" : value.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private static String stripDataUrlPrefix(String value) {
        if (value == null) {
            return "";
        }
        int commaIndex = value.indexOf(',');
        if (commaIndex >= 0 && commaIndex + 1 < value.length()) {
            return value.substring(commaIndex + 1);
        }
        return value;
    }
}
