package com.bbh.expo.faceai.http;

import androidx.annotation.NonNull;

import com.bbh.expo.faceai.BuildConfig;
import com.hjq.http.config.IHttpPostBodyStrategy;
import com.hjq.http.config.IRequestServer;
import com.hjq.http.model.RequestBodyType;

public final class AppRequestServer implements IRequestServer {
    public static final String HOST = BuildConfig.DEBUG
            ? "http://htb-api-test.bangbanghu.com.cn/"
            : "https://htb-api.bangbanghu.com.cn/";

    @NonNull
    @Override
    public String getHost() {
        return HOST;
    }

    @NonNull
    @Override
    public IHttpPostBodyStrategy getBodyType() {
        return RequestBodyType.JSON;
    }
}
