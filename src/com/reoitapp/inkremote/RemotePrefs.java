package com.reoitapp.inkremote;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import java.util.Locale;

public final class RemotePrefs {

    public static final String MODE_AUTO = "auto";
    public static final String MODE_SERVER = "server";
    public static final String MODE_CLIENT = "client";

    public static final String ENGINE_AUTO = "auto";
    public static final String ENGINE_ACCESSIBILITY = "accessibility";
    public static final String ENGINE_ROOT = "root";

    public static final String LANG_AUTO = "auto";
    public static final String LANG_KO = "ko";
    public static final String LANG_EN = "en";

    public static final String THEME_AUTO = "auto";
    public static final String THEME_DARK = "dark";
    public static final String THEME_EINK = "eink";

    private static final String PREFS_NAME = "inkremote_prefs";
    private static final String KEY_MODE = "app_mode";
    private static final String KEY_ENGINE = "page_engine";
    private static final String KEY_LANG = "app_lang";
    private static final String KEY_CLIENT_THEME = "client_theme";
    private static final String KEY_SHOW_LIGHT = "show_light_controls";
    private static final String KEY_SWAP_KEYS = "swap_keys";
    private static final String KEY_AUTO_WIFI = "auto_wifi";
    private static final String KEY_IDLE_MIN = "idle_timeout_min";
    private static final String KEY_VOL_SWAP = "client_vol_swap";
    private static final String KEY_CLIENT_VIBRATE = "client_vibrate";
    private static final String KEY_KEEP_SCREEN_CLIENT = "client_keep_screen";
    private static final String KEY_LAST_URL = "client_last_url";
    private static final String KEY_CLIENT_BT_MODE = "client_bt_mode";
    private static final String KEY_BT_KEY_PRESET = "bt_key_preset";
    private static final String KEY_LAST_BT_ADDR = "client_last_bt_addr";
    private static final String KEY_LAST_BT_NAME = "client_last_bt_name";
    private static final String KEY_LAST_WIFI_MODEL = "client_last_wifi_model";
    private static final String KEY_PORT = "server_port";
    private static final String KEY_FIXED_PIN = "server_fixed_pin";

