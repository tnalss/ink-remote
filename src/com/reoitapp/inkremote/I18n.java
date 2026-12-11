package com.reoitapp.inkremote;

import android.content.Context;

public final class I18n {

    private I18n() {
    }

    public static boolean ko(Context ctx) {
        return ctx != null && RemotePrefs.isKorean(ctx);
    }

    public static String t(Context ctx, String koText, String enText) {
        return ko(ctx) ? koText : enText;
    }

    public static String langDisplay(Context ctx) {
        String lang = ctx != null ? RemotePrefs.getLanguage(ctx) : RemotePrefs.LANG_AUTO;
        if (RemotePrefs.LANG_KO.equals(lang)) {
            return "한국어";
        }
        if (RemotePrefs.LANG_EN.equals(lang)) {
            return "English";
        }
        return ko(ctx) ? "자동 (한국어)" : "Auto (English)";
    }
}
