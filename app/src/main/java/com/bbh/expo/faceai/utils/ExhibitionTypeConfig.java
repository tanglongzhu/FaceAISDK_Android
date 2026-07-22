package com.bbh.expo.faceai.utils;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import com.bbh.expo.faceai.R;

public final class ExhibitionTypeConfig {
    public static final int TYPE_EXHIBITION = 1;
    public static final int TYPE_HOUSE_TRADE = 2;

    private static final String PREFERENCES_NAME = "FaceAISDK_SP";
    private static final String KEY_EXHIBITION_TYPE = "exhibition_type";

    private ExhibitionTypeConfig() {
    }

    public static int get(@NonNull Context context) {
        int type = preferences(context).getInt(KEY_EXHIBITION_TYPE, TYPE_EXHIBITION);
        return isValid(type) ? type : TYPE_EXHIBITION;
    }

    public static boolean save(@NonNull Context context, int type) {
        if (!isValid(type)) {
            throw new IllegalArgumentException("Unsupported exhibition type: " + type);
        }
        return preferences(context)
                .edit()
                .putInt(KEY_EXHIBITION_TYPE, type)
                .commit();
    }

    @NonNull
    public static String getDisplayName(@NonNull Context context, int type) {
        return context.getString(type == TYPE_HOUSE_TRADE
                ? R.string.activity_type_house_trade
                : R.string.activity_type_exhibition);
    }

    private static boolean isValid(int type) {
        return type == TYPE_EXHIBITION || type == TYPE_HOUSE_TRADE;
    }

    @NonNull
    private static SharedPreferences preferences(@NonNull Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE);
    }
}
