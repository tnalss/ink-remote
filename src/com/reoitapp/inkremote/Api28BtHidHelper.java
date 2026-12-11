package com.reoitapp.inkremote;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executor;

/**
 * Isolated Bluetooth HID Device helper (Android 9.0 / API 28+).
 * Lets the phone act as a standard Bluetooth keyboard / remote without any app on the e-reader.
 */
public final class Api28BtHidHelper {

    public interface Listener {
        void onStateChanged(String statusText, boolean connected, String deviceName);
    }

    private static final String TAG = "InkRemoteBtHid";

    public static boolean isSupported() {
        return Build.VERSION.SDK_INT >= 28;
    }

    public static boolean hasBtPermissions(Context ctx) {
        if (Build.VERSION.SDK_INT < 31) {
            return true;
        }
        return Api31Inner.hasPermissions(ctx);
    }

    public static String[] getRequiredPermissions() {
        return new String[]{
                "android.permission.BLUETOOTH_CONNECT",
                "android.permission.BLUETOOTH_ADVERTISE"
        };
    }

    public static String getPresetLabel(int preset) {
        return getPresetLabel(null, preset);
    }

    public static String getPresetLabel(Context ctx, int preset) {
        boolean ko = ctx == null || I18n.ko(ctx);
        switch (preset) {
            case 1: return ko ? "좌/우 화살표" : "Left / Right Arrows";
            case 2: return ko ? "볼륨 상/하" : "Volume Up / Down";
            case 3: return ko ? "상/하 화살표" : "Up / Down Arrows";
            default: return ko ? "PageUp/Dn" : "PageUp / PageDn";
        }
    }

    private Object impl;

    public void start(Context ctx, Listener listener) {
        if (!isSupported()) {
            if (listener != null) {
                listener.onStateChanged(I18n.t(ctx, "Android 9 이상 폰에서만 지원됩니다", "Requires Android 9 or higher"), false, "");
            }
            return;
        }
        if (!hasBtPermissions(ctx)) {
            if (listener != null) {
                listener.onStateChanged(I18n.t(ctx, "블루투스 권한 허용이 필요합니다", "Bluetooth permission required"), false, "");
            }
            return;
        }
        if (impl == null) {
            impl = new Impl();
        }
        ((Impl) impl).start(ctx.getApplicationContext(), listener);
    }

    public void refreshStatusText() {
        if (impl != null && isSupported()) {
            ((Impl) impl).refreshStatusText();
        }
    }

    public void connect(BluetoothDevice device) {
        if (impl != null && isSupported()) {
            ((Impl) impl).connect(device);
        }
    }

    public void disconnect() {
        if (impl != null && isSupported()) {
            ((Impl) impl).disconnect();
        }
    }