    private RemotePrefs() {
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static boolean detectDefaultIsServer() {
        String makerBrand = (Build.MANUFACTURER + " " + Build.BRAND).toUpperCase(Locale.US);
        String[] phoneMakers = {
                "SAMSUNG", "GOOGLE", "LGE", "SONY", "ONEPLUS", "OPPO",
                "VIVO", "REALME", "MOTOROLA", "ASUS", "NOTHING", "POCO", "REDMI"
        };
        for (String pm : phoneMakers) {
            if (makerBrand.contains(pm)) {
                return false;
            }
        }
        if (Build.VERSION.SDK_INT <= 20) {
            return true;
        }
        String sig = (Build.MODEL + " " + Build.MANUFACTURER + " " + Build.DEVICE + " " + Build.PRODUCT)
                .toUpperCase(Locale.US);
        if (sig.contains("HIREADER")
                || (sig.contains("HISENSE") && (sig.contains("A5") || sig.contains("A6")
                || sig.contains("A7") || sig.contains("A9") || sig.contains("Q5") || sig.contains("TOUCH")))) {
            return true;
        }
        String[] ereaderHints = {
                "RIDI", "PAPER_PRO", "E70Q10", "BOOX", "ONYX", "CREMA", "MEEBOOK",
                "BIGME", "KOBO", "NOOK", "LIKEBOOK", "BOYUE", "POCKETBOOK", "EINK", "E-INK",
                "PALMA", "INKPALM", "MOAAN", "HANVON", "SUPERNOTE", "VIWOODS", "DASUNG",
                "KYOBO", "SAM7", "SAM10", "SAM78"
        };
        for (String h : ereaderHints) {
            if (sig.contains(h)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isServerMode(Context ctx) {
        String m = prefs(ctx).getString(KEY_MODE, MODE_AUTO);
        if (MODE_SERVER.equals(m)) return true;
        if (MODE_CLIENT.equals(m)) return false;
        return detectDefaultIsServer();
    }

    public static void setServerMode(Context ctx, boolean server) {
        prefs(ctx).edit().putString(KEY_MODE, server ? MODE_SERVER : MODE_CLIENT).apply();
    }

    public static String getEngine(Context ctx) {
        return prefs(ctx).getString(KEY_ENGINE, ENGINE_AUTO);
    }

    public static void setEngine(Context ctx, String engine) {
        prefs(ctx).edit().putString(KEY_ENGINE, engine).apply();
    }

    public static boolean isShowLightControls(Context ctx) {
        return prefs(ctx).getBoolean(KEY_SHOW_LIGHT, true);
    }

    public static void setShowLightControls(Context ctx, boolean show) {
        prefs(ctx).edit().putBoolean(KEY_SHOW_LIGHT, show).apply();
    }

    public static boolean isSwapKeys(Context ctx) {
        return prefs(ctx).getBoolean(KEY_SWAP_KEYS, false);
    }

    public static void setSwapKeys(Context ctx, boolean swap) {
        prefs(ctx).edit().putBoolean(KEY_SWAP_KEYS, swap).apply();
    }

    public static boolean isAutoWifi(Context ctx) {
        return prefs(ctx).getBoolean(KEY_AUTO_WIFI, true);
    }

    public static void setAutoWifi(Context ctx, boolean autoWifi) {
        prefs(ctx).edit().putBoolean(KEY_AUTO_WIFI, autoWifi).apply();
    }

    public static int getIdleTimeoutMin(Context ctx) {
        return prefs(ctx).getInt(KEY_IDLE_MIN, 30);
    }

    public static void setIdleTimeoutMin(Context ctx, int min) {
        prefs(ctx).edit().putInt(KEY_IDLE_MIN, min).apply();
    }

    public static int cycleIdleTimeoutMin(Context ctx) {
        int cur = getIdleTimeoutMin(ctx);
        int next = (cur == 15) ? 30 : (cur == 30) ? 60 : (cur == 60) ? 0 : 15;
        prefs(ctx).edit().putInt(KEY_IDLE_MIN, next).apply();
        return next;
    }

    public static boolean isClientVolSwap(Context ctx) {
        return prefs(ctx).getBoolean(KEY_VOL_SWAP, false);
    }

    public static void setClientVolSwap(Context ctx, boolean swap) {
        prefs(ctx).edit().putBoolean(KEY_VOL_SWAP, swap).apply();
    }

    public static boolean isClientVibrate(Context ctx) {
        return prefs(ctx).getBoolean(KEY_CLIENT_VIBRATE, true);
    }

    public static void setClientVibrate(Context ctx, boolean vibrate) {
        prefs(ctx).edit().putBoolean(KEY_CLIENT_VIBRATE, vibrate).apply();
    }

    public static boolean isClientKeepScreen(Context ctx) {
        return prefs(ctx).getBoolean(KEY_KEEP_SCREEN_CLIENT, true);
    }

    public static void setClientKeepScreen(Context ctx, boolean keep) {
        prefs(ctx).edit().putBoolean(KEY_KEEP_SCREEN_CLIENT, keep).apply();
    }

    public static String getLastClientUrl(Context ctx) {
        return prefs(ctx).getString(KEY_LAST_URL, "");
    }

    public static void setLastClientUrl(Context ctx, String url) {
        prefs(ctx).edit().putString(KEY_LAST_URL, url != null ? url : "").apply();
    }

    public static boolean isClientBtMode(Context ctx) {
        SharedPreferences p = prefs(ctx);
        if (!p.contains(KEY_CLIENT_BT_MODE)) {
            return Build.VERSION.SDK_INT >= 28;
        }
        return p.getBoolean(KEY_CLIENT_BT_MODE, false);
    }

    public static void setClientBtMode(Context ctx, boolean btMode) {
        prefs(ctx).edit().putBoolean(KEY_CLIENT_BT_MODE, btMode).apply();
    }

    public static int getBtKeyPreset(Context ctx) {
        return prefs(ctx).getInt(KEY_BT_KEY_PRESET, 0);
    }

    public static void setBtKeyPreset(Context ctx, int preset) {
        prefs(ctx).edit().putInt(KEY_BT_KEY_PRESET, preset).apply();
    }

    public static int cycleBtKeyPreset(Context ctx) {
        int cur = getBtKeyPreset(ctx);
        int next = (cur + 1) % 4;
        prefs(ctx).edit().putInt(KEY_BT_KEY_PRESET, next).apply();
        return next;
    }

    public static String getLastBtDeviceAddr(Context ctx) {
        return prefs(ctx).getString(KEY_LAST_BT_ADDR, "");
    }

    public static void setLastBtDeviceAddr(Context ctx, String addr) {
        prefs(ctx).edit().putString(KEY_LAST_BT_ADDR, addr != null ? addr : "").apply();
    }

    public static String getLastBtDeviceName(Context ctx) {
        return prefs(ctx).getString(KEY_LAST_BT_NAME, "");
    }

    public static void setLastBtDeviceName(Context ctx, String name) {
        prefs(ctx).edit().putString(KEY_LAST_BT_NAME, name != null ? name : "").apply();
    }

    public static String getLastClientModel(Context ctx) {
        return prefs(ctx).getString(KEY_LAST_WIFI_MODEL, "");
    }

    public static void setLastClientModel(Context ctx, String model) {
        prefs(ctx).edit().putString(KEY_LAST_WIFI_MODEL, model != null ? model : "").apply();
    }

    public static int getPort(Context ctx) {
        return prefs(ctx).getInt(KEY_PORT, 8765);
    }

    public static String getFixedPin(Context ctx) {
        String raw = prefs(ctx).getString(KEY_FIXED_PIN, "");
        if (raw != null) {
            String trimmed = raw.trim();
            if (trimmed.matches("\\d{4}")) {
                return trimmed;
            }
        }
        return "";
    }

    public static void setFixedPin(Context ctx, String pin) {
        String clean = (pin != null) ? pin.trim() : "";
        if (!clean.matches("\\d{4}")) {
            clean = "";
        }
        prefs(ctx).edit().putString(KEY_FIXED_PIN, clean).apply();
    }

    public static String getLanguage(Context ctx) {
        return prefs(ctx).getString(KEY_LANG, LANG_AUTO);
    }

    public static void setLanguage(Context ctx, String lang) {
        prefs(ctx).edit().putString(KEY_LANG, lang != null ? lang : LANG_AUTO).apply();
    }

    public static String cycleLanguage(Context ctx) {
        String cur = getLanguage(ctx);
        String next = LANG_AUTO.equals(cur) ? LANG_EN : (LANG_EN.equals(cur) ? LANG_KO : LANG_AUTO);
        setLanguage(ctx, next);
        return next;
    }

    public static boolean isKorean(Context ctx) {
        String lang = getLanguage(ctx);
        if (LANG_KO.equals(lang)) return true;
        if (LANG_EN.equals(lang)) return false;
        return "ko".equalsIgnoreCase(Locale.getDefault().getLanguage());
    }

    public static String getClientTheme(Context ctx) {
        return prefs(ctx).getString(KEY_CLIENT_THEME, THEME_AUTO);
    }

    public static void setClientTheme(Context ctx, String theme) {
        prefs(ctx).edit().putString(KEY_CLIENT_THEME, theme != null ? theme : THEME_AUTO).apply();
    }

    public static String cycleClientTheme(Context ctx) {
        String cur = getClientTheme(ctx);
        String next = THEME_AUTO.equals(cur) ? THEME_EINK : (THEME_EINK.equals(cur) ? THEME_DARK : THEME_AUTO);
        setClientTheme(ctx, next);
        return next;
    }

    public static boolean isClientEinkTheme(Context ctx) {
        String theme = getClientTheme(ctx);
        if (THEME_EINK.equals(theme)) return true;
        if (THEME_DARK.equals(theme)) return false;
        return detectDefaultIsServer();
    }
}
