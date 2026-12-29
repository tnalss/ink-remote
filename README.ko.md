[English](README.md) | [한국어](README.ko.md)

# InkRemote

**안드로이드 이북리더기 · 태블릿용 심플 무선 페이지 넘김 리모컨 (`블루투스 HID` + `Wi-Fi 볼륨키` + `QR 웹 리모컨`)**

[![Release](https://img.shields.io/github/v/release/tnalss/ink-remote)](https://github.com/tnalss/ink-remote/releases)

전용 블루투스 리모컨이 없거나 두고 왔을 때, **스마트폰만으로 모든 이북리더기·태블릿을 조작**할 수 있는 초경량(~150–220 KB) 네이티브 안드로이드 앱입니다.

- **블루투스 지원 리더기 · 태블릿 · iPad**: Android 9+ 폰이 진짜 블루투스 리모컨(HID 키보드)으로 동작합니다. **리더기 쪽 앱 설치·Wi-Fi·루팅 모두 불필요!**
- **블루투스 없는 리더기 / 아이폰 사용자**: **Wi-Fi 모드**로 같은 망의 폰 볼륨키 또는 QR 웹 브라우저로 즉시 페이지를 넘깁니다.

---

## Google Play 비공개 테스트 참여 (스마트폰 리모컨)

Google Play 스토어 정식 출시 전 비공개 테스트를 진행 중입니다. *(12명 · 14일 테스트)*

1. **테스터 구글 그룹스 가입**: https://groups.google.com/g/inkremote
2. **Play 스토어 테스트 참여 및 설치**: https://play.google.com/apps/testing/com.reoitapp.inkremote

> - 1번 그룹에 가입한 **동일한 구글 계정**으로 2번 링크를 열어야 설치 버튼이 표시됩니다.
> - 스토어 초기 심사가 진행 중일 때는 1번 그룹 가입만 미리 해두시면 심사 승인 즉시 2번 링크에서 바로 받으실 수 있습니다.
> - **에디션 구분**: Play 스토어판은 **스마트폰 리모컨 전용**(블루투스 HID + Wi-Fi 조작)이며, 리페프처럼 리더기 쪽 Wi-Fi 서버가 필요한 경우에는 [GitHub Releases](https://github.com/tnalss/ink-remote/releases)의 `InkRemote.apk`(리더기+리모컨 통합판)를 리더기에 설치해 주세요.

---

## 사용 시나리오별 한눈에 보기

| 리더기 (대상 기기) | 폰 (리모컨) | 사용하는 모드 | 리더기 쪽 준비 |
|---|---|---|---|
| **BT 지원 리더기 / 태블릿 / iPad** | Android 9+ | **블루투스** | **없음** (블루투스 페어링만) |
| **BT 미지원 리더기 (Android 7~16)** | Android / iPhone | **Wi-Fi** | `InkRemote` 설치 + 접근성 1회 켜기 |
| **BT 미지원 구형 기기 (Android 4.4.2)** | Android / iPhone | **Wi-Fi** | `InkRemote` 설치 + 루트(`su`) 허용 |

---

## 주요 기능 (v1.3.3)

- **버튼 진동 피드백 ON/OFF 설정**: **`설정 → 조작 → 버튼 진동 피드백`** 에서 페이지 넘김 시 짧은 진동을 켜고 끌 수 있습니다.
- **테마 연동 코드·주소 입력 모달 개편**: 4자리 연결 코드 입력 및 리더기 주소 직접 입력 다이얼로그를 현재 테마(다크 OLED / E-Ink 흑백)에 맞춘 커스텀 모달 카드로 전면 교체해 E-Ink 기기와 야간 다크 모드 모두 깔끔하게 표시됩니다.

- **테마 연동 인앱 전용 설정 화면**: 기존 구형 팝업 다이얼로그를 폐기하고, 현재 테마(다크 OLED / E-Ink 흑백)가 그대로 유지되는 풀스크린 전용 설정 화면으로 개편했습니다. 섹션 카드, `ON / OFF` 토글 칩, 한눈에 보이는 세그먼트 버튼으로 깜빡임 없이 바로 설정할 수 있습니다.
- **자동 테마 감지 정확도 개선**: 자동 모드에서 갤럭시 등 일반 스마트폰이 E-Ink 기기로 오인식되던 문제를 수정하고 블루투스 기기 정렬 키워드를 정교화했습니다.

- **E-Ink 리모컨 고대비 테마 (`자동` / `E-Ink` / `다크`) & 물리 페이지키 지원**: E-Ink 기기(오닉스 팔마·북스, 하이센스, 잉크팜, 리페프, 크레마, 미북, 빅미, 코보 등)에서 리모컨 모드를 쓸 때 잔상 없는 **순백 배경 + 검은 테두리 고대비 테마**가 자동 적용되며, **`설정 → 리모컨 화면 테마`** 에서 수동 전환도 가능합니다. 또한 **물리 `PageUp/PageDown` 키**로 다른 리더기 페이지를 넘길 수 있으며, 웹 리모컨 하단에도 **`테마`** 전환 버튼이 추가되었습니다.

- **4자리 연결 코드 자동 연결 (무서버 · QR 선택)**: 리더기 화면 상단에 굵은 4자리 연결 코드를 표시합니다. 스마트폰 앱(`리모컨` → `Wi-Fi` → **`코드`**)에 숫자 4자리만 입력하면 **최근 IP 직결 → UDP 브로드캐스트 → `/24` 서브넷 병렬 HTTP 스캔 폴백**으로 즉시 자동 연결됩니다(UDP 차단 공유기·핫스팟 대응).

- **미니멀 심플 UI & 새 Adaptive 아이콘**: 복잡한 버튼과 전문 용어를 덜어낸 OLED 순흑 리모컨(`‹ 이전` / `다음 ›`)과 고대비 E-Ink 리더기 화면, 직관적인 책장 넘김 아이콘. 부가 옵션은 상단 **`설정`** 에 깔끔하게 정리했습니다.
- **Android 15+ (`targetSdk 35`) 대응 & 자동 재연결**: Android 4.4.2(KitKat) 호환성은 그대로 유지하면서 Android 15+ Edge-to-Edge 여백을 지원하고, Android 9+ 폰에서는 기본 블루투스 모드로 시작해 마지막 연결 리더기에 자동 재연결합니다.
- **한글 / 영문 실시간 언어 전환**: **`설정` → `언어 / Language`** 에서 앱 재시작 없이 `자동` · `English` · `한국어` 즉시 전환 *(영문 환경 기기에서는 기본 영어로 실행)*.
- **블루투스 리모컨 모드 *(Android 9+ 폰, Wi-Fi·리더기 앱 설치 불필요)***:
  - 지하철·비행기 등 오프라인에서도 바로 작동.
  - 4종 전송 키 프리셋: `PageUp/Dn` *(기본)* · `좌/우 화살표` · `볼륨 상/하` · `상/하 화살표`.
- **Wi-Fi · QR 웹 리모컨 모드 *(Android 4.4+ / iPhone 지원)***:
  - **Android 7.0+ 무루트**: 접근성 제스처(`InkRemote 페이지 넘김`)로 밀리의서재·교보·리디·예스24·웹소설·만화 뷰어 전반에서 작동.
  - **Android 4.4.2 루트 기기**: `/vendor/usr/keylayout/` 및 `/system/usr/keylayout/`(`imx-keypad.kl`, `gpio-keys.kl`)에서 기기별 `PAGE_UP`/`PAGE_DOWN` 스캔코드를 자동 감지해 상주 `su` 파이프로 고속 키 주입.
  - **4자리 연결 코드 · UDP 자동 탐색 & 자체 QR 코드**: 안드로이드 폰은 `[코드]`(4자리 입력, UDP 차단 시 `/24` 서브넷 스캔 폴백) 또는 `[찾기]`(UDP `8766`)로 즉시 연결, 아이폰/PC는 화면 QR 스캔으로 브라우저 리모컨(`8765`, 코드 인증) 실행.
  - **편의 옵션**: 폰 물리 **볼륨 하/상** 페이지 넘김(방향 반전 가능), 화면 켜짐 유지, 밝기·색온도 조절 표시 ON/OFF, Wi-Fi 자동 ON/OFF, 무조작 자동 종료 타이머.

---

## 설치 및 사용 방법

[GitHub Releases](https://github.com/tnalss/ink-remote/releases)에서 **`InkRemote.apk`** (`minSdkVersion 19`, `targetSdkVersion 26`, v1+v2 서명)를 내려받아 설치합니다.

```bash
adb install -r ./InkRemote.apk
```

### A. 블루투스 모드 *(Wi-Fi 불필요 · 리더기 설치 불필요)*
1. **Android 9+ 폰**에만 `InkRemote`를 설치하고 **`리모컨`** → **`블루투스`** 탭을 선택합니다.
2. `[연결]` (또는 `설정` → `다른 기기에서 검색 허용`)을 누른 뒤 **리더기 블루투스 설정에서 폰을 찾아 페어링**합니다.
3. `[연결]` 목록에서 리더기를 선택하면 폰의 **볼륨 하/상** 또는 화면 터치로 바로 넘길 수 있습니다. *(뷰어에 따라 `설정` → `전송 키` 변경)*

### B. Wi-Fi 모드 *(블루투스 없는 리더기 / 아이폰용)*
1. **리더기**에서 `InkRemote` (`리더기` 탭)를 열고 **`시작`** → **`홈으로`** 를 누른 뒤 독서 앱을 엽니다. *(무루트 Android 7.0+ 기기는 상단 `권한 켜기`로 접근성 활성화)*
2. **안드로이드 폰**은 `리모컨` → `Wi-Fi` → **`찾기`** 로 자동 연결하거나, **`코드`** 를 눌러 리더기 화면의 4자리 숫자를 입력합니다. **아이폰**은 카메라로 QR 코드를 찍어 브라우저에서 조작합니다.

### C. Windows PC 단축키 리모컨 *(선택 · 같은 Wi-Fi)*
브라우저를 띄우지 않고 Windows PC의 전역 단축키(`PageUp` / `PageDown`, 사용자 지정 가능)로 리더기 페이지를 넘길 수 있는 초경량 트레이 앱 소스가 [`pc-hotkey/`](pc-hotkey/README.md)에 포함되어 있습니다.
1. 리더기에서 Wi-Fi 모드를 시작합니다.
2. `inkremote-hotkey.exe`를 실행하고 트레이 아이콘을 클릭해 리더기 주소(IP:포트 또는 URL)와 PIN을 입력합니다.

---

## 소스에서 직접 빌드하기

Gradle 없이 Python 3 + Android SDK CLI(`aapt2`, `javac`, `d8`, `zipalign`, `apksigner`)로 통합 APK를 빌드합니다:

```bash
python scripts/build.py
```

**Google Play 스토어 리모컨 전용 AAB 번들**(`playstore/AndroidManifest.xml`, 접근성·포그라운드 서버 권한 제외)은 아래 명령으로 빌드합니다:

```bash
./gradlew bundleRelease
```

**Windows PC 전역 단축키 트레이 앱**(`pc-hotkey/`)은 Rust로 빌드합니다:

```bash
cd pc-hotkey
cargo build --release
```

빌드 결과물은 `pc-hotkey/target/release/inkremote-hotkey.exe`에 생성됩니다.

---

## 개인정보 처리방침 & 동반 유틸리티

- **개인정보 처리방침**: [PRIVACY_POLICY.md](PRIVACY_POLICY.md) (개인정보 미수집, 로컬 블루투스/Wi-Fi 전용)
- **구형 E-Ink 기기용 동반 유틸리티**: Android 4.4.2 E-Ink 리더기용 시계·블루투스 관리·앱 정리 도구 및 `AlReader`+`SCViewer` 세팅 가이드는 [ridipaper-eink-kit](https://github.com/tnalss/ridipaper-eink-kit) 리포지토리를 참고하세요.

## 라이선스

[MIT License](LICENSE) — 특정 제조사와 무관한 비공식 개인 오픈소스 프로젝트입니다.