    public List<BluetoothDevice> getBondedDevices(Context ctx) {
        List<BluetoothDevice> list = new ArrayList<BluetoothDevice>();
        if (!hasBtPermissions(ctx)) {
            return list;
        }
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter != null && adapter.isEnabled()) {
                Set<BluetoothDevice> set = adapter.getBondedDevices();
                if (set != null) {
                    list.addAll(set);
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "getBondedDevices error", t);
        }
        return list;
    }

    public BluetoothDevice findBondedByAddress(Context ctx, String addr) {
        if (addr == null || addr.trim().length() == 0) {
            return null;
        }
        List<BluetoothDevice> bonded = getBondedDevices(ctx);
        for (BluetoothDevice d : bonded) {
            try {
                if (addr.equalsIgnoreCase(d.getAddress())) {
                    return d;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    public boolean isConnected() {
        return impl != null && isSupported() && ((Impl) impl).isConnected();
    }

    public String getConnectedDeviceName() {
        if (impl != null && isSupported()) {
            return ((Impl) impl).getConnectedDeviceName();
        }
        return "";
    }

    public boolean sendPageTurn(boolean next, int preset) {
        if (impl != null && isSupported()) {
            return ((Impl) impl).sendPageTurn(next, preset);
        }
        return false;
    }

    public void release() {
        if (impl != null && isSupported()) {
            ((Impl) impl).release();
            impl = null;
        }
    }

    private static final class Api31Inner {
        static boolean hasPermissions(Context ctx) {
            try {
                return ctx.checkSelfPermission("android.permission.BLUETOOTH_CONNECT")
                        == PackageManager.PERMISSION_GRANTED
                        && ctx.checkSelfPermission("android.permission.BLUETOOTH_ADVERTISE")
                        == PackageManager.PERMISSION_GRANTED;
            } catch (Throwable t) {
                return false;
            }
        }
    }

    private static final class Impl {
        private static final byte REPORT_ID_KEYBOARD = 0x01;
        private static final byte REPORT_ID_CONSUMER = 0x02;

        // Composite Keyboard (Report ID 1) + Consumer Control Volume (Report ID 2)
        private static final byte[] HID_DESCRIPTOR = new byte[]{
                // Keyboard
                0x05, 0x01,       // Usage Page (Generic Desktop)
                0x09, 0x06,       // Usage (Keyboard)
                (byte) 0xA1, 0x01,// Collection (Application)
                (byte) 0x85, REPORT_ID_KEYBOARD,
                0x05, 0x07,       //   Usage Page (Keyboard/Keypad)
                0x19, (byte) 0xE0,//   Usage Minimum (Left Control)
                0x29, (byte) 0xE7,//   Usage Maximum (Right GUI)
                0x15, 0x00,       //   Logical Minimum (0)
                0x25, 0x01,       //   Logical Maximum (1)
                0x75, 0x01,       //   Report Size (1)
                (byte) 0x95, 0x08,//   Report Count (8)
                (byte) 0x81, 0x02,//   Input (Data, Variable, Absolute)
                (byte) 0x95, 0x01,//   Report Count (1)
                0x75, 0x08,       //   Report Size (8)
                (byte) 0x81, 0x01,//   Input (Constant) - reserved byte
                (byte) 0x95, 0x06,//   Report Count (6)
                0x75, 0x08,       //   Report Size (8)
                0x15, 0x00,       //   Logical Minimum (0)
                0x25, 0x65,       //   Logical Maximum (101)
                0x05, 0x07,       //   Usage Page (Keyboard/Keypad)
                0x19, 0x00,       //   Usage Minimum (0)
                0x29, 0x65,       //   Usage Maximum (101)
                (byte) 0x81, 0x00,//   Input (Data, Array)
                (byte) 0xC0,      // End Collection

                // Consumer Control (Volume Up 0x00E9 / Volume Down 0x00EA)
                0x05, 0x0C,       // Usage Page (Consumer)
                0x09, 0x01,       // Usage (Consumer Control)
                (byte) 0xA1, 0x01,// Collection (Application)
                (byte) 0x85, REPORT_ID_CONSUMER,
                0x19, 0x00,       //   Usage Minimum (0x0000)
                0x2A, (byte) 0xFF, 0x03, // Usage Maximum (0x03FF)
                0x15, 0x00,       //   Logical Minimum (0)
                0x26, (byte) 0xFF, 0x03, // Logical Maximum (0x03FF)
                0x75, 0x10,       //   Report Size (16)
                (byte) 0x95, 0x01,//   Report Count (1)
                (byte) 0x81, 0x00,//   Input (Data, Array, Absolute)
                (byte) 0xC0       // End Collection
        };

        private final Handler handler = new Handler(Looper.getMainLooper());
        private final Executor mainExecutor = new Executor() {
            @Override
            public void execute(Runnable command) {
                handler.post(command);
            }
        };

        private Context appCtx;
        private Listener listener;
        private BluetoothAdapter adapter;
        private BluetoothHidDevice hidDevice;
        private BluetoothDevice hostDevice;
        private boolean appRegistered = false;
        private boolean started = false;
        private boolean proxyRequested = false;
        private boolean registerPending = false;
        private boolean retryAttempted = false;
        private boolean userDisconnected = false;
        private long lastAutoConnectMs = 0L;
        private String pendingLastAddr = "";

        private final BluetoothProfile.ServiceListener proxyListener = new BluetoothProfile.ServiceListener() {
            @Override
            public void onServiceConnected(int profile, BluetoothProfile proxy) {
                proxyRequested = false;
                if (profile != BluetoothProfile.HID_DEVICE || !started) {
                    return;
                }
                hidDevice = (BluetoothHidDevice) proxy;
                registerHidApp();
            }

            @Override
            public void onServiceDisconnected(int profile) {
                if (profile == BluetoothProfile.HID_DEVICE) {
                    proxyRequested = false;
                    registerPending = false;
                    hidDevice = null;
                    hostDevice = null;
                    appRegistered = false;
                    emitState(tr("블루투스 연결 끊김", "Bluetooth disconnected"), false, "");
                }
            }
        };

        private final BluetoothHidDevice.Callback hidCallback = new BluetoothHidDevice.Callback() {
            @Override
            public void onAppStatusChanged(BluetoothDevice pluggedDevice, boolean registered) {
                registerPending = false;
                appRegistered = registered;
                Log.i(TAG, "onAppStatusChanged registered=" + registered + " plugged=" + pluggedDevice);
                if (registered) {
                    retryAttempted = false;
                    if (pluggedDevice != null) {
                        userDisconnected = false;
                        hostDevice = pluggedDevice;
                        if (appCtx != null) {
                            RemotePrefs.setLastBtDeviceAddr(appCtx, pluggedDevice.getAddress());
                            RemotePrefs.setLastBtDeviceName(appCtx, safeName(pluggedDevice));
                        }
                        emitState(tr("연결됨 · 볼륨키로 조작", "Connected · Use volume keys"), true, safeName(pluggedDevice));
                    } else {
                        emitState(tr("연결 대기 중 · 오른쪽 [연결]을 누르세요", "Ready · Tap Connect on the right"), false, "");
                        if (!tryAutoReconnectLast()) {
                            pendingLastAddr = "";
                        }
                    }
                } else {
                    hostDevice = null;
                    emitState(tr("블루투스 대기 해제됨", "Bluetooth standby stopped"), false, "");
                }
            }

            @Override
            public void onConnectionStateChanged(BluetoothDevice device, int state) {
                if (state == BluetoothProfile.STATE_CONNECTED) {
                    userDisconnected = false;
                    hostDevice = device;
                    if (appCtx != null && device != null) {
                        RemotePrefs.setLastBtDeviceAddr(appCtx, device.getAddress());
                        RemotePrefs.setLastBtDeviceName(appCtx, safeName(device));
                    }
                    emitState(tr("연결됨 · 볼륨키로 조작", "Connected · Use volume keys"), true, safeName(device));
                } else if (state == BluetoothProfile.STATE_CONNECTING) {
                    emitState(tr("블루투스 연결 중...", "Connecting..."), false, safeName(device));
                } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                    if (hostDevice != null && device != null && hostDevice.getAddress().equals(device.getAddress())) {
                        hostDevice = null;
                    }
                    emitState(tr("연결 해제됨 · [연결]을 누르세요", "Disconnected · Tap Connect"), false, "");
                }
            }
        };

        private boolean tryAutoReconnectLast() {
            if (!started || !appRegistered || hidDevice == null || hostDevice != null || userDisconnected) {
                return false;
            }
            if (appCtx == null || adapter == null || !adapter.isEnabled()) {
                return false;
            }
            long now = System.currentTimeMillis();
            if (now - lastAutoConnectMs < 6000L) {
                return false;
            }
            String addr = (pendingLastAddr != null && pendingLastAddr.length() > 0)
                    ? pendingLastAddr
                    : RemotePrefs.getLastBtDeviceAddr(appCtx);
            pendingLastAddr = "";
            if (addr == null || addr.trim().length() == 0) {
                return false;
            }
            try {
                BluetoothDevice prev = adapter.getRemoteDevice(addr);
                if (prev != null && prev.getBondState() == BluetoothDevice.BOND_BONDED) {
                    lastAutoConnectMs = now;
                    boolean ok = hidDevice.connect(prev);
                    Log.i(TAG, "Auto-reconnect to " + safeName(prev) + " -> " + ok);
                    if (ok) {
                        emitState(tr("자동 연결 중...", "Auto-connecting..."), false, safeName(prev));
                    }
                    return ok;
                }
            } catch (Throwable t) {
                Log.w(TAG, "tryAutoReconnectLast failed", t);
            }
            return false;
        }

        void refreshStatusText() {
            if (listener == null || appCtx == null) {
                return;
            }
            if (!started) {
                emitState(tr("블루투스 준비 중...", "Preparing Bluetooth..."), false, "");
            } else if (hostDevice != null) {
                emitState(tr("연결됨 · 볼륨키로 조작", "Connected · Use volume keys"), true, safeName(hostDevice));
            } else if (appRegistered) {
                emitState(tr("연결 대기 중 · 오른쪽 [연결]을 누르세요", "Ready · Tap Connect on the right"), false, "");
            } else if (registerPending || proxyRequested) {
                emitState(tr("블루투스 준비 중...", "Preparing Bluetooth..."), false, "");
            }
        }

        void start(Context ctx, Listener l) {
            this.appCtx = ctx;
            this.listener = l;
            this.adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null) {
                emitState(tr("블루투스를 지원하지 않는 기기입니다", "Bluetooth not supported"), false, "");
                return;
            }
            if (!adapter.isEnabled()) {
                emitState(tr("폰의 블루투스를 먼저 켜주세요", "Turn on Bluetooth first"), false, "");
                return;
            }
            if (started && hidDevice != null && appRegistered) {
                if (hostDevice != null) {
                    emitState(tr("연결됨 · 볼륨키로 조작", "Connected · Use volume keys"), true, safeName(hostDevice));
                } else {
                    emitState(tr("연결 대기 중 · 오른쪽 [연결]을 누르세요", "Ready · Tap Connect on the right"), false, "");
                    tryAutoReconnectLast();
                }
                return;
            }
            if (started && (registerPending || (proxyRequested && hidDevice == null))) {
                return;
            }
            if (started && hidDevice != null && !appRegistered) {
                registerHidApp();
                return;
            }
            started = true;
            proxyRequested = true;
            retryAttempted = false;
            pendingLastAddr = RemotePrefs.getLastBtDeviceAddr(ctx);
            emitState(tr("블루투스 준비 중...", "Preparing Bluetooth..."), false, "");
            try {
                boolean ok = adapter.getProfileProxy(ctx, proxyListener, BluetoothProfile.HID_DEVICE);
                if (!ok) {
                    started = false;
                    proxyRequested = false;
                    emitState(tr("블루투스 리모컨을 시작할 수 없습니다", "Cannot start Bluetooth remote"), false, "");
                }
            } catch (Throwable t) {
                started = false;
                proxyRequested = false;
                Log.e(TAG, "getProfileProxy failed", t);
                emitState(tr("블루투스 오류: ", "Bluetooth error: ") + t.getMessage(), false, "");
            }
        }

        private void registerHidApp() {
            if (hidDevice == null || appRegistered || registerPending) {
                return;
            }
            registerPending = true;
            try {
                BluetoothHidDeviceAppSdpSettings sdp = new BluetoothHidDeviceAppSdpSettings(
                        "InkRemote",
                        "E-Ink Page Turner",
                        "InkRemote",
                        BluetoothHidDevice.SUBCLASS1_KEYBOARD,
                        HID_DESCRIPTOR
                );
                boolean ok = hidDevice.registerApp(sdp, null, null, mainExecutor, hidCallback);
                Log.i(TAG, "registerApp() returned " + ok);
                if (!ok) {
                    registerPending = false;
                    if (!retryAttempted) {
                        retryAttempted = true;
                        try {
                            hidDevice.unregisterApp();
                        } catch (Throwable ignored) {
                        }
                        handler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                if (started && hidDevice != null && !appRegistered) {
                                    registerHidApp();
                                }
                            }
                        }, 300L);
                    } else {
                        emitState(tr("등록 실패 (다른 블루투스 입력 앱 종료 필요)", "Registration failed (close other BT HID apps)"), false, "");
                    }
                }
            } catch (Throwable t) {
                registerPending = false;
                Log.e(TAG, "registerApp failed", t);
                emitState(tr("블루투스 등록 오류: ", "Registration error: ") + t.getMessage(), false, "");
            }
        }

        void connect(BluetoothDevice device) {
            if (hidDevice == null || device == null) {
                emitState(tr("블루투스 준비 중입니다", "Preparing Bluetooth"), false, "");
                return;
            }
            userDisconnected = false;
            lastAutoConnectMs = System.currentTimeMillis();
            if (appCtx != null) {
                RemotePrefs.setLastBtDeviceAddr(appCtx, device.getAddress());
                RemotePrefs.setLastBtDeviceName(appCtx, safeName(device));
            }
            try {
                boolean ok = hidDevice.connect(device);
                if (ok) {
                    emitState(safeName(device) + tr(" 연결 요청 중...", " connecting..."), false, safeName(device));
                } else {
                    emitState(tr("연결 실패 · 기기명을 눌러 변경", "Failed · Tap device name to switch"), false, "");
                }
            } catch (Throwable t) {
                Log.e(TAG, "connect failed", t);
                emitState(tr("연결 오류: ", "Connection error: ") + t.getMessage(), false, "");
            }
        }

        void disconnect() {
            userDisconnected = true;
            if (hidDevice != null && hostDevice != null) {
                try {
                    hidDevice.disconnect(hostDevice);
                } catch (Throwable ignored) {
                }
                hostDevice = null;
                emitState(tr("연결 해제됨", "Disconnected"), false, "");
            }
        }

        boolean isConnected() {
            return hidDevice != null && hostDevice != null;
        }

        String getConnectedDeviceName() {
            return hostDevice != null ? safeName(hostDevice) : "";
        }

        boolean sendPageTurn(boolean next, int preset) {
            final BluetoothHidDevice dev = hidDevice;
            final BluetoothDevice host = hostDevice;
            if (dev == null || host == null) {
                return false;
            }
            try {
                if (preset == 2) {
                    // Consumer Control: Volume Up (0x00E9) / Volume Down (0x00EA)
                    byte codeLo = (byte) (next ? 0xEA : 0xE9);
                    final byte[] down = new byte[]{codeLo, 0x00};
                    final byte[] up = new byte[]{0x00, 0x00};
                    boolean ok = dev.sendReport(host, REPORT_ID_CONSUMER, down);
                    if (ok) {
                        handler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    dev.sendReport(host, REPORT_ID_CONSUMER, up);
                                } catch (Throwable ignored) {
                                }
                            }
                        }, 35L);
                    }
                    return ok;
                } else {
                    byte keyCode;
                    if (preset == 1) {
                        keyCode = (byte) (next ? 0x4F : 0x50); // Right / Left Arrow
                    } else if (preset == 3) {
                        keyCode = (byte) (next ? 0x51 : 0x52); // Down / Up Arrow
                    } else {
                        keyCode = (byte) (next ? 0x4E : 0x4B); // PageDown / PageUp
                    }
                    final byte[] down = new byte[]{0x00, 0x00, keyCode, 0x00, 0x00, 0x00, 0x00, 0x00};
                    final byte[] up = new byte[]{0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00};
                    boolean ok = dev.sendReport(host, REPORT_ID_KEYBOARD, down);
                    if (ok) {
                        handler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    dev.sendReport(host, REPORT_ID_KEYBOARD, up);
                                } catch (Throwable ignored) {
                                }
                            }
                        }, 35L);
                    }
                    return ok;
                }
            } catch (Throwable t) {
                Log.e(TAG, "sendPageTurn error", t);
                return false;
            }
        }

        void release() {
            started = false;
            proxyRequested = false;
            registerPending = false;
            retryAttempted = false;
            handler.removeCallbacksAndMessages(null);
            if (hidDevice != null) {
                try {
                    if (hostDevice != null) {
                        hidDevice.disconnect(hostDevice);
                    }
                } catch (Throwable ignored) {
                }
                try {
                    if (appRegistered) {
                        hidDevice.unregisterApp();
                    }
                } catch (Throwable ignored) {
                }
                try {
                    if (adapter != null) {
                        adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, hidDevice);
                    }
                } catch (Throwable ignored) {
                }
            }
            hostDevice = null;
            hidDevice = null;
            appRegistered = false;
        }

        private String tr(String ko, String en) {
            return appCtx != null ? I18n.t(appCtx, ko, en) : ko;
        }

        private void emitState(final String status, final boolean connected, final String name) {
            if (listener == null) return;
            handler.post(new Runnable() {
                @Override
                public void run() {
                    if (listener != null) {
                        listener.onStateChanged(status, connected, name);
                    }
                }
            });
        }

        private String safeName(BluetoothDevice d) {
            if (d == null) return "";
            try {
                String n = d.getName();
                return (n != null && n.trim().length() > 0) ? n.trim() : d.getAddress();
            } catch (Throwable t) {
                return "";
            }
        }
    }
}
