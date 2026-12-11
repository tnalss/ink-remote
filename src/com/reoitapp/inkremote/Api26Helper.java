package com.reoitapp.inkremote;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;

/**
 * Isolated helpers for Android 6.0+ (API 23) and Android 8.0+ (API 26) APIs
 * so KitKat (API 19) Dalvik verifier never trips on unknown classes.
 */
public final class Api26Helper {

    private static final String CHANNEL_ID = "ink_remote_channel";

    private Api26Helper() {
    }

    public static boolean canWriteSettings(Context ctx) {
        if (Build.VERSION.SDK_INT < 23) {
            return true;
        }
        return Api23Inner.canWrite(ctx);
    }

    public static Notification buildForegroundNotification(Context ctx, String title, String sub, PendingIntent pi) {
        if (Build.VERSION.SDK_INT >= 26) {
            return Api26Inner.buildNotification(ctx, title, sub, pi);
        }
        return buildLegacyNotification(ctx, title, sub, pi);
    }

    @SuppressWarnings("deprecation")
    private static Notification buildLegacyNotification(Context ctx, String title, String sub, PendingIntent pi) {
        return new Notification.Builder(ctx)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle(title)
                .setContentText(sub)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }

    @SuppressWarnings("deprecation")
    public static void vibrateShort(Context ctx, long ms) {
        try {
            Vibrator v = (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null || !v.hasVibrator()) {
                return;
            }
            if (Build.VERSION.SDK_INT >= 26) {
                Api26Inner.vibrate(v, ms);
            } else {
                v.vibrate(ms);
            }
        } catch (Exception ignored) {
        }
    }

    private static final class Api23Inner {
        static boolean canWrite(Context ctx) {
            try {
                return Settings.System.canWrite(ctx);
            } catch (Throwable t) {
                return false;
            }
        }
    }

    private static final class Api26Inner {
        static Notification buildNotification(Context ctx, String title, String sub, PendingIntent pi) {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel ch = new NotificationChannel(
                        CHANNEL_ID, "InkRemote Server", NotificationManager.IMPORTANCE_LOW);
                ch.setDescription("InkRemote background page-turn server");
                nm.createNotificationChannel(ch);
            }
            return new Notification.Builder(ctx, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_launcher)
                    .setContentTitle(title)
                    .setContentText(sub)
                    .setContentIntent(pi)
                    .setOngoing(true)
                    .build();
        }

        static void vibrate(Vibrator v, long ms) {
            v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
        }
    }
}
