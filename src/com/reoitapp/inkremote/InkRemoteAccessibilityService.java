package com.reoitapp.inkremote;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.os.Build;
import android.view.accessibility.AccessibilityEvent;

public class InkRemoteAccessibilityService extends AccessibilityService {

    private static volatile InkRemoteAccessibilityService sInstance = null;

    public static boolean isEnabledNow() {
        return sInstance != null;
    }

    public static boolean performPageTurn(boolean forward) {
        InkRemoteAccessibilityService svc = sInstance;
        if (svc == null || Build.VERSION.SDK_INT < 24) {
            return false;
        }
        return Api24GestureHelper.dispatchTap(svc, forward);
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        sInstance = this;
        notifyUi();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // 화면 내용은 읽지 않으며 제스처 디스패치 용도로만 사용
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public boolean onUnbind(Intent intent) {
        sInstance = null;
        notifyUi();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        sInstance = null;
        notifyUi();
        super.onDestroy();
    }

    private void notifyUi() {
        Intent i = new Intent(RemoteServerService.ACTION_STATE_CHANGED);
        i.setPackage(getPackageName());
        sendBroadcast(i);
    }
}
