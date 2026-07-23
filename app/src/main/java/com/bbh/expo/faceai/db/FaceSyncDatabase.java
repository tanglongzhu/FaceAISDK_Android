package com.bbh.expo.faceai.db;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.text.TextUtils;

import androidx.annotation.Nullable;

import com.bbh.expo.faceai.model.FaceImageInfo;
import com.bbh.expo.faceai.model.FaceSyncRecord;
import com.bbh.expo.faceai.model.VerifyQueueRecord;

import java.util.ArrayList;
import java.util.List;

public final class FaceSyncDatabase extends SQLiteOpenHelper {
    private static final String DB_NAME = "bbh_face_sync.db";
    private static final int DB_VERSION = 2;
    private static volatile FaceSyncDatabase instance;

    private static final String TABLE_FACE = "face_sync_state";
    private static final String TABLE_VERIFY = "verify_upload_queue";

    private FaceSyncDatabase(Context context) {
        super(context.getApplicationContext(), DB_NAME, null, DB_VERSION);
    }

    public static FaceSyncDatabase getInstance(Context context) {
        if (instance == null) {
            synchronized (FaceSyncDatabase.class) {
                if (instance == null) {
                    instance = new FaceSyncDatabase(context);
                }
            }
        }
        return instance;
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + TABLE_FACE + " ("
                + "face_id TEXT PRIMARY KEY,"
                + "face_name TEXT,"
                + "face_img_url TEXT,"
                + "local_image_path TEXT,"
                + "sync_status INTEGER DEFAULT 0,"
                + "verified_status INTEGER DEFAULT 0,"
                + "feature_update_time INTEGER DEFAULT 0,"
                + "verified_time INTEGER DEFAULT 0,"
                + "last_error TEXT,"
                + "updated_at INTEGER DEFAULT 0,"
                + "sync_failure_count INTEGER DEFAULT 0"
                + ")");
        db.execSQL("CREATE TABLE " + TABLE_VERIFY + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "face_id TEXT NOT NULL,"
                + "capture_image_path TEXT,"
                + "timestamp INTEGER,"
                + "pass_status INTEGER,"
                + "device_id TEXT,"
                + "score REAL,"
                + "liveness REAL,"
                + "status INTEGER DEFAULT 0,"
                + "retry_count INTEGER DEFAULT 0,"
                + "next_retry_at INTEGER DEFAULT 0,"
                + "last_error TEXT,"
                + "created_at INTEGER DEFAULT 0"
                + ")");
        db.execSQL("CREATE INDEX idx_verify_status_retry ON " + TABLE_VERIFY
                + "(status, next_retry_at)");
        db.execSQL("CREATE INDEX idx_verify_face ON " + TABLE_VERIFY + "(face_id)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE " + TABLE_FACE
                    + " ADD COLUMN sync_failure_count INTEGER DEFAULT 0");
        }
    }

    public synchronized void markRemotePending(FaceImageInfo info) {
        if (info == null || TextUtils.isEmpty(info.getFaceID())) {
            return;
        }
        FaceSyncRecord existing = getFace(info.getFaceID());
        ContentValues values = new ContentValues();
        values.put("face_id", info.getFaceID());
        values.put("face_name", info.getFaceName());
        values.put("face_img_url", info.getFaceImgUrl());
        values.put("sync_status", FaceSyncRecord.SYNC_PENDING);
        values.put("last_error", "");
        values.put("updated_at", System.currentTimeMillis());
        values.put("sync_failure_count", existing != null
                && TextUtils.equals(existing.faceImgUrl, info.getFaceImgUrl())
                ? existing.syncFailureCount
                : 0);
        if (existing != null) {
            values.put("verified_status", existing.verifiedStatus);
            values.put("verified_time", existing.verifiedTime);
            values.put("local_image_path", existing.localImagePath);
            values.put("feature_update_time", existing.featureUpdateTime);
        }
        getWritableDatabase().insertWithOnConflict(
                TABLE_FACE, null, values, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public synchronized void markSynced(String faceID, String faceName, String faceImgUrl,
                                        String localImagePath, long featureUpdateTime) {
        ContentValues values = new ContentValues();
        values.put("face_id", faceID);
        values.put("face_name", faceName);
        values.put("face_img_url", faceImgUrl);
        values.put("local_image_path", localImagePath);
        values.put("sync_status", FaceSyncRecord.SYNCED);
        values.put("feature_update_time", featureUpdateTime);
        values.put("last_error", "");
        values.put("updated_at", System.currentTimeMillis());
        values.put("sync_failure_count", 0);

        FaceSyncRecord existing = getFace(faceID);
        if (existing != null) {
            values.put("verified_status", existing.verifiedStatus);
            values.put("verified_time", existing.verifiedTime);
        }
        getWritableDatabase().insertWithOnConflict(
                TABLE_FACE, null, values, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public synchronized void markSyncFailed(String faceID, String faceName,
                                            String faceImgUrl, String error) {
        ContentValues values = new ContentValues();
        values.put("face_id", faceID);
        values.put("face_name", faceName);
        values.put("face_img_url", faceImgUrl);
        values.put("sync_status", FaceSyncRecord.SYNC_FAILED);
        values.put("last_error", error);
        values.put("updated_at", System.currentTimeMillis());

        FaceSyncRecord existing = getFace(faceID);
        int failureCount = 1;
        if (existing != null && TextUtils.equals(existing.faceImgUrl, faceImgUrl)) {
            failureCount = existing.syncFailureCount == Integer.MAX_VALUE
                    ? Integer.MAX_VALUE
                    : existing.syncFailureCount + 1;
        }
        values.put("sync_failure_count", failureCount);
        if (existing != null) {
            values.put("verified_status", existing.verifiedStatus);
            values.put("verified_time", existing.verifiedTime);
            values.put("local_image_path", existing.localImagePath);
            values.put("feature_update_time", existing.featureUpdateTime);
        }
        getWritableDatabase().insertWithOnConflict(
                TABLE_FACE, null, values, SQLiteDatabase.CONFLICT_REPLACE);
    }

    @Nullable
    public synchronized FaceSyncRecord getFace(String faceID) {
        try (Cursor cursor = getReadableDatabase().query(
                TABLE_FACE, null, "face_id=?", new String[]{faceID},
                null, null, null)) {
            if (cursor.moveToFirst()) {
                return readFace(cursor);
            }
        }
        return null;
    }

    public synchronized List<FaceSyncRecord> getAllFaces() {
        List<FaceSyncRecord> records = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query(
                TABLE_FACE, null, null, null, null, null,
                "verified_status DESC, updated_at DESC")) {
            while (cursor.moveToNext()) {
                records.add(readFace(cursor));
            }
        }
        return records;
    }

    public synchronized List<FaceSyncRecord> getFaceSyncStates() {
        List<FaceSyncRecord> records = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query(
                TABLE_FACE, null, null, null, null, null,
                "updated_at DESC")) {
            while (cursor.moveToNext()) {
                records.add(readFace(cursor));
            }
        }
        return records;
    }

    public synchronized boolean isVerified(String faceID) {
        FaceSyncRecord record = getFace(faceID);
        return record != null && record.isVerified();
    }

    public synchronized void markVerified(String faceID, long verifiedTime) {
        ContentValues values = new ContentValues();
        values.put("verified_status", 1);
        values.put("verified_time", verifiedTime);
        values.put("updated_at", System.currentTimeMillis());
        getWritableDatabase().update(TABLE_FACE, values, "face_id=?", new String[]{faceID});
    }

    public synchronized boolean hasActiveVerify(String faceID) {
        String selection = "face_id=? AND status IN (?,?,?)";
        String[] args = {
                faceID,
                String.valueOf(VerifyQueueRecord.STATUS_PENDING),
                String.valueOf(VerifyQueueRecord.STATUS_UPLOADING),
                String.valueOf(VerifyQueueRecord.STATUS_FAILED)
        };
        try (Cursor cursor = getReadableDatabase().query(
                TABLE_VERIFY, new String[]{"id"}, selection, args,
                null, null, "created_at DESC", "1")) {
            return cursor.moveToFirst();
        }
    }

    public synchronized long enqueueVerify(String faceID, String captureImagePath,
                                           long timestamp, int passStatus,
                                           String deviceId, float score, float liveness) {
        ContentValues values = new ContentValues();
        values.put("face_id", faceID);
        values.put("capture_image_path", captureImagePath);
        values.put("timestamp", timestamp);
        values.put("pass_status", passStatus);
        values.put("device_id", deviceId);
        values.put("score", score);
        values.put("liveness", liveness);
        values.put("status", VerifyQueueRecord.STATUS_PENDING);
        values.put("retry_count", 0);
        values.put("next_retry_at", 0);
        values.put("last_error", "");
        values.put("created_at", System.currentTimeMillis());
        return getWritableDatabase().insert(TABLE_VERIFY, null, values);
    }

    public synchronized List<VerifyQueueRecord> getPendingVerifyRecords(long now, int limit) {
        List<VerifyQueueRecord> records = new ArrayList<>();
        String selection = "(status=? OR status=?) AND next_retry_at<=?";
        String[] args = {
                String.valueOf(VerifyQueueRecord.STATUS_PENDING),
                String.valueOf(VerifyQueueRecord.STATUS_FAILED),
                String.valueOf(now)
        };
        try (Cursor cursor = getReadableDatabase().query(
                TABLE_VERIFY, null, selection, args, null, null,
                "created_at ASC", String.valueOf(limit))) {
            while (cursor.moveToNext()) {
                records.add(readVerify(cursor));
            }
        }
        return records;
    }

    public synchronized void markUploading(long id) {
        ContentValues values = new ContentValues();
        values.put("status", VerifyQueueRecord.STATUS_UPLOADING);
        getWritableDatabase().update(TABLE_VERIFY, values, "id=?",
                new String[]{String.valueOf(id)});
    }

    public synchronized void markUploadSuccess(long id, String faceID, long verifiedTime) {
        markVerified(faceID, verifiedTime);
        getWritableDatabase().delete(TABLE_VERIFY, "id=?", new String[]{String.valueOf(id)});
    }

    public synchronized void markUploadFailed(long id, int retryCount, String error) {
        long delay = Math.min(10 * 60_000L,
                (1L << Math.min(retryCount, 5)) * 30_000L);
        ContentValues values = new ContentValues();
        values.put("status", VerifyQueueRecord.STATUS_FAILED);
        values.put("retry_count", retryCount);
        values.put("next_retry_at", System.currentTimeMillis() + delay);
        values.put("last_error", error);
        getWritableDatabase().update(TABLE_VERIFY, values, "id=?",
                new String[]{String.valueOf(id)});
    }

    public synchronized void deleteFace(String faceID) {
        getWritableDatabase().delete(TABLE_FACE, "face_id=?", new String[]{faceID});
        getWritableDatabase().delete(TABLE_VERIFY, "face_id=?", new String[]{faceID});
    }

    public synchronized void clearAllData() {
        SQLiteDatabase db = getWritableDatabase();
        db.delete(TABLE_VERIFY, null, null);
        db.delete(TABLE_FACE, null, null);
    }

    private FaceSyncRecord readFace(Cursor cursor) {
        FaceSyncRecord record = new FaceSyncRecord();
        record.faceID = cursor.getString(cursor.getColumnIndexOrThrow("face_id"));
        record.faceName = cursor.getString(cursor.getColumnIndexOrThrow("face_name"));
        record.faceImgUrl = cursor.getString(cursor.getColumnIndexOrThrow("face_img_url"));
        record.localImagePath = cursor.getString(cursor.getColumnIndexOrThrow("local_image_path"));
        record.syncStatus = cursor.getInt(cursor.getColumnIndexOrThrow("sync_status"));
        record.verifiedStatus = cursor.getInt(cursor.getColumnIndexOrThrow("verified_status"));
        record.featureUpdateTime = cursor.getLong(cursor.getColumnIndexOrThrow("feature_update_time"));
        record.verifiedTime = cursor.getLong(cursor.getColumnIndexOrThrow("verified_time"));
        record.lastError = cursor.getString(cursor.getColumnIndexOrThrow("last_error"));
        record.updatedAt = cursor.getLong(cursor.getColumnIndexOrThrow("updated_at"));
        record.syncFailureCount =
                cursor.getInt(cursor.getColumnIndexOrThrow("sync_failure_count"));
        return record;
    }

    private VerifyQueueRecord readVerify(Cursor cursor) {
        VerifyQueueRecord record = new VerifyQueueRecord();
        record.id = cursor.getLong(cursor.getColumnIndexOrThrow("id"));
        record.faceID = cursor.getString(cursor.getColumnIndexOrThrow("face_id"));
        record.captureImagePath = cursor.getString(cursor.getColumnIndexOrThrow("capture_image_path"));
        record.timestamp = cursor.getLong(cursor.getColumnIndexOrThrow("timestamp"));
        record.passStatus = cursor.getInt(cursor.getColumnIndexOrThrow("pass_status"));
        record.deviceId = cursor.getString(cursor.getColumnIndexOrThrow("device_id"));
        record.score = cursor.getFloat(cursor.getColumnIndexOrThrow("score"));
        record.liveness = cursor.getFloat(cursor.getColumnIndexOrThrow("liveness"));
        record.status = cursor.getInt(cursor.getColumnIndexOrThrow("status"));
        record.retryCount = cursor.getInt(cursor.getColumnIndexOrThrow("retry_count"));
        record.nextRetryAt = cursor.getLong(cursor.getColumnIndexOrThrow("next_retry_at"));
        record.lastError = cursor.getString(cursor.getColumnIndexOrThrow("last_error"));
        return record;
    }
}
