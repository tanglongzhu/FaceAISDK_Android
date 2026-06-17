package com.bbh.expo.faceai.utils;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;

import com.ai.face.core.engine.FaceAISDKEngine;
import com.ai.face.faceSearch.search.FaceSearchFeature;
import com.ai.face.faceSearch.search.FaceSearchFeatureManger;
import com.ai.face.faceSearch.search.Image2FaceFeature;
import com.bbh.expo.faceai.model.FaceImageInfo;
import com.bumptech.glide.Glide;
import com.bumptech.glide.request.FutureTarget;
import com.bumptech.glide.request.RequestOptions;
import com.faceAI.demo.FaceSDKConfig;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public final class FaceImageSyncUtils {
    private static final String TAG = "FaceImageSyncUtils";
    private static final String SOURCE_IMAGE_DIR = "FaceAI/SyncSource";
    private static final String FACE_GROUP = "demo";
    private static final int DOWNLOAD_TIMEOUT_MS = 30_000;
    private static final int MAX_DOWNLOAD_BYTES = 15 * 1024 * 1024;
    private static final long INSERT_CONFIRM_TIMEOUT_MS = 5_000L;
    private static final long INSERT_CONFIRM_INTERVAL_MS = 50L;

    private FaceImageSyncUtils() {
    }

    public interface Callback {
        void onComplete(int successCount, int failureCount);
    }

    public static void sync(@NonNull Context context,
                            @NonNull List<FaceImageInfo> faceImages,
                            @NonNull Callback callback) {
        Context appContext = context.getApplicationContext();
        List<FaceImageInfo> items = new ArrayList<>(faceImages);
        if (items.isEmpty()) {
            postResult(callback, 0, 0);
            return;
        }

        int concurrency = calculateConcurrency();
        int maxImageSize = calculateMaxImageSize();
        ExecutorService extractExecutor = Executors.newFixedThreadPool(concurrency);
        ExecutorService dbExecutor = Executors.newSingleThreadExecutor();
        Semaphore semaphore = new Semaphore(concurrency);
        AtomicInteger processedCount = new AtomicInteger();
        AtomicInteger extractionFailureCount = new AtomicInteger();
        List<FaceSearchFeature> features =
                Collections.synchronizedList(new ArrayList<>());

        for (FaceImageInfo item : items) {
            extractExecutor.execute(() -> processImage(
                    appContext,
                    item,
                    maxImageSize,
                    semaphore,
                    processedCount,
                    extractionFailureCount,
                    features,
                    items.size(),
                    dbExecutor,
                    callback
            ));
        }
        extractExecutor.shutdown();
    }

    private static void processImage(Context context,
                                     FaceImageInfo item,
                                     int maxImageSize,
                                     Semaphore semaphore,
                                     AtomicInteger processedCount,
                                     AtomicInteger extractionFailureCount,
                                     List<FaceSearchFeature> features,
                                     int totalCount,
                                     ExecutorService dbExecutor,
                                     Callback callback) {
        boolean acquired = false;
        try {
            semaphore.acquire();
            acquired = true;

            if (!isValid(item)) {
                Log.e(TAG, "Invalid face image data");
                completeOne(false, semaphore, processedCount, extractionFailureCount,
                        features, totalCount, dbExecutor, context, callback);
                return;
            }

            File imageFile = downloadImage(context, item);
            Bitmap originBitmap = decodeSampledBitmap(
                    imageFile, maxImageSize, maxImageSize);
            if (originBitmap == null) {
                throw new IOException("Unable to decode " + imageFile.getAbsolutePath());
            }

            AtomicBoolean callbackHandled = new AtomicBoolean();
            try {
                Image2FaceFeature.getInstance(context).getFaceFeatureByBitmap(
                        originBitmap,
                        item.getFaceID(),
                        new Image2FaceFeature.Callback() {
                            @Override
                            public void onSuccess(@NonNull Bitmap croppedBitmap,
                                                  @NonNull String faceID,
                                                  @NonNull String faceFeature) {
                                if (!callbackHandled.compareAndSet(false, true)) {
                                    return;
                                }
                                try {
                                    FaceAISDKEngine.getInstance(context)
                                            .saveCroppedFaceImage(
                                                    croppedBitmap,
                                                    FaceSDKConfig.CACHE_SEARCH_FACE_DIR,
                                                    item.getFaceID());
                                    features.add(new FaceSearchFeature(
                                            item.getFaceID(),
                                            item.getFaceName(),
                                            FACE_GROUP,
                                            faceFeature,
                                            System.currentTimeMillis()));
                                    completeOne(true, semaphore, processedCount,
                                            extractionFailureCount, features, totalCount,
                                            dbExecutor, context, callback);
                                } catch (Exception e) {
                                    Log.e(TAG, "Save face data failed: "
                                            + item.getFaceID(), e);
                                    completeOne(false, semaphore, processedCount,
                                            extractionFailureCount, features, totalCount,
                                            dbExecutor, context, callback);
                                } finally {
                                    recycle(croppedBitmap);
                                    if (croppedBitmap != originBitmap) {
                                        recycle(originBitmap);
                                    }
                                }
                            }

                            @Override
                            public void onFailed(@NonNull String msg) {
                                if (!callbackHandled.compareAndSet(false, true)) {
                                    return;
                                }
                                Log.e(TAG, "Extract face feature failed: "
                                        + item.getFaceID() + ", " + msg);
                                recycle(originBitmap);
                                completeOne(false, semaphore, processedCount,
                                        extractionFailureCount, features, totalCount,
                                        dbExecutor, context, callback);
                            }
                        });
            } catch (Exception e) {
                recycle(originBitmap);
                throw e;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (acquired) {
                completeOne(false, semaphore, processedCount, extractionFailureCount,
                        features, totalCount, dbExecutor, context, callback);
            } else {
                extractionFailureCount.incrementAndGet();
                finishIfNeeded(processedCount, features, totalCount, dbExecutor,
                        context, callback, extractionFailureCount);
            }
        } catch (Exception e) {
            Log.e(TAG, "Process face image failed: "
                    + (item == null ? "null" : item.getFaceID()), e);
            if (acquired) {
                completeOne(false, semaphore, processedCount, extractionFailureCount,
                        features, totalCount, dbExecutor, context, callback);
            }
        }
    }

    private static void completeOne(boolean success,
                                    Semaphore semaphore,
                                    AtomicInteger processedCount,
                                    AtomicInteger extractionFailureCount,
                                    List<FaceSearchFeature> features,
                                    int totalCount,
                                    ExecutorService dbExecutor,
                                    Context context,
                                    Callback callback) {
        if (!success) {
            extractionFailureCount.incrementAndGet();
        }
        semaphore.release();
        finishIfNeeded(processedCount, features, totalCount, dbExecutor,
                context, callback, extractionFailureCount);
    }

    private static void finishIfNeeded(AtomicInteger processedCount,
                                       List<FaceSearchFeature> features,
                                       int totalCount,
                                       ExecutorService dbExecutor,
                                       Context context,
                                       Callback callback,
                                       AtomicInteger extractionFailureCount) {
        if (processedCount.incrementAndGet() != totalCount) {
            return;
        }

        List<FaceSearchFeature> finalFeatures;
        synchronized (features) {
            finalFeatures = new ArrayList<>(features);
        }

        dbExecutor.execute(() -> {
            int successCount = 0;
            int failureCount = extractionFailureCount.get();
            try {
                if (!finalFeatures.isEmpty()) {
                    int insertedCount = FaceSearchFeatureManger.getInstance(context)
                            .insertFeatures(finalFeatures);
                    int acceptedCount = Math.max(0,
                            Math.min(insertedCount, finalFeatures.size()));
                    successCount = waitForInsertedFeatures(
                            context, finalFeatures, acceptedCount);
                    failureCount += finalFeatures.size() - successCount;
                }
            } catch (Exception e) {
                Log.e(TAG, "Batch insert face features failed", e);
                failureCount += finalFeatures.size();
            } finally {
                postResult(callback, successCount, failureCount);
                dbExecutor.shutdown();
            }
        });
    }

    private static int waitForInsertedFeatures(Context context,
                                               List<FaceSearchFeature> features,
                                               int acceptedCount) {
        if (acceptedCount == 0) {
            return 0;
        }

        long deadline = System.currentTimeMillis() + INSERT_CONFIRM_TIMEOUT_MS;
        int confirmedCount;
        do {
            confirmedCount = 0;
            for (FaceSearchFeature feature : features) {
                FaceSearchFeature stored = FaceSearchFeatureManger.getInstance(context)
                        .queryFaceFeatureByID(feature.getFaceID());
                if (stored != null
                        && stored.getUpdateTime() == feature.getUpdateTime()) {
                    confirmedCount++;
                }
            }
            if (confirmedCount >= acceptedCount) {
                return acceptedCount;
            }
            try {
                Thread.sleep(INSERT_CONFIRM_INTERVAL_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        } while (System.currentTimeMillis() < deadline);

        Log.e(TAG, "Timed out waiting for face feature insert. Confirmed: "
                + confirmedCount + "/" + acceptedCount);
        return Math.min(confirmedCount, acceptedCount);
    }

    private static File downloadImage(Context context, FaceImageInfo item)
            throws IOException {
        File directory = new File(context.getFilesDir(), SOURCE_IMAGE_DIR);
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IOException("Unable to create " + directory.getAbsolutePath());
        }

        File target = new File(directory,
                safeFileName(item.getFaceID()) + findImageExtension(item.getFaceImgUrl()));
        File temporary = new File(target.getAbsolutePath() + ".download");
        if (temporary.exists() && !temporary.delete()) {
            throw new IOException("Unable to remove temporary file");
        }

        FutureTarget<File> downloadTarget = Glide.with(context)
                .downloadOnly()
                .load(item.getFaceImgUrl())
                .apply(new RequestOptions().timeout(DOWNLOAD_TIMEOUT_MS))
                .submit();
        try {
            File glideCacheFile = downloadTarget.get();
            if (glideCacheFile == null || !glideCacheFile.isFile()) {
                throw new IOException("Glide did not return a downloaded file");
            }
            if (glideCacheFile.length() > MAX_DOWNLOAD_BYTES) {
                throw new IOException("Image is too large: " + glideCacheFile.length());
            }

            try (InputStream input = new FileInputStream(glideCacheFile);
                 FileOutputStream output = new FileOutputStream(temporary)) {
                byte[] buffer = new byte[16 * 1024];
                int totalBytes = 0;
                int read;
                while ((read = input.read(buffer)) != -1) {
                    totalBytes += read;
                    if (totalBytes > MAX_DOWNLOAD_BYTES) {
                        throw new IOException("Image exceeds download limit");
                    }
                    output.write(buffer, 0, read);
                }
                output.flush();
            }

            if (target.exists() && !target.delete()) {
                throw new IOException("Unable to replace " + target.getName());
            }
            if (!temporary.renameTo(target)) {
                throw new IOException("Unable to finish " + target.getName());
            }
            return target;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Glide image download interrupted", e);
        } catch (ExecutionException e) {
            throw new IOException("Glide image download failed", e.getCause());
        } finally {
            Glide.with(context).clear(downloadTarget);
            if (temporary.exists() && !temporary.equals(target)) {
                temporary.delete();
            }
        }
    }

    private static Bitmap decodeSampledBitmap(File file, int reqWidth, int reqHeight)
            throws IOException {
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
            return BitmapFactory.decodeStream(input, null, options);
        }
    }

    private static int calculateInSampleSize(BitmapFactory.Options options,
                                             int reqWidth,
                                             int reqHeight) {
        int inSampleSize = 1;
        int halfHeight = options.outHeight / 2;
        int halfWidth = options.outWidth / 2;
        while (halfHeight / inSampleSize >= reqHeight
                && halfWidth / inSampleSize >= reqWidth) {
            inSampleSize *= 2;
        }
        return inSampleSize;
    }

    private static int calculateConcurrency() {
        long maxHeapMb = Runtime.getRuntime().maxMemory() / (1024 * 1024);
        if (maxHeapMb < 128) {
            return 1;
        }
        if (maxHeapMb < 256) {
            return 2;
        }
        return Math.min(Runtime.getRuntime().availableProcessors(), 4);
    }

    private static int calculateMaxImageSize() {
        long maxHeapMb = Runtime.getRuntime().maxMemory() / (1024 * 1024);
        if (maxHeapMb < 128) {
            return 640;
        }
        if (maxHeapMb < 256) {
            return 800;
        }
        return 1080;
    }

    private static boolean isValid(FaceImageInfo item) {
        return item != null
                && !TextUtils.isEmpty(item.getFaceID())
                && !TextUtils.isEmpty(item.getFaceImgUrl());
    }

    private static String safeFileName(String value) {
        return value.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private static String findImageExtension(String url) {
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

    private static void recycle(Bitmap bitmap) {
        if (bitmap != null && !bitmap.isRecycled()) {
            bitmap.recycle();
        }
    }

    private static void postResult(Callback callback, int successCount,
                                   int failureCount) {
        new Handler(Looper.getMainLooper()).post(
                () -> callback.onComplete(successCount, failureCount));
    }
}
