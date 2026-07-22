package com.bbh.expo.faceai.http;

import androidx.annotation.NonNull;

import com.hjq.http.config.IHttpPostBodyStrategy;
import com.hjq.http.config.IRequestServer;
import com.hjq.http.model.RequestBodyType;

public final class AppRequestServer implements IRequestServer {
    private final String host;

    public AppRequestServer(@NonNull String host) {
        this.host = host;
    }

    @NonNull
    @Override
    public String getHost() {
        return host;
    }

    @NonNull
    @Override
    public IHttpPostBodyStrategy getBodyType() {
        return RequestBodyType.JSON;
    }
}
