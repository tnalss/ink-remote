package com.reoitapp.inkremote;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.Charset;
import java.security.SecureRandom;
import java.util.Enumeration;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class RemoteServerService extends Service {

    public static final String ACTION_START = "com.reoitapp.inkremote.ACTION_START";
    public static final String ACTION_STOP = "com.reoitapp.inkremote.ACTION_STOP";
    public static final String ACTION_UPDATE_PIN = "com.reoitapp.inkremote.ACTION_UPDATE_PIN";
    public static final String ACTION_STATE_CHANGED = "com.reoitapp.inkremote.STATE_CHANGED";
    public static final int DISCOVERY_UDP_PORT = 8766;
    public static final String DISCOVER_REQ = "INK_REMOTE_DISCOVER";
    public static final String DISCOVER_RESP_PREFIX = "INK_REMOTE_HERE|";

    private static final String TAG = "InkRemote";
    private static final int NOTIF_ID = 3901;
    private static final long IDLE_CHECK_MS = 30000L;
    private static final Charset UTF8 = Charset.forName("UTF-8");

    private static volatile boolean sRunning = false;
    private static volatile String sToken = "";
    private static volatile String sCurrentUrl = "";
    private static volatile String sCurrentIp = "";
    private static volatile int sPortError = 0;
    private static volatile String sStatusText = "";
    private static volatile String sLastEventText = "";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private WifiManager wifiManager;
    private WifiManager.WifiLock wifiLock;
    private boolean wifiTurnedOnByMe = false;
    private boolean receiverRegistered = false;

    private ServerSocket serverSocket;
    private Thread acceptThread;
    private DatagramSocket udpSocket;
    private Thread udpThread;
    private volatile long lastActivityMs = 0L;

    private String inputEventDevice = null;
    private int pageUpScanCode = 191;
    private int pageDownScanCode = 192;
    private Process suProcess = null;
    private OutputStreamWriter suWriter = null;
    private final Object suLock = new Object();
    private volatile boolean lastNeedAccessibility = false;

    private final Runnable idleCheckTask = new Runnable() {
        @Override
        public void run() {
            if (!sRunning) {
                return;
            }
            int limitMin = RemotePrefs.getIdleTimeoutMin(RemoteServerService.this);
            if (limitMin > 0) {
                long elapsed = System.currentTimeMillis() - lastActivityMs;
                if (elapsed >= limitMin * 60L * 1000L) {
                    Log.i(TAG, "Idle timeout reached (" + limitMin + "m) -> stopping");
                    sLastEventText = I18n.t(RemoteServerService.this,
                            "자동 종료 타이머(" + limitMin + "분)로 종료됨",
                            "Stopped by idle timer (" + limitMin + "m)");
                    stopSelf();
                    return;
                }
            }
            mainHandler.postDelayed(this, IDLE_CHECK_MS);
        }
    };

    private final BroadcastReceiver networkReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (sRunning) {
                refreshNetworkState();
            }
        }
    };

    public static boolean isRunning() {
        return sRunning;
    }

    public static String getCurrentUrl() {
        return sCurrentUrl;
    }

    public static String getCurrentCode() {
        return sToken;
    }

    public static String getStatusText() {
        return sStatusText;
    }

    public static String getStatusText(Context ctx) {
        if (sPortError > 0) {
            return I18n.t(ctx, "포트(" + sPortError + ") 열기 실패", "Failed to open port " + sPortError);
        }
        if (!sRunning) {
            return I18n.t(ctx, "중지됨", "Stopped");
        }
        if (!TextUtils.isEmpty(sCurrentIp)) {
            return I18n.t(ctx, "실행 중 (" + sCurrentIp + ")", "Running (" + sCurrentIp + ")");
        }
        return I18n.t(ctx, "Wi-Fi 연결 대기 중...", "Waiting for Wi-Fi...");
    }

    public static String getLastEventText() {
        return sLastEventText;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        wifiManager = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        inputEventDevice = detectGpioKeysEventDevice();
        detectPageScanCodes();
        Log.i(TAG, "Detected input device: " + inputEventDevice
                + " up=" + pageUpScanCode + " down=" + pageDownScanCode);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_START;
        if (ACTION_STOP.equals(action)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_UPDATE_PIN.equals(action)) {
            if (sRunning) {
                sToken = resolvePairCode();
                refreshNetworkState();
            } else {
                stopSelf();
            }
            return START_NOT_STICKY;
        }
        if (!sRunning) {
            startServer();
        } else {
            refreshNetworkState();
            notifyStateChanged();
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        sRunning = false;
        mainHandler.removeCallbacks(idleCheckTask);

        if (receiverRegistered) {
            try {
                unregisterReceiver(networkReceiver);
            } catch (Exception ignored) {
            }
            receiverRegistered = false;
        }

        closeServerSocket();
        closeUdpSocket();
        closeSuSession();

        if (wifiLock != null && wifiLock.isHeld()) {
            try {
                wifiLock.release();
            } catch (Exception ignored) {
            }
        }

        if (wifiTurnedOnByMe && RemotePrefs.isAutoWifi(this) && wifiManager != null) {
            try {
                wifiManager.setWifiEnabled(false);
                Log.i(TAG, "Auto-disabled Wi-Fi on stop");
            } catch (Exception e) {
                Log.w(TAG, "Failed to disable Wi-Fi", e);
            }
        }
        wifiTurnedOnByMe = false;

        sCurrentUrl = "";
        sCurrentIp = "";
        sPortError = 0;
        sToken = "";
        sStatusText = I18n.t(this, "중지됨", "Stopped");
        notifyStateChanged();
        super.onDestroy();
    }

    private String resolvePairCode() {
        String fixed = RemotePrefs.getFixedPin(this);
        return !TextUtils.isEmpty(fixed) ? fixed : generatePairCode();
    }

    private void startServer() {
        sToken = resolvePairCode();
        lastActivityMs = System.currentTimeMillis();
        sLastEventText = "";
        sPortError = 0;
        lastNeedAccessibility = false;
        sRunning = true;
        updateForegroundNotification();

        if (wifiManager != null) {
            if (RemotePrefs.isAutoWifi(this) && !wifiManager.isWifiEnabled()) {
                try {
                    if (wifiManager.setWifiEnabled(true)) {
                        wifiTurnedOnByMe = true;
                    }
                } catch (Exception e) {
                    Log.w(TAG, "Auto-enable Wi-Fi failed", e);
                }
            }
            try {
                wifiLock = wifiManager.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "InkRemoteLock");
                wifiLock.setReferenceCounted(false);
                wifiLock.acquire();
            } catch (Exception ignored) {
            }
        }

        IntentFilter filter = new IntentFilter();
        filter.addAction(ConnectivityManager.CONNECTIVITY_ACTION);
        filter.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
        filter.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION);
        Api26Helper.registerReceiverNotExported(this, networkReceiver, filter);
        receiverRegistered = true;

        int port = RemotePrefs.getPort(this);
        try {
            serverSocket = new ServerSocket(port);
        } catch (Exception e) {
            Log.e(TAG, "ServerSocket bind failed on " + port, e);
            sPortError = port;
            sStatusText = I18n.t(this, "포트(" + port + ") 열기 실패", "Failed to open port " + port);
            sRunning = false;
            notifyStateChanged();
            stopSelf();
            return;
        }

        refreshNetworkState();
        updateForegroundNotification();

        acceptThread = new Thread(new Runnable() {
            @Override
            public void run() {
                acceptLoop();
            }
        }, "InkRemoteHttp");
        acceptThread.start();

        udpThread = new Thread(new Runnable() {
            @Override
            public void run() {
                udpDiscoveryLoop();
            }
        }, "InkRemoteUdp");
        udpThread.start();

        // 루트 엔진 사용 가능성이 있을 때만 미리 su 파이프를 열어 첫 클릭 지연을 줄인다.
        if (shouldPrewarmSu()) {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    ensureSuSession();
                }
            }, "InkRemoteSuInit").start();
        }

        mainHandler.removeCallbacks(idleCheckTask);
        mainHandler.postDelayed(idleCheckTask, IDLE_CHECK_MS);
    }

    private boolean shouldPrewarmSu() {
        String engine = RemotePrefs.getEngine(this);
        if (RemotePrefs.ENGINE_ACCESSIBILITY.equals(engine)) {
            return false;
        }
        if (RemotePrefs.ENGINE_ROOT.equals(engine)) {
            return true;
        }
        // AUTO: API 24+ 에서 접근성 서비스가 이미 켜져 있다면 무루트로 동작하므로 su 불필요
        return !(Build.VERSION.SDK_INT >= 24 && InkRemoteAccessibilityService.isEnabledNow());
    }

    private void closeServerSocket() {
        ServerSocket ss = serverSocket;
        serverSocket = null;
        if (ss != null) {
            try {
                ss.close();
            } catch (Exception ignored) {
            }
        }
    }

    private void closeUdpSocket() {
        DatagramSocket ds = udpSocket;
        udpSocket = null;
        if (ds != null) {
            try {
                ds.close();
            } catch (Exception ignored) {
            }
        }
    }

    private void udpDiscoveryLoop() {
        try {
            udpSocket = new DatagramSocket(DISCOVERY_UDP_PORT);
            udpSocket.setBroadcast(true);
            byte[] buf = new byte[256];
            while (sRunning) {
                DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                udpSocket.receive(pkt);
                String msg = new String(pkt.getData(), 0, pkt.getLength(), UTF8).trim();
                if (DISCOVER_REQ.equals(msg) && sRunning && !TextUtils.isEmpty(sToken)) {
                    String model = (Build.MODEL != null ? Build.MODEL : "E-Reader").replace("|", " ");
                    String respStr = DISCOVER_RESP_PREFIX + RemotePrefs.getPort(this) + "|" + sToken + "|" + model;
                    byte[] resp = respStr.getBytes(UTF8);
                    DatagramPacket out = new DatagramPacket(resp, resp.length, pkt.getAddress(), pkt.getPort());
                    udpSocket.send(out);
                }
            }
        } catch (Exception e) {
            if (sRunning) {
                Log.w(TAG, "UDP discovery loop ended: " + e);
            }
        } finally {
            closeUdpSocket();
        }
    }

    private void refreshNetworkState() {
        if (!sRunning) {
            return;
        }
        String ip = getLocalIpv4();
        int port = RemotePrefs.getPort(this);
        if (!TextUtils.isEmpty(ip)) {
            sCurrentIp = ip;
            sCurrentUrl = "http://" + ip + ":" + port + "/r/" + sToken;
            sStatusText = I18n.t(this, "실행 중 (" + ip + ")", "Running (" + ip + ")");
        } else {
            sCurrentIp = "";
            sCurrentUrl = "";
            sStatusText = I18n.t(this, "Wi-Fi 연결 대기 중...", "Waiting for Wi-Fi...");
        }
        updateForegroundNotification();
        notifyStateChanged();
    }

    private void updateForegroundNotification() {
        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) {
            piFlags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent pi = PendingIntent.getActivity(this, 0, openIntent, piFlags);
        String sub = !TextUtils.isEmpty(sCurrentUrl)
                ? I18n.t(this, "코드 " + sToken + " · " + sCurrentUrl, "Code " + sToken + " · " + sCurrentUrl)
                : getStatusText(this);
        Notification notif = Api26Helper.buildForegroundNotification(
                this,
                I18n.t(this, "InkRemote 실행 중", "InkRemote Running"),
                sub,
                pi
        );
        Api26Helper.startForegroundConnectedDevice(this, NOTIF_ID, notif);
    }

    private void notifyStateChanged() {
        Intent i = new Intent(ACTION_STATE_CHANGED);
        i.setPackage(getPackageName());
        sendBroadcast(i);
    }

    private void acceptLoop() {
        while (sRunning) {
            ServerSocket ss = serverSocket;
            if (ss == null || ss.isClosed()) {
                break;
            }
            try {
                final Socket sock = ss.accept();
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        handleClient(sock);
                    }
                }).start();
            } catch (Exception e) {
                if (sRunning) {
                    Log.w(TAG, "accept error: " + e);
                }
                break;
            }
        }
    }

    private void handleClient(Socket sock) {
        try {
            sock.setSoTimeout(5000);
            BufferedInputStream in = new BufferedInputStream(sock.getInputStream());
            String requestLine = readLineAscii(in);
            if (TextUtils.isEmpty(requestLine)) {
                sock.close();
                return;
            }
            String[] parts = requestLine.split(" ");
            String method = parts.length > 0 ? parts[0].toUpperCase(Locale.US) : "GET";
            String rawTarget = parts.length > 1 ? parts[1] : "/";

            while (true) {
                String hdr = readLineAscii(in);
                if (hdr == null || hdr.isEmpty()) {
                    break;
                }
            }

            String path = rawTarget;
            String query = "";
            int qIdx = rawTarget.indexOf('?');
            if (qIdx >= 0) {
                path = rawTarget.substring(0, qIdx);
                query = rawTarget.substring(qIdx + 1);
            }

            OutputStream out = sock.getOutputStream();

            if (("GET".equals(method) || "HEAD".equals(method)) && ("/r/" + sToken).equals(path)) {
                lastActivityMs = System.currentTimeMillis();
                byte[] html = buildRemoteHtml().getBytes(UTF8);
                writeResponse(out, 200, "OK", "text/html; charset=utf-8", html);
            } else if ("GET".equals(method) && ("/api/" + sToken + "/state").equals(path)) {
                byte[] json = buildStateJson().getBytes(UTF8);
                writeResponse(out, 200, "OK", "application/json; charset=utf-8", json);
            } else if ("POST".equals(method) && ("/api/" + sToken + "/next").equals(path)) {
                lastActivityMs = System.currentTimeMillis();
                boolean ok = triggerPageTurn(true);
                sLastEventText = ok
                        ? I18n.t(this, "다음 페이지 실행", "Next page")
                        : (lastNeedAccessibility
                                ? I18n.t(this, "접근성 서비스 꺼짐", "Accessibility service is off")
                                : I18n.t(this, "페이지 넘김 실패", "Page turn failed"));
                notifyStateChanged();
                byte[] json = ("{\"ok\":" + ok + ",\"action\":\"next\",\"needAccessibility\":"
                        + lastNeedAccessibility + "," + buildStateJsonFields() + "}").getBytes(UTF8);
                writeResponse(out, ok ? 200 : 500, ok ? "OK" : "Error", "application/json; charset=utf-8", json);
            } else if ("POST".equals(method) && ("/api/" + sToken + "/prev").equals(path)) {
                lastActivityMs = System.currentTimeMillis();
                boolean ok = triggerPageTurn(false);
                sLastEventText = ok
                        ? I18n.t(this, "이전 페이지 실행", "Previous page")
                        : (lastNeedAccessibility
                                ? I18n.t(this, "접근성 서비스 꺼짐", "Accessibility service is off")
                                : I18n.t(this, "페이지 넘김 실패", "Page turn failed"));
                notifyStateChanged();
                byte[] json = ("{\"ok\":" + ok + ",\"action\":\"prev\",\"needAccessibility\":"
                        + lastNeedAccessibility + "," + buildStateJsonFields() + "}").getBytes(UTF8);
                writeResponse(out, ok ? 200 : 500, ok ? "OK" : "Error", "application/json; charset=utf-8", json);
            } else if ("POST".equals(method) && ("/api/" + sToken + "/light").equals(path)) {
                lastActivityMs = System.currentTimeMillis();
                if (!RemotePrefs.isShowLightControls(this)) {
                    byte[] json = ("{\"ok\":false,\"disabled\":true," + buildStateJsonFields() + "}").getBytes(UTF8);
                    writeResponse(out, 403, "Forbidden", "application/json; charset=utf-8", json);
                } else {
                    String toggle = getQueryParam(query, "toggle");
                    if ("1".equals(toggle)) {
                        toggleLightSwitch();
                    } else {
                        int delta = parseIntSafe(getQueryParam(query, "delta"), 0);
                        adjustBrightness(delta);
                    }
                    sLastEventText = I18n.t(this, "조명 조절됨 (" + getBrightnessPct() + "%)", "Light (" + getBrightnessPct() + "%)");
                    notifyStateChanged();
                    byte[] json = buildStateJson().getBytes(UTF8);
                    writeResponse(out, 200, "OK", "application/json; charset=utf-8", json);
                }
            } else if ("POST".equals(method) && ("/api/" + sToken + "/color").equals(path)) {
                lastActivityMs = System.currentTimeMillis();
                if (!RemotePrefs.isShowLightControls(this)) {
                    byte[] json = ("{\"ok\":false,\"disabled\":true," + buildStateJsonFields() + "}").getBytes(UTF8);
                    writeResponse(out, 403, "Forbidden", "application/json; charset=utf-8", json);
                } else {
                    int delta = parseIntSafe(getQueryParam(query, "delta"), 0);
                    adjustColorTemp(delta);
                    sLastEventText = I18n.t(this, "색온도 조절됨 (" + getColorWarmStep() + "/10)", "Warmth (" + getColorWarmStep() + "/10)");
                    notifyStateChanged();
                    byte[] json = buildStateJson().getBytes(UTF8);
                    writeResponse(out, 200, "OK", "application/json; charset=utf-8", json);
                }
            } else if ("POST".equals(method) && ("/api/" + sToken + "/stop").equals(path)) {
                byte[] json = "{\"ok\":true,\"stopping\":true}".getBytes(UTF8);
                writeResponse(out, 200, "OK", "application/json; charset=utf-8", json);
                sLastEventText = I18n.t(this, "원격에서 서버 종료 요청됨", "Stop requested remotely");
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        stopSelf();
                    }
                });
            } else {
                byte[] msg = "Forbidden: enter 4-digit code, scan QR, or use InkRemote app.".getBytes(UTF8);
                writeResponse(out, 403, "Forbidden", "text/plain; charset=utf-8", msg);
            }
        } catch (Exception e) {
            Log.w(TAG, "handleClient error: " + e);
        } finally {
            try {
                sock.close();
            } catch (Exception ignored) {
            }
        }
    }

    private void writeResponse(OutputStream out, int code, String status, String contentType, byte[] body) throws Exception {
        String header = "HTTP/1.1 " + code + " " + status + "\r\n"
                + "Content-Type: " + contentType + "\r\n"
                + "Content-Length: " + body.length + "\r\n"
                + "Cache-Control: no-store, no-cache\r\n"
                + "Connection: close\r\n\r\n";
        out.write(header.getBytes(UTF8));
        out.write(body);
        out.flush();
    }

    private String readLineAscii(InputStream in) throws Exception {
        StringBuilder sb = new StringBuilder();
        int b;
        while ((b = in.read()) != -1) {
            if (b == '\r') continue;
            if (b == '\n') return sb.toString();
            sb.append((char) b);
            if (sb.length() > 4096) break;
        }
        return sb.length() > 0 ? sb.toString() : null;
    }

    private boolean triggerPageTurn(boolean next) {
        lastNeedAccessibility = false;
        boolean forward = RemotePrefs.isSwapKeys(this) ? !next : next;
        String engine = RemotePrefs.getEngine(this);

        if (RemotePrefs.ENGINE_ACCESSIBILITY.equals(engine)) {
            if (Build.VERSION.SDK_INT >= 24 && InkRemoteAccessibilityService.isEnabledNow()) {
                return InkRemoteAccessibilityService.performPageTurn(forward);
            }
            lastNeedAccessibility = true;
            return false;
        }

        if (RemotePrefs.ENGINE_AUTO.equals(engine)
                && Build.VERSION.SDK_INT >= 24
                && InkRemoteAccessibilityService.isEnabledNow()) {
            if (InkRemoteAccessibilityService.performPageTurn(forward)) {
                return true;
            }
        }

        // 루트 키 주입 (Android 4.4.2 및 루팅 기기)
        int sendEventCode = forward ? pageDownScanCode : pageUpScanCode;
        int androidKeyCode = forward ? 93 : 92;
        String cmd;
        if (inputEventDevice != null) {
            cmd = "sendevent " + inputEventDevice + " 1 " + sendEventCode + " 1; "
                    + "sendevent " + inputEventDevice + " 0 0 0; "
                    + "sendevent " + inputEventDevice + " 1 " + sendEventCode + " 0; "
                    + "sendevent " + inputEventDevice + " 0 0 0\n";
        } else {
            cmd = "input keyevent " + androidKeyCode + "\n";
        }
        if (writeSuCommand(cmd)) {
            return true;
        }

        if (Build.VERSION.SDK_INT >= 24 && !InkRemoteAccessibilityService.isEnabledNow()) {
            lastNeedAccessibility = true;
        }
        return false;
    }

    private boolean ensureSuSession() {
        synchronized (suLock) {
            if (isSuAliveLocked()) {
                return true;
            }
            closeSuSessionLocked();
            try {
                suProcess = Runtime.getRuntime().exec(new String[]{"su"});
                suWriter = new OutputStreamWriter(suProcess.getOutputStream(), UTF8);
                suWriter.write("id >/dev/null\n");
                suWriter.flush();
                return true;
            } catch (Exception e) {
                Log.w(TAG, "su unavailable: " + e.getMessage());
                closeSuSessionLocked();
                return false;
            }
        }
    }

    private boolean writeSuCommand(String cmd) {
        synchronized (suLock) {
            for (int attempt = 0; attempt < 2; attempt++) {
                if (!ensureSuSession()) {
                    return false;
                }
                try {
                    suWriter.write(cmd);
                    suWriter.flush();
                    return true;
                } catch (Exception e) {
                    Log.w(TAG, "su write error (attempt " + attempt + "): " + e);
                    closeSuSessionLocked();
                }
            }
            return false;
        }
    }

    private boolean isSuAliveLocked() {
        if (suProcess == null || suWriter == null) {
            return false;
        }
        try {
            suProcess.exitValue();
            return false;
        } catch (IllegalThreadStateException alive) {
            return true;
        }
    }

    private void closeSuSession() {
        synchronized (suLock) {
            closeSuSessionLocked();
        }
    }

    private void closeSuSessionLocked() {
        if (suWriter != null) {
            try {
                suWriter.write("exit\n");
                suWriter.flush();
                suWriter.close();
            } catch (Exception ignored) {
            }
            suWriter = null;
        }
        if (suProcess != null) {
            try {
                suProcess.destroy();
            } catch (Exception ignored) {
            }
            suProcess = null;
        }
    }

    private String detectGpioKeysEventDevice() {
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader("/proc/bus/input/devices"));
            String line;
            boolean inGpioBlock = false;
            Pattern pat = Pattern.compile("event\\d+");
            while ((line = br.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) {
                    inGpioBlock = false;
                    continue;
                }
                if (trimmed.startsWith("N: Name=")) {
                    String lower = trimmed.toLowerCase(Locale.US);
                    inGpioBlock = lower.contains("gpio-keys") || lower.contains("imx-keypad");
                } else if (inGpioBlock && trimmed.startsWith("H: Handlers=")) {
                    Matcher m = pat.matcher(trimmed);
                    if (m.find()) {
                        return "/dev/input/" + m.group();
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed to read /proc/bus/input/devices", e);
        } finally {
            if (br != null) {
                try {
                    br.close();
                } catch (Exception ignored) {
                }
            }
        }
        return null;
    }

    private void detectPageScanCodes() {
        String[] candidates = {
                "/vendor/usr/keylayout/imx-keypad.kl",
                "/system/usr/keylayout/imx-keypad.kl",
                "/vendor/usr/keylayout/gpio-keys.kl",
                "/system/usr/keylayout/gpio-keys.kl"
        };
        Pattern pat = Pattern.compile("^\\s*key\\s+(\\d+)\\s+(PAGE_UP|PAGE_DOWN)\\b");
        for (String path : candidates) {
            File f = new File(path);
            if (!f.isFile() || !f.canRead()) {
                continue;
            }
            BufferedReader br = null;
            int foundUp = -1;
            int foundDown = -1;
            try {
                br = new BufferedReader(new FileReader(f));
                String line;
                while ((line = br.readLine()) != null) {
                    int hashIdx = line.indexOf('#');
                    String clean = (hashIdx >= 0 ? line.substring(0, hashIdx) : line).trim();
                    if (clean.isEmpty()) continue;
                    Matcher m = pat.matcher(clean);
                    if (m.find()) {
                        int code = Integer.parseInt(m.group(1));
                        String action = m.group(2);
                        if ("PAGE_UP".equals(action) && foundUp < 0) {
                            foundUp = code;
                        } else if ("PAGE_DOWN".equals(action) && foundDown < 0) {
                            foundDown = code;
                        }
                    }
                }
                if (foundUp > 0 && foundDown > 0 && foundUp != foundDown) {
                    pageUpScanCode = foundUp;
                    pageDownScanCode = foundDown;
                    Log.i(TAG, "Loaded keylayout from " + path + " (up=" + foundUp + ", down=" + foundDown + ")");
                    return;
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed to parse keylayout " + path, e);
            } finally {
                if (br != null) {
                    try {
                        br.close();
                    } catch (Exception ignored) {
                    }
                }
            }
        }
    }

    private int getLightSwitch() {
        return Settings.System.getInt(getContentResolver(), "front_light_switch", 1);
    }

    private int getBrightnessPct() {
        int raw = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
        return clamp(Math.round(raw * 100f / 255f), 0, 100);
    }

    private int getColorWarmStep() {
        int col = Settings.System.getInt(getContentResolver(), "screen_brightness_color", 100);
        return clamp(Math.round((100 - col) / 10f), 0, 10);
    }

    private void toggleLightSwitch() {
        if (!Api26Helper.canWriteSettings(this)) return;
        ContentResolver cr = getContentResolver();
        int next = (getLightSwitch() == 0) ? 1 : 0;
        try {
            Settings.System.putInt(cr, "front_light_switch", next);
            if (next == 1 && getBrightnessPct() == 0) {
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, 51);
            }
        } catch (Exception e) {
            Log.w(TAG, "toggleLightSwitch failed", e);
        }
    }

    private void adjustBrightness(int deltaPct) {
        if (!Api26Helper.canWriteSettings(this)) return;
        ContentResolver cr = getContentResolver();
        int next = clamp(getBrightnessPct() + deltaPct, 0, 100);
        int raw = clamp(Math.round(next * 255f / 100f), 0, 255);
        try {
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, raw);
            Settings.System.putInt(cr, "front_light_switch", next > 0 ? 1 : 0);
        } catch (Exception e) {
            Log.w(TAG, "adjustBrightness failed", e);
        }
    }

    private void adjustColorTemp(int deltaWarm) {
        if (!Api26Helper.canWriteSettings(this)) return;
        ContentResolver cr = getContentResolver();
        int next = clamp(getColorWarmStep() + deltaWarm, 0, 10);
        int raw = 100 - (next * 10);
        try {
            Settings.System.putInt(cr, "screen_brightness_color", raw);
        } catch (Exception e) {
            Log.w(TAG, "adjustColorTemp failed", e);
        }
    }

    private String buildStateJson() {
        return "{\"ok\":true," + buildStateJsonFields() + "}";
    }

    private String buildStateJsonFields() {
        String model = (Build.MODEL != null ? Build.MODEL : "E-Reader").replace("\"", "");
        return "\"model\":\"" + model + "\""
                + ",\"showLight\":" + RemotePrefs.isShowLightControls(this)
                + ",\"lightOn\":" + (getLightSwitch() != 0)
                + ",\"brightness\":" + getBrightnessPct()
                + ",\"color\":" + getColorWarmStep()
                + ",\"swapKeys\":" + RemotePrefs.isSwapKeys(this);
    }

    private String getLocalIpv4() {
        if (wifiManager != null) {
            try {
                WifiInfo info = wifiManager.getConnectionInfo();
                if (info != null) {
                    int ipInt = info.getIpAddress();
                    if (ipInt != 0) {
                        return String.format(
                                Locale.US,
                                "%d.%d.%d.%d",
                                (ipInt & 0xff),
                                (ipInt >> 8 & 0xff),
                                (ipInt >> 16 & 0xff),
                                (ipInt >> 24 & 0xff)
                        );
                    }
                }
            } catch (Exception ignored) {
            }
        }
        try {
            Enumeration<NetworkInterface> en = NetworkInterface.getNetworkInterfaces();
            while (en != null && en.hasMoreElements()) {
                NetworkInterface intf = en.nextElement();
                if (intf.isLoopback() || !intf.isUp()) continue;
                Enumeration<InetAddress> addrs = intf.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (!addr.isLoopbackAddress() && addr instanceof Inet4Address) {
                        return addr.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    private String buildRemoteHtml() {
        boolean showLight = RemotePrefs.isShowLightControls(this);
        boolean lightOn = getLightSwitch() != 0;
        int pct = getBrightnessPct();
        int warm = getColorWarmStep();
        String baseApi = "/api/" + sToken;
        boolean ko = I18n.ko(this);

        String langAttr = ko ? "ko" : "en";
        String prevTitle = ko ? "&lt; 이전" : "&lt; Prev";
        String prevSub = ko ? "오른쪽으로 스와이프" : "Swipe right";
        String nextTitle = ko ? "다음 &gt;" : "Next &gt;";
        String nextSub = ko ? "탭 또는 왼쪽으로 스와이프" : "Tap or swipe left";
        String readyTxt = ko ? "연결 준비 완료" : "Ready";
        String brightPrefix = ko ? "밝기 " : "Light ";
        String offTxt = ko ? "꺼짐" : "OFF";
        String colorPrefix = ko ? "색온도 " : "Warmth ";
        String coolTxt = ko ? "차갑게" : "Cool";
        String warmTxt = ko ? "따뜻하게" : "Warm";
        String refreshTxt = ko ? "새로고침" : "Refresh";
        String themeTxt = ko ? "테마" : "Theme";
        String stopBtnTxt = ko ? "서버 끄기" : "Stop Server";
        String needAccTxt = ko ? "리더기에서 InkRemote 접근성 권한을 켜주세요" : "Enable InkRemote Accessibility on the reader";
        String lightDisabledTxt = ko ? "리더기 설정에서 조명 버튼이 꺼져 있습니다" : "Light controls are disabled on the reader";
        String doneTxt = ko ? "완료" : "Done";
        String failTxt = ko ? "실패" : "Failed";
        String disconnTxt = ko ? "연결 끊김" : "Disconnected";
        String syncTxt = ko ? "동기화됨" : "Synced";
        String stopConfirmTxt = ko ? "InkRemote 서버를 종료할까요?" : "Stop InkRemote server?";
        String stoppedTxt = ko ? "서버가 종료되었습니다." : "Server stopped.";
        String stopReqTxt = ko ? "종료 요청 완료" : "Stop requested";

        return "<!DOCTYPE html>\n"
                + "<html lang=\"" + langAttr + "\">\n<head>\n"
                + "<meta charset=\"utf-8\">\n"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no\">\n"
                + "<title>InkRemote</title>\n"
                + "<style>\n"
                + "*{box-sizing:border-box;-webkit-tap-highlight-color:transparent;user-select:none;}\n"
                + "html,body{margin:0;padding:0;height:100%;background:#000;color:#f5f5f5;font-family:-apple-system,BlinkMacSystemFont,'Noto Sans KR',sans-serif;overflow:hidden;touch-action:manipulation;}\n"
                + ".wrap{display:flex;flex-direction:column;height:100%;padding:14px;gap:10px;max-width:520px;margin:0 auto;}\n"
                + ".btn{border:none;border-radius:18px;background:#131313;color:#ccc;font-weight:700;display:flex;flex-direction:column;align-items:center;justify-content:center;cursor:pointer;}\n"
                + ".btn:active{background:#2d2d2d;transform:scale(0.99);}\n"
                + "#prevBtn{flex:0 0 28%;font-size:22px;}\n"
                + "#nextBtn{flex:1 1 auto;font-size:28px;background:#1e1e1e;color:#fff;}\n"
                + ".sub{font-size:12px;font-weight:400;color:#888;margin-top:6px;}\n"
                + "#statusBar{text-align:center;font-size:13px;color:#888;padding:2px 0;min-height:18px;}\n"
                + "#lightBar{display:" + (showLight ? "flex" : "none") + ";flex-direction:column;gap:8px;padding:12px;border-radius:14px;background:#141414;}\n"
                + ".lrow{display:flex;align-items:center;gap:8px;}\n"
                + ".llabel{flex:1;font-size:14px;color:#dfdfdf;}\n"
                + ".sbtn{min-width:58px;height:38px;border-radius:10px;border:none;background:#262626;color:#f5f5f5;font-size:14px;font-weight:700;cursor:pointer;}\n"
                + ".sbtn:active{background:#3a3a3a;}\n"
                + ".footer{display:flex;gap:8px;}\n"
                + ".fbtn{flex:1;height:40px;border-radius:12px;border:none;background:#141414;color:#999;font-size:13px;font-weight:600;cursor:pointer;}\n"
                + "body.light{background:#fff;color:#000;}\n"
                + "body.light .btn{background:#f4f4f4;color:#000;border:2px solid #000;}\n"
                + "body.light #nextBtn{background:#fff;color:#000;border:3px solid #000;}\n"
                + "body.light .btn:active{background:#000;color:#fff;}\n"
                + "body.light .sub,body.light #statusBar{color:#444;}\n"
                + "body.light #lightBar{background:#fff;border:2px solid #000;}\n"
                + "body.light .llabel{color:#000;}\n"
                + "body.light .sbtn,body.light .fbtn{background:#fff;color:#000;border:1.5px solid #000;}\n"
                + "</style>\n</head>\n<body>\n"
                + "<div class=\"wrap\" id=\"pad\">\n"
                + "  <button class=\"btn\" id=\"prevBtn\" type=\"button\">" + prevTitle + "<span class=\"sub\">" + prevSub + "</span></button>\n"
                + "  <div id=\"statusBar\">" + readyTxt + "</div>\n"
                + "  <button class=\"btn\" id=\"nextBtn\" type=\"button\">" + nextTitle + "<span class=\"sub\">" + nextSub + "</span></button>\n"
                + "  <div id=\"lightBar\">\n"
                + "    <div class=\"lrow\">\n"
                + "      <span class=\"llabel\" id=\"brightTxt\">" + brightPrefix + (lightOn ? pct + "%" : offTxt) + "</span>\n"
                + "      <button class=\"sbtn\" type=\"button\" onclick=\"postApi('/light?toggle=1')\">ON/OFF</button>\n"
                + "      <button class=\"sbtn\" type=\"button\" onclick=\"postApi('/light?delta=-5')\">-5%</button>\n"
                + "      <button class=\"sbtn\" type=\"button\" onclick=\"postApi('/light?delta=5')\">+5%</button>\n"
                + "    </div>\n"
                + "    <div class=\"lrow\">\n"
                + "      <span class=\"llabel\" id=\"colorTxt\">" + colorPrefix + warm + " / 10</span>\n"
                + "      <button class=\"sbtn\" type=\"button\" onclick=\"postApi('/color?delta=-1')\">" + coolTxt + "</button>\n"
                + "      <button class=\"sbtn\" type=\"button\" onclick=\"postApi('/color?delta=1')\">" + warmTxt + "</button>\n"
                + "    </div>\n"
                + "  </div>\n"
                + "  <div class=\"footer\">\n"
                + "    <button class=\"fbtn\" type=\"button\" onclick=\"syncState()\">" + refreshTxt + "</button>\n"
                + "    <button class=\"fbtn\" type=\"button\" onclick=\"toggleTheme()\">" + themeTxt + "</button>\n"
                + "    <button class=\"fbtn\" type=\"button\" onclick=\"stopRemote()\">" + stopBtnTxt + "</button>\n"
                + "  </div>\n"
                + "</div>\n"
                + "<script>\n"
                + "var BASE='" + baseApi + "';\n"
                + "var stEl=document.getElementById('statusBar');\n"
                + "var lbEl=document.getElementById('lightBar');\n"
                + "var bEl=document.getElementById('brightTxt');\n"
                + "var cEl=document.getElementById('colorTxt');\n"
                + "function vibe(){if(navigator.vibrate){try{navigator.vibrate(12);}catch(e){}}}\n"
                + "function toggleTheme(){\n"
                + "  var light=document.body.classList.toggle('light');\n"
                + "  try{localStorage.setItem('inkremote_theme',light?'light':'dark');}catch(e){}\n"
                + "}\n"
                + "try{if(localStorage.getItem('inkremote_theme')==='light'){document.body.classList.add('light');}}catch(e){}\n"
                + "function applyState(d){\n"
                + "  if(!d)return;\n"
                + "  if(typeof d.showLight==='boolean'){lbEl.style.display=d.showLight?'flex':'none';}\n"
                + "  if(typeof d.brightness==='number'){bEl.textContent='" + brightPrefix + "'+(d.lightOn?(d.brightness+'%'):'" + offTxt + "');}\n"
                + "  if(typeof d.color==='number'){cEl.textContent='" + colorPrefix + "'+d.color+' / 10';}\n"
                + "}\n"
                + "function postApi(p,msg){\n"
                + "  vibe();\n"
                + "  fetch(BASE+p,{method:'POST'}).then(function(r){return r.json();}).then(function(d){\n"
                + "    applyState(d);\n"
                + "    if(d.needAccessibility){stEl.textContent='" + needAccTxt + "';return;}\n"
                + "    if(d.disabled){stEl.textContent='" + lightDisabledTxt + "';return;}\n"
                + "    stEl.textContent=msg||(d.ok?'" + doneTxt + "':'" + failTxt + "');\n"
                + "  }).catch(function(){stEl.textContent='" + disconnTxt + "';});\n"
                + "}\n"
                + "function syncState(){\n"
                + "  fetch(BASE+'/state').then(function(r){return r.json();}).then(function(d){\n"
                + "    applyState(d);stEl.textContent='" + syncTxt + "';\n"
                + "  }).catch(function(){stEl.textContent='" + disconnTxt + "';});\n"
                + "}\n"
                + "function stopRemote(){\n"
                + "  if(!confirm('" + stopConfirmTxt + "'))return;\n"
                + "  fetch(BASE+'/stop',{method:'POST'}).then(function(){\n"
                + "    stEl.textContent='" + stoppedTxt + "';\n"
                + "  }).catch(function(){stEl.textContent='" + stopReqTxt + "';});\n"
                + "}\n"
                + "document.getElementById('nextBtn').addEventListener('click',function(){postApi('/next','" + nextTitle + "');});\n"
                + "document.getElementById('prevBtn').addEventListener('click',function(){postApi('/prev','" + prevTitle + "');});\n"
                + "var sx=0,sy=0;\n"
                + "var pad=document.getElementById('pad');\n"
                + "pad.addEventListener('touchstart',function(e){if(e.touches.length===1){sx=e.touches[0].clientX;sy=e.touches[0].clientY;}},{passive:true});\n"
                + "pad.addEventListener('touchend',function(e){\n"
                + "  if(!e.changedTouches||e.changedTouches.length!==1)return;\n"
                + "  var dx=e.changedTouches[0].clientX-sx, dy=e.changedTouches[0].clientY-sy;\n"
                + "  if(Math.abs(dx)>55 && Math.abs(dx)>Math.abs(dy)*1.3){\n"
                + "    if(dx<0){postApi('/next','" + nextTitle + "');}else{postApi('/prev','" + prevTitle + "');}\n"
                + "  }\n"
                + "},{passive:true});\n"
                + "setInterval(syncState,8000);\n"
                + "</script>\n</body>\n</html>\n";
    }

    private static String getQueryParam(String query, String key) {
        if (TextUtils.isEmpty(query)) return "";
        for (String p : query.split("&")) {
            int eq = p.indexOf('=');
            if (eq > 0 && key.equals(p.substring(0, eq))) {
                return p.substring(eq + 1);
            }
        }
        return "";
    }

    private static int parseIntSafe(String s, int def) {
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return def;
        }
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static String generatePairCode() {
        SecureRandom rnd = new SecureRandom();
        return String.valueOf(1000 + rnd.nextInt(9000));
    }
}
