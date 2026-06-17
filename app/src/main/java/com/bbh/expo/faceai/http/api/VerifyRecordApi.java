package com.bbh.expo.faceai.http.api;

import androidx.annotation.NonNull;

import com.hjq.http.annotation.HttpRename;
import com.hjq.http.config.IRequestApi;

public final class VerifyRecordApi implements IRequestApi {
    @HttpRename("user_id")
    private final String userId;
    @HttpRename("face_img")
    private final String faceImg;
    private final long timestamp;
    @HttpRename("pass_status")
    private final int passStatus;
    @HttpRename("device_id")
    private final String deviceId;

    public VerifyRecordApi(String userId, String faceImg, long timestamp,
                           int passStatus, String deviceId) {
        this.userId = userId;
        this.faceImg = faceImg;
        this.timestamp = timestamp;
        this.passStatus = passStatus;
        this.deviceId = deviceId;
    }

    @NonNull
    @Override
    public String getApi() {
        return "exhibition-api/callback/verifyRecord";
    }
}
