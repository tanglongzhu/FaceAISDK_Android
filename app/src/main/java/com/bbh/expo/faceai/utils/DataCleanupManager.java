package com.bbh.expo.faceai.utils;

import android.content.Context;

import com.bbh.expo.faceai.db.FaceSyncDatabase;
import com.faceAI.demo.FaceSDKConfig;

import java.io.File;

public final class DataCleanupManager {
    private DataCleanupManager() {
    }

    public static void clearAll(Context context) {
        Context appContext = context.getApplicationContext();
        FaceSDKConfig.clearAllFaceSearchData(appContext);
        FaceSyncDatabase.getInstance(appContext).clearAllData();
        deleteRecursively(new File(appContext.getFilesDir(), "FaceAI/SyncSource"));
        deleteRecursively(new File(appContext.getFilesDir(), "FaceAI/Captures"));
    }

    /**
     * Clears the local face library without discarding pending verification records or captures.
     */
    public static void clearFaceData(Context context) {
        Context appContext = context.getApplicationContext();
        FaceSDKConfig.clearAllFaceSearchData(appContext);
        FaceSyncDatabase.getInstance(appContext).clearFaceData();
        deleteRecursively(new File(appContext.getFilesDir(), "FaceAI/SyncSource"));
    }

    public static void deleteRecursively(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursively(child);
                }
            }
        }
        file.delete();
    }
}
