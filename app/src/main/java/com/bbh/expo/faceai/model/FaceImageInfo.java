package com.bbh.expo.faceai.model;

import com.google.gson.annotations.SerializedName;

public class FaceImageInfo {

    @SerializedName("faceID")
    private String faceID;

    @SerializedName("faceImgUrl")
    private String faceImgUrl;

    @SerializedName("faceName")
    private String faceName;

    public String getFaceID() {
        return faceID;
    }

    public String getFaceImgUrl() {
        return faceImgUrl;
    }

    public String getFaceName() {
        return faceName;
    }
}
