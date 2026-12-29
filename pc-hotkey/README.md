# InkRemote 단축키 (inkremote-hotkey)

PC에서 브라우저를 띄우지 않고 글로벌 단축키로 RIDIPAPER InkRemote의 페이지를 넘기는 초경량 Windows 트레이 앱입니다.

## 실행 파일
- `target\release\inkremote-hotkey.exe`
- 단일 실행 파일이며, 원하는 폴더로 복사해 단독 실행할 수 있습니다.
- 최초 실행 시 실행 파일과 같은 폴더에 `config.ini`가 자동 생성됩니다.

## 기본 단축키
- **이전 페이지**: `PageUp`
- **다음 페이지**: `PageDown`

> 일반 문서 작업 중 `PageUp`/`PageDown`을 원래대로 쓰고 싶을 때는 트레이 아이콘 우클릭 메뉴의 **단축키 활성화** 체크를 해제하거나, 설정 창에서 원하는 키(예: `Ctrl+Alt+Left`/`Right`, `ScrollLock`/`Pause`, `F9`/`F10` 등)로 변경할 수 있습니다.

## 사용 방법
1. `inkremote-hotkey.exe`를 실행하면 콘솔 창 없이 시스템 트레이(작업 표시줄 우측 하단)에 상주합니다.
2. 트레이 아이콘을 **클릭(또는 더블클릭)** 하면 **InkRemote 단축키 설정** 창이 열립니다. (이미 실행 중일 때 `.exe`를 다시 실행해도 설정 창이 열립니다.)
3. 설정 창에서 다음 항목을 변경한 뒤 **저장 및 적용**을 누르세요.
   - **서버 주소 (IP:포트 또는 URL)**: `192.168.0.147:8765` 형태 또는 브라우저 주소 `http://192.168.0.147:8765/r/5551` 전체를 붙여넣어도 IP:포트와 PIN이 자동으로 분리됩니다.
   - **PIN 코드**: 리모컨 PIN 번호 (예: `5551`).
   - **연결 테스트**: `GET /api/{pin}/state`를 호출해 연결 상태 및 밝기를 즉시 확인합니다.
   - **키 변경**: 버튼을 누른 뒤 원하는 키(조합키 포함)를 입력하면 자동 지정됩니다. (`ESC`로 취소)
   - **기본값 (PageUp / PageDown)**: 단축키를 기본값으로 되돌립니다.
   - **단축키 활성화**: 전역 단축키 가로채기를 일시 중지/재개합니다.
4. 창의 닫기(`X`) 버튼이나 **트레이로 숨기기**를 눌러도 앱은 종료되지 않고 백그라운드에서 계속 동작합니다. 완전 종료는 트레이 아이콘 우클릭 → **종료**를 선택하세요.

## 설정 파일 (`config.ini`)
```ini
# InkRemote 단축키 설정 파일
host=192.168.0.147:8765
pin=5551
prev_hotkey=PageUp
next_hotkey=PageDown
enabled=true
```

## 소스에서 빌드하기
Rust 툴체인(Windows)이 설치되어 있다면 아래 명령으로 단일 실행 파일을 빌드할 수 있습니다.

```powershell
cargo build --release
```

빌드 결과물은 `target\release\inkremote-hotkey.exe`에 생성됩니다.
