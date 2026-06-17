package com.bbh.expo.faceai.model;

public final class VerifyQueueRecord {
    public static final int STATUS_PENDING = 0;
    public static final int STATUS_UPLOADING = 1;
    public static final int STATUS_FAILED = 3;

    public long id;
    public String faceID;
    public String captureImagePath;
    public long timestamp;
    public int passStatus;
    public String deviceId;
    public float score;
    public float liveness;
    public int status;
    public int retryCount;
    public long nextRetryAt;
    public String lastError;
}
