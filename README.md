# InkRemote

**안드로이드 이북리더기 · 태블릿용 올인원 무선 페이지 넘김 리모컨 (`블루투스 HID 직결` + `Wi-Fi / 폰 볼륨키` + `QR 웹 리모컨`)**

[![Release](https://img.shields.io/github/v/release/tnalss/ink-remote)](https://github.com/tnalss/ink-remote/releases)

전용 블루투스 리모컨이 없거나 두고 왔을 때, **스마트폰만으로 모든 이북리더기·태블릿을 조작**할 수 있는 초경량(~100 KB) 네이티브 안드로이드 앱입니다.

- **블루투스가 되는 리더기(리페3 · 북스 · 크레마 · 아이패드 등)**: **리더기에 앱 설치·Wi-Fi·루팅 모두 불필요!** Android 9+ 폰이 진짜 블루투스 리모컨(HID 키보드)으로 변신합니다.
- **블루투스가 없는 리더기(페이퍼 프로 등) / 아이폰 사용자**: **Wi-Fi 모드**로 같은 망의 폰 볼륨키 또는 QR 웹 브라우저에서 즉시 조작합니다.

---

## 핵심 기능

### 1. 블루투스 HID 리모컨 모드 *(Android 9+ 폰, Wi-Fi · 리더기 앱 설치 불필요!)*
- **진짜 블루투스 리모컨으로 변신 (`BluetoothHidDevice`)**:
  - 리더기 쪽에 `InkRemote`를 설치하거나 Wi-Fi를 켤 필요 없이, 폰의 **블루투스 HID** 모드에서 리더기와 페어링만 하면 지하철·카페·비행기에서도 바로 페이지가 넘어갑니다.
- **4종 전송 키 프리셋**: 리더기/뷰어 앱에 맞춰 터치 한 번으로 전환 가능
  - `PageUp / PageDown` *(기본)* · `좌/우 화살표` · `볼륨 상/하` · `상/하 화살표`
- **물리 볼륨키 & OLED 순흑 터치 패드**: 이불 속에서 폰 화면을 보지 않고 **볼륨 하/상** 버튼으로 넘길 수 있습니다.

### 2. Wi-Fi 모드 — 모든 안드로이드 리더기 & 태블릿 지원 *(블루투스 없는 기기 / 아이폰용)*
- **Android 7.0+ 일반 리더기 · 태블릿 (무루트)**:
  - **`설정 > 접근성 > InkRemote 페이지 넘김`** 만 켜면 **루팅 없이** 밀리의서재·교보·리디·예스24·웹소설·만화 뷰어 모두 페이지 넘김 가능.
- **Android 4.4.2(KitKat) 구형 E-Ink 리더기 (루팅)**:
  - `/vendor/usr/keylayout/` 및 `/system/usr/keylayout/`(`imx-keypad.kl`, `gpio-keys.kl`)에서 기기별 `PAGE_UP`/`PAGE_DOWN` 스캔코드를 자동 감지해 상주 `su` 파이프 `/dev/input/event0`로 20ms대 즉시 주입.
- **UDP 자동 연결 & QR 웹 리모컨**:
  - 안드로이드 폰은 `[기기 찾기]`(UDP `8766`)로 1초 자동 연결, 아이폰/PC는 화면의 **자체 QR 코드**를 찍어 브라우저로 조작.
- **앱 내 옵션 제어**: 웹·폰 밝기·색온도 버튼 표시 ON/OFF, Wi-Fi 자동 ON/OFF, 무조작 자동 종료 타이머(`15/30/60분/끄기`).

---

## 사용 시나리오별 한눈에 보기

| 리더기(대상 기기) | 폰(리모컨) | 사용하는 모드 | 리더기 쪽 준비 |
|---|---|---|---|
| **BT 지원 리더기 / 태블릿 / iPad** | Android 9+ | **블루투스 HID** | **없음** (블루투스 페어링만) |
| **BT 미지원 리더기 (Android 7~16)** | Android / iPhone | **Wi-Fi 모드** | `InkRemote` 설치 + 접근성 1회 켜기 |
| **BT 미지원 구형 기기 (Android 4.4.2)** | Android / iPhone | **Wi-Fi 모드** | `InkRemote` 설치 + 루트(`su`) 허용 |

*(구형 Android 4.4.2 전용 시계·블루투스·앱 정리 유틸리티 및 `AlReader`+`SCViewer` 가이드는 [ridipaper-eink-kit](https://github.com/tnalss/ridipaper-eink-kit) 리포지토리를 참고하세요.)*

---

## 설치 및 사용 방법

[GitHub Releases](https://github.com/tnalss/ink-remote/releases)에서 **`InkRemote.apk`** (`minSdkVersion 19`, `targetSdkVersion 26`, v1+v2 서명)를 내려받아 설치합니다.

```bash
adb install -r ./InkRemote.apk
```

### A. 블루투스 HID 모드로 쓰기 (Wi-Fi 없음 · 리더기 설치 없음)
1. **안드로이드 9+ 폰**에만 `InkRemote`를 설치하고 `폰 (리모컨)` → **`블루투스 HID`** 탭을 선택합니다.
2. 처음 한 번 `[검색 허용]`을 누른 뒤 **리더기(BT 설정 또는 `InkBT`)에서 폰을 찾아 페어링**합니다.
3. 이후부터는 `[기기 연결]`로 연결한 뒤 폰의 **볼륨 하/상** 또는 화면 터치로 조작합니다. *(뷰어에 따라 하단 `전송 키` 버튼을 눌러 `PageUp/Dn` ↔ `좌/우 화살표` ↔ `볼륨 상/하` 전환)*

### B. Wi-Fi 모드로 쓰기 (블루투스 없는 리더기 / 아이폰 리모컨)
1. **리더기(서버)** 에서 `InkRemote`를 열고 `[ 시작 ]`을 누른 뒤 `[ 홈으로 (유지) ]`로 독서 앱을 엽니다. *(Android 7.0+ 무루트 기기는 상단 `[권한 켜기]`에서 접근성 활성화)*
2. **안드로이드 폰**은 `Wi-Fi 리모컨` 탭에서 자동 연결, **아이폰**은 카메라로 QR 코드를 스캔해 조작합니다.

---

## 소스에서 직접 빌드하기

```bash
python scripts/build.py
```

Gradle 없이 Python + Android SDK CLI(`aapt2`, `javac`, `d8`, `zipalign`, `apksigner`)로 `dist/InkRemote.apk`를 빌드·서명 검증합니다.

---

## 라이선스

[MIT License](LICENSE) — 특정 제조사와 무관한 비공식 개인 오픈소스 프로젝트입니다.
