package com.reoitapp.inkremote;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.graphics.Path;
import android.os.Build;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.WindowManager;

/**
 * Isolated Android 7.0+ (API 24) AccessibilityService gesture dispatcher.
 */
public final class Api24GestureHelper {

    private static final String TAG = "InkRemoteGesture";

    private Api24GestureHelper() {
    }

    public static boolean dispatchTap(AccessibilityService service, boolean forward) {
        if (service == null || Build.VERSION.SDK_INT < 24) {
            return false;
        }
        return Api24Inner.tap(service, forward);
    }

    private static final class Api24Inner {
        static boolean tap(AccessibilityService service, boolean forward) {
            try {
                DisplayMetrics dm = new DisplayMetrics();
                WindowManager wm = (WindowManager) service.getSystemService(Context.WINDOW_SERVICE);
                if (wm != null && wm.getDefaultDisplay() != null) {
                    wm.getDefaultDisplay().getRealMetrics(dm);
                } else {
                    dm = service.getResources().getDisplayMetrics();
                }
                int w = Math.max(200, dm.widthPixels);
                int h = Math.max(200, dm.heightPixels);
                float x = forward ? (w * 0.88f) : (w * 0.12f);
                float y = h * 0.50f;

                Path path = new Path();
                path.moveTo(x, y);
                path.lineTo(x + 1f, y);
                GestureDescription.StrokeDescription stroke =
                        new GestureDescription.StrokeDescription(path, 0L, 60L);
                GestureDescription gesture = new GestureDescription.Builder()
                        .addStroke(stroke)
                        .build();
                return service.dispatchGesture(gesture, null, null);
            } catch (Throwable t) {
                Log.e(TAG, "dispatchGesture failed", t);
                return false;
            }
        }
    }
}
