package com.example.brokerfi.common.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import com.example.brokerfi.R;

/**
 * 统一的黑白圆角 Toast，替代系统默认样式。
 */
public final class AppToast {

    private AppToast() {
    }

    public static void show(Context context, int resId) {
        show(context, context.getString(resId));
    }

    public static void show(Context context, CharSequence text) {
        show(context, text, Toast.LENGTH_SHORT);
    }

    public static void showLong(Context context, int resId) {
        show(context, context.getString(resId), Toast.LENGTH_LONG);
    }

    public static void showLong(Context context, CharSequence text) {
        show(context, text, Toast.LENGTH_LONG);
    }

    private static void show(Context context, CharSequence text, int duration) {
        if (context == null || text == null) {
            return;
        }
        View view = LayoutInflater.from(context)
                .inflate(R.layout.toast_design, null);
        TextView label = view.findViewById(R.id.toast_text);
        label.setText(text);

        Toast toast = new Toast(context.getApplicationContext());
        toast.setDuration(duration);
        toast.setView(view);
        int offset = (int) (96 * context.getResources().getDisplayMetrics().density + 0.5f);
        toast.setGravity(Gravity.BOTTOM, 0, offset);
        toast.show();
    }
}
