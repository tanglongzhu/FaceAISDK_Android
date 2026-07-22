package com.bbh.expo.faceai.utils;

import android.app.AlertDialog;
import android.content.Context;

public final class ExhibitionTypeDialog {
    public interface OnTypeSelectedListener {
        void onTypeSelected(int exhibitionType);
    }

    private ExhibitionTypeDialog() {
    }

    public static void show(Context context, boolean cancelable,
                            OnTypeSelectedListener listener) {
        int currentType = ExhibitionTypeConfig.get(context);
        int[] selectedType = {currentType};
        String[] typeNames = {"展会", "房贸"};

        AlertDialog.Builder builder = new AlertDialog.Builder(context)
                .setTitle("请选择展会类型")
                .setSingleChoiceItems(typeNames, currentType - 1,
                        (dialog, which) -> selectedType[0] = which == 0
                                ? ExhibitionTypeConfig.TYPE_EXHIBITION
                                : ExhibitionTypeConfig.TYPE_HOUSE_TRADE)
                .setPositiveButton("确定", (dialog, which) ->
                        listener.onTypeSelected(selectedType[0]));
        if (cancelable) {
            builder.setNegativeButton("取消", null);
        }

        AlertDialog dialog = builder.create();
        dialog.setCancelable(cancelable);
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
    }
}
