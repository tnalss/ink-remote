package com.reoitapp.inkremote;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.util.DisplayMetrics;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.Proxy;
import java.net.URL;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public class MainActivity extends Activity {

    // Server (E-Ink Light) colors
    private static final int L_BG = Color.WHITE;
    private static final int L_FG = Color.BLACK;
    private static final int L_SUB = Color.parseColor("#444444");
    private static final int L_MUTED = Color.parseColor("#888888");
    private static final int L_SOFT = Color.parseColor("#F2F2F2");

    // Client (OLED Pure Black) colors
    private static final int D_BG = Color.parseColor("#000000");
    private static final int D_CARD = Color.parseColor("#141414");
    private static final int D_CARD_ALT = Color.parseColor("#262626");
    private static final int D_PAD_PREV = Color.parseColor("#131313");
    private static final int D_PAD_NEXT = Color.parseColor("#1E1E1E");
    private static final int D_FG = Color.parseColor("#F5F5F5");
    private static final int D_SUB = Color.parseColor("#888888");
    private static final int D_BTN_LIGHT = Color.parseColor("#EAEAEA");

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final int REQ_BT_PERMS = 4001;
    private static final int REQ_BT_DISCOVERABLE = 1002;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Api28BtHidHelper btHidHelper = new Api28BtHidHelper();
    private boolean serverModeSupported = true;
    private boolean isServerTab = true;
    private boolean isClientBt = false;
    private boolean isSettingsOpen = false;
    private boolean receiverRegistered = false;

    // Top tab bar
    private LinearLayout rootLayout;
    private LinearLayout modeBar;
    private TextView remoteOnlyTitleView;
    private Button tabServerBtn;
    private Button tabClientBtn;
    private Button settingsBtn;
    private View serverContainer;
    private View clientContainer;
    private LinearLayout settingsContainer;
    private Button settingsBackBtn;
    private TextView settingsTitleView;
    private View settingsDivider;
    private ScrollView settingsScrollView;
    private LinearLayout settingsContent;

    // Server views
    private TextView srvStatusView;
    private Button srvToggleBtn;
    private LinearLayout accBanner;
    private TextView accStatusText;
    private Button accOpenBtn;
    private LinearLayout qrBox;
    private LinearLayout codeBox;
    private TextView codeLabelView;
    private TextView codeValueView;
    private ImageView qrImageView;
    private TextView urlView;
    private TextView qrGuideView;
    private TextView srvEventView;
    private TextView srvOptSummary;
    private Button srvHomeBtn;
    private Button srvStopCloseBtn;

    private String lastQrUrl = "";
    private Bitmap currentQrBitmap = null;

    // Client views & state
    private LinearLayout cliSubBar;
    private LinearLayout cliTopCard;
    private Button subWifiBtn;
    private Button subBtBtn;
    private TextView cliTargetView;
    private TextView cliStatusView;
    private Button cliCodeBtn;
    private Button cliScanBtn;
    private Button cliPrevBtn;
    private Button cliNextBtn;
    private LinearLayout cliLightBar;
    private TextView cliBrightLabel;
    private TextView cliColorLabel;
    private Button cliCoolBtn;
    private Button cliWarmBtn;
    private final List<Button> cliLightBtns = new ArrayList<Button>();

    private String clientBaseOrigin = ""; // e.g. http://192.168.0.58:8765
    private String clientToken = "";
    private String clientModelName = "";
    private boolean clientSearching = false;
    private String btStatusText = "";
    private boolean btConnected = false;
    private String btDeviceName = "";
    private boolean cliLightLastOn = false;
    private int cliLightLastBr = -1;
    private int cliLightLastCol = -1;
    private float touchStartX = 0f;
    private float touchStartY = 0f;

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!isFinishing()) {
                refreshServerUi();
            }
        }
    };

    private static final class FoundReader {
        final String ip;
        final int port;
        final String token;
        final String model;

        FoundReader(String ip, int port, String token, String model) {
            this.ip = ip;
            this.port = port;
            this.token = token;
            this.model = model;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        serverModeSupported = isServerServiceDeclared();
        isServerTab = serverModeSupported && RemotePrefs.isServerMode(this);
        isClientBt = RemotePrefs.isClientBtMode(this);
        btStatusText = tr("블루투스 준비 중...", "Preparing Bluetooth...");
        buildUi();
        applyLanguageTexts();
        registerReceiverSafe();
        restoreLastClientUrl();
        applyModeVisibility();
    }

    private String tr(String ko, String en) {
        return I18n.t(this, ko, en);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isServerTab) {
            refreshServerUi();
        } else {
            applyClientScreenFlag();
            refreshClientSubModeUi();
            if (isClientBt) {
                if (Api28BtHidHelper.isSupported() && Api28BtHidHelper.hasBtPermissions(this)) {
                    ensureBtHidStarted();
                }
            } else if (hasClientTarget()) {
                syncClientStateAsync();
            } else if (!clientSearching) {
                startUdpDiscovery(true);
            }
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (!isServerTab && !isSettingsOpen) {
            boolean ready = isClientBt ? btHidHelper.isConnected() : hasClientTarget();
            if (ready) {
                int code = event.getKeyCode();
                if (code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_UP
                        || code == KeyEvent.KEYCODE_PAGE_DOWN || code == KeyEvent.KEYCODE_PAGE_UP) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                        boolean next = (code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_PAGE_DOWN);
                        if (RemotePrefs.isClientVolSwap(this)) {
                            next = !next;
                        }
                        performClientPageTurn(next);
                    }
                    return true;
                }
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_BT_PERMS) {
            if (Api28BtHidHelper.hasBtPermissions(this)) {
                ensureBtHidStarted();
            } else {
                showToast(tr("블루투스 권한이 거부되었습니다.", "Bluetooth permission denied."));
            }
            refreshClientSubModeUi();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_BT_DISCOVERABLE) {
            if (resultCode > 0) {
                btStatusText = tr("검색 허용됨 (" + resultCode + "초) - 리더기에서 스캔하세요",
                        "Discoverable (" + resultCode + "s) - scan from reader");
                if (!isFinishing() && !isServerTab && isClientBt) {
                    refreshClientSubModeUi();
                }
                showToast(tr(resultCode + "초 동안 리더기에서 이 폰이 검색됩니다.",
                        "Discoverable for " + resultCode + "s from reader."));
            } else {
                showToast(tr("검색 허용이 취소되었습니다. 블루투스 설정 화면을 열어두어도 검색됩니다.",
                        "Discoverable canceled. Opening Bluetooth settings also keeps it visible."));
            }
        }
    }

    @Override
    public void onBackPressed() {
        if (isSettingsOpen) {
            closeSettingsScreen();
            return;
        }
        if (isServerTab && RemoteServerService.isRunning()) {
            moveTaskToBack(true);
        } else {
            finish();
        }
    }

    @Override
    protected void onDestroy() {
        btHidHelper.release();
        if (receiverRegistered) {
            try {
                unregisterReceiver(stateReceiver);
            } catch (Exception ignored) {
            }
            receiverRegistered = false;
        }
        recycleQrBitmap();
        super.onDestroy();
    }

    private void registerReceiverSafe() {
        if (!serverModeSupported || receiverRegistered) return;
        IntentFilter filter = new IntentFilter(RemoteServerService.ACTION_STATE_CHANGED);
        Api26Helper.registerReceiverNotExported(this, stateReceiver, filter);
        receiverRegistered = true;
    }

    private boolean isServerServiceDeclared() {
        try {
            getPackageManager().getServiceInfo(
                    new ComponentName(this, RemoteServerService.class), 0);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean isAccessibilityServiceDeclared() {
        try {
            getPackageManager().getServiceInfo(
                    new ComponentName(this, InkRemoteAccessibilityService.class), 0);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void buildUi() {
        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setPadding(dp(14), dp(10), dp(14), dp(10));
        Api26Helper.applySystemBarInsets(rootLayout, dp(14), dp(10), dp(14), dp(10));

        // 상단 모드 전환 바 (리더기 | 리모컨 | 설정) — 리모컨 전용 빌드는 (InkRemote | 설정)
        modeBar = new LinearLayout(this);
        modeBar.setOrientation(LinearLayout.HORIZONTAL);
        modeBar.setGravity(Gravity.CENTER_VERTICAL);
        modeBar.setPadding(0, 0, 0, dp(10));

        remoteOnlyTitleView = new TextView(this);
        remoteOnlyTitleView.setText("InkRemote");
        remoteOnlyTitleView.setTextColor(D_FG);
        remoteOnlyTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        remoteOnlyTitleView.setTypeface(Typeface.DEFAULT_BOLD);
        remoteOnlyTitleView.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        remoteOnlyTitleView.setVisibility(serverModeSupported ? View.GONE : View.VISIBLE);
        modeBar.addView(remoteOnlyTitleView);

        tabServerBtn = makeFlatButton(tr("리더기", "Reader"), 0, dp(36), 14);
        LinearLayout.LayoutParams tsLp = new LinearLayout.LayoutParams(0, dp(36), 1f);
        tsLp.rightMargin = dp(6);
        tabServerBtn.setLayoutParams(tsLp);
        tabServerBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                switchTab(true);
            }
        });
        if (!serverModeSupported) {
            tabServerBtn.setVisibility(View.GONE);
        }
        modeBar.addView(tabServerBtn);

        tabClientBtn = makeFlatButton(tr("리모컨", "Remote"), 0, dp(36), 14);
        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(0, dp(36), 1f);
        tcLp.rightMargin = dp(6);
        tabClientBtn.setLayoutParams(tcLp);
        tabClientBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                switchTab(false);
            }
        });
        if (!serverModeSupported) {
            tabClientBtn.setVisibility(View.GONE);
        }
        modeBar.addView(tabClientBtn);

        settingsBtn = makeFlatButton(tr("설정", "Settings"), dp(68), dp(36), 13);
        settingsBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSettingsScreen();
            }
        });
        modeBar.addView(settingsBtn);
        rootLayout.addView(modeBar);

        serverContainer = buildServerView();
        clientContainer = buildClientView();
        settingsContainer = buildSettingsView();
        settingsContainer.setVisibility(View.GONE);

        LinearLayout.LayoutParams fillLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        rootLayout.addView(serverContainer, fillLp);
        rootLayout.addView(clientContainer, fillLp);
        rootLayout.addView(settingsContainer, fillLp);

        setContentView(rootLayout);
    }

    private View buildServerView() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);

        // 헤더
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, dp(8));

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView titleView = new TextView(this);
        titleView.setText("InkRemote");
        titleView.setTextColor(L_FG);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleCol.addView(titleView);

        srvStatusView = new TextView(this);
        srvStatusView.setText("중지됨");
        srvStatusView.setTextColor(L_SUB);
        srvStatusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        srvStatusView.setPadding(0, dp(2), 0, 0);
        titleCol.addView(srvStatusView);

        header.addView(titleCol);

        srvToggleBtn = makeFlatButton("시작", dp(92), dp(40), 14);
        srvToggleBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onToggleServer();
            }
        });
        header.addView(srvToggleBtn);
        wrap.addView(header);

        wrap.addView(makeDivider(2, L_FG, 0, dp(10)));

        // API 24+ 무루트 접근성 안내 배너 (꺼져 있을 때만 노출)
        accBanner = new LinearLayout(this);
        accBanner.setOrientation(LinearLayout.HORIZONTAL);
        accBanner.setGravity(Gravity.CENTER_VERTICAL);
        accBanner.setPadding(dp(12), dp(8), dp(10), dp(8));
        accBanner.setBackground(makeBox(L_SOFT, L_FG, 1, 8));
        LinearLayout.LayoutParams accLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        accLp.bottomMargin = dp(10);
        accBanner.setLayoutParams(accLp);

        accStatusText = new TextView(this);
        accStatusText.setText("무루트 사용 시 접근성 권한을 켜주세요");
        accStatusText.setTextColor(L_FG);
        accStatusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        accStatusText.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        accBanner.addView(accStatusText);

        accOpenBtn = makeFlatButton("권한 켜기", dp(84), dp(32), 12);
        accOpenBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                } catch (Exception e) {
                    showToast(tr("설정 > 접근성에서 InkRemote를 켜주세요.", "Enable InkRemote in Settings > Accessibility."));
                }
            }
        });
        accBanner.addView(accOpenBtn);
        accBanner.setVisibility(View.GONE);
        wrap.addView(accBanner);

        // 중앙 QR 영역 (스크롤 없이 한 화면)
        qrBox = new LinearLayout(this);
        qrBox.setOrientation(LinearLayout.VERTICAL);
        qrBox.setGravity(Gravity.CENTER);
        qrBox.setPadding(dp(14), dp(14), dp(14), dp(14));
        LinearLayout.LayoutParams qrBoxLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        qrBoxLp.bottomMargin = dp(8);
        qrBox.setLayoutParams(qrBoxLp);

        codeBox = new LinearLayout(this);
        codeBox.setOrientation(LinearLayout.VERTICAL);
        codeBox.setGravity(Gravity.CENTER);
        codeBox.setPadding(dp(18), dp(8), dp(18), dp(8));
        codeBox.setBackground(makeBox(L_SOFT, L_FG, 2, 10));
        LinearLayout.LayoutParams codeBoxLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        codeBoxLp.bottomMargin = dp(10);
        codeBox.setLayoutParams(codeBoxLp);

        codeLabelView = new TextView(this);
        codeLabelView.setText(tr("연결 코드", "Connect Code"));
        codeLabelView.setTextColor(L_SUB);
        codeLabelView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        codeLabelView.setGravity(Gravity.CENTER);
        codeBox.addView(codeLabelView);

        codeValueView = new TextView(this);
        codeValueView.setTextColor(L_FG);
        codeValueView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 32);
        codeValueView.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        codeValueView.setGravity(Gravity.CENTER);
        codeValueView.setPadding(0, dp(2), 0, 0);
        codeBox.addView(codeValueView);
        codeBox.setVisibility(View.GONE);
        qrBox.addView(codeBox);

        qrImageView = new ImageView(this);
        int qrPx = dp(170);
        LinearLayout.LayoutParams qrImgLp = new LinearLayout.LayoutParams(qrPx, qrPx);
        qrImgLp.bottomMargin = dp(10);
        qrImageView.setLayoutParams(qrImgLp);
        qrImageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        qrBox.addView(qrImageView);

        urlView = new TextView(this);
        urlView.setTextColor(L_FG);
        urlView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        urlView.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        urlView.setGravity(Gravity.CENTER);
        qrBox.addView(urlView);

        qrGuideView = new TextView(this);
        qrGuideView.setTextColor(L_SUB);
        qrGuideView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        qrGuideView.setGravity(Gravity.CENTER);
        qrGuideView.setPadding(0, dp(6), 0, 0);
        qrBox.addView(qrGuideView);

        srvEventView = new TextView(this);
        srvEventView.setTextColor(L_SUB);
        srvEventView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        srvEventView.setGravity(Gravity.CENTER);
        srvEventView.setPadding(0, dp(6), 0, 0);
        qrBox.addView(srvEventView);

        wrap.addView(qrBox);

        // 옵션 요약 1줄 (누르면 설정 열림)
        srvOptSummary = new TextView(this);
        srvOptSummary.setTextColor(L_SUB);
        srvOptSummary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        srvOptSummary.setGravity(Gravity.CENTER);
        srvOptSummary.setPadding(dp(8), dp(6), dp(8), dp(8));
        srvOptSummary.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSettingsScreen();
            }
        });
        wrap.addView(srvOptSummary);

        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);

        srvHomeBtn = makeFlatButton("홈으로", 0, dp(42), 13);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(0, dp(42), 1.1f);
        hLp.rightMargin = dp(8);
        srvHomeBtn.setLayoutParams(hLp);
        srvHomeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent home = new Intent(Intent.ACTION_MAIN);
                home.addCategory(Intent.CATEGORY_HOME);
                home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(home);
            }
        });
        footer.addView(srvHomeBtn);

        srvStopCloseBtn = makeFlatButton("닫기", 0, dp(42), 13);
        srvStopCloseBtn.setLayoutParams(new LinearLayout.LayoutParams(0, dp(42), 1.0f));
        srvStopCloseBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (RemoteServerService.isRunning()) {
                    stopService(new Intent(MainActivity.this, RemoteServerService.class));
                }
                finish();
            }
        });
        footer.addView(srvStopCloseBtn);

        wrap.addView(footer);
        return wrap;
    }

    private View buildClientView() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);

        // 슬림 연결 방식 선택 바 (Wi-Fi | 블루투스)
        cliSubBar = new LinearLayout(this);
        cliSubBar.setOrientation(LinearLayout.HORIZONTAL);
        cliSubBar.setPadding(dp(3), dp(3), dp(3), dp(3));
        cliSubBar.setBackground(makeFlatDarkBox(D_CARD, 10));
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(38));
        sbLp.bottomMargin = dp(8);
        cliSubBar.setLayoutParams(sbLp);

        subWifiBtn = makeFlatButton("Wi-Fi", 0, LinearLayout.LayoutParams.MATCH_PARENT, 13);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        swLp.rightMargin = dp(3);
        subWifiBtn.setLayoutParams(swLp);
        subWifiBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                switchClientSubMode(false);
            }
        });
        cliSubBar.addView(subWifiBtn);

        subBtBtn = makeFlatButton("블루투스", 0, LinearLayout.LayoutParams.MATCH_PARENT, 13);
        subBtBtn.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        subBtBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                switchClientSubMode(true);
            }
        });
        cliSubBar.addView(subBtBtn);
        wrap.addView(cliSubBar);

        // 상단 연결 상태 바 (기기명 + 상태 1줄 + 버튼 1개)
        cliTopCard = new LinearLayout(this);
        cliTopCard.setOrientation(LinearLayout.HORIZONTAL);
        cliTopCard.setGravity(Gravity.CENTER_VERTICAL);
        cliTopCard.setPadding(dp(14), dp(12), dp(12), dp(12));
        cliTopCard.setBackground(makeFlatDarkBox(D_CARD, 14));
        LinearLayout.LayoutParams topLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        topLp.bottomMargin = dp(10);
        cliTopCard.setLayoutParams(topLp);

        LinearLayout infoCol = new LinearLayout(this);
        infoCol.setOrientation(LinearLayout.VERTICAL);
        infoCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        cliTargetView = new TextView(this);
        cliTargetView.setText("연결 안 됨");
        cliTargetView.setTextColor(D_FG);
        cliTargetView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        cliTargetView.setTypeface(Typeface.DEFAULT_BOLD);
        cliTargetView.setSingleLine(true);
        cliTargetView.setEllipsize(TextUtils.TruncateAt.END);
        infoCol.addView(cliTargetView);

        cliStatusView = new TextView(this);
        cliStatusView.setText("[찾기]를 눌러 리더기를 연결하세요");
        cliStatusView.setTextColor(D_SUB);
        cliStatusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        cliStatusView.setPadding(0, dp(2), 0, 0);
        cliStatusView.setSingleLine(true);
        cliStatusView.setEllipsize(TextUtils.TruncateAt.END);
        infoCol.addView(cliStatusView);
        infoCol.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isClientBt) {
                    showBtDevicePicker();
                } else {
                    startUdpDiscovery(false);
                }
            }
        });
        cliTopCard.addView(infoCol);

        cliCodeBtn = makeFlatButton("코드", dp(62), dp(36), 13);
        LinearLayout.LayoutParams cdLp = new LinearLayout.LayoutParams(dp(62), dp(36));
        cdLp.leftMargin = dp(8);
        cliCodeBtn.setLayoutParams(cdLp);
        cliCodeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showPairCodeDialog();
            }
        });
        cliTopCard.addView(cliCodeBtn);

        cliScanBtn = makeFlatButton("찾기", dp(64), dp(36), 13);
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(dp(64), dp(36));
        scLp.leftMargin = dp(6);
        cliScanBtn.setLayoutParams(scLp);
        cliScanBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isClientBt) {
                    onBtConnectClick();
                } else {
                    startUdpDiscovery(false);
                }
            }
        });
        cliTopCard.addView(cliScanBtn);
        wrap.addView(cliTopCard);

        // 중앙 대형 터치 패드 (이전 + 다음)
        LinearLayout padArea = new LinearLayout(this);
        padArea.setOrientation(LinearLayout.VERTICAL);
        padArea.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        cliPrevBtn = makeFlatButton("‹  이전", LinearLayout.LayoutParams.MATCH_PARENT, 0, 20);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.33f);
        pLp.bottomMargin = dp(10);
        cliPrevBtn.setLayoutParams(pLp);
        styleDarkPadButton(cliPrevBtn, false);
        cliPrevBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                performClientPageTurn(false);
            }
        });
        attachSwipe(cliPrevBtn);
        padArea.addView(cliPrevBtn);

        cliNextBtn = makeFlatButton("다음  ›", LinearLayout.LayoutParams.MATCH_PARENT, 0, 26);
        cliNextBtn.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.67f));
        styleDarkPadButton(cliNextBtn, true);
        cliNextBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                performClientPageTurn(true);
            }
        });
        attachSwipe(cliNextBtn);
        padArea.addView(cliNextBtn);

        wrap.addView(padArea);

        // 조명 / 색온도 조절 바 (Wi-Fi 서버에서 켠 경우에만 노출)
        cliLightBar = new LinearLayout(this);
        cliLightBar.setOrientation(LinearLayout.VERTICAL);
        cliLightBar.setPadding(dp(12), dp(10), dp(12), dp(10));
        cliLightBar.setBackground(makeFlatDarkBox(D_CARD, 12));
        LinearLayout.LayoutParams lbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lbLp.topMargin = dp(10);
        cliLightBar.setLayoutParams(lbLp);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setGravity(Gravity.CENTER_VERTICAL);
        row1.setPadding(0, 0, 0, dp(6));

        cliBrightLabel = new TextView(this);
        cliBrightLabel.setText("밝기 --%");
        cliBrightLabel.setTextColor(D_FG);
        cliBrightLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        cliBrightLabel.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row1.addView(cliBrightLabel);

        row1.addView(makeDarkSmallBtn("ON/OFF", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendClientAction("/light?toggle=1", tr("조명 전환", "Light toggled"), false);
            }
        }));
        row1.addView(makeDarkSmallBtn("-5%", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendClientAction("/light?delta=-5", tr("밝기 -5%", "Brightness -5%"), false);
            }
        }));
        row1.addView(makeDarkSmallBtn("+5%", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendClientAction("/light?delta=5", tr("밝기 +5%", "Brightness +5%"), false);
            }
        }));
        cliLightBar.addView(row1);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setGravity(Gravity.CENTER_VERTICAL);

        cliColorLabel = new TextView(this);
        cliColorLabel.setText(tr("색온도 - / 10", "Warmth - / 10"));
        cliColorLabel.setTextColor(D_FG);
        cliColorLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        cliColorLabel.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row2.addView(cliColorLabel);

        cliCoolBtn = makeDarkSmallBtn(tr("차갑게", "Cool"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendClientAction("/color?delta=-1", tr("색온도 차갑게", "Cooler"), false);
            }
        });
        row2.addView(cliCoolBtn);
        cliWarmBtn = makeDarkSmallBtn(tr("따뜻하게", "Warm"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendClientAction("/color?delta=1", tr("색온도 따뜻하게", "Warmer"), false);
            }
        });
        row2.addView(cliWarmBtn);
        cliLightBar.addView(row2);
        cliLightBar.setVisibility(View.GONE);
        wrap.addView(cliLightBar);

        return wrap;
    }

    private void switchTab(boolean serverMode) {
        if (!serverModeSupported) {
            serverMode = false;
        }
        isServerTab = serverMode;
        RemotePrefs.setServerMode(this, serverMode);
        applyModeVisibility();
    }

    private void applyLanguageTexts() {
        tabServerBtn.setText(tr("리더기", "Reader"));
        tabClientBtn.setText(tr("리모컨", "Remote"));
        settingsBtn.setText(tr("설정", "Settings"));
        accStatusText.setText(tr("무루트 사용 시 접근성 권한을 켜주세요", "Enable Accessibility for rootless mode"));
        accOpenBtn.setText(tr("권한 켜기", "Enable"));
        if (codeLabelView != null) codeLabelView.setText(tr("연결 코드", "Connect Code"));
        srvHomeBtn.setText(tr("홈으로", "Home"));
        subWifiBtn.setText("Wi-Fi");
        subBtBtn.setText(tr("블루투스", "Bluetooth"));
        if (cliCodeBtn != null) cliCodeBtn.setText(tr("코드", "Code"));
        cliPrevBtn.setText(tr("‹  이전", "‹  Prev"));
        cliNextBtn.setText(tr("다음  ›", "Next  ›"));
        if (cliCoolBtn != null) cliCoolBtn.setText(tr("차갑게", "Cool"));
        if (cliWarmBtn != null) cliWarmBtn.setText(tr("따뜻하게", "Warm"));
        updateLightLabels();
    }

    private void updateLightLabels() {
        if (cliLightLastBr >= 0) {
            cliBrightLabel.setText(tr("밝기 ", "Light ") + (cliLightLastOn ? (cliLightLastBr + "%") : tr("꺼짐", "OFF")));
        } else {
            cliBrightLabel.setText(tr("밝기 --%", "Light --%"));
        }
        if (cliLightLastCol >= 0) {
            cliColorLabel.setText(tr("색온도 ", "Warmth ") + cliLightLastCol + " / 10");
        } else {
            cliColorLabel.setText(tr("색온도 - / 10", "Warmth - / 10"));
        }
    }

    private void applyModeVisibility() {
        applyLanguageTexts();
        serverContainer.setVisibility(isServerTab ? View.VISIBLE : View.GONE);
        clientContainer.setVisibility(isServerTab ? View.GONE : View.VISIBLE);

        if (isServerTab) {
            rootLayout.setBackgroundColor(L_BG);
            Api26Helper.applySystemBarAppearance(this, true);
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            styleButton(tabServerBtn, true, true);
            styleButton(tabClientBtn, false, true);
            styleButton(settingsBtn, false, true);
            refreshServerUi();
        } else {
            applyClientScreenFlag();
            applyClientTheme();
            refreshClientSubModeUi();
            if (isClientBt) {
                if (Api28BtHidHelper.isSupported() && Api28BtHidHelper.hasBtPermissions(this)) {
                    ensureBtHidStarted();
                }
            } else {
                if (!hasClientTarget() && !clientSearching) {
                    startUdpDiscovery(true);
                } else if (hasClientTarget()) {
                    syncClientStateAsync();
                }
            }
        }
    }

    private void switchClientSubMode(boolean btMode) {
        isClientBt = btMode;
        RemotePrefs.setClientBtMode(this, btMode);
        refreshClientSubModeUi();
        if (btMode) {
            if (Api28BtHidHelper.isSupported() && Api28BtHidHelper.hasBtPermissions(this)) {
                ensureBtHidStarted();
            }
        } else {
            if (hasClientTarget()) {
                syncClientStateAsync();
            } else if (!clientSearching) {
                startUdpDiscovery(true);
            }
        }
    }

    private boolean isClientEinkTheme() {
        return RemotePrefs.isClientEinkTheme(this);
    }

    private void applyClientTheme() {
        boolean eink = isClientEinkTheme();
        rootLayout.setBackgroundColor(eink ? L_BG : D_BG);
        Api26Helper.applySystemBarAppearance(this, eink);
        remoteOnlyTitleView.setTextColor(eink ? L_FG : D_FG);
        if (eink) {
            styleButton(tabServerBtn, false, true);
            styleButton(tabClientBtn, true, true);
            styleButton(settingsBtn, false, true);
            cliSubBar.setBackground(makeBox(L_BG, L_FG, 2, 10));
            cliTopCard.setBackground(makeBox(L_BG, L_FG, 2, 12));
            cliTargetView.setTextColor(L_FG);
            cliStatusView.setTextColor(L_SUB);
            cliLightBar.setBackground(makeBox(L_BG, L_FG, 2, 12));
            cliBrightLabel.setTextColor(L_FG);
            cliColorLabel.setTextColor(L_FG);
            for (Button b : cliLightBtns) {
                b.setBackground(makeBox(L_BG, L_FG, 1, 8));
                b.setTextColor(L_FG);
            }
        } else {
            styleDarkPillButton(tabServerBtn, false);
            styleDarkPillButton(tabClientBtn, true);
            styleDarkTextButton(settingsBtn);
            cliSubBar.setBackground(makeFlatDarkBox(D_CARD, 10));
            cliTopCard.setBackground(makeFlatDarkBox(D_CARD, 14));
            cliTargetView.setTextColor(D_FG);
            cliStatusView.setTextColor(D_SUB);
            cliLightBar.setBackground(makeFlatDarkBox(D_CARD, 12));
            cliBrightLabel.setTextColor(D_FG);
            cliColorLabel.setTextColor(D_FG);
            for (Button b : cliLightBtns) {
                b.setBackground(makeFlatDarkBox(D_CARD_ALT, 8));
                b.setTextColor(D_FG);
            }
        }
        styleClientPadButton(cliPrevBtn, false, eink);
        styleClientPadButton(cliNextBtn, true, eink);
    }

    private void refreshClientSubModeUi() {
        boolean eink = isClientEinkTheme();
        styleClientSegmentButton(subWifiBtn, !isClientBt, eink);
        styleClientSegmentButton(subBtBtn, isClientBt, eink);

        if (isClientBt) {
            cliCodeBtn.setVisibility(View.GONE);
            cliLightBar.setVisibility(View.GONE);
            if (!Api28BtHidHelper.isSupported()) {
                cliScanBtn.setText(tr("미지원", "N/A"));
                styleClientActionButton(cliScanBtn, false, eink);
                cliTargetView.setText(tr("블루투스 리모컨 미지원", "Bluetooth Remote Unavailable"));
                cliStatusView.setText(tr("Android 9 이상 폰에서 사용 가능합니다", "Requires Android 9 or higher"));
            } else if (!Api28BtHidHelper.hasBtPermissions(this)) {
                cliScanBtn.setText(tr("권한", "Allow"));
                styleClientActionButton(cliScanBtn, true, eink);
                cliTargetView.setText(tr("권한 필요", "Permission Required"));
                cliStatusView.setText(tr("[권한]을 눌러 블루투스를 허용하세요", "Tap Allow to grant Bluetooth access"));
            } else {
                cliScanBtn.setText(btConnected ? tr("해제", "Unlink") : tr("연결", "Connect"));
                styleClientActionButton(cliScanBtn, !btConnected, eink);
                if (btConnected && !TextUtils.isEmpty(btDeviceName)) {
                    cliTargetView.setText(btDeviceName);
                    cliStatusView.setText(btStatusText);
                } else {
                    String lastName = !TextUtils.isEmpty(btDeviceName)
                            ? btDeviceName
                            : RemotePrefs.getLastBtDeviceName(this);
                    if (TextUtils.isEmpty(lastName)) {
                        String lastAddr = RemotePrefs.getLastBtDeviceAddr(this);
                        BluetoothDevice prev = btHidHelper.findBondedByAddress(this, lastAddr);
                        if (prev != null) {
                            try {
                                lastName = prev.getName();
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                    if (!TextUtils.isEmpty(lastName)) {
                        cliTargetView.setText(lastName + " ▾");
                        boolean isGenericIdle = TextUtils.isEmpty(btStatusText)
                                || btStatusText.contains("대기")
                                || btStatusText.contains("해제됨")
                                || btStatusText.startsWith("Ready")
                                || btStatusText.startsWith("Disconnected");
                        cliStatusView.setText(isGenericIdle
                                ? tr("탭하여 기기 변경 · [연결]로 재연결", "Tap name to switch · Connect to link")
                                : btStatusText);
                    } else {
                        cliTargetView.setText(tr("블루투스 리모컨", "Bluetooth Remote"));
                        cliStatusView.setText(btStatusText);
                    }
                }
            }
        } else {
            cliCodeBtn.setVisibility(View.VISIBLE);
            cliCodeBtn.setText(tr("코드", "Code"));
            styleClientActionButton(cliCodeBtn, !hasClientTarget(), eink);
            cliScanBtn.setText(tr("찾기", "Find"));
            styleClientActionButton(cliScanBtn, false, eink);
            if (hasClientTarget()) {
                String host = clientBaseOrigin.replace("http://", "");
                cliTargetView.setText(!TextUtils.isEmpty(clientModelName) ? clientModelName : host);
            } else {
                cliTargetView.setText(tr("연결 안 됨", "Not Connected"));
                cliStatusView.setText(tr("[찾기] 또는 [코드]로 리더기를 연결하세요", "Tap Find or Code to connect your e-reader"));
            }
        }
    }

    private void ensureBtHidStarted() {
        btHidHelper.start(this, new Api28BtHidHelper.Listener() {
            @Override
            public void onStateChanged(String statusText, boolean connected, String deviceName) {
                btStatusText = statusText;
                btConnected = connected;
                btDeviceName = deviceName;
                if (!isFinishing() && !isServerTab && isClientBt) {
                    refreshClientSubModeUi();
                }
            }
        });
    }

    private void onBtConnectClick() {
        if (!Api28BtHidHelper.isSupported()) {
            showToast(tr("Android 9 이상 폰에서만 지원됩니다.", "Requires Android 9 or higher."));
            return;
        }
        if (!Api28BtHidHelper.hasBtPermissions(this)) {
            requestPermissionsCompat(Api28BtHidHelper.getRequiredPermissions(), REQ_BT_PERMS);
            return;
        }
        ensureBtHidStarted();
        if (btHidHelper.isConnected()) {
            btHidHelper.disconnect();
            return;
        }
        String lastAddr = RemotePrefs.getLastBtDeviceAddr(this);
        BluetoothDevice lastDev = btHidHelper.findBondedByAddress(this, lastAddr);
        if (lastDev != null) {
            btHidHelper.connect(lastDev);
            return;
        }
        showBtDevicePicker();
    }

    private void showBtDevicePicker() {
        if (!Api28BtHidHelper.isSupported()) {
            showToast(tr("Android 9 이상 폰에서만 지원됩니다.", "Requires Android 9 or higher."));
            return;
        }
        if (!Api28BtHidHelper.hasBtPermissions(this)) {
            requestPermissionsCompat(Api28BtHidHelper.getRequiredPermissions(), REQ_BT_PERMS);
            return;
        }
        ensureBtHidStarted();
        final List<BluetoothDevice> bonded = new ArrayList<BluetoothDevice>(btHidHelper.getBondedDevices(this));
        if (bonded.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle(tr("페어링된 기기 없음", "No Paired Devices"))
                    .setMessage(tr("먼저 리더기의 블루투스에서 이 폰을 찾아 페어링해 주세요.", "Find and pair this phone from your e-reader's Bluetooth settings first."))
                    .setPositiveButton(tr("검색 허용", "Discoverable"), new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            onBtDiscoverableClick();
                        }
                    })
                    .setNeutralButton(tr("BT 설정", "BT Settings"), new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            openPhoneBtSettings();
                        }
                    })
                    .setNegativeButton(tr("취소", "Cancel"), null)
                    .show();
            return;
        }
        final String lastAddr = RemotePrefs.getLastBtDeviceAddr(this);
        Collections.sort(bonded, new Comparator<BluetoothDevice>() {
            @Override
            public int compare(BluetoothDevice a, BluetoothDevice b) {
                int ra = btDeviceRank(a, lastAddr);
                int rb = btDeviceRank(b, lastAddr);
                if (ra != rb) {
                    return ra - rb;
                }
                return safeBtName(a).compareToIgnoreCase(safeBtName(b));
            }
        });
        String[] labels = new String[bonded.size()];
        for (int i = 0; i < bonded.size(); i++) {
            BluetoothDevice d = bonded.get(i);
            String n = safeBtName(d);
            boolean isLast = !TextUtils.isEmpty(lastAddr) && lastAddr.equalsIgnoreCase(d.getAddress());
            if (isLast) {
                labels[i] = "★ " + n + tr(" (최근 연결)", " (Last used)");
            } else {
                labels[i] = n + " (" + d.getAddress() + ")";
            }
        }
        new AlertDialog.Builder(this)
                .setTitle(tr("연결할 기기 선택", "Select Device"))
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        btHidHelper.connect(bonded.get(which));
                    }
                })
                .setNeutralButton(tr("검색 허용", "Discoverable"), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        onBtDiscoverableClick();
                    }
                })
                .setNegativeButton(tr("취소", "Cancel"), null)
                .show();
    }

    private String safeBtName(BluetoothDevice d) {
        if (d == null) return tr("이름 없음", "Unknown");
        try {
            String n = d.getName();
            if (!TextUtils.isEmpty(n) && n.trim().length() > 0) {
                return n.trim();
            }
            return d.getAddress();
        } catch (Throwable ignored) {
            return tr("이름 없음", "Unknown");
        }
    }

    private int btDeviceRank(BluetoothDevice d, String lastAddr) {
        if (d == null) return 3;
        try {
            if (!TextUtils.isEmpty(lastAddr) && lastAddr.equalsIgnoreCase(d.getAddress())) {
                return 0;
            }
        } catch (Throwable ignored) {
        }
        String n = safeBtName(d).toUpperCase(Locale.US);
        String[] readerHints = {
                "RIDI", "BOOX", "ONYX", "CREMA", "KOBO", "KINDLE", "MEEBOOK",
                "BIGME", "IPAD", "TAB", "PAPER", "EINK", "READER", "POCKETBOOK", "SUPERNOTE", "KYOBO"
        };
        for (String h : readerHints) {
            if (n.contains(h)) {
                return 1;
            }
        }
        return 2;
    }

    private void openPhoneBtSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
        } catch (Exception e) {
            showToast(tr("블루투스 설정 화면을 열 수 없습니다.", "Cannot open Bluetooth settings."));
        }
    }

    private void onBtDiscoverableClick() {
        if (!Api28BtHidHelper.isSupported()) {
            showToast(tr("Android 9 이상 폰에서만 지원됩니다.", "Requires Android 9 or higher."));
            return;
        }
        if (!Api28BtHidHelper.hasBtPermissions(this)) {
            requestPermissionsCompat(Api28BtHidHelper.getRequiredPermissions(), REQ_BT_PERMS);
            return;
        }
        ensureBtHidStarted();
        try {
            Intent i = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
            i.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120);
            startActivityForResult(i, REQ_BT_DISCOVERABLE);
        } catch (Exception e) {
            showToast(tr("검색 허용 화면을 열 수 없습니다.", "Cannot open discoverable prompt."));
        }
    }

    private interface IntCallback {
        void onSelect(int index);
    }

    private LinearLayout buildSettingsView() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, dp(10));

        settingsBackBtn = makeFlatButton(tr("‹ 뒤로", "‹ Back"), dp(76), dp(36), 13);
        settingsBackBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeSettingsScreen();
            }
        });
        header.addView(settingsBackBtn);

        settingsTitleView = new TextView(this);
        settingsTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        settingsTitleView.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tLp.leftMargin = dp(10);
        settingsTitleView.setLayoutParams(tLp);
        header.addView(settingsTitleView);
        wrap.addView(header);

        settingsDivider = makeDivider(1, D_CARD_ALT, 0, dp(6));
        wrap.addView(settingsDivider);

        settingsScrollView = new ScrollView(this);
        settingsScrollView.setVerticalScrollBarEnabled(false);
        settingsScrollView.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        settingsContent = new LinearLayout(this);
        settingsContent.setOrientation(LinearLayout.VERTICAL);
        settingsContent.setPadding(0, dp(4), 0, dp(20));
        settingsScrollView.addView(settingsContent);
        wrap.addView(settingsScrollView);

        return wrap;
    }

    private void openSettingsScreen() {
        isSettingsOpen = true;
        modeBar.setVisibility(View.GONE);
        serverContainer.setVisibility(View.GONE);
        clientContainer.setVisibility(View.GONE);
        settingsContainer.setVisibility(View.VISIBLE);
        renderSettingsScreen();
        settingsScrollView.scrollTo(0, 0);
    }

    private void closeSettingsScreen() {
        isSettingsOpen = false;
        settingsContainer.setVisibility(View.GONE);
        modeBar.setVisibility(View.VISIBLE);
        applyModeVisibility();
    }

    private void renderSettingsScreen() {
        final int prevY = settingsScrollView.getScrollY();
        settingsContent.removeAllViews();

        final boolean eink = isServerTab || isClientEinkTheme();
        rootLayout.setBackgroundColor(eink ? L_BG : D_BG);
        Api26Helper.applySystemBarAppearance(this, eink);

        settingsBackBtn.setText(tr("‹ 뒤로", "‹ Back"));
        if (eink) {
            styleButton(settingsBackBtn, false, true);
        } else {
            styleDarkActionButton(settingsBackBtn, false);
        }
        settingsTitleView.setText(isServerTab
                ? tr("리더기 설정", "Reader Settings")
                : tr("리모컨 설정", "Remote Settings"));
        settingsTitleView.setTextColor(eink ? L_FG : D_FG);
        settingsDivider.setBackgroundColor(eink ? L_FG : D_CARD_ALT);

        if (isServerTab) {
            final boolean showLight = RemotePrefs.isShowLightControls(this);
            final boolean swap = RemotePrefs.isSwapKeys(this);
            final boolean autoWifi = RemotePrefs.isAutoWifi(this);

            LinearLayout ctrlCard = addSettingsSection(tr("리모컨 기능", "Remote Controls"), eink);
            addToggleRow(ctrlCard,
                    tr("조명·색온도 버튼 표시", "Show Light Controls"),
                    tr("리모컨 화면에 밝기·색온도 조절 표시", "Show brightness & warmth buttons"),
                    showLight, eink,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            RemotePrefs.setShowLightControls(MainActivity.this, !showLight);
                            refreshServerUi();
                            renderSettingsScreen();
                        }
                    });
            addToggleRow(ctrlCard,
                    tr("이전/다음 방향 반전", "Swap Prev/Next"),
                    tr("페이지 넘김 방향을 반대로 설정", "Reverse page turn direction"),
                    swap, eink,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            RemotePrefs.setSwapKeys(MainActivity.this, !swap);
                            refreshServerUi();
                            renderSettingsScreen();
                        }
                    });
            addToggleRow(ctrlCard,
                    tr("Wi-Fi 자동 켜기/끄기", "Auto Wi-Fi On/Off"),
                    tr("서버 시작·종료 시 Wi-Fi 자동 전환", "Toggle Wi-Fi with server state"),
                    autoWifi, eink,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            RemotePrefs.setAutoWifi(MainActivity.this, !autoWifi);
                            refreshServerUi();
                            renderSettingsScreen();
                        }
                    });
            final String fixedPin = RemotePrefs.getFixedPin(this);
            addActionRow(ctrlCard,
                    tr("고정 연결 코드 (PIN)", "Fixed Connect Code (PIN)"),
                    TextUtils.isEmpty(fixedPin)
                            ? tr("랜덤 생성 (기본 · 시작마다 변경)", "Random (default · changes each start)")
                            : tr("고정 사용 중: " + fixedPin + " (탭하여 변경·해제)", "Fixed: " + fixedPin + " (tap to edit/clear)"),
                    eink,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            showFixedPinDialog();
                        }
                    });

            final int[] timerValues = {0, 15, 30, 60};
            String[] timerLabels = {tr("끄기", "OFF"), tr("15분", "15m"), tr("30분", "30m"), tr("60분", "60m")};
            int curTimer = RemotePrefs.getIdleTimeoutMin(this);
            int timerIdx = 2;
            for (int i = 0; i < timerValues.length; i++) {
                if (timerValues[i] == curTimer) {
                    timerIdx = i;
                    break;
                }
            }
            LinearLayout timerCard = addSettingsSection(tr("자동 종료 타이머", "Idle Timer"), eink);
            addSegmentRow(timerCard,
                    tr("무조작 시 서버 자동 종료", "Auto-stop when idle"),
                    null, timerLabels, timerIdx, eink,
                    new IntCallback() {
                        @Override
                        public void onSelect(int index) {
                            RemotePrefs.setIdleTimeoutMin(MainActivity.this, timerValues[index]);
                            refreshServerUi();
                            renderSettingsScreen();
                        }
                    });

            LinearLayout sysCard = addSettingsSection(tr("입력 및 언어", "Input & Language"), eink);
            if (Build.VERSION.SDK_INT >= 24 && isAccessibilityServiceDeclared()) {
                final String[] engValues = {
                        RemotePrefs.ENGINE_AUTO,
                        RemotePrefs.ENGINE_ACCESSIBILITY,
                        RemotePrefs.ENGINE_ROOT
                };
                String[] engLabels = {tr("자동", "Auto"), tr("접근성", "Access"), tr("루트(su)", "Root")};
                String curEng = RemotePrefs.getEngine(this);
                int engIdx = 0;
                for (int i = 0; i < engValues.length; i++) {
                    if (engValues[i].equals(curEng)) {
                        engIdx = i;
                        break;
                    }
                }
                addSegmentRow(sysCard,
                        tr("입력 방식", "Input Mode"),
                        null, engLabels, engIdx, eink,
                        new IntCallback() {
                            @Override
                            public void onSelect(int index) {
                                RemotePrefs.setEngine(MainActivity.this, engValues[index]);
                                refreshServerUi();
                                renderSettingsScreen();
                            }
                        });
            }
            addLanguageSegmentRow(sysCard, eink);
        } else {
            final boolean vSwap = RemotePrefs.isClientVolSwap(this);
            final boolean vibe = RemotePrefs.isClientVibrate(this);
            final boolean keep = RemotePrefs.isClientKeepScreen(this);

            LinearLayout ctrlCard = addSettingsSection(tr("조작", "Controls"), eink);
            addToggleRow(ctrlCard,
                    tr("볼륨·페이지키 방향 반전", "Swap Volume / Page Keys"),
                    vSwap ? tr("현재: 상/이전키 = 다음 페이지", "Now: Up/Prev = Next page")
                            : tr("현재: 하/다음키 = 다음 페이지", "Now: Down/Next = Next page"),
                    vSwap, eink,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            RemotePrefs.setClientVolSwap(MainActivity.this, !vSwap);
                            renderSettingsScreen();
                        }
                    });
            addToggleRow(ctrlCard,
                    tr("버튼 진동 피드백", "Haptic Feedback"),
                    tr("페이지 넘김 시 짧은 진동", "Short vibration on page turn"),
                    vibe, eink,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            RemotePrefs.setClientVibrate(MainActivity.this, !vibe);
                            renderSettingsScreen();
                        }
                    });
            addToggleRow(ctrlCard,
                    tr("화면 켜짐 유지", "Keep Screen On"),
                    tr("리모컨 사용 중 화면이 꺼지지 않도록 유지", "Prevent screen timeout while using remote"),
                    keep, eink,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            RemotePrefs.setClientKeepScreen(MainActivity.this, !keep);
                            applyClientScreenFlag();
                            renderSettingsScreen();
                        }
                    });

            LinearLayout dispCard = addSettingsSection(tr("화면 및 언어", "Display & Language"), eink);
            final String[] themeValues = {
                    RemotePrefs.THEME_AUTO,
                    RemotePrefs.THEME_DARK,
                    RemotePrefs.THEME_EINK
            };
            String[] themeLabels = {tr("자동", "Auto"), tr("다크", "Dark"), "E-Ink"};
            String curTheme = RemotePrefs.getClientTheme(this);
            int themeIdx = 0;
            for (int i = 0; i < themeValues.length; i++) {
                if (themeValues[i].equals(curTheme)) {
                    themeIdx = i;
                    break;
                }
            }
            String themeSub = RemotePrefs.THEME_AUTO.equals(curTheme)
                    ? (RemotePrefs.detectDefaultIsServer()
                            ? tr("현재 기기: E-Ink 자동 적용", "Detected: E-Ink theme applied")
                            : tr("현재 기기: 다크 자동 적용", "Detected: Dark theme applied"))
                    : null;
            addSegmentRow(dispCard,
                    tr("화면 테마", "Remote Theme"),
                    themeSub, themeLabels, themeIdx, eink,
                    new IntCallback() {
                        @Override
                        public void onSelect(int index) {
                            RemotePrefs.setClientTheme(MainActivity.this, themeValues[index]);
                            renderSettingsScreen();
                        }
                    });
            addLanguageSegmentRow(dispCard, eink);

            if (isClientBt) {
                LinearLayout btCard = addSettingsSection(tr("블루투스 연결", "Bluetooth"), eink);
                String[] presetLabels = {"PgUp/Dn", "← / →", tr("볼륨", "Vol"), "↑ / ↓"};
                int curPreset = RemotePrefs.getBtKeyPreset(this);
                addSegmentRow(btCard,
                        tr("전송 키", "Key Preset"),
                        Api28BtHidHelper.getPresetLabel(this, curPreset),
                        presetLabels, curPreset, eink,
                        new IntCallback() {
                            @Override
                            public void onSelect(int index) {
                                RemotePrefs.setBtKeyPreset(MainActivity.this, index);
                                renderSettingsScreen();
                            }
                        });
                addActionRow(btCard,
                        tr("기기 변경", "Change Device"),
                        tr("페어링된 리더기 선택 또는 재연결", "Pick or switch paired reader"),
                        eink,
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                showBtDevicePicker();
                            }
                        });
                addActionRow(btCard,
                        tr("다른 기기에서 검색 허용", "Make Discoverable"),
                        tr("120초 동안 리더기에서 검색 가능", "Visible to readers for 120s"),
                        eink,
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                onBtDiscoverableClick();
                            }
                        });
                addActionRow(btCard,
                        tr("폰 블루투스 설정 열기", "Open Bluetooth Settings"),
                        null,
                        eink,
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                openPhoneBtSettings();
                            }
                        });
            } else {
                LinearLayout wifiCard = addSettingsSection(tr("Wi-Fi 연결", "Wi-Fi"), eink);
                addActionRow(wifiCard,
                        tr("리더기 주소 직접 입력", "Enter URL Manually"),
                        tr("IP·포트 주소로 수동 연결", "Connect using IP and port URL"),
                        eink,
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                showManualUrlDialog();
                            }
                        });
            }
        }

        TextView verView = new TextView(this);
        verView.setText(getVersionLabel());
        verView.setTextColor(eink ? L_MUTED : D_SUB);
        verView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        verView.setGravity(Gravity.CENTER);
        verView.setPadding(0, dp(18), 0, dp(6));
        settingsContent.addView(verView);

        settingsScrollView.post(new Runnable() {
            @Override
            public void run() {
                settingsScrollView.scrollTo(0, prevY);
            }
        });
    }

    private void addLanguageSegmentRow(LinearLayout card, boolean eink) {
        final String[] langValues = {RemotePrefs.LANG_AUTO, RemotePrefs.LANG_KO, RemotePrefs.LANG_EN};
        String[] langLabels = {tr("자동", "Auto"), "한국어", "English"};
        String curLang = RemotePrefs.getLanguage(this);
        int langIdx = 0;
        for (int i = 0; i < langValues.length; i++) {
            if (langValues[i].equals(curLang)) {
                langIdx = i;
                break;
            }
        }
        addSegmentRow(card,
                tr("언어 / Language", "Language"),
                null, langLabels, langIdx, eink,
                new IntCallback() {
                    @Override
                    public void onSelect(int index) {
                        RemotePrefs.setLanguage(MainActivity.this, langValues[index]);
                        applyLanguageTexts();
                        btHidHelper.refreshStatusText();
                        renderSettingsScreen();
                    }
                });
    }

    private LinearLayout addSettingsSection(String title, boolean eink) {
        TextView label = new TextView(this);
        label.setText(title);
        label.setTextColor(eink ? L_SUB : D_SUB);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lLp.topMargin = dp(12);
        lLp.bottomMargin = dp(6);
        lLp.leftMargin = dp(4);
        label.setLayoutParams(lLp);
        settingsContent.addView(label);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(eink ? makeBox(L_BG, L_FG, 2, 12) : makeFlatDarkBox(D_CARD, 14));
        card.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        settingsContent.addView(card);
        return card;
    }

    private void addSettingsDividerIfNeeded(LinearLayout card, boolean eink) {
        if (card.getChildCount() > 0) {
            View div = new View(this);
            div.setBackgroundColor(eink ? Color.parseColor("#DDDDDD") : Color.parseColor("#222222"));
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
            dLp.leftMargin = dp(14);
            dLp.rightMargin = dp(14);
            div.setLayoutParams(dLp);
            card.addView(div);
        }
    }

    private void addToggleRow(LinearLayout card, String title, String sub,
                              boolean checked, boolean eink, View.OnClickListener onClick) {
        addSettingsDividerIfNeeded(card, eink);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(13), dp(14), dp(13));
        row.setClickable(true);
        row.setOnClickListener(onClick);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        cLp.rightMargin = dp(10);
        col.setLayoutParams(cLp);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextColor(eink ? L_FG : D_FG);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(tvTitle);

        if (!TextUtils.isEmpty(sub)) {
            TextView tvSub = new TextView(this);
            tvSub.setText(sub);
            tvSub.setTextColor(eink ? L_SUB : D_SUB);
            tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            tvSub.setPadding(0, dp(2), 0, 0);
            col.addView(tvSub);
        }
        row.addView(col);

        TextView pill = new TextView(this);
        pill.setText(checked ? "ON" : "OFF");
        pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        pill.setTypeface(Typeface.DEFAULT_BOLD);
        pill.setGravity(Gravity.CENTER);
        pill.setLayoutParams(new LinearLayout.LayoutParams(dp(56), dp(28)));
        if (eink) {
            if (checked) {
                pill.setBackground(makeBox(L_FG, L_FG, 1, 14));
                pill.setTextColor(L_BG);
            } else {
                pill.setBackground(makeBox(L_BG, L_FG, 1, 14));
                pill.setTextColor(L_FG);
            }
        } else {
            if (checked) {
                pill.setBackground(makeFlatDarkBox(D_BTN_LIGHT, 14));
                pill.setTextColor(D_BG);
            } else {
                pill.setBackground(makeFlatDarkBox(D_CARD_ALT, 14));
                pill.setTextColor(D_SUB);
            }
        }
        row.addView(pill);
        card.addView(row);
    }

    private void addSegmentRow(LinearLayout card, String title, String sub,
                               String[] labels, int selectedIdx, boolean eink, final IntCallback onSelect) {
        addSettingsDividerIfNeeded(card, eink);

        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(dp(14), dp(12), dp(14), dp(13));

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextColor(eink ? L_FG : D_FG);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        block.addView(tvTitle);

        if (!TextUtils.isEmpty(sub)) {
            TextView tvSub = new TextView(this);
            tvSub.setText(sub);
            tvSub.setTextColor(eink ? L_SUB : D_SUB);
            tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            tvSub.setPadding(0, dp(2), 0, 0);
            block.addView(tvSub);
        }

        LinearLayout segBar = new LinearLayout(this);
        segBar.setOrientation(LinearLayout.HORIZONTAL);
        segBar.setPadding(dp(3), dp(3), dp(3), dp(3));
        segBar.setBackground(eink ? makeBox(L_SOFT, L_FG, 1, 10) : makeFlatDarkBox(D_BG, 10));
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(36));
        sbLp.topMargin = dp(8);
        segBar.setLayoutParams(sbLp);

        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            boolean sel = (i == selectedIdx);
            Button b = makeFlatButton(labels[i], 0, LinearLayout.LayoutParams.MATCH_PARENT, 12);
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            if (i < labels.length - 1) {
                bLp.rightMargin = dp(3);
            }
            b.setLayoutParams(bLp);
            styleClientSegmentButton(b, sel, eink);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (onSelect != null) {
                        onSelect.onSelect(idx);
                    }
                }
            });
            segBar.addView(b);
        }
        block.addView(segBar);
        card.addView(block);
    }

    private void addActionRow(LinearLayout card, String title, String sub,
                              boolean eink, View.OnClickListener onClick) {
        addSettingsDividerIfNeeded(card, eink);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(13), dp(14), dp(13));
        row.setClickable(true);
        row.setOnClickListener(onClick);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        cLp.rightMargin = dp(8);
        col.setLayoutParams(cLp);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextColor(eink ? L_FG : D_FG);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(tvTitle);

        if (!TextUtils.isEmpty(sub)) {
            TextView tvSub = new TextView(this);
            tvSub.setText(sub);
            tvSub.setTextColor(eink ? L_SUB : D_SUB);
            tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            tvSub.setPadding(0, dp(2), 0, 0);
            col.addView(tvSub);
        }
        row.addView(col);

        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextColor(eink ? L_SUB : D_SUB);
        arrow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        row.addView(arrow);

        card.addView(row);
    }

    private String getVersionLabel() {
        try {
            String ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return "InkRemote v" + (ver != null ? ver : "");
        } catch (Throwable ignored) {
            return "InkRemote";
        }
    }

    private void requestPermissionsCompat(String[] perms, int code) {
        if (Build.VERSION.SDK_INT >= 23) {
            Api23PermInner.req(this, perms, code);
        }
    }

    private static final class Api23PermInner {
        static void req(Activity act, String[] perms, int code) {
            act.requestPermissions(perms, code);
        }
    }

    private void performClientPageTurn(boolean next) {
        if (isClientBt) {
            if (!btHidHelper.isConnected()) {
                showToast(tr("먼저 [연결]을 눌러 기기를 연결하세요.", "Tap Connect first."));
                return;
            }
            if (RemotePrefs.isClientVibrate(this)) {
                Api26Helper.vibrateShort(this, 12L);
            }
            int preset = RemotePrefs.getBtKeyPreset(this);
            boolean ok = btHidHelper.sendPageTurn(next, preset);
            cliStatusView.setText(ok
                    ? (next ? tr("다음  ›", "Next  ›") : tr("‹  이전", "‹  Prev"))
                    : tr("전송 실패", "Send failed"));
        } else {
            sendClientAction(next ? "/next" : "/prev",
                    next ? tr("다음  ›", "Next  ›") : tr("‹  이전", "‹  Prev"), true);
        }
    }

    private void applyClientScreenFlag() {
        if (!isServerTab && RemotePrefs.isClientKeepScreen(this)) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private void onToggleServer() {
        Intent svc = new Intent(this, RemoteServerService.class);
        if (RemoteServerService.isRunning()) {
            stopService(svc);
        } else {
            svc.setAction(RemoteServerService.ACTION_START);
            Api26Helper.startForegroundServiceCompat(this, svc);
        }
    }

    private void refreshServerUi() {
        boolean running = RemoteServerService.isRunning();
        srvStatusView.setText(RemoteServerService.getStatusText(this));
        srvToggleBtn.setText(running ? tr("중지", "Stop") : tr("시작", "Start"));
        styleButton(srvToggleBtn, running, true);

        srvHomeBtn.setEnabled(running);
        styleButton(srvHomeBtn, false, running);
        srvStopCloseBtn.setText(running ? tr("끄고 닫기", "Stop & Close") : tr("닫기", "Close"));

        if (Build.VERSION.SDK_INT >= 24 && isAccessibilityServiceDeclared()) {
            boolean accOn = InkRemoteAccessibilityService.isEnabledNow();
            accBanner.setVisibility(accOn ? View.GONE : View.VISIBLE);
        } else {
            accBanner.setVisibility(View.GONE);
        }

        String url = RemoteServerService.getCurrentUrl();
        String code = RemoteServerService.getCurrentCode();
        if (running && !TextUtils.isEmpty(url)) {
            qrBox.setBackground(makeBox(L_BG, L_FG, 2, 10));
            if (!TextUtils.isEmpty(code)) {
                codeValueView.setText(formatPairCodeDisplay(code));
                codeBox.setVisibility(View.VISIBLE);
            } else {
                codeBox.setVisibility(View.GONE);
            }
            qrImageView.setVisibility(View.VISIBLE);
            if (!url.equals(lastQrUrl) || currentQrBitmap == null) {
                recycleQrBitmap();
                try {
                    currentQrBitmap = QrCodeGenerator.renderBitmap(url, dp(170));
                    qrImageView.setImageBitmap(currentQrBitmap);
                    lastQrUrl = url;
                } catch (Exception e) {
                    qrImageView.setVisibility(View.GONE);
                    lastQrUrl = "";
                }
            }
            urlView.setText(url);
            urlView.setVisibility(View.VISIBLE);
            qrGuideView.setText(tr("폰 InkRemote에서 [코드] 입력 또는 QR 스캔", "Enter code in InkRemote or scan QR"));
        } else if (running) {
            qrBox.setBackground(makeBox(L_SOFT, L_MUTED, 1, 10));
            codeBox.setVisibility(View.GONE);
            qrImageView.setVisibility(View.GONE);
            urlView.setVisibility(View.GONE);
            qrGuideView.setText(tr("Wi-Fi 연결을 기다리는 중...", "Waiting for Wi-Fi..."));
        } else {
            qrBox.setBackground(makeBox(L_SOFT, L_MUTED, 1, 10));
            codeBox.setVisibility(View.GONE);
            qrImageView.setVisibility(View.GONE);
            urlView.setVisibility(View.GONE);
            lastQrUrl = "";
            recycleQrBitmap();
            qrGuideView.setText(tr("시작을 누르면 폰으로 페이지를 넘길 수 있습니다", "Tap Start to control pages from your phone"));
        }

        String ev = RemoteServerService.getLastEventText();
        if (!TextUtils.isEmpty(ev)) {
            srvEventView.setText(tr("최근 동작: ", "Last: ") + ev);
            srvEventView.setVisibility(View.VISIBLE);
        } else {
            srvEventView.setVisibility(View.GONE);
        }

        refreshServerOptionSummary();
    }

    private void refreshServerOptionSummary() {
        boolean showLight = RemotePrefs.isShowLightControls(this);
        boolean swap = RemotePrefs.isSwapKeys(this);
        boolean autoWifi = RemotePrefs.isAutoWifi(this);
        int timeoutMin = RemotePrefs.getIdleTimeoutMin(this);

        StringBuilder sb = new StringBuilder();
        sb.append(tr("조명 버튼 ", "Light ")).append(showLight ? tr("켜짐", "ON") : tr("꺼짐", "OFF"));
        if (swap) {
            sb.append(tr(" · 방향 반전", " · Swapped"));
        }
        if (autoWifi) {
            sb.append(tr(" · Wi-Fi 자동", " · Auto Wi-Fi"));
        }
        String fixedPin = RemotePrefs.getFixedPin(this);
        if (!TextUtils.isEmpty(fixedPin)) {
            sb.append(tr(" · 고정 " + fixedPin, " · PIN " + fixedPin));
        }
        sb.append(" · ").append(timeoutMin > 0 ? (timeoutMin + tr("분", "m")) : tr("타이머 끔", "No timer"));
        srvOptSummary.setText(sb.toString());
    }

    private void restoreLastClientUrl() {
        String saved = RemotePrefs.getLastClientUrl(this);
        if (!TextUtils.isEmpty(saved)) {
            String savedModel = RemotePrefs.getLastClientModel(this);
            parseAndSetTarget(saved,
                    !TextUtils.isEmpty(savedModel) ? savedModel : tr("저장된 주소", "Saved Reader"),
                    false);
        }
    }

    private boolean hasClientTarget() {
        return !TextUtils.isEmpty(clientBaseOrigin) && !TextUtils.isEmpty(clientToken);
    }

    private boolean parseAndSetTarget(String urlStr, String modelHint, boolean save) {
        if (TextUtils.isEmpty(urlStr)) return false;
        String s = urlStr.trim();
        if (!s.startsWith("http://") && !s.startsWith("https://")) {
            s = "http://" + s;
        }
        int rIdx = s.indexOf("/r/");
        if (rIdx <= 7) return false;
        String origin = s.substring(0, rIdx);
        String tok = s.substring(rIdx + 3);
        int qIdx = tok.indexOf('?');
        if (qIdx >= 0) tok = tok.substring(0, qIdx);
        if (tok.endsWith("/")) tok = tok.substring(0, tok.length() - 1);
        if (TextUtils.isEmpty(tok)) return false;

        clientBaseOrigin = origin;
        clientToken = tok;
        clientModelName = !TextUtils.isEmpty(modelHint) ? modelHint : origin.replace("http://", "");
        if (save) {
            RemotePrefs.setLastClientUrl(this, origin + "/r/" + tok);
        }
        cliTargetView.setText(clientModelName);
        return true;
    }

    private String formatPairCodeDisplay(String code) {
        if (TextUtils.isEmpty(code)) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < code.length(); i++) {
            if (i > 0) sb.append(' ');
            sb.append(code.charAt(i));
        }
        return sb.toString();
    }

    private Dialog createThemedDialog() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        return dialog;
    }

    private LinearLayout makeThemedDialogCard(boolean eink) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(18), dp(18), dp(16));
        card.setBackground(eink
                ? makeBox(L_BG, L_FG, 2, 14)
                : makeBox(Color.parseColor("#181818"), Color.parseColor("#333333"), 1, 16));
        return card;
    }

    private void styleThemedEditText(EditText et, boolean eink) {
        et.setTextColor(eink ? L_FG : D_FG);
        et.setHintTextColor(eink ? L_MUTED : D_SUB);
        et.setPadding(dp(14), dp(12), dp(14), dp(12));
        et.setBackground(eink
                ? makeBox(L_SOFT, L_FG, 2, 10)
                : makeBox(D_BG, Color.parseColor("#3A3A3A"), 1, 12));
    }

    private LinearLayout makeThemedDialogButtons(final Dialog dialog, String cancelLabel, String okLabel,
                                                 boolean eink, final Runnable onOk) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(42));
        rLp.topMargin = dp(16);
        row.setLayoutParams(rLp);

        Button cancelBtn = makeFlatButton(cancelLabel, 0, dp(42), 14);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        cLp.rightMargin = dp(8);
        cancelBtn.setLayoutParams(cLp);
        styleClientActionButton(cancelBtn, false, eink);
        cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        row.addView(cancelBtn);

        Button okBtn = makeFlatButton(okLabel, 0, dp(42), 14);
        okBtn.setLayoutParams(new LinearLayout.LayoutParams(0, dp(42), 1f));
        styleClientActionButton(okBtn, true, eink);
        okBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onOk.run();
            }
        });
        row.addView(okBtn);
        return row;
    }

    private void showThemedDialog(Dialog dialog, View card, boolean showKeyboard) {
        dialog.setContentView(card);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            if (showKeyboard) {
                win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
            }
        }
        dialog.show();
        if (win != null) {
            DisplayMetrics dm = getResources().getDisplayMetrics();
            int targetW = Math.min(Math.round(dm.widthPixels * 0.9f), dp(380));
            win.setLayout(targetW, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private void showPairCodeDialog() {
        final boolean eink = isServerTab || isClientEinkTheme();
        final Dialog dialog = createThemedDialog();
        LinearLayout card = makeThemedDialogCard(eink);

        TextView title = new TextView(this);
        title.setText(tr("4자리 연결 코드 입력", "Enter 4-Digit Code"));
        title.setTextColor(eink ? L_FG : D_FG);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(title);

        TextView sub = new TextView(this);
        sub.setText(tr("리더기 화면에 표시된 숫자 4자리를 입력하세요.", "Enter the 4-digit code shown on your e-reader."));
        sub.setTextColor(eink ? L_SUB : D_SUB);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        sub.setPadding(0, dp(4), 0, dp(14));
        card.addView(sub);

        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        et.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        et.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        et.setGravity(Gravity.CENTER);
        et.setSingleLine(true);
        et.setHint("0000");
        et.setImeOptions(EditorInfo.IME_ACTION_DONE);
        styleThemedEditText(et, eink);
        et.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        card.addView(et);

        final AtomicBoolean submitted = new AtomicBoolean(false);
        final Runnable submitAction = new Runnable() {
            @Override
            public void run() {
                String code = et.getText().toString().trim();
                if (code.matches("\\d{4}")) {
                    if (submitted.compareAndSet(false, true)) {
                        if (dialog.isShowing()) {
                            dialog.dismiss();
                        }
                        connectByPairCode(code);
                    }
                } else {
                    showToast(tr("숫자 4자리를 입력하세요.", "Please enter 4 digits."));
                }
            }
        };

        et.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    submitAction.run();
                    return true;
                }
                return false;
            }
        });

        et.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (s == null) return;
                final String code = s.toString().trim();
                if (code.length() == 4 && code.matches("\\d{4}") && submitted.compareAndSet(false, true)) {
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (dialog.isShowing()) {
                                dialog.dismiss();
                            }
                            connectByPairCode(code);
                        }
                    });
                }
            }
        });

        card.addView(makeThemedDialogButtons(dialog, tr("취소", "Cancel"), tr("연결", "Connect"), eink, submitAction));
        showThemedDialog(dialog, card, true);
        et.requestFocus();
    }

    private void showFixedPinDialog() {
        final boolean eink = isServerTab || isClientEinkTheme();
        final String curPin = RemotePrefs.getFixedPin(this);
        final Dialog dialog = createThemedDialog();
        LinearLayout card = makeThemedDialogCard(eink);

        TextView title = new TextView(this);
        title.setText(tr("고정 연결 코드 (PIN)", "Fixed Connect Code (PIN)"));
        title.setTextColor(eink ? L_FG : D_FG);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(title);

        TextView sub = new TextView(this);
        sub.setText(tr(
                "숫자 4자리를 입력하면 항상 같은 코드로 시작합니다.\n비워두고 저장하면 랜덤 생성으로 돌아갑니다.",
                "Enter 4 digits to always start with the same code.\nLeave blank and save to use random codes."));
        sub.setTextColor(eink ? L_SUB : D_SUB);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        sub.setPadding(0, dp(4), 0, dp(14));
        card.addView(sub);

        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        et.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        et.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        et.setGravity(Gravity.CENTER);
        et.setSingleLine(true);
        et.setHint("0000");
        et.setImeOptions(EditorInfo.IME_ACTION_DONE);
        styleThemedEditText(et, eink);
        et.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        if (!TextUtils.isEmpty(curPin)) {
            et.setText(curPin);
            et.setSelection(curPin.length());
        }
        card.addView(et);

        if (!TextUtils.isEmpty(curPin)) {
            Button resetBtn = makeFlatButton(tr("랜덤 생성으로 되돌리기", "Reset to Random"), 0, dp(38), 13);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(38));
            rLp.topMargin = dp(10);
            resetBtn.setLayoutParams(rLp);
            styleClientActionButton(resetBtn, false, eink);
            resetBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (dialog.isShowing()) {
                        dialog.dismiss();
                    }
                    applyFixedPin("");
                }
            });
            card.addView(resetBtn);
        }

        final Runnable submitAction = new Runnable() {
            @Override
            public void run() {
                String code = et.getText().toString().trim();
                if (TextUtils.isEmpty(code)) {
                    if (dialog.isShowing()) {
                        dialog.dismiss();
                    }
                    applyFixedPin("");
                } else if (code.matches("\\d{4}")) {
                    if (dialog.isShowing()) {
                        dialog.dismiss();
                    }
                    applyFixedPin(code);
                } else {
                    showToast(tr("숫자 4자리를 입력하거나 비워두세요.", "Enter 4 digits or leave blank."));
                }
            }
        };

        et.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    submitAction.run();
                    return true;
                }
                return false;
            }
        });

        card.addView(makeThemedDialogButtons(dialog, tr("취소", "Cancel"), tr("저장", "Save"), eink, submitAction));
        showThemedDialog(dialog, card, true);
        et.requestFocus();
    }

    private void applyFixedPin(String newPin) {
        RemotePrefs.setFixedPin(this, newPin);
        if (RemoteServerService.isRunning()) {
            try {
                Intent svc = new Intent(this, RemoteServerService.class);
                svc.setAction(RemoteServerService.ACTION_UPDATE_PIN);
                startService(svc);
            } catch (Exception ignored) {
            }
        }
        refreshServerUi();
        renderSettingsScreen();
        if (TextUtils.isEmpty(newPin)) {
            showToast(tr("랜덤 연결 코드로 변경됨", "Switched to random code"));
        } else {
            showToast(tr("고정 코드 " + newPin + " 저장됨", "Fixed code " + newPin + " saved"));
        }
    }

    private void connectByPairCode(final String code) {
        if (TextUtils.isEmpty(code) || !code.matches("\\d{4}")) {
            showToast(tr("숫자 4자리를 입력하세요.", "Please enter 4 digits."));
            return;
        }
        if (clientSearching) {
            showToast(tr("이미 리더기를 찾는 중입니다.", "Already searching for a reader."));
            return;
        }
        clientSearching = true;
        cliStatusView.setText(tr("코드 " + code + " 리더기 찾는 중...", "Connecting with code " + code + "..."));

        final String savedOrigin = extractOrigin(
                !TextUtils.isEmpty(clientBaseOrigin) ? clientBaseOrigin : RemotePrefs.getLastClientUrl(this));
        final int port = RemotePrefs.getPort(this);

        new Thread(new Runnable() {
            @Override
            public void run() {
                FoundReader matched = null;

                // 1단계: 최근 연결 IP 직결 시도 (<0.1초)
                if (!TextUtils.isEmpty(savedOrigin)) {
                    JSONObject obj = httpGetStateFast(savedOrigin + "/api/" + code + "/state", 450, 600);
                    if (obj != null) {
                        matched = foundReaderFromOrigin(savedOrigin, code, obj, port);
                    }
                }

                // 2단계: UDP 브로드캐스트 탐색 (0.4~0.8초)
                if (matched == null) {
                    List<FoundReader> udpList = discoverViaUdp(2, 350, code);
                    for (FoundReader r : udpList) {
                        if (code.equals(r.token)) {
                            matched = r;
                            break;
                        }
                    }
                }

                // 3단계: /24 서브넷 병렬 HTTP 스캔 폴백 (UDP 차단 공유기·핫스팟 대응)
                if (matched == null) {
                    matched = scanSubnetByCode(code, port);
                }

                final FoundReader result = matched;
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        clientSearching = false;
                        if (isFinishing()) return;
                        if (result != null) {
                            selectFoundReader(result);
                            cliStatusView.setText(tr(
                                    "연결됨 (코드 " + code + ") · 볼륨 하: 다음 / 상: 이전",
                                    "Connected (Code " + code + ") · Vol Down: Next / Up: Prev"));
                        } else {
                            cliStatusView.setText(tr(
                                    "코드 " + code + " 리더기를 찾지 못했습니다. 같은 Wi-Fi인지 확인하세요.",
                                    "Reader with code " + code + " not found. Check same Wi-Fi."));
                        }
                    }
                });
            }
        }, "InkRemoteCodeConnect").start();
    }

    private String extractOrigin(String urlOrOrigin) {
        if (TextUtils.isEmpty(urlOrOrigin)) return "";
        String s = urlOrOrigin.trim();
        if (!s.startsWith("http://") && !s.startsWith("https://")) {
            s = "http://" + s;
        }
        int rIdx = s.indexOf("/r/");
        if (rIdx > 7) {
            s = s.substring(0, rIdx);
        }
        int apiIdx = s.indexOf("/api/");
        if (apiIdx > 7) {
            s = s.substring(0, apiIdx);
        }
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private FoundReader foundReaderFromOrigin(String origin, String code, JSONObject obj, int defaultPort) {
        String hostPort = origin.replace("http://", "").replace("https://", "");
        String ip = hostPort;
        int port = defaultPort;
        int colon = hostPort.lastIndexOf(':');
        if (colon > 0) {
            ip = hostPort.substring(0, colon);
            try {
                port = Integer.parseInt(hostPort.substring(colon + 1));
            } catch (Exception ignored) {
            }
        }
        String model = obj != null ? obj.optString("model", "E-Reader") : "E-Reader";
        if (TextUtils.isEmpty(model)) model = "E-Reader";
        return new FoundReader(ip, port, code, model);
    }

    private FoundReader scanSubnetByCode(final String code, final int port) {
        Set<String> selfIps = new LinkedHashSet<String>();
        Set<String> prefixes = collectLocalIpv4Prefixes(selfIps);
        if (prefixes.isEmpty()) {
            return null;
        }

        final AtomicReference<FoundReader> matched = new AtomicReference<FoundReader>(null);
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final ExecutorService pool = Executors.newFixedThreadPool(48);

        try {
            for (final String prefix : prefixes) {
                for (int i = 1; i <= 254; i++) {
                    if (cancelled.get()) break;
                    final String ip = prefix + i;
                    if (selfIps.contains(ip)) continue;
                    pool.execute(new Runnable() {
                        @Override
                        public void run() {
                            if (cancelled.get() || Thread.currentThread().isInterrupted()) return;
                            String url = "http://" + ip + ":" + port + "/api/" + code + "/state";
                            JSONObject obj = httpGetStateFast(url, 350, 500);
                            if (obj != null && cancelled.compareAndSet(false, true)) {
                                String model = obj.optString("model", "E-Reader");
                                if (TextUtils.isEmpty(model)) model = "E-Reader";
                                matched.set(new FoundReader(ip, port, code, model));
                                pool.shutdownNow();
                            }
                        }
                    });
                }
            }
            pool.shutdown();
            pool.awaitTermination(4, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } finally {
            pool.shutdownNow();
        }
        return matched.get();
    }

    private Set<String> collectLocalIpv4Prefixes(Set<String> selfIps) {
        Set<String> prefixes = new LinkedHashSet<String>();
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                WifiInfo wi = wm.getConnectionInfo();
                if (wi != null && wi.getIpAddress() != 0) {
                    int ipInt = wi.getIpAddress();
                    String ip = String.format(Locale.US, "%d.%d.%d.%d",
                            (ipInt & 0xff), (ipInt >> 8 & 0xff), (ipInt >> 16 & 0xff), (ipInt >> 24 & 0xff));
                    if (isPrivateIpv4(ip)) {
                        selfIps.add(ip);
                        prefixes.add(ipv4Prefix(ip));
                    }
                }
            }
        } catch (Exception ignored) {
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
                        String ip = addr.getHostAddress();
                        if (isPrivateIpv4(ip)) {
                            selfIps.add(ip);
                            prefixes.add(ipv4Prefix(ip));
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return prefixes;
    }

    private boolean isPrivateIpv4(String ip) {
        if (TextUtils.isEmpty(ip)) return false;
        if (ip.startsWith("192.168.") || ip.startsWith("10.")) {
            return true;
        }
        if (ip.startsWith("172.")) {
            String[] parts = ip.split("\\.");
            if (parts.length == 4) {
                try {
                    int second = Integer.parseInt(parts[1]);
                    return second >= 16 && second <= 31;
                } catch (Exception ignored) {
                }
            }
        }
        return false;
    }

    private String ipv4Prefix(String ip) {
        int lastDot = ip.lastIndexOf('.');
        return lastDot > 0 ? ip.substring(0, lastDot + 1) : "";
    }

    private List<FoundReader> discoverViaUdp(int rounds, int timeoutMs, String targetCode) {
        Map<String, FoundReader> found = new LinkedHashMap<String, FoundReader>();
        DatagramSocket ds = null;
        try {
            ds = new DatagramSocket();
            ds.setBroadcast(true);
            ds.setSoTimeout(timeoutMs);

            byte[] req = RemoteServerService.DISCOVER_REQ.getBytes(UTF8);
            List<InetAddress> targets = getBroadcastAddresses();
            for (int round = 0; round < rounds; round++) {
                for (InetAddress addr : targets) {
                    try {
                        ds.send(new DatagramPacket(req, req.length, addr, RemoteServerService.DISCOVERY_UDP_PORT));
                    } catch (Exception ignored) {
                    }
                }
                long end = System.currentTimeMillis() + timeoutMs;
                byte[] buf = new byte[256];
                while (System.currentTimeMillis() < end) {
                    try {
                        DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                        ds.receive(pkt);
                        String resp = new String(pkt.getData(), 0, pkt.getLength(), UTF8).trim();
                        if (resp.startsWith(RemoteServerService.DISCOVER_RESP_PREFIX)) {
                            String[] parts = resp.split("\\|", 4);
                            if (parts.length >= 3) {
                                int port = Integer.parseInt(parts[1]);
                                String tok = parts[2];
                                String model = parts.length >= 4 ? parts[3] : "E-Reader";
                                String ip = pkt.getAddress().getHostAddress();
                                FoundReader reader = new FoundReader(ip, port, tok, model);
                                found.put(ip, reader);
                                if (!TextUtils.isEmpty(targetCode) && targetCode.equals(tok)) {
                                    return new ArrayList<FoundReader>(found.values());
                                }
                            }
                        }
                    } catch (Exception timeoutOrErr) {
                        break;
                    }
                }
                if (TextUtils.isEmpty(targetCode) && !found.isEmpty() && round >= 1) {
                    break;
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (ds != null) {
                try {
                    ds.close();
                } catch (Exception ignored) {
                }
            }
        }
        return new ArrayList<FoundReader>(found.values());
    }

    private void startUdpDiscovery(final boolean silentIfNotFound) {
        if (clientSearching) return;
        clientSearching = true;
        cliStatusView.setText(tr("같은 Wi-Fi에서 리더기 찾는 중...", "Searching on local Wi-Fi..."));

        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<FoundReader> list = discoverViaUdp(3, 450, null);
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        clientSearching = false;
                        if (isFinishing()) return;
                        if (list.isEmpty()) {
                            cliStatusView.setText(silentIfNotFound && hasClientTarget()
                                    ? tr("자동 탐색 응답 없음 (기존 주소 유지)", "No response (keeping saved URL)")
                                    : tr("자동 탐색 실패 · [코드]로 4자리 코드를 입력해 보세요", "Not found · Try entering the 4-digit Code"));
                        } else if (list.size() == 1) {
                            selectFoundReader(list.get(0));
                        } else {
                            showReaderPickerDialog(list);
                        }
                    }
                });
            }
        }, "InkRemoteDiscover").start();
    }

    private List<InetAddress> getBroadcastAddresses() {
        List<InetAddress> list = new ArrayList<InetAddress>();
        try {
            list.add(InetAddress.getByName("255.255.255.255"));
        } catch (Exception ignored) {
        }
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                WifiInfo wi = wm.getConnectionInfo();
                if (wi != null && wi.getIpAddress() != 0) {
                    int ip = wi.getIpAddress();
                    String sub = String.format(Locale.US, "%d.%d.%d.255",
                            (ip & 0xff), (ip >> 8 & 0xff), (ip >> 16 & 0xff));
                    InetAddress bcast = InetAddress.getByName(sub);
                    if (!list.contains(bcast)) {
                        list.add(bcast);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        try {
            Enumeration<NetworkInterface> en = NetworkInterface.getNetworkInterfaces();
            while (en != null && en.hasMoreElements()) {
                NetworkInterface intf = en.nextElement();
                if (intf.isLoopback() || !intf.isUp()) continue;
                for (java.net.InterfaceAddress ia : intf.getInterfaceAddresses()) {
                    InetAddress bcast = ia.getBroadcast();
                    if (bcast != null && !list.contains(bcast)) {
                        list.add(bcast);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    private void selectFoundReader(FoundReader r) {
        String url = "http://" + r.ip + ":" + r.port + "/r/" + r.token;
        parseAndSetTarget(url, r.model, true);
        cliStatusView.setText(tr("연결됨 · 볼륨 하: 다음 / 상: 이전", "Connected · Vol Down: Next / Up: Prev"));
        syncClientStateAsync();
    }

    private void showReaderPickerDialog(final List<FoundReader> list) {
        String[] items = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            FoundReader r = list.get(i);
            items[i] = r.model + " (" + r.ip + ")";
        }
        new AlertDialog.Builder(this)
                .setTitle(tr("연결할 리더기 선택", "Select Reader"))
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        selectFoundReader(list.get(which));
                    }
                })
                .setNegativeButton(tr("취소", "Cancel"), null)
                .show();
    }

    private void showManualUrlDialog() {
        final boolean eink = isServerTab || isClientEinkTheme();
        final Dialog dialog = createThemedDialog();
        LinearLayout card = makeThemedDialogCard(eink);

        TextView title = new TextView(this);
        title.setText(tr("리모컨 주소 직접 입력", "Enter URL Manually"));
        title.setTextColor(eink ? L_FG : D_FG);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(title);

        TextView sub = new TextView(this);
        sub.setText(tr("리더기 화면에 표시된 http://... 주소를 입력하세요.", "Enter the http://... URL shown on the reader."));
        sub.setTextColor(eink ? L_SUB : D_SUB);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        sub.setPadding(0, dp(4), 0, dp(14));
        card.addView(sub);

        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        et.setTypeface(Typeface.MONOSPACE);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        et.setSingleLine(true);
        et.setHint("http://192.168.0.58:8765/r/4829");
        et.setImeOptions(EditorInfo.IME_ACTION_DONE);
        styleThemedEditText(et, eink);
        String prev = RemotePrefs.getLastClientUrl(this);
        if (!TextUtils.isEmpty(prev)) {
            et.setText(prev);
            et.setSelection(prev.length());
        }
        et.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        card.addView(et);

        final Runnable submitAction = new Runnable() {
            @Override
            public void run() {
                String val = et.getText().toString().trim();
                if (parseAndSetTarget(val, "", true)) {
                    if (dialog.isShowing()) {
                        dialog.dismiss();
                    }
                    if (isSettingsOpen) {
                        closeSettingsScreen();
                    }
                    syncClientStateAsync();
                } else {
                    showToast(tr("올바른 InkRemote 주소(/r/코드 포함)가 아닙니다.", "Invalid InkRemote URL (must include /r/code)."));
                }
            }
        };

        et.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    submitAction.run();
                    return true;
                }
                return false;
            }
        });

        card.addView(makeThemedDialogButtons(dialog, tr("취소", "Cancel"), tr("연결", "Connect"), eink, submitAction));
        showThemedDialog(dialog, card, true);
        et.requestFocus();
    }

    private void syncClientStateAsync() {
        if (!hasClientTarget()) return;
        final String targetUrl = clientBaseOrigin + "/api/" + clientToken + "/state";
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final JSONObject obj = httpRequest(targetUrl, "GET");
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isFinishing()) {
                                applyClientServerJson(obj, tr("연결됨", "Connected"));
                            }
                        }
                    });
                } catch (Exception e) {
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isFinishing()) {
                                cliStatusView.setText(tr("응답 없음 - [찾기]로 다시 연결하세요", "No response - tap Find to reconnect"));
                            }
                        }
                    });
                }
            }
        }).start();
    }

    private void sendClientAction(final String pathAndQuery, final String label, boolean vibrate) {
        if (!hasClientTarget()) {
            showToast(tr("먼저 [찾기]로 리더기를 연결하세요.", "Tap Find to connect a reader first."));
            return;
        }
        if (vibrate && RemotePrefs.isClientVibrate(this)) {
            Api26Helper.vibrateShort(this, 12L);
        }
        final String targetUrl = clientBaseOrigin + "/api/" + clientToken + pathAndQuery;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final JSONObject obj = httpRequest(targetUrl, "POST");
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isFinishing()) {
                                if (obj.optBoolean("needAccessibility", false)) {
                                    applyClientServerJson(obj, tr("리더기에서 InkRemote 접근성을 켜주세요", "Enable InkRemote Accessibility on reader"));
                                } else if (obj.optBoolean("disabled", false)) {
                                    applyClientServerJson(obj, tr("리더기 설정에서 조명 버튼이 꺼져 있습니다", "Light controls are disabled on reader"));
                                } else {
                                    applyClientServerJson(obj, label);
                                }
                            }
                        }
                    });
                } catch (Exception e) {
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isFinishing()) {
                                cliStatusView.setText(tr("전송 실패 - 연결을 확인하세요", "Send failed - check connection"));
                            }
                        }
                    });
                }
            }
        }).start();
    }

    private void applyClientServerJson(JSONObject obj, String statusMsg) {
        if (obj == null) return;
        String model = obj.optString("model", "");
        if (!TextUtils.isEmpty(model)) {
            clientModelName = model;
            RemotePrefs.setLastClientModel(this, model);
            cliTargetView.setText(model);
        }
        boolean showLight = obj.optBoolean("showLight", false);
        cliLightBar.setVisibility(showLight ? View.VISIBLE : View.GONE);
        if (showLight) {
            cliLightLastOn = obj.optBoolean("lightOn", true);
            cliLightLastBr = obj.optInt("brightness", 0);
            cliLightLastCol = obj.optInt("color", 0);
            updateLightLabels();
        }
        if (!TextUtils.isEmpty(statusMsg)) {
            cliStatusView.setText(statusMsg);
        }
    }

    private JSONObject httpGetStateFast(String urlStr, int connectMs, int readMs) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection(Proxy.NO_PROXY);
            conn.setConnectTimeout(connectMs);
            conn.setReadTimeout(readMs);
            conn.setRequestMethod("GET");
            conn.setUseCaches(false);
            int code = conn.getResponseCode();
            if (code != 200) {
                return null;
            }
            BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), UTF8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
            br.close();
            JSONObject obj = new JSONObject(sb.toString());
            return obj.optBoolean("ok", false) ? obj : null;
        } catch (Exception ignored) {
            return null;
        } finally {
            if (conn != null) {
                try {
                    conn.disconnect();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private JSONObject httpRequest(String urlStr, String method) throws Exception {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection(Proxy.NO_PROXY);
            conn.setConnectTimeout(2500);
            conn.setReadTimeout(2500);
            conn.setRequestMethod(method);
            if ("POST".equals(method)) {
                conn.setDoOutput(true);
                conn.setFixedLengthStreamingMode(0);
            }
            int code = conn.getResponseCode();
            BufferedReader br = new BufferedReader(new InputStreamReader(
                    code >= 400 ? conn.getErrorStream() : conn.getInputStream(), UTF8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
            return new JSONObject(sb.toString());
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private void attachSwipe(View target) {
        target.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    touchStartX = event.getX();
                    touchStartY = event.getY();
                } else if (event.getAction() == MotionEvent.ACTION_UP) {
                    float dx = event.getX() - touchStartX;
                    float dy = event.getY() - touchStartY;
                    if (Math.abs(dx) > dp(48) && Math.abs(dx) > Math.abs(dy) * 1.3f) {
                        boolean next = (dx < 0);
                        performClientPageTurn(next);
                        return true;
                    }
                }
                return false;
            }
        });
    }

    // ==================== UI Helpers ====================

    private void recycleQrBitmap() {
        if (currentQrBitmap != null && !currentQrBitmap.isRecycled()) {
            qrImageView.setImageDrawable(null);
            currentQrBitmap.recycle();
        }
        currentQrBitmap = null;
    }

    private Button makeFlatButton(String text, int widthPx, int heightPx, int textSp) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setAllCaps(false);
        btn.setPadding(dp(8), dp(4), dp(8), dp(4));
        btn.setMinimumHeight(0);
        btn.setMinimumWidth(0);
        btn.setLayoutParams(new LinearLayout.LayoutParams(widthPx, heightPx));
        styleButton(btn, false, true);
        return btn;
    }

    private Button makeDarkSmallBtn(String text, View.OnClickListener l) {
        Button b = makeFlatButton(text, dp(64), dp(34), 12);
        b.setBackground(makeFlatDarkBox(D_CARD_ALT, 8));
        b.setTextColor(D_FG);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(64), dp(34));
        lp.leftMargin = dp(6);
        b.setLayoutParams(lp);
        b.setOnClickListener(l);
        cliLightBtns.add(b);
        return b;
    }

    private void styleButton(Button btn, boolean inverted, boolean enabled) {
        btn.setEnabled(enabled);
        if (!enabled) {
            btn.setBackground(makeBox(L_SOFT, L_MUTED, 1, 8));
            btn.setTextColor(L_MUTED);
        } else if (inverted) {
            btn.setBackground(makeBox(L_FG, L_FG, 2, 8));
            btn.setTextColor(L_BG);
        } else {
            btn.setBackground(makeBox(L_BG, L_FG, 2, 8));
            btn.setTextColor(L_FG);
        }
    }

    private void styleDarkPillButton(Button btn, boolean highlighted) {
        btn.setEnabled(true);
        btn.setBackground(makeFlatDarkBox(highlighted ? D_CARD_ALT : D_CARD, 10));
        btn.setTextColor(highlighted ? D_FG : D_SUB);
    }

    private void styleDarkTextButton(Button btn) {
        btn.setEnabled(true);
        btn.setBackgroundColor(Color.TRANSPARENT);
        btn.setTextColor(D_SUB);
    }

    private void styleClientSegmentButton(Button btn, boolean selected, boolean eink) {
        if (!eink) {
            styleDarkSegmentButton(btn, selected);
            return;
        }
        btn.setEnabled(true);
        if (selected) {
            btn.setBackground(makeBox(L_FG, L_FG, 1, 8));
            btn.setTextColor(L_BG);
        } else {
            btn.setBackgroundColor(Color.TRANSPARENT);
            btn.setTextColor(L_FG);
        }
    }

    private void styleClientActionButton(Button btn, boolean primary, boolean eink) {
        if (!eink) {
            styleDarkActionButton(btn, primary);
            return;
        }
        styleButton(btn, primary, true);
    }

    private void styleClientPadButton(Button btn, boolean primary, boolean eink) {
        if (!eink) {
            styleDarkPadButton(btn, primary);
            return;
        }
        btn.setEnabled(true);
        if (primary) {
            btn.setBackground(makeBox(L_BG, L_FG, 3, 14));
            btn.setTextColor(L_FG);
        } else {
            btn.setBackground(makeBox(L_SOFT, L_FG, 2, 14));
            btn.setTextColor(L_FG);
        }
    }

    private void styleDarkSegmentButton(Button btn, boolean selected) {
        btn.setEnabled(true);
        if (selected) {
            btn.setBackground(makeFlatDarkBox(D_CARD_ALT, 8));
            btn.setTextColor(D_FG);
        } else {
            btn.setBackgroundColor(Color.TRANSPARENT);
            btn.setTextColor(D_SUB);
        }
    }

    private void styleDarkActionButton(Button btn, boolean primary) {
        btn.setEnabled(true);
        if (primary) {
            btn.setBackground(makeFlatDarkBox(D_BTN_LIGHT, 18));
            btn.setTextColor(D_BG);
        } else {
            btn.setBackground(makeFlatDarkBox(D_CARD_ALT, 18));
            btn.setTextColor(D_FG);
        }
    }

    private void styleDarkPadButton(Button btn, boolean primary) {
        btn.setEnabled(true);
        btn.setBackground(makeFlatDarkBox(primary ? D_PAD_NEXT : D_PAD_PREV, 18));
        btn.setTextColor(primary ? D_FG : Color.parseColor("#CCCCCC"));
    }

    private GradientDrawable makeFlatDarkBox(int bgColor, int radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bgColor);
        gd.setCornerRadius(dp(radiusDp));
        return gd;
    }

    private GradientDrawable makeBox(int bgColor, int strokeColor, int strokeDp, int radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bgColor);
        gd.setCornerRadius(dp(radiusDp));
        gd.setStroke(dp(strokeDp), strokeColor);
        return gd;
    }

    private View makeDivider(int heightDp, int color, int topMarginDp, int bottomMarginDp) {
        View v = new View(this);
        v.setBackgroundColor(color);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(heightDp)));
        lp.topMargin = topMarginDp;
        lp.bottomMargin = bottomMarginDp;
        v.setLayoutParams(lp);
        return v;
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }

    private void showToast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
