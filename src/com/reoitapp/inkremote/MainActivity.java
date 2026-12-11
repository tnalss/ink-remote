package com.reoitapp.inkremote;

import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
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
import java.net.InetAddress;
import java.net.Proxy;
import java.net.URL;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {

    // Server (E-Ink Light) colors
    private static final int L_BG = Color.WHITE;
    private static final int L_FG = Color.BLACK;
    private static final int L_SUB = Color.parseColor("#444444");
    private static final int L_MUTED = Color.parseColor("#888888");
    private static final int L_SOFT = Color.parseColor("#F2F2F2");

    // Client (OLED Dark) colors
    private static final int D_BG = Color.parseColor("#0B0B0B");
    private static final int D_CARD = Color.parseColor("#181818");
    private static final int D_CARD_ALT = Color.parseColor("#222222");
    private static final int D_BORDER = Color.parseColor("#383838");
    private static final int D_FG = Color.parseColor("#F0F0F0");
    private static final int D_SUB = Color.parseColor("#9A9A9A");

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final int REQ_BT_PERMS = 4001;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Api28BtHidHelper btHidHelper = new Api28BtHidHelper();
    private boolean isServerTab = true;
    private boolean isClientBt = false;
    private boolean receiverRegistered = false;

    // Top tab bar
    private LinearLayout rootLayout;
    private LinearLayout modeBar;
    private Button tabServerBtn;
    private Button tabClientBtn;
    private View serverContainer;
    private View clientContainer;

    // Server views
    private TextView srvStatusView;
    private Button srvToggleBtn;
    private LinearLayout accBanner;
    private TextView accStatusText;
    private Button accOpenBtn;
    private LinearLayout qrBox;
    private ImageView qrImageView;
    private TextView urlView;
    private TextView qrGuideView;
    private TextView srvEventView;
    private Button optLightBtn;
    private Button optSwapBtn;
    private LinearLayout optEngineRow;
    private Button optEngineBtn;
    private Button optWifiBtn;
    private Button optTimeoutBtn;
    private Button srvHomeBtn;
    private Button srvStopCloseBtn;

    private String lastQrUrl = "";
    private Bitmap currentQrBitmap = null;

    // Client views & state
    private Button subWifiBtn;
    private Button subBtBtn;
    private TextView cliTargetView;
    private TextView cliStatusView;
    private Button cliScanBtn;
    private Button cliManualBtn;
    private Button cliPrevBtn;
    private Button cliNextBtn;
    private LinearLayout cliLightBar;
    private TextView cliBrightLabel;
    private TextView cliColorLabel;
    private Button cliBtKeyBtn;
    private Button cliVolSwapBtn;
    private Button cliKeepScreenBtn;

    private String clientBaseOrigin = ""; // e.g. http://192.168.0.58:8765
    private String clientToken = "";
    private String clientModelName = "";
    private boolean clientSearching = false;
    private String btStatusText = "블루투스 HID 대기 중";
    private boolean btConnected = false;
    private String btDeviceName = "";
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
        isServerTab = RemotePrefs.isServerMode(this);
        isClientBt = RemotePrefs.isClientBtMode(this);
        buildUi();
        registerReceiverSafe();
        restoreLastClientUrl();
        applyModeVisibility();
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
        if (!isServerTab) {
            boolean ready = isClientBt ? btHidHelper.isConnected() : hasClientTarget();
            if (ready) {
                int code = event.getKeyCode();
                if (code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_UP) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                        boolean next = (code == KeyEvent.KEYCODE_VOLUME_DOWN);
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
                showToast("블루투스 권한이 거부되었습니다.");
            }
            refreshClientSubModeUi();
        }
    }

    @Override
    public void onBackPressed() {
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
        if (receiverRegistered) return;
        IntentFilter filter = new IntentFilter(RemoteServerService.ACTION_STATE_CHANGED);
        registerReceiver(stateReceiver, filter);
        receiverRegistered = true;
    }

    private void buildUi() {
        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setPadding(dp(14), dp(10), dp(14), dp(10));

        // 상단 모드 전환 탭 바
        modeBar = new LinearLayout(this);
        modeBar.setOrientation(LinearLayout.HORIZONTAL);
        modeBar.setPadding(0, 0, 0, dp(8));

        tabServerBtn = makeFlatButton("리더기 (서버)", 0, dp(36), 13);
        LinearLayout.LayoutParams tsLp = new LinearLayout.LayoutParams(0, dp(36), 1f);
        tsLp.rightMargin = dp(6);
        tabServerBtn.setLayoutParams(tsLp);
        tabServerBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                switchTab(true);
            }
        });
        modeBar.addView(tabServerBtn);

        tabClientBtn = makeFlatButton("폰 (리모컨)", 0, dp(36), 13);
        tabClientBtn.setLayoutParams(new LinearLayout.LayoutParams(0, dp(36), 1f));
        tabClientBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                switchTab(false);
            }
        });
        modeBar.addView(tabClientBtn);
        rootLayout.addView(modeBar);

        serverContainer = buildServerView();
        clientContainer = buildClientView();

        LinearLayout.LayoutParams fillLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        rootLayout.addView(serverContainer, fillLp);
        rootLayout.addView(clientContainer, fillLp);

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

        srvToggleBtn = makeFlatButton("시작", dp(96), dp(42), 14);
        srvToggleBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onToggleServer();
            }
        });
        header.addView(srvToggleBtn);
        wrap.addView(header);

        wrap.addView(makeDivider(2, L_FG, 0, dp(8)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);

        // API 24+ 무루트 접근성 안내 배너
        accBanner = new LinearLayout(this);
        accBanner.setOrientation(LinearLayout.HORIZONTAL);
        accBanner.setGravity(Gravity.CENTER_VERTICAL);
        accBanner.setPadding(dp(10), dp(8), dp(10), dp(8));
        accBanner.setBackground(makeBox(L_SOFT, L_FG, 1, 6));
        LinearLayout.LayoutParams accLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        accLp.bottomMargin = dp(8);
        accBanner.setLayoutParams(accLp);

        accStatusText = new TextView(this);
        accStatusText.setTextColor(L_FG);
        accStatusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        accStatusText.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        accBanner.addView(accStatusText);

        accOpenBtn = makeFlatButton("접근성 설정", dp(96), dp(32), 12);
        accOpenBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                } catch (Exception e) {
                    showToast("설정 > 접근성에서 InkRemote를 켜주세요.");
                }
            }
        });
        accBanner.addView(accOpenBtn);
        if (Build.VERSION.SDK_INT < 24) {
            accBanner.setVisibility(View.GONE);
        }
        body.addView(accBanner);

        // QR 카드
        qrBox = new LinearLayout(this);
        qrBox.setOrientation(LinearLayout.VERTICAL);
        qrBox.setGravity(Gravity.CENTER_HORIZONTAL);
        qrBox.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout.LayoutParams qrBoxLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        qrBoxLp.bottomMargin = dp(10);
        qrBox.setLayoutParams(qrBoxLp);

        qrImageView = new ImageView(this);
        int qrPx = dp(196);
        LinearLayout.LayoutParams qrImgLp = new LinearLayout.LayoutParams(qrPx, qrPx);
        qrImgLp.bottomMargin = dp(8);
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
        qrGuideView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        qrGuideView.setGravity(Gravity.CENTER);
        qrGuideView.setPadding(0, dp(6), 0, 0);
        qrBox.addView(qrGuideView);

        srvEventView = new TextView(this);
        srvEventView.setTextColor(L_SUB);
        srvEventView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        srvEventView.setGravity(Gravity.CENTER);
        srvEventView.setPadding(0, dp(4), 0, 0);
        qrBox.addView(srvEventView);

        body.addView(qrBox);

        // 옵션 카드
        TextView optHeader = new TextView(this);
        optHeader.setText("서버 옵션");
        optHeader.setTextColor(L_FG);
        optHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        optHeader.setTypeface(Typeface.DEFAULT_BOLD);
        optHeader.setPadding(dp(2), dp(2), dp(2), dp(6));
        body.addView(optHeader);

        optLightBtn = makeFlatButton("켜짐", dp(86), dp(34), 12);
        optLightBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !RemotePrefs.isShowLightControls(MainActivity.this);
                RemotePrefs.setShowLightControls(MainActivity.this, next);
                refreshServerOptionButtons();
                showToast(next ? "리모컨 밝기·색온도 버튼 켜짐" : "리모컨 밝기·색온도 버튼 숨김");
            }
        });
        body.addView(makeServerOptionRow("웹·폰 밝기·색온도 버튼", "리모컨 화면에 조명 조절 표시", optLightBtn));

        optSwapBtn = makeFlatButton("기본", dp(86), dp(34), 12);
        optSwapBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !RemotePrefs.isSwapKeys(MainActivity.this);
                RemotePrefs.setSwapKeys(MainActivity.this, next);
                refreshServerOptionButtons();
            }
        });
        body.addView(makeServerOptionRow("이전/다음 방향 반전", "뷰어 방향에 맞게 넘김 반전", optSwapBtn));

        optEngineBtn = makeFlatButton("자동", dp(86), dp(34), 12);
        optEngineBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String cur = RemotePrefs.getEngine(MainActivity.this);
                String next = RemotePrefs.ENGINE_AUTO.equals(cur)
                        ? RemotePrefs.ENGINE_ACCESSIBILITY
                        : (RemotePrefs.ENGINE_ACCESSIBILITY.equals(cur) ? RemotePrefs.ENGINE_ROOT : RemotePrefs.ENGINE_AUTO);
                RemotePrefs.setEngine(MainActivity.this, next);
                refreshServerOptionButtons();
            }
        });
        optEngineRow = makeServerOptionRow("입력 방식", "자동(접근성 우선) / 접근성 / 루트(su)", optEngineBtn);
        if (Build.VERSION.SDK_INT < 24) {
            optEngineRow.setVisibility(View.GONE);
        }
        body.addView(optEngineRow);

        optWifiBtn = makeFlatButton("켜짐", dp(86), dp(34), 12);
        optWifiBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !RemotePrefs.isAutoWifi(MainActivity.this);
                RemotePrefs.setAutoWifi(MainActivity.this, next);
                refreshServerOptionButtons();
            }
        });
        body.addView(makeServerOptionRow("Wi-Fi 자동 켜기/끄기", "시작 시 켜고 종료 시 자동 OFF", optWifiBtn));

        optTimeoutBtn = makeFlatButton("30분", dp(86), dp(34), 12);
        optTimeoutBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                RemotePrefs.cycleIdleTimeoutMin(MainActivity.this);
                refreshServerOptionButtons();
            }
        });
        body.addView(makeServerOptionRow("자동 종료 타이머", "입력 없을 때 자동 종료 시간", optTimeoutBtn));

        scroll.addView(body);
        wrap.addView(scroll);

        wrap.addView(makeDivider(1, L_MUTED, dp(6), dp(8)));

        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);

        srvHomeBtn = makeFlatButton("홈으로 (유지)", 0, dp(40), 13);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(0, dp(40), 1.1f);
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

        srvStopCloseBtn = makeFlatButton("닫기", 0, dp(40), 13);
        srvStopCloseBtn.setLayoutParams(new LinearLayout.LayoutParams(0, dp(40), 1.0f));
        srvStopCloseBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (RemoteServerService.isRunning()) {
                    Intent svc = new Intent(MainActivity.this, RemoteServerService.class);
                    svc.setAction(RemoteServerService.ACTION_STOP);
                    startService(svc);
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

        // 서브 모드 전환 바 (Wi-Fi vs 블루투스 HID)
        LinearLayout subBar = new LinearLayout(this);
        subBar.setOrientation(LinearLayout.HORIZONTAL);
        subBar.setPadding(0, 0, 0, dp(8));

        subWifiBtn = makeFlatButton("Wi-Fi 리모컨", 0, dp(34), 12);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(0, dp(34), 1f);
        swLp.rightMargin = dp(6);
        subWifiBtn.setLayoutParams(swLp);
        subWifiBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                switchClientSubMode(false);
            }
        });
        subBar.addView(subWifiBtn);

        subBtBtn = makeFlatButton("블루투스 HID (앱설치X)", 0, dp(34), 12);
        subBtBtn.setLayoutParams(new LinearLayout.LayoutParams(0, dp(34), 1f));
        subBtBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                switchClientSubMode(true);
            }
        });
        subBar.addView(subBtBtn);
        wrap.addView(subBar);

        // 상단 연결 정보 바
        LinearLayout topCard = new LinearLayout(this);
        topCard.setOrientation(LinearLayout.HORIZONTAL);
        topCard.setGravity(Gravity.CENTER_VERTICAL);
        topCard.setPadding(dp(12), dp(10), dp(10), dp(10));
        topCard.setBackground(makeBox(D_CARD, D_BORDER, 1, 8));
        LinearLayout.LayoutParams topLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        topLp.bottomMargin = dp(8);
        topCard.setLayoutParams(topLp);

        LinearLayout infoCol = new LinearLayout(this);
        infoCol.setOrientation(LinearLayout.VERTICAL);
        infoCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        cliTargetView = new TextView(this);
        cliTargetView.setText("연결된 리더기 없음");
        cliTargetView.setTextColor(D_FG);
        cliTargetView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        cliTargetView.setTypeface(Typeface.DEFAULT_BOLD);
        infoCol.addView(cliTargetView);

        cliStatusView = new TextView(this);
        cliStatusView.setText("같은 Wi-Fi에서 [기기 찾기]를 눌러주세요");
        cliStatusView.setTextColor(D_SUB);
        cliStatusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        cliStatusView.setPadding(0, dp(2), 0, 0);
        infoCol.addView(cliStatusView);
        topCard.addView(infoCol);

        cliScanBtn = makeFlatButton("기기 찾기", dp(80), dp(36), 12);
        styleDarkButton(cliScanBtn, true);
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(dp(80), dp(36));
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
        topCard.addView(cliScanBtn);

        cliManualBtn = makeFlatButton("주소입력", dp(74), dp(36), 12);
        styleDarkButton(cliManualBtn, false);
        LinearLayout.LayoutParams mnLp = new LinearLayout.LayoutParams(dp(74), dp(36));
        mnLp.leftMargin = dp(6);
        cliManualBtn.setLayoutParams(mnLp);
        cliManualBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isClientBt) {
                    onBtDiscoverableClick();
                } else {
                    showManualUrlDialog();
                }
            }
        });
        topCard.addView(cliManualBtn);
        wrap.addView(topCard);

        // 중앙 대형 터치 패드 (이전 + 다음)
        LinearLayout padArea = new LinearLayout(this);
        padArea.setOrientation(LinearLayout.VERTICAL);
        padArea.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        cliPrevBtn = makeFlatButton("< 이전 페이지\n(볼륨 상 · 오른쪽 스와이프)", LinearLayout.LayoutParams.MATCH_PARENT, 0, 18);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.32f);
        pLp.bottomMargin = dp(8);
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

        cliNextBtn = makeFlatButton("다음 페이지 >\n\n볼륨 하 버튼으로도 넘길 수 있습니다", LinearLayout.LayoutParams.MATCH_PARENT, 0, 22);
        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.68f);
        nLp.bottomMargin = dp(8);
        cliNextBtn.setLayoutParams(nLp);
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

        // 조명 / 색온도 조절 바 (서버 설정에 따라 자동 표시/숨김)
        cliLightBar = new LinearLayout(this);
        cliLightBar.setOrientation(LinearLayout.VERTICAL);
        cliLightBar.setPadding(dp(10), dp(8), dp(10), dp(8));
        cliLightBar.setBackground(makeBox(D_CARD, D_BORDER, 1, 8));
        LinearLayout.LayoutParams lbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lbLp.bottomMargin = dp(8);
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
                sendClientAction("/light?toggle=1", "조명 전환", false);
            }
        }));
        row1.addView(makeDarkSmallBtn("-5%", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendClientAction("/light?delta=-5", "밝기 -5%", false);
            }
        }));
        row1.addView(makeDarkSmallBtn("+5%", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendClientAction("/light?delta=5", "밝기 +5%", false);
            }
        }));
        cliLightBar.addView(row1);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setGravity(Gravity.CENTER_VERTICAL);

        cliColorLabel = new TextView(this);
        cliColorLabel.setText("색온도 - / 10");
        cliColorLabel.setTextColor(D_FG);
        cliColorLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        cliColorLabel.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row2.addView(cliColorLabel);

        row2.addView(makeDarkSmallBtn("차갑게", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendClientAction("/color?delta=-1", "색온도 차갑게", false);
            }
        }));
        row2.addView(makeDarkSmallBtn("따뜻하게", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendClientAction("/color?delta=1", "색온도 따뜻하게", false);
            }
        }));
        cliLightBar.addView(row2);
        cliLightBar.setVisibility(View.GONE);
        wrap.addView(cliLightBar);

        // 블루투스 HID 전송 키 프리셋 버튼 (BT 모드에서만 노출)
        cliBtKeyBtn = makeFlatButton("전송 키: PageUp/Dn", LinearLayout.LayoutParams.MATCH_PARENT, dp(36), 12);
        styleDarkButton(cliBtKeyBtn, true);
        LinearLayout.LayoutParams bkLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(36));
        bkLp.bottomMargin = dp(6);
        cliBtKeyBtn.setLayoutParams(bkLp);
        cliBtKeyBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                RemotePrefs.cycleBtKeyPreset(MainActivity.this);
                refreshClientOptionButtons();
            }
        });
        cliBtKeyBtn.setVisibility(View.GONE);
        wrap.addView(cliBtKeyBtn);

        // 하단 폰 리모컨 옵션 바
        LinearLayout cFoot = new LinearLayout(this);
        cFoot.setOrientation(LinearLayout.HORIZONTAL);

        cliVolSwapBtn = makeFlatButton("볼륨키: 기본", 0, dp(36), 12);
        styleDarkButton(cliVolSwapBtn, false);
        LinearLayout.LayoutParams vsLp = new LinearLayout.LayoutParams(0, dp(36), 1f);
        vsLp.rightMargin = dp(6);
        cliVolSwapBtn.setLayoutParams(vsLp);
        cliVolSwapBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !RemotePrefs.isClientVolSwap(MainActivity.this);
                RemotePrefs.setClientVolSwap(MainActivity.this, next);
                refreshClientOptionButtons();
            }
        });
        cFoot.addView(cliVolSwapBtn);

        cliKeepScreenBtn = makeFlatButton("화면켜짐: ON", 0, dp(36), 12);
        styleDarkButton(cliKeepScreenBtn, false);
        cliKeepScreenBtn.setLayoutParams(new LinearLayout.LayoutParams(0, dp(36), 1f));
        cliKeepScreenBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !RemotePrefs.isClientKeepScreen(MainActivity.this);
                RemotePrefs.setClientKeepScreen(MainActivity.this, next);
                applyClientScreenFlag();
                refreshClientOptionButtons();
            }
        });
        cFoot.addView(cliKeepScreenBtn);

        wrap.addView(cFoot);
        return wrap;
    }

    private void switchTab(boolean serverMode) {
        isServerTab = serverMode;
        RemotePrefs.setServerMode(this, serverMode);
        applyModeVisibility();
    }

    private void applyModeVisibility() {
        serverContainer.setVisibility(isServerTab ? View.VISIBLE : View.GONE);
        clientContainer.setVisibility(isServerTab ? View.GONE : View.VISIBLE);

        if (isServerTab) {
            rootLayout.setBackgroundColor(L_BG);
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            styleButton(tabServerBtn, true, true);
            styleButton(tabClientBtn, false, true);
            refreshServerUi();
        } else {
            rootLayout.setBackgroundColor(D_BG);
            applyClientScreenFlag();
            styleDarkButton(tabServerBtn, false);
            styleDarkButton(tabClientBtn, true);
            refreshClientOptionButtons();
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
        refreshClientOptionButtons();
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

    private void refreshClientSubModeUi() {
        styleDarkButton(subWifiBtn, !isClientBt);
        styleDarkButton(subBtBtn, isClientBt);
        cliBtKeyBtn.setVisibility(isClientBt ? View.VISIBLE : View.GONE);

        if (isClientBt) {
            cliLightBar.setVisibility(View.GONE);
            if (!Api28BtHidHelper.isSupported()) {
                cliScanBtn.setText("미지원");
                cliManualBtn.setText("검색 허용");
                cliTargetView.setText("블루투스 HID (Android 9+ 전용)");
                cliStatusView.setText("이 폰은 Android 8 이하입니다. Wi-Fi 모드를 이용해 주세요.");
            } else if (!Api28BtHidHelper.hasBtPermissions(this)) {
                cliScanBtn.setText("권한 허용");
                cliManualBtn.setText("검색 허용");
                cliTargetView.setText("블루투스 권한 필요");
                cliStatusView.setText("[권한 허용]을 눌러 근처 기기/블루투스 권한을 켜주세요.");
            } else {
                cliScanBtn.setText(btConnected ? "연결해제" : "기기 연결");
                cliManualBtn.setText("검색 허용");
                cliTargetView.setText(btConnected && !TextUtils.isEmpty(btDeviceName)
                        ? ("BT 연결됨: " + btDeviceName)
                        : "블루투스 HID (폰 -> 리더기)");
                cliStatusView.setText(btStatusText);
            }
        } else {
            cliScanBtn.setText("기기 찾기");
            cliManualBtn.setText("주소입력");
            if (hasClientTarget()) {
                String host = clientBaseOrigin.replace("http://", "");
                cliTargetView.setText((!TextUtils.isEmpty(clientModelName) ? clientModelName : host) + " (" + host + ")");
            } else {
                cliTargetView.setText("연결된 리더기 없음");
                cliStatusView.setText("같은 Wi-Fi에서 [기기 찾기]를 눌러주세요");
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
            showToast("블루투스 HID 모드는 Android 9 이상 폰에서만 동작합니다.");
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
        final List<BluetoothDevice> bonded = btHidHelper.getBondedDevices(this);
        if (bonded.isEmpty()) {
            showToast("등록된 리더기가 없습니다. 먼저 리더기에서 이 폰과 페어링해 주세요.");
            return;
        }
        String[] labels = new String[bonded.size()];
        for (int i = 0; i < bonded.size(); i++) {
            BluetoothDevice d = bonded.get(i);
            String n = null;
            try {
                n = d.getName();
            } catch (Throwable ignored) {
            }
            labels[i] = (!TextUtils.isEmpty(n) ? n : "이름 없음") + " (" + d.getAddress() + ")";
        }
        new AlertDialog.Builder(this)
                .setTitle("연결할 블루투스 기기 선택")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        btHidHelper.connect(bonded.get(which));
                    }
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private void onBtDiscoverableClick() {
        if (!Api28BtHidHelper.isSupported()) {
            showToast("Android 9 이상 폰에서만 지원됩니다.");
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
            startActivity(i);
            showToast("120초 동안 리더기(InkBT/설정)에서 이 폰이 검색됩니다.");
        } catch (Exception e) {
            showToast("검색 허용 화면을 열 수 없습니다.");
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
                showToast("먼저 [기기 연결]로 리더기를 연결하세요.");
                return;
            }
            Api26Helper.vibrateShort(this, 12L);
            int preset = RemotePrefs.getBtKeyPreset(this);
            boolean ok = btHidHelper.sendPageTurn(next, preset);
            cliStatusView.setText(ok
                    ? (next ? "BT 전송: 다음 페이지 >" : "BT 전송: < 이전 페이지")
                    : "BT 키 전송 실패");
        } else {
            sendClientAction(next ? "/next" : "/prev", next ? "다음 페이지 >" : "< 이전 페이지", true);
        }
    }

    private void applyClientScreenFlag() {
        if (!isServerTab && RemotePrefs.isClientKeepScreen(this)) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private LinearLayout makeServerOptionRow(String title, String desc, Button btn) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(8), dp(10), dp(8));
        row.setBackground(makeBox(L_BG, L_MUTED, 1, 6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        row.setLayoutParams(lp);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(L_FG);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        textCol.addView(t);

        TextView d = new TextView(this);
        d.setText(desc);
        d.setTextColor(L_SUB);
        d.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        d.setPadding(0, dp(2), 0, 0);
        textCol.addView(d);

        row.addView(textCol);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(dp(86), dp(34));
        bLp.leftMargin = dp(8);
        btn.setLayoutParams(bLp);
        row.addView(btn);
        return row;
    }

    private void onToggleServer() {
        Intent svc = new Intent(this, RemoteServerService.class);
        svc.setAction(RemoteServerService.isRunning()
                ? RemoteServerService.ACTION_STOP
                : RemoteServerService.ACTION_START);
        startService(svc);
    }

    private void refreshServerUi() {
        boolean running = RemoteServerService.isRunning();
        srvStatusView.setText(RemoteServerService.getStatusText());
        srvToggleBtn.setText(running ? "중지" : "시작");
        styleButton(srvToggleBtn, running, true);

        srvHomeBtn.setEnabled(running);
        styleButton(srvHomeBtn, false, running);
        srvStopCloseBtn.setText(running ? "서버 끄고 닫기" : "닫기");

        if (Build.VERSION.SDK_INT >= 24) {
            boolean accOn = InkRemoteAccessibilityService.isEnabledNow();
            accBanner.setVisibility(View.VISIBLE);
            accStatusText.setText(accOn
                    ? "접근성 권한: 켜짐 (무루트 동작 준비됨)"
                    : "무루트 사용 시 [접근성 설정]에서 InkRemote를 켜주세요");
            accOpenBtn.setText(accOn ? "설정 확인" : "권한 켜기");
            styleButton(accOpenBtn, !accOn, true);
        }

        String url = RemoteServerService.getCurrentUrl();
        if (running && !TextUtils.isEmpty(url)) {
            qrBox.setBackground(makeBox(L_BG, L_FG, 2, 8));
            qrImageView.setVisibility(View.VISIBLE);
            if (!url.equals(lastQrUrl) || currentQrBitmap == null) {
                recycleQrBitmap();
                try {
                    currentQrBitmap = QrCodeGenerator.renderBitmap(url, dp(196));
                    qrImageView.setImageBitmap(currentQrBitmap);
                    lastQrUrl = url;
                } catch (Exception e) {
                    qrImageView.setVisibility(View.GONE);
                    lastQrUrl = "";
                }
            }
            urlView.setText(url);
            urlView.setVisibility(View.VISIBLE);
            qrGuideView.setText("안드로이드 폰: InkRemote 앱으로 자동 연결\n아이폰/기타: 카메라로 QR 스캔 후 [ 홈으로 ]");
        } else if (running) {
            qrBox.setBackground(makeBox(L_SOFT, L_MUTED, 1, 8));
            qrImageView.setVisibility(View.GONE);
            urlView.setVisibility(View.GONE);
            qrGuideView.setText("Wi-Fi에 연결되면 QR 코드와 리모컨 주소가 표시됩니다.");
        } else {
            qrBox.setBackground(makeBox(L_SOFT, L_MUTED, 1, 8));
            qrImageView.setVisibility(View.GONE);
            urlView.setVisibility(View.GONE);
            lastQrUrl = "";
            recycleQrBitmap();
            qrGuideView.setText("[ 시작 ]을 누르면 리모컨 서버가 켜집니다.\n폰 InkRemote 앱의 볼륨키나 웹 브라우저로 페이지를 넘길 수 있습니다.");
        }

        String ev = RemoteServerService.getLastEventText();
        if (!TextUtils.isEmpty(ev)) {
            srvEventView.setText("최근 동작: " + ev);
            srvEventView.setVisibility(View.VISIBLE);
        } else {
            srvEventView.setVisibility(View.GONE);
        }

        refreshServerOptionButtons();
    }

    private void refreshServerOptionButtons() {
        boolean showLight = RemotePrefs.isShowLightControls(this);
        optLightBtn.setText(showLight ? "켜짐" : "꺼짐");
        styleButton(optLightBtn, showLight, true);

        boolean swap = RemotePrefs.isSwapKeys(this);
        optSwapBtn.setText(swap ? "반전" : "기본");
        styleButton(optSwapBtn, swap, true);

        if (Build.VERSION.SDK_INT >= 24) {
            String eng = RemotePrefs.getEngine(this);
            String label = RemotePrefs.ENGINE_ACCESSIBILITY.equals(eng) ? "접근성"
                    : (RemotePrefs.ENGINE_ROOT.equals(eng) ? "루트(su)" : "자동");
            optEngineBtn.setText(label);
            styleButton(optEngineBtn, false, true);
        }

        boolean autoWifi = RemotePrefs.isAutoWifi(this);
        optWifiBtn.setText(autoWifi ? "켜짐" : "꺼짐");
        styleButton(optWifiBtn, autoWifi, true);

        int timeoutMin = RemotePrefs.getIdleTimeoutMin(this);
        optTimeoutBtn.setText(timeoutMin > 0 ? (timeoutMin + "분") : "끄기");
        styleButton(optTimeoutBtn, timeoutMin > 0, true);
    }

    // ==================== Client (Phone Remote) Logic ====================

    private void refreshClientOptionButtons() {
        int preset = RemotePrefs.getBtKeyPreset(this);
        cliBtKeyBtn.setText("전송 키: " + Api28BtHidHelper.getPresetLabel(preset) + " (터치해 변경)");

        boolean vSwap = RemotePrefs.isClientVolSwap(this);
        cliVolSwapBtn.setText(vSwap ? "볼륨키: 반전(상=다음)" : "볼륨키: 기본(하=다음)");
        styleDarkButton(cliVolSwapBtn, vSwap);

        boolean keep = RemotePrefs.isClientKeepScreen(this);
        cliKeepScreenBtn.setText(keep ? "화면켜짐: ON" : "화면켜짐: OFF");
        styleDarkButton(cliKeepScreenBtn, keep);

        if (vSwap) {
            cliPrevBtn.setText("< 이전 페이지\n(볼륨 하 · 오른쪽 스와이프)");
            cliNextBtn.setText("다음 페이지 >\n\n볼륨 상 버튼으로도 넘길 수 있습니다");
        } else {
            cliPrevBtn.setText("< 이전 페이지\n(볼륨 상 · 오른쪽 스와이프)");
            cliNextBtn.setText("다음 페이지 >\n\n볼륨 하 버튼으로도 넘길 수 있습니다");
        }
    }

    private void restoreLastClientUrl() {
        String saved = RemotePrefs.getLastClientUrl(this);
        if (!TextUtils.isEmpty(saved)) {
            parseAndSetTarget(saved, "저장된 주소", false);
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
        cliTargetView.setText(clientModelName + " (" + origin.replace("http://", "") + ")");
        return true;
    }

    private void startUdpDiscovery(final boolean silentIfNotFound) {
        if (clientSearching) return;
        clientSearching = true;
        cliStatusView.setText("같은 Wi-Fi에서 리더기 찾는 중...");

        new Thread(new Runnable() {
            @Override
            public void run() {
                final Map<String, FoundReader> found = new LinkedHashMap<String, FoundReader>();
                DatagramSocket ds = null;
                try {
                    ds = new DatagramSocket();
                    ds.setBroadcast(true);
                    ds.setSoTimeout(450);

                    byte[] req = RemoteServerService.DISCOVER_REQ.getBytes(UTF8);
                    List<InetAddress> targets = getBroadcastAddresses();
                    for (int round = 0; round < 3; round++) {
                        for (InetAddress addr : targets) {
                            try {
                                ds.send(new DatagramPacket(req, req.length, addr, RemoteServerService.DISCOVERY_UDP_PORT));
                            } catch (Exception ignored) {
                            }
                        }
                        long end = System.currentTimeMillis() + 450L;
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
                                        found.put(ip, new FoundReader(ip, port, tok, model));
                                    }
                                }
                            } catch (Exception timeoutOrErr) {
                                break;
                            }
                        }
                        if (!found.isEmpty() && round >= 1) {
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

                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        clientSearching = false;
                        if (isFinishing()) return;
                        List<FoundReader> list = new ArrayList<FoundReader>(found.values());
                        if (list.isEmpty()) {
                            cliStatusView.setText(silentIfNotFound && hasClientTarget()
                                    ? "자동 탐색 응답 없음 (기존 주소 유지)"
                                    : "리더기를 찾지 못했습니다. 서버 시작 후 다시 눌러주세요.");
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
        return list;
    }

    private void selectFoundReader(FoundReader r) {
        String url = "http://" + r.ip + ":" + r.port + "/r/" + r.token;
        parseAndSetTarget(url, r.model, true);
        cliStatusView.setText("연결됨 - 볼륨 하: 다음 / 볼륨 상: 이전");
        syncClientStateAsync();
    }

    private void showReaderPickerDialog(final List<FoundReader> list) {
        String[] items = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            FoundReader r = list.get(i);
            items[i] = r.model + " (" + r.ip + ")";
        }
        new AlertDialog.Builder(this)
                .setTitle("연결할 리더기 선택")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        selectFoundReader(list.get(which));
                    }
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private void showManualUrlDialog() {
        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        et.setHint("http://192.168.x.x:8765/r/토큰");
        String prev = RemotePrefs.getLastClientUrl(this);
        if (!TextUtils.isEmpty(prev)) {
            et.setText(prev);
        }
        new AlertDialog.Builder(this)
                .setTitle("리모컨 주소 직접 입력")
                .setMessage("리더기 화면에 표시된 http://... 주소를 입력하세요.")
                .setView(et)
                .setPositiveButton("연결", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String val = et.getText().toString().trim();
                        if (parseAndSetTarget(val, "", true)) {
                            syncClientStateAsync();
                        } else {
                            showToast("올바른 InkRemote 주소(/r/토큰 포함)가 아닙니다.");
                        }
                    }
                })
                .setNegativeButton("취소", null)
                .show();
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
                                applyClientServerJson(obj, "연결됨");
                            }
                        }
                    });
                } catch (Exception e) {
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isFinishing()) {
                                cliStatusView.setText("응답 없음 - [기기 찾기]로 다시 연결하세요");
                            }
                        }
                    });
                }
            }
        }).start();
    }

    private void sendClientAction(final String pathAndQuery, final String label, boolean vibrate) {
        if (!hasClientTarget()) {
            showToast("먼저 [기기 찾기]로 리더기를 연결하세요.");
            return;
        }
        if (vibrate) {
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
                                    applyClientServerJson(obj, "리더기에서 InkRemote 접근성을 켜주세요");
                                } else if (obj.optBoolean("disabled", false)) {
                                    applyClientServerJson(obj, "리더기 설정에서 조명 버튼이 꺼져 있습니다");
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
                                cliStatusView.setText("전송 실패 - 연결을 확인하세요");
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
            cliTargetView.setText(model + " (" + clientBaseOrigin.replace("http://", "") + ")");
        }
        boolean showLight = obj.optBoolean("showLight", false);
        cliLightBar.setVisibility(showLight ? View.VISIBLE : View.GONE);
        if (showLight) {
            boolean lightOn = obj.optBoolean("lightOn", true);
            int br = obj.optInt("brightness", 0);
            int col = obj.optInt("color", 0);
            cliBrightLabel.setText("밝기 " + (lightOn ? (br + "%") : "꺼짐"));
            cliColorLabel.setText("색온도 " + col + " / 10");
        }
        if (!TextUtils.isEmpty(statusMsg)) {
            cliStatusView.setText(statusMsg);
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
        Button b = makeFlatButton(text, dp(68), dp(36), 12);
        styleDarkButton(b, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(68), dp(36));
        lp.leftMargin = dp(6);
        b.setLayoutParams(lp);
        b.setOnClickListener(l);
        return b;
    }

    private void styleButton(Button btn, boolean inverted, boolean enabled) {
        btn.setEnabled(enabled);
        if (!enabled) {
            btn.setBackground(makeBox(L_SOFT, L_MUTED, 1, 6));
            btn.setTextColor(L_MUTED);
        } else if (inverted) {
            btn.setBackground(makeBox(L_FG, L_FG, 2, 6));
            btn.setTextColor(L_BG);
        } else {
            btn.setBackground(makeBox(L_BG, L_FG, 2, 6));
            btn.setTextColor(L_FG);
        }
    }

    private void styleDarkButton(Button btn, boolean highlighted) {
        btn.setEnabled(true);
        if (highlighted) {
            btn.setBackground(makeBox(D_CARD_ALT, D_FG, 1, 6));
            btn.setTextColor(D_FG);
        } else {
            btn.setBackground(makeBox(D_CARD, D_BORDER, 1, 6));
            btn.setTextColor(D_SUB);
        }
    }

    private void styleDarkPadButton(Button btn, boolean primary) {
        btn.setEnabled(true);
        btn.setBackground(makeBox(primary ? D_CARD_ALT : D_CARD, D_BORDER, 1, 12));
        btn.setTextColor(D_FG);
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
