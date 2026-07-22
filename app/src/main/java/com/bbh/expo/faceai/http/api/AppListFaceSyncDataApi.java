package com.bbh.expo.faceai.http.api;

import androidx.annotation.NonNull;

import com.hjq.http.annotation.HttpRename;
import com.hjq.http.config.IRequestApi;

public final class AppListFaceSyncDataApi implements IRequestApi {
    /** 展会类型（1 展会，2 房贸），必填。 */
    @HttpRename("exhibition_type")
    private final int exhibitionType;

    public AppListFaceSyncDataApi(int exhibitionType) {
        this.exhibitionType = exhibitionType;
    }

    @NonNull
    @Override
    public String getApi() {
        return "exhibition-api/data/appListFaceSyncData";
    }
}
