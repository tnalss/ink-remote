package com.reoitapp.inkremote;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.Insets;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;

/**
 * Isolated helpers for Android 5.0+ (API 20) through Android 15+ (API 35)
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

    public static void startForegroundServiceCompat(Context ctx, Intent intent) {
        if (Build.VERSION.SDK_INT >= 26) {
            Api26Inner.startFgService(ctx, intent);
        } else {
            ctx.startService(intent);
        }
    }

    public static void startForegroundConnectedDevice(Service svc, int id, Notification notif) {
        if (Build.VERSION.SDK_INT >= 29) {
            Api29Inner.startFgConnectedDevice(svc, id, notif);
        } else {
            svc.startForeground(id, notif);
        }
    }

    public static void registerReceiverNotExported(Context ctx, BroadcastReceiver receiver, IntentFilter filter) {
        if (Build.VERSION.SDK_INT >= 33) {
            Api33Inner.registerNotExported(ctx, receiver, filter);
        } else {
            ctx.registerReceiver(receiver, filter);
        }
    }

    public static void applySystemBarInsets(final View root, final int baseLeft, final int baseTop, final int baseRight, final int baseBottom) {
        if (Build.VERSION.SDK_INT >= 20) {
            Api20InsetsInner.apply(root, baseLeft, baseTop, baseRight, baseBottom);
        }
    }

    public static void applySystemBarAppearance(Activity act, boolean lightBg) {
        if (Build.VERSION.SDK_INT >= 23) {
            Api23Inner.applyStatusBar(act, lightBg);
        }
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

    private static final class Api20InsetsInner {
        @SuppressWarnings("deprecation")
        static void apply(final View root, final int baseLeft, final int baseTop, final int baseRight, final int baseBottom) {
            root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override
                public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                    int l = 0;
                    int t = 0;
                    int r = 0;
                    int b = 0;
                    if (Build.VERSION.SDK_INT >= 30) {
                        Insets sys = Api30InsetsInner.getInsets(insets);
                        if (sys != null) {
                            l = sys.left;
                            t = sys.top;
                            r = sys.right;
                            b = sys.bottom;
                        }
                    } else {
                        l = insets.getSystemWindowInsetLeft();
                        t = insets.getSystemWindowInsetTop();
                        r = insets.getSystemWindowInsetRight();
                        b = insets.getSystemWindowInsetBottom();
                    }
                    v.setPadding(baseLeft + l, baseTop + t, baseRight + r, baseBottom + b);
                    return insets;
                }
            });
            root.requestApplyInsets();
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

        @SuppressWarnings("deprecation")
        static void applyStatusBar(Activity act, boolean lightBg) {
            try {
                Window w = act.getWindow();
                if (w == null) {
                    return;
                }
                int barColor = lightBg ? Color.WHITE : Color.BLACK;
                w.setStatusBarColor(barColor);
                w.setNavigationBarColor(barColor);
                if (Build.VERSION.SDK_INT >= 30) {
                    Api30InsetsInner.setLightAppearance(w, lightBg);
                } else {
                    View decor = w.getDecorView();
                    if (decor != null) {
                        int flags = decor.getSystemUiVisibility();
                        if (lightBg) {
                            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                        } else {
                            flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                        }
                        decor.setSystemUiVisibility(flags);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static final class Api26Inner {
        static void startFgService(Context ctx, Intent intent) {
            ctx.startForegroundService(intent);
        }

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

    private static final class Api29Inner {
        static void startFgConnectedDevice(Service svc, int id, Notification notif) {
            try {
                svc.startForeground(id, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
            } catch (Throwable t) {
                svc.startForeground(id, notif);
            }
        }
    }

    private static final class Api30InsetsInner {
        static Insets getInsets(WindowInsets insets) {
            return insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        }

        static void setLightAppearance(Window w, boolean lightBg) {
            WindowInsetsController ctrl = w.getInsetsController();
            if (ctrl != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
                ctrl.setSystemBarsAppearance(lightBg ? mask : 0, mask);
            }
        }
    }

    private static final class Api33Inner {
        static void registerNotExported(Context ctx, BroadcastReceiver receiver, IntentFilter filter) {
            ctx.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        }
    }
}
