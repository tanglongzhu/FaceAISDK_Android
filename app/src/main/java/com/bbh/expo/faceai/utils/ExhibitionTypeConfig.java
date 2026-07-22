package com.bbh.expo.faceai.utils;

import android.content.Context;
import android.content.SharedPreferences;

public final class ExhibitionTypeConfig {
    public static final int TYPE_EXHIBITION = 1;
    public static final int TYPE_HOUSE_TRADE = 2;

    private static final String PREFERENCES_NAME = "FaceAISDK_SP";
    private static final String KEY_EXHIBITION_TYPE = "exhibition_type";

    private ExhibitionTypeConfig() {
    }

    public static int get(Context context) {
        SharedPreferences preferences = context.getApplicationContext()
                .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE);
        return normalize(preferences.getInt(KEY_EXHIBITION_TYPE, TYPE_EXHIBITION));
    }

    public static void save(Context context, int exhibitionType) {
        if (!isValid(exhibitionType)) {
            throw new IllegalArgumentException("Unsupported exhibition type: " + exhibitionType);
        }
        context.getApplicationContext()
                .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(KEY_EXHIBITION_TYPE, exhibitionType)
                .apply();
    }

    public static int normalize(int exhibitionType) {
        return isValid(exhibitionType) ? exhibitionType : TYPE_EXHIBITION;
    }

    public static boolean isValid(int exhibitionType) {
        return exhibitionType == TYPE_EXHIBITION || exhibitionType == TYPE_HOUSE_TRADE;
    }

    public static String getDisplayName(int exhibitionType) {
        return normalize(exhibitionType) == TYPE_HOUSE_TRADE ? "房贸" : "展会";
    }
}
