package com.bbh.expo.faceai.http.api;

import androidx.annotation.NonNull;

import com.bbh.expo.faceai.utils.ExhibitionTypeConfig;
import com.hjq.http.annotation.HttpRename;
import com.hjq.http.config.IRequestApi;

public final class AppListFaceSyncDataApi implements IRequestApi {
    /** 展会类型：1 展会，2 房贸。 */
    @HttpRename("exhibition_type")
    private final int exhibitionType;

    public AppListFaceSyncDataApi() {
        this(ExhibitionTypeConfig.TYPE_EXHIBITION);
    }

    public AppListFaceSyncDataApi(int exhibitionType) {
        this.exhibitionType = ExhibitionTypeConfig.normalize(exhibitionType);
    }

    @NonNull
    @Override
    public String getApi() {
        return "exhibition-api/data/appListFaceSyncData";
    }
}
