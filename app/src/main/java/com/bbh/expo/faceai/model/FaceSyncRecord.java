package com.bbh.expo.faceai.model;

public final class FaceSyncRecord {
    public static final int SYNC_PENDING = 0;
    public static final int SYNCED = 1;
    public static final int SYNC_FAILED = 2;

    public String faceID;
    public String faceName;
    public String faceImgUrl;
    public String localImagePath;
    public int syncStatus;
    public int verifiedStatus;
    public long featureUpdateTime;
    public long verifiedTime;
    public String lastError;
    public long updatedAt;
    public int syncFailureCount;

    public boolean isSynced() {
        return syncStatus == SYNCED;
    }

    public boolean isVerified() {
        return verifiedStatus == 1;
    }
}
