# Privacy Policy / 개인정보 처리방침 — InkRemote

Effective Date / 시행일: 2026-12-12

## English

InkRemote (`com.reoitapp.inkremote`) is an offline-first page-turner utility for e-readers and mobile devices.

1. **No Personal Data Collection**
   - InkRemote does **not** collect, store, transmit, or sell any personal data, usage analytics, crash logs, advertising IDs, or device identifiers.
   - The app contains **no** advertisements, **no** third-party tracking SDKs, and **no** external backend servers.

2. **Local-Only Communication**
   - **Bluetooth HID mode**: Communicates solely with devices you explicitly pair and connect to via Android Bluetooth HID Device APIs.
   - **Wi-Fi Local Remote mode**: Communicates solely on your own local Wi-Fi network (`192.168.x.x` / `10.x.x.x`) with an InkRemote reader session secured by a per-session random token. No traffic leaves your local network.
   - **Preferences**: Settings (language, last selected mode, last paired device name/address, local URL) are stored strictly on your device using Android `SharedPreferences` and are deleted when you uninstall the app.

3. **Permissions Used & Purpose**
   - **Google Play Edition (Phone Remote Mode)**
     - `BLUETOOTH`, `BLUETOOTH_ADMIN`, `BLUETOOTH_CONNECT`, `BLUETOOTH_ADVERTISE`: Emulate a Bluetooth HID page-turn remote and reconnect to your paired e-reader or tablet.
     - `INTERNET`, `ACCESS_WIFI_STATE`, `ACCESS_NETWORK_STATE`: Discover and control an InkRemote session on the same local Wi-Fi network (never connects to the public internet).
     - `VIBRATE`: Optional tactile feedback on page-turn button presses.
   - **GitHub Full APK (Optional E-Reader Server Sideload)**
     - Includes `CHANGE_WIFI_STATE`, `WAKE_LOCK`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE`, `POST_NOTIFICATIONS`, and optional `BIND_ACCESSIBILITY_SERVICE` (gesture-only page-turn taps on non-rooted Android 7+ readers; never reads screen text or user input).

4. **Contact**
   - Repository / Support: https://github.com/tnalss/ink-remote/issues

---

## 한국어

InkRemote (`com.reoitapp.inkremote`)는 전자책 리더기와 스마트폰을 위한 오프라인 중심 페이지 넘김 리모컨 앱입니다.

1. **개인정보 미수집 원칙**
   - InkRemote는 이름, 연락처, 위치, 사용 통계, 광고 식별자 등 **어떠한 개인정보도 수집·저장·외부 전송·제3자 제공하지 않습니다.**
   - 광고, 분석/추적 SDK, 외부 서버 연동이 전혀 없습니다.

2. **로컬 기기 간 직접 통신**
   - **블루투스 HID 모드**: 사용자가 직접 페어링하고 선택한 리더기/태블릿과 Android 블루투스 HID API로만 통신합니다.
   - **Wi-Fi 로컬 리모컨 모드**: 동일한 공유기(로컬 네트워크) 안에서만 무작위 세션 토큰으로 보호된 HTTP/UDP 통신을 수행합니다. 외부 인터넷 서버로는 어떠한 데이터도 전송되지 않습니다.
   - **설정 저장**: 언어, 마지막 연결 기기 정보 등 사용자 설정은 기기 내부(`SharedPreferences`)에만 저장되며 앱 삭제 시 함께 지워집니다.

3. **권한 사용 목적**
   - **Google Play 스토어판 (스마트폰 리모컨 전용)**
     - **블루투스 (`BLUETOOTH*`)**: 블루투스 HID 페이지 넘김 리모컨 에뮬레이션 및 최근 연결 기기 재연결
     - **로컬 네트워크 (`INTERNET`, `ACCESS_WIFI_STATE`, `ACCESS_NETWORK_STATE`)**: 동일 로컬 Wi-Fi 내 리더기 자동 탐색 및 페이지 조작 (외부 인터넷 미사용)
     - **진동 (`VIBRATE`)**: 페이지 넘김 터치 시 짧은 촉각 피드백
   - **GitHub 리더기 서버 APK (선택적 직접 설치용)**
     - 위 권한 외에 리더기 로컬 서버 유지용(`CHANGE_WIFI_STATE`, `WAKE_LOCK`, `FOREGROUND_SERVICE*`, `POST_NOTIFICATIONS`) 및 무루트 Android 7+ 리더기 터치 대행용 선택 권한(`BIND_ACCESSIBILITY_SERVICE`: 화면 내용이나 입력을 읽지 않고 좌/우 탭 제스처만 수행)을 포함합니다.

4. **문의**
   - GitHub Issues: https://github.com/tnalss/ink-remote/issues
