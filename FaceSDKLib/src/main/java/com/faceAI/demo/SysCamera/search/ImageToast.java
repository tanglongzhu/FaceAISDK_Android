package com.faceAI.demo.SysCamera.search;

import static android.view.View.GONE;
import static android.view.View.VISIBLE;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.resource.bitmap.CenterCrop;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.faceAI.demo.R;
import com.faceAI.demo.base.utils.BitmapUtils;

public class ImageToast {

    /**
     * 接收 Base64 图 - (改名为 showBase64)
     */
    public Toast showBase64(Context context, String base64, String tips) {
        Bitmap bitmap = BitmapUtils.base64ToBitmap(base64);
        return showBitmap(context, bitmap, tips);
    }


    public Toast show(Context context, String tips) {
        return showBitmap(context, null, tips);
    }

    public Toast showBitmap(Context context, Bitmap bitmap, String tips) {
        return showBitmap(context, bitmap, tips, true);
    }


    public Toast showBitmap(Context context, Bitmap bitmap, String tips, boolean isSuccess) {
        Toast toast = new Toast(context);
        View view = View.inflate(context, R.layout.face_toast_tips, null);

        ImageView image = view.findViewById(R.id.toast_image);
        TextView title = view.findViewById(R.id.toast_title);
        TextView text = view.findViewById(R.id.toast_text);

        title.setVisibility(VISIBLE);
        if(!isSuccess){
            title.setVisibility(GONE);
            view.setBackgroundResource(R.drawable.circle_bar_bg_red);
        }

        if (bitmap == null) {
            image.setVisibility(GONE);
        } else {
            image.setVisibility(VISIBLE);
            Glide.with(context)
                    .load(bitmap)
                    .skipMemoryCache(true)
                    .diskCacheStrategy(DiskCacheStrategy.NONE)
                    .transform(new CenterCrop(), new RoundedCorners(10))
                    .into(image);
        }

        text.setText(tips);
        toast.setView(view);
        toast.setDuration(isSuccess?Toast.LENGTH_SHORT:Toast.LENGTH_LONG);
        toast.setGravity(Gravity.BOTTOM, 0, 166);
        toast.show();
        return toast;
    }

}