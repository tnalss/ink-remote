# InkRemote

**안드로이드 이북리더기 · 태블릿용 올인원 Wi-Fi 무선 페이지 넘김 리모컨 (APK 1개로 서버 · 폰 리모컨 · QR 웹 리모컨 모두 지원)**

[![Release](https://img.shields.io/github/v/release/tnalss/ink-remote)](https://github.com/tnalss/ink-remote/releases)

블루투스 리모컨이 없거나 두고 왔을 때, 같은 Wi-Fi 망의 **스마트폰(물리 볼륨 버튼 / 터치)** 또는 **아이폰·PC 웹 브라우저(QR 스캔)** 로 전자책과 만화 페이지를 넘길 수 있는 초경량(~70 KB) 네이티브 안드로이드 앱입니다.

> Android 7.0 이상 기기에서는 **루팅 없이 접근성 권한만으로** 동작하며, Android 4.4.2(KitKat) 구형 E-Ink 기기에서는 루트(`su`) 기반 초저지연 커널 키 주입으로 동작합니다.

---

## 핵심 기능

### 1. 모든 안드로이드 이북리더기 & 태블릿 지원 (서버 모드)
- **Android 7.0+ 일반 리더기 · 태블릿 (무루트!)**:
  - 오닉스 북스(Boox), 크레마, 교보, 일반 안드로이드 태블릿 등에서 **`설정 > 접근성 > InkRemote 페이지 넘김`** 만 켜면 **루팅 없이** 밀리의서재·교보·리디·예스24·웹소설·만화 뷰어 모두 페이지 넘김 가능.
- **Android 4.4.2(KitKat) 구형 E-Ink 리더기 (루팅)**:
  - `/vendor/usr/keylayout/` 및 `/system/usr/keylayout/`(`imx-keypad.kl`, `gpio-keys.kl`)에서 기기별 `PAGE_UP`/`PAGE_DOWN` 스캔코드를 자동 감지한 뒤, 상주 `su` 파이프로 `/dev/input/event0`에 직접 주입해 20ms대로 즉시 반응합니다.
- **배터리 절전 & 보안**:
  - 시작 시 Wi-Fi 자동 ON, 종료 시 원래 꺼져 있었으면 자동 OFF (`Wi-Fi 자동 켜기/끄기` 옵션).
  - 무조작 자동 종료 타이머(`15분 / 30분 / 60분 / 끄기`) 및 실행마다 랜덤 6자리 URL 토큰 생성.
- **프론트라이트 밝기 · 색온도 버튼 토글**:
  - 앱 설정에서 `웹·폰 밝기·색온도 버튼` 표시 여부를 켜고 끌 수 있습니다. *(Android 6.0+에서는 시스템 설정 수정 권한 허용 시 동작)*

### 2. 스마트폰 리모컨 모드 (안드로이드 폰)
- **눈 감고 누르는 물리 볼륨키 페이지 넘김**:
  - 침대나 이불 속에서 화면을 보지 않고 **`볼륨 하 = 다음 페이지` / `볼륨 상 = 이전 페이지`** 로 조작합니다. (`볼륨키 방향 반전` 옵션 및 짧은 진동 피드백 지원, 폰 볼륨은 바뀌지 않음)
- **IP 입력 · QR 스캔 불필요 (UDP 자동 연결)**:
  - 같은 Wi-Fi에서 **`[기기 찾기]`** 를 누르면(또는 앱 실행 시 자동) 포트 `8766` UDP 브로드캐스트로 실행 중인 리더기를 1초 만에 찾아 연결합니다.
- **OLED 순흑 다크 UI**: 밤에 눈이 부시지 않는 순흑 배경 + 초대형 이전/다음 터치 패드 + 좌우 스와이프 지원.

### 3. 설치 없는 QR 웹 리모컨 (아이폰 · iPad · PC)
- 리더기 화면에 **자체 생성한 QR 코드**가 바로 표시됩니다. (외부 라이브러리 0개)
- 아이폰 카메라로 QR만 찍으면 브라우저에 다크모드 리모컨 페이지가 바로 열립니다.

---

## 기기별 지원 및 필요 권한

| 역할 / 기기 | Android 버전 | 루팅 | 필요한 설정 |
|---|---|---|---|
| **리더기 · 태블릿 (서버)** | Android 7.0 ~ 16 | **불필요** | 접근성 서비스 1회 켜기 |
| **구형 E-Ink 리더기 (서버)** | Android 4.4.2 (KitKat) | **필요 (`su`)** | 루트 권한 허용 (최초 1회) |
| **스마트폰 리모컨 (앱)** | Android 4.4.2 ~ 16 | 불필요 | 같은 Wi-Fi 연결 |
| **모바일 브라우저 (웹)** | iOS / Android / PC | 불필요 | QR 코드 스캔 |

*(구형 Android 4.4.2 전용 시계·블루투스·앱 정리 유틸리티 및 `AlReader`+`SCViewer` 가이드는 [ridipaper-eink-kit](https://github.com/tnalss/ridipaper-eink-kit) 리포지토리를 참고하세요.)*

---

## 설치 방법

[GitHub Releases](https://github.com/tnalss/ink-remote/releases)에서 **`InkRemote.apk`** 를 내려받아 **리더기**와 **안드로이드 폰** 양쪽에 모두 설치합니다. (`minSdkVersion 19`, `targetSdkVersion 26`, v1+v2 서명으로 Android 4.4.2 ~ Android 16 단일 APK 설치 지원)

```bash
adb install -r ./InkRemote.apk
```

---

## 사용 방법

1. **리더기(서버)** 에서 `InkRemote`를 엽니다. (자동으로 `리더기 (서버)` 탭 선택)
   - Android 7.0+ 무루트 기기라면 상단 `[권한 켜기]`를 눌러 접근성에서 `InkRemote 페이지 넘김`을 활성화합니다.
2. `[ 시작 ]` 버튼을 누릅니다 → Wi-Fi 연결 후 QR 코드와 주소가 뜹니다.
3. `[ 홈으로 (유지) ]`를 눌러 원하는 독서 앱을 열어 둡니다.
4. **연결**:
   - **안드로이드 폰**: `InkRemote`를 켜면 같은 Wi-Fi의 리더기를 자동 탐색해 바로 연결 → **볼륨 하/상** 또는 화면 터치로 조작!
   - **아이폰**: 카메라로 리더기의 QR 코드를 스캔해 웹 리모컨으로 조작!

---

## 소스에서 직접 빌드하기

Gradle 없이 Python + Android SDK CLI(`aapt2`, `javac`, `d8`, `zipalign`, `apksigner`)로 빌드합니다.

- **요구 사항**: JDK 8+ (`javac`), Python 3.8+, Android SDK(`ANDROID_HOME` 또는 기본 SDK 경로)

```bash
python scripts/build.py
```

성공 시 `dist/InkRemote.apk`가 생성되며 `apksigner verify` 검증까지 자동 수행됩니다.

---

## 라이선스

[MIT License](LICENSE) — 특정 제조사와 무관한 비공식 개인 오픈소스 프로젝트입니다.
