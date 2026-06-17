package com.bbh.expo.faceai.model;

import com.google.gson.annotations.SerializedName;

public class FaceImageInfo {

    @SerializedName(value = "faceID", alternate = {"user_id"})
    private String faceID;

    @SerializedName(value = "faceImgUrl", alternate = {"face_img_url"})
    private String faceImgUrl;

    @SerializedName(value = "faceName", alternate = {"user_name"})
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
