package com.bbh.expo.faceai.http.api;

import androidx.annotation.NonNull;

import com.hjq.http.config.IRequestApi;

public final class AppListFaceSyncDataApi implements IRequestApi {
    @NonNull
    @Override
    public String getApi() {
        return "exhibition-api/data/appListFaceSyncData";
    }
}
