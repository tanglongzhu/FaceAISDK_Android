package com.bbh.expo.faceai.http;

import androidx.annotation.NonNull;

import com.google.gson.Gson;
import com.hjq.http.EasyLog;
import com.hjq.http.config.IRequestHandler;
import com.hjq.http.exception.HttpException;
import com.hjq.http.exception.ResponseException;
import com.hjq.http.request.HttpRequest;

import java.io.IOException;
import java.lang.reflect.Type;

import okhttp3.Response;
import okhttp3.ResponseBody;

public final class AppRequestHandler implements IRequestHandler {
    private final Gson gson = new Gson();

    @NonNull
    @Override
    public Object requestSuccess(@NonNull HttpRequest<?> httpRequest,
                                 @NonNull Response response,
                                 @NonNull Type type) throws Throwable {
        if (!response.isSuccessful()) {
            throw new ResponseException(response.code() + " " + response.message(), response);
        }
        ResponseBody body = response.body();
        if (body == null) {
            throw new IOException("Empty response body");
        }
        String text = body.string();
        EasyLog.printJson(httpRequest, text);
        if (String.class.equals(type)) {
            return text;
        }
        return gson.fromJson(text, type);
    }

    @NonNull
    @Override
    public Throwable requestFail(@NonNull HttpRequest<?> httpRequest, @NonNull Throwable e) {
        if (e instanceof HttpException) {
            return e;
        }
        return new HttpException(e.getMessage(), e);
    }
}
