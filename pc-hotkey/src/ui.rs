use std::cell::RefCell;
use std::path::PathBuf;
use std::ptr;
use std::rc::Rc;
use std::sync::mpsc::{self, Sender};
use std::sync::{Arc, Mutex};
use std::thread;

use windows_sys::Win32::Foundation::{
    CloseHandle, GetLastError, COLORREF, ERROR_ALREADY_EXISTS, HWND, LPARAM, LRESULT, POINT, RECT,
    WPARAM,
};
use windows_sys::Win32::Graphics::Gdi::{
    CreateFontW, DeleteObject, GetDC, GetDeviceCaps, GetSysColorBrush, InvalidateRect, ReleaseDC,
    SetBkColor, SetBkMode, SetTextColor, CLEARTYPE_QUALITY, CLIP_DEFAULT_PRECIS, COLOR_BTNFACE,
    COLOR_WINDOW, DEFAULT_CHARSET, DEFAULT_PITCH, FF_DONTCARE, FW_NORMAL, FW_SEMIBOLD, HBRUSH,
    HDC, HFONT, LOGPIXELSY, OUT_DEFAULT_PRECIS, TRANSPARENT,
};
use windows_sys::Win32::System::LibraryLoader::GetModuleHandleW;
use windows_sys::Win32::System::Threading::CreateMutexW;
use windows_sys::Win32::UI::HiDpi::{
    GetDpiForWindow, SetProcessDpiAwarenessContext, DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2,
};
use windows_sys::Win32::UI::Input::KeyboardAndMouse::{
    GetKeyState, RegisterHotKey, UnregisterHotKey, MOD_ALT, MOD_CONTROL, MOD_NOREPEAT, MOD_SHIFT,
    MOD_WIN, VK_CONTROL, VK_ESCAPE, VK_LWIN, VK_MENU, VK_RWIN, VK_SHIFT, VK_SNAPSHOT,
};
use windows_sys::Win32::UI::Shell::{
    Shell_NotifyIconW, NIF_ICON, NIF_INFO, NIF_MESSAGE, NIF_TIP, NIIF_INFO, NIIF_WARNING, NIM_ADD,
    NIM_DELETE, NIM_MODIFY, NOTIFYICONDATAW,
};
use windows_sys::Win32::UI::WindowsAndMessaging::{
    AppendMenuW, CreatePopupMenu, CreateWindowExW, DefWindowProcW, DestroyIcon, DestroyMenu,
    DestroyWindow, DispatchMessageW, FindWindowW, GetCursorPos, GetDlgCtrlID, GetMessageW,
    GetSystemMetrics, GetWindowLongPtrW, GetWindowTextLengthW, GetWindowTextW, LoadCursorW,
    MessageBoxW, PostMessageW, PostQuitMessage, RegisterClassExW, SendMessageW,
    SetForegroundWindow, SetWindowLongPtrW, SetWindowPos, SetWindowTextW, ShowWindow,
    TrackPopupMenu, TranslateMessage, BM_GETCHECK, BM_SETCHECK, BS_AUTOCHECKBOX, BS_DEFPUSHBUTTON,
    BS_GROUPBOX, BS_PUSHBUTTON, CS_HREDRAW, CS_VREDRAW, CW_USEDEFAULT, ES_AUTOHSCROLL, ES_CENTER,
    ES_READONLY, GWLP_USERDATA, HICON, IDC_ARROW, MB_ICONERROR, MB_ICONWARNING, MB_OK, MF_CHECKED,
    MF_SEPARATOR, MF_STRING, MF_UNCHECKED, MSG, SM_CXSCREEN, SM_CYSCREEN, SWP_NOZORDER, SW_HIDE,
    SW_SHOW, TPM_BOTTOMALIGN, TPM_LEFTALIGN, TPM_RIGHTBUTTON,
    WM_APP, WM_CHAR, WM_CLOSE, WM_COMMAND, WM_CTLCOLORSTATIC, WM_DESTROY, WM_HOTKEY, WM_KEYDOWN,
    WM_KEYUP, WM_LBUTTONDBLCLK, WM_LBUTTONDOWN, WM_LBUTTONUP, WM_NULL, WM_RBUTTONUP, WM_SETFONT,
    WM_SYSCHAR, WM_SYSKEYDOWN, WNDCLASSEXW, WS_BORDER, WS_CAPTION, WS_CHILD, WS_EX_CLIENTEDGE,
    WS_OVERLAPPED, WS_SYSMENU, WS_TABSTOP, WS_VISIBLE,
};

use crate::client::{self, DiscoveredReader, RemoteAction, RemoteResult};
use crate::config::{self, AppConfig};
use crate::hotkey::{self, HotkeySpec};
use crate::icon;

const MAIN_CLASS: &str = "InkRemoteHotkeyMainWnd";
const SETTINGS_CLASS: &str = "InkRemoteHotkeySettingsWnd";
const MUTEX_NAME: &str = "Local\\InkRemoteHotkeySingleton";

const TRAY_ICON_ID: u32 = 1;
const ID_HOTKEY_PREV: i32 = 1;
const ID_HOTKEY_NEXT: i32 = 2;

const WM_APP_TRAY: u32 = WM_APP + 1;
const WM_APP_SHOW_SETTINGS: u32 = WM_APP + 2;
const WM_APP_HTTP_RESULT: u32 = WM_APP + 3;
const WM_APP_DISCOVER_RESULT: u32 = WM_APP + 4;

const BST_UNCHECKED_VAL: usize = 0;
const BST_CHECKED_VAL: usize = 1;
const SS_LEFT: u32 = 0x0000;
const SS_ENDELLIPSIS: u32 = 0x4000;

// Tray menu IDs
const IDM_OPEN_SETTINGS: usize = 1001;
const IDM_SEND_PREV: usize = 1002;
const IDM_SEND_NEXT: usize = 1003;
const IDM_TEST_CONN: usize = 1004;
const IDM_TOGGLE_ENABLED: usize = 1005;
const IDM_EXIT: usize = 1006;
const IDM_DISCOVER: usize = 1007;

// Settings dialog control IDs
const IDC_EDIT_HOST: i32 = 2001;
const IDC_EDIT_PIN: i32 = 2002;
const IDC_BTN_TEST: i32 = 2003;
const IDC_EDIT_PREV: i32 = 2004;
const IDC_BTN_CAPTURE_PREV: i32 = 2005;
const IDC_EDIT_NEXT: i32 = 2006;
const IDC_BTN_CAPTURE_NEXT: i32 = 2007;
const IDC_BTN_RESET: i32 = 2008;
const IDC_CHK_ENABLED: i32 = 2009;
const IDC_LBL_STATUS: i32 = 2010;
const IDC_BTN_SAVE: i32 = 2011;
const IDC_BTN_HIDE: i32 = 2012;
const IDC_BTN_DISCOVER: i32 = 2013;

enum WorkerJob {
    Http {
        host: String,
        pin: String,
        action: RemoteAction,
    },
    Discover {
        hint_host: String,
    },
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum CaptureTarget {
    Prev,
    Next,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum StatusTone {
    Normal,
    Success,
    Warning,
    Error,
}

struct AppState {
    config: AppConfig,
    config_path: PathBuf,
    pending_prev: HotkeySpec,
    pending_next: HotkeySpec,
    capturing: Option<CaptureTarget>,

    main_hwnd: HWND,
    settings_hwnd: HWND,
    hicon: HICON,
    font_regular: HFONT,
    font_bold: HFONT,
    hotkey_error: Option<String>,

    // Settings controls
    edit_host: HWND,
    edit_pin: HWND,
    edit_prev: HWND,
    edit_next: HWND,
    chk_enabled: HWND,
    lbl_status: HWND,
    status_tone: StatusTone,

    // Background worker
    tx: Sender<WorkerJob>,
    last_result: Arc<Mutex<Option<RemoteResult>>>,
    last_discover: Arc<Mutex<Option<Result<Vec<DiscoveredReader>, String>>>>,
}

type SharedState = Rc<RefCell<AppState>>;

fn to_wide(s: &str) -> Vec<u16> {
    s.encode_utf16().chain(std::iter::once(0)).collect()
}

fn copy_utf16(dest: &mut [u16], text: &str) {
    dest.fill(0);
    if dest.is_empty() {
        return;
    }
    let max_units = dest.len() - 1;
    let mut written = 0usize;
    for unit in text.encode_utf16() {
        if written >= max_units {
            break;
        }
        dest[written] = unit;
        written += 1;
    }
    dest[written] = 0;
}

unsafe fn set_window_text(hwnd: HWND, text: &str) {
    if hwnd.is_null() {
        return;
    }
    let wide = to_wide(text);
    SetWindowTextW(hwnd, wide.as_ptr());
}

unsafe fn get_window_text(hwnd: HWND) -> String {
    if hwnd.is_null() {
        return String::new();
    }
    let len = GetWindowTextLengthW(hwnd);
    if len <= 0 {
        return String::new();
    }
    let mut buf = vec![0u16; (len + 1) as usize];
    let copied = GetWindowTextW(hwnd, buf.as_mut_ptr(), len + 1);
    if copied <= 0 {
        return String::new();
    }
    String::from_utf16_lossy(&buf[..copied as usize])
}

unsafe fn get_shared(hwnd: HWND) -> Option<SharedState> {
    let ptr = GetWindowLongPtrW(hwnd, GWLP_USERDATA) as *const RefCell<AppState>;
    if ptr.is_null() {
        return None;
    }
    Rc::increment_strong_count(ptr);
    Some(Rc::from_raw(ptr))
}

unsafe fn set_shared(hwnd: HWND, state: &SharedState) {
    let ptr = Rc::into_raw(Rc::clone(state));
    SetWindowLongPtrW(hwnd, GWLP_USERDATA, ptr as isize);
}

fn scale(px: i32, dpi: u32) -> i32 {
    ((px as i64 * dpi as i64 + 48) / 96) as i32
}

unsafe fn make_font(dpi: u32, bold: bool) -> HFONT {
    let height = -scale(12, dpi); // ~9pt at 96 DPI
    let face = to_wide("맑은 고딕");
    CreateFontW(
        height,
        0,
        0,
        0,
        if bold { FW_SEMIBOLD } else { FW_NORMAL } as i32,
        0,
        0,
        0,
        DEFAULT_CHARSET as u32,
        OUT_DEFAULT_PRECIS as u32,
        CLIP_DEFAULT_PRECIS as u32,
        CLEARTYPE_QUALITY as u32,
        (DEFAULT_PITCH | FF_DONTCARE) as u32,
        face.as_ptr(),
    )
}

unsafe fn set_font(hwnd: HWND, font: HFONT) {
    if !hwnd.is_null() && !font.is_null() {
        SendMessageW(hwnd, WM_SETFONT, font as WPARAM, 1);
    }
}

unsafe fn unregister_hotkeys(main_hwnd: HWND) {
    UnregisterHotKey(main_hwnd, ID_HOTKEY_PREV);
    UnregisterHotKey(main_hwnd, ID_HOTKEY_NEXT);
}

unsafe fn apply_hotkeys(state: &mut AppState) -> Option<String> {
    unregister_hotkeys(state.main_hwnd);
    if !state.config.enabled {
        state.hotkey_error = None;
        return None;
    }

    let mut errors: Vec<String> = Vec::new();
    let prev = state.config.prev_hotkey;
    let next = state.config.next_hotkey;

    if RegisterHotKey(
        state.main_hwnd,
        ID_HOTKEY_PREV,
        MOD_NOREPEAT | prev.modifiers,
        prev.vk,
    ) == 0
    {
        errors.push(format!("이전({})", prev.format()));
    }

    if RegisterHotKey(
        state.main_hwnd,
        ID_HOTKEY_NEXT,
        MOD_NOREPEAT | next.modifiers,
        next.vk,
    ) == 0
    {
        errors.push(format!("다음({})", next.format()));
    }

    let err_msg = if errors.is_empty() {
        None
    } else {
        Some(format!(
            "단축키 등록 실패: {} (다른 앱에서 사용 중일 수 있음)",
            errors.join(", ")
        ))
    };
    state.hotkey_error = err_msg.clone();
    err_msg
}

fn build_tooltip(state: &AppState) -> String {
    if !state.config.enabled {
        format!(
            "InkRemote 단축키 (일시 중지됨)\n{} · PIN {}",
            state.config.host, state.config.pin
        )
    } else {
        format!(
            "InkRemote ({} / {})\n이전: {} | 다음: {}",
            state.config.host,
            state.config.pin,
            state.config.prev_hotkey.format(),
            state.config.next_hotkey.format()
        )
    }
}

unsafe fn add_tray_icon(state: &AppState, info_title: &str, info_body: &str, is_warning: bool) {
    let mut nid: NOTIFYICONDATAW = std::mem::zeroed();
    nid.cbSize = std::mem::size_of::<NOTIFYICONDATAW>() as u32;
    nid.hWnd = state.main_hwnd;
    nid.uID = TRAY_ICON_ID;
    nid.uFlags = NIF_MESSAGE | NIF_ICON | NIF_TIP | NIF_INFO;
    nid.uCallbackMessage = WM_APP_TRAY;
    nid.hIcon = state.hicon;
    nid.dwInfoFlags = if is_warning { NIIF_WARNING } else { NIIF_INFO };
    copy_utf16(&mut nid.szTip, &build_tooltip(state));
    copy_utf16(&mut nid.szInfoTitle, info_title);
    copy_utf16(&mut nid.szInfo, info_body);
    Shell_NotifyIconW(NIM_ADD, &nid);
}

unsafe fn update_tray_tooltip(state: &AppState, tip_override: Option<&str>) {
    let mut nid: NOTIFYICONDATAW = std::mem::zeroed();
    nid.cbSize = std::mem::size_of::<NOTIFYICONDATAW>() as u32;
    nid.hWnd = state.main_hwnd;
    nid.uID = TRAY_ICON_ID;
    nid.uFlags = NIF_TIP;
    let tip = tip_override
        .map(|s| s.to_string())
        .unwrap_or_else(|| build_tooltip(state));
    copy_utf16(&mut nid.szTip, &tip);
    Shell_NotifyIconW(NIM_MODIFY, &nid);
}

unsafe fn remove_tray_icon(main_hwnd: HWND) {
    let mut nid: NOTIFYICONDATAW = std::mem::zeroed();
    nid.cbSize = std::mem::size_of::<NOTIFYICONDATAW>() as u32;
    nid.hWnd = main_hwnd;
    nid.uID = TRAY_ICON_ID;
    Shell_NotifyIconW(NIM_DELETE, &nid);
}

unsafe fn set_status(state: &mut AppState, text: &str, tone: StatusTone) {
    state.status_tone = tone;
    if !state.lbl_status.is_null() {
        set_window_text(state.lbl_status, text);
        InvalidateRect(state.lbl_status, ptr::null(), 1);
    }
}

unsafe fn sync_settings_controls(state: &mut AppState) {
    state.pending_prev = state.config.prev_hotkey;
    state.pending_next = state.config.next_hotkey;
    set_window_text(state.edit_host, &state.config.host);
    set_window_text(state.edit_pin, &state.config.pin);
    set_window_text(state.edit_prev, &state.pending_prev.format());
    set_window_text(state.edit_next, &state.pending_next.format());
    SendMessageW(
        state.chk_enabled,
        BM_SETCHECK,
        if state.config.enabled {
            BST_CHECKED_VAL
        } else {
            BST_UNCHECKED_VAL
        },
        0,
    );

    if let Some(err) = state.hotkey_error.clone() {
        set_status(state, &err, StatusTone::Error);
    } else if !state.config.enabled {
        set_status(state, "단축키가 일시 중지된 상태입니다.", StatusTone::Warning);
    } else {
        let msg = format!(
            "동작 중 · 이전: {} / 다음: {}",
            state.config.prev_hotkey.format(),
            state.config.next_hotkey.format()
        );
        set_status(state, &msg, StatusTone::Normal);
    }
}

unsafe fn show_settings(state: &mut AppState) {
    sync_settings_controls(state);
    ShowWindow(state.settings_hwnd, SW_SHOW);
    SetForegroundWindow(state.settings_hwnd);
}

unsafe fn cancel_capture(state: &mut AppState) {
    if let Some(target) = state.capturing.take() {
        match target {
            CaptureTarget::Prev => set_window_text(state.edit_prev, &state.pending_prev.format()),
            CaptureTarget::Next => set_window_text(state.edit_next, &state.pending_next.format()),
        }
        let err = apply_hotkeys(state);
        if let Some(e) = err {
            set_status(state, &e, StatusTone::Error);
        } else {
            set_status(state, "키 변경이 취소되었습니다.", StatusTone::Normal);
        }
    }
}

unsafe fn hide_settings(state: &mut AppState) {
    if state.capturing.is_some() {
        cancel_capture(state);
    }
    ShowWindow(state.settings_hwnd, SW_HIDE);
}

unsafe fn start_capture(state: &mut AppState, target: CaptureTarget) {
    // Restore previous edit box if switching target mid-capture.
    if let Some(prev_target) = state.capturing {
        match prev_target {
            CaptureTarget::Prev => set_window_text(state.edit_prev, &state.pending_prev.format()),
            CaptureTarget::Next => set_window_text(state.edit_next, &state.pending_next.format()),
        }
    }
    unregister_hotkeys(state.main_hwnd);
    state.capturing = Some(target);
    let prompt = "키를 누르세요... (ESC 취소)";
    match target {
        CaptureTarget::Prev => set_window_text(state.edit_prev, prompt),
        CaptureTarget::Next => set_window_text(state.edit_next, prompt),
    }
    set_status(
        state,
        "원하는 키를 누르세요 (조합키 가능, ESC로 취소)",
        StatusTone::Warning,
    );
}

unsafe fn handle_capture_key(state: &mut AppState, vk: u32) -> bool {
    let target = match state.capturing {
        Some(t) => t,
        None => return false,
    };

    if vk == VK_ESCAPE as u32 {
        cancel_capture(state);
        return true;
    }

    if hotkey::is_modifier_vk(vk) {
        return true;
    }

    let mut modifiers = 0u32;
    if (GetKeyState(VK_CONTROL as i32) as u16 & 0x8000) != 0 {
        modifiers |= MOD_CONTROL;
    }
    if (GetKeyState(VK_MENU as i32) as u16 & 0x8000) != 0 {
        modifiers |= MOD_ALT;
    }
    if (GetKeyState(VK_SHIFT as i32) as u16 & 0x8000) != 0 {
        modifiers |= MOD_SHIFT;
    }
    if (GetKeyState(VK_LWIN as i32) as u16 & 0x8000) != 0
        || (GetKeyState(VK_RWIN as i32) as u16 & 0x8000) != 0
    {
        modifiers |= MOD_WIN;
    }

    let spec = HotkeySpec { modifiers, vk };
    state.capturing = None;

    match target {
        CaptureTarget::Prev => {
            state.pending_prev = spec;
            set_window_text(state.edit_prev, &spec.format());
        }
        CaptureTarget::Next => {
            state.pending_next = spec;
            set_window_text(state.edit_next, &spec.format());
        }
    }

    let _ = apply_hotkeys(state);
    let msg = format!(
        "선택됨: {} · '저장 및 적용'을 눌러 반영하세요",
        spec.format()
    );
    set_status(state, &msg, StatusTone::Normal);
    true
}

unsafe fn dispatch_action(state: &AppState, host: String, pin: String, action: RemoteAction) {
    let _ = state.tx.send(WorkerJob::Http { host, pin, action });
}

unsafe fn start_discover(state: &mut AppState) {
    let raw_host = get_window_text(state.edit_host);
    let hint_host = if raw_host.trim().is_empty() {
        state.config.host.clone()
    } else {
        raw_host.trim().to_string()
    };
    set_status(state, "같은 Wi-Fi에서 리더기 찾는 중...", StatusTone::Normal);
    let _ = state.tx.send(WorkerJob::Discover { hint_host });
}

unsafe fn save_and_apply(state: &mut AppState) {
    if state.capturing.is_some() {
        cancel_capture(state);
    }

    let raw_host = get_window_text(state.edit_host);
    let raw_pin = get_window_text(state.edit_pin);
    let (host, pin) = config::normalize_host_and_pin(&raw_host, &raw_pin);

    if host.is_empty() || pin.is_empty() {
        let title = to_wide("입력 확인");
        let body = to_wide("서버 주소(IP:포트)와 PIN 코드를 모두 입력해 주세요.");
        MessageBoxW(
            state.settings_hwnd,
            body.as_ptr(),
            title.as_ptr(),
            MB_OK | MB_ICONWARNING,
        );
        return;
    }

    if state.pending_prev == state.pending_next {
        let title = to_wide("단축키 중복");
        let body = to_wide("이전 페이지와 다음 페이지 단축키는 서로 달라야 합니다.");
        MessageBoxW(
            state.settings_hwnd,
            body.as_ptr(),
            title.as_ptr(),
            MB_OK | MB_ICONWARNING,
        );
        return;
    }

    let enabled = SendMessageW(state.chk_enabled, BM_GETCHECK, 0, 0) as usize == BST_CHECKED_VAL;

    state.config.host = host.clone();
    state.config.pin = pin.clone();
    state.config.prev_hotkey = state.pending_prev;
    state.config.next_hotkey = state.pending_next;
    state.config.enabled = enabled;

    set_window_text(state.edit_host, &host);
    set_window_text(state.edit_pin, &pin);

    let save_err = state.config.save(&state.config_path).err();
    let hotkey_err = apply_hotkeys(state);
    update_tray_tooltip(state, None);

    if let Some(e) = save_err {
        let msg = format!("config.ini 저장 실패: {e}");
        set_status(state, &msg, StatusTone::Error);
        let title = to_wide("저장 실패");
        let body = to_wide(&msg);
        MessageBoxW(
            state.settings_hwnd,
            body.as_ptr(),
            title.as_ptr(),
            MB_OK | MB_ICONERROR,
        );
    } else if let Some(err) = hotkey_err {
        set_status(state, &err, StatusTone::Error);
    } else if !enabled {
        set_status(
            state,
            "저장 완료 · 단축키가 일시 중지되었습니다.",
            StatusTone::Warning,
        );
    } else {
        set_status(
            state,
            "저장 및 적용 완료 (config.ini 반영)",
            StatusTone::Success,
        );
    }
}

unsafe fn test_connection(state: &mut AppState) {
    let raw_host = get_window_text(state.edit_host);
    let raw_pin = get_window_text(state.edit_pin);
    let (host, pin) = config::normalize_host_and_pin(&raw_host, &raw_pin);

    if host.is_empty() || pin.is_empty() {
        set_status(
            state,
            "서버 주소(IP:포트)와 PIN 코드를 입력해 주세요.",
            StatusTone::Warning,
        );
        return;
    }

    set_window_text(state.edit_host, &host);
    set_window_text(state.edit_pin, &pin);
    set_status(state, "연결 확인 중...", StatusTone::Normal);
    dispatch_action(state, host, pin, RemoteAction::CheckState);
}

unsafe fn show_tray_menu(state: &AppState) {
    let menu = CreatePopupMenu();
    if menu.is_null() {
        return;
    }

    let open_txt = to_wide("설정 열기...");
    let prev_txt = to_wide(&format!("이전 페이지 ({})", state.config.prev_hotkey.format()));
    let next_txt = to_wide(&format!("다음 페이지 ({})", state.config.next_hotkey.format()));
    let test_txt = to_wide("연결 테스트");
    let discover_txt = to_wide("리더기 자동 찾기");
    let enabled_txt = to_wide("단축키 활성화");
    let exit_txt = to_wide("종료");

    AppendMenuW(menu, MF_STRING, IDM_OPEN_SETTINGS, open_txt.as_ptr());
    AppendMenuW(menu, MF_SEPARATOR, 0, ptr::null());
    AppendMenuW(menu, MF_STRING, IDM_SEND_PREV, prev_txt.as_ptr());
    AppendMenuW(menu, MF_STRING, IDM_SEND_NEXT, next_txt.as_ptr());
    AppendMenuW(menu, MF_STRING, IDM_TEST_CONN, test_txt.as_ptr());
    AppendMenuW(menu, MF_STRING, IDM_DISCOVER, discover_txt.as_ptr());
    AppendMenuW(menu, MF_SEPARATOR, 0, ptr::null());
    let chk_flag = if state.config.enabled {
        MF_CHECKED
    } else {
        MF_UNCHECKED
    };
    AppendMenuW(
        menu,
        MF_STRING | chk_flag,
        IDM_TOGGLE_ENABLED,
        enabled_txt.as_ptr(),
    );
    AppendMenuW(menu, MF_SEPARATOR, 0, ptr::null());
    AppendMenuW(menu, MF_STRING, IDM_EXIT, exit_txt.as_ptr());

    let mut pt = POINT { x: 0, y: 0 };
    GetCursorPos(&mut pt);
    SetForegroundWindow(state.main_hwnd);
    TrackPopupMenu(
        menu,
        TPM_LEFTALIGN | TPM_BOTTOMALIGN | TPM_RIGHTBUTTON,
        pt.x,
        pt.y,
        0,
        state.main_hwnd,
        ptr::null(),
    );
    PostMessageW(state.main_hwnd, WM_NULL, 0, 0);
    DestroyMenu(menu);
}

unsafe extern "system" fn main_wnd_proc(
    hwnd: HWND,
    msg: u32,
    wparam: WPARAM,
    lparam: LPARAM,
) -> LRESULT {
    match msg {
        WM_HOTKEY => {
            if let Some(rc) = get_shared(hwnd) {
                if let Ok(state) = rc.try_borrow() {
                    let action = match wparam as i32 {
                        ID_HOTKEY_PREV => Some(RemoteAction::Prev),
                        ID_HOTKEY_NEXT => Some(RemoteAction::Next),
                        _ => None,
                    };
                    if let Some(act) = action {
                        dispatch_action(
                            &state,
                            state.config.host.clone(),
                            state.config.pin.clone(),
                            act,
                        );
                    }
                }
            }
            0
        }
        WM_APP_TRAY => {
            let ev = (lparam as u32) & 0xFFFF;
            if ev == WM_LBUTTONUP || ev == WM_LBUTTONDBLCLK {
                if let Some(rc) = get_shared(hwnd) {
                    if let Ok(mut state) = rc.try_borrow_mut() {
                        show_settings(&mut state);
                    }
                }
            } else if ev == WM_RBUTTONUP {
                if let Some(rc) = get_shared(hwnd) {
                    if let Ok(state) = rc.try_borrow() {
                        show_tray_menu(&state);
                    }
                }
            }
            0
        }
        WM_APP_SHOW_SETTINGS => {
            if let Some(rc) = get_shared(hwnd) {
                if let Ok(mut state) = rc.try_borrow_mut() {
                    show_settings(&mut state);
                }
            }
            0
        }
        WM_APP_HTTP_RESULT => {
            if let Some(rc) = get_shared(hwnd) {
                if let Ok(mut state) = rc.try_borrow_mut() {
                    let res_opt = state.last_result.lock().ok().and_then(|mut g| g.take());
                    if let Some(res) = res_opt {
                        let tone = if res.ok {
                            StatusTone::Success
                        } else {
                            StatusTone::Error
                        };
                        set_status(&mut state, &res.message, tone);
                        let tip = format!(
                            "InkRemote ({} / {})\n{}",
                            state.config.host, state.config.pin, res.message
                        );
                        update_tray_tooltip(&state, Some(&tip));
                    }
                }
            }
            0
        }
        WM_APP_DISCOVER_RESULT => {
            if let Some(rc) = get_shared(hwnd) {
                if let Ok(mut state) = rc.try_borrow_mut() {
                    let res_opt = state.last_discover.lock().ok().and_then(|mut g| g.take());
                    if let Some(res) = res_opt {
                        match res {
                            Ok(readers) if !readers.is_empty() => {
                                let cur_ip = state
                                    .config
                                    .host
                                    .split(':')
                                    .next()
                                    .unwrap_or("")
                                    .trim();
                                let picked = readers
                                    .iter()
                                    .find(|r| {
                                        r.host.split(':').next().unwrap_or("").trim() == cur_ip
                                    })
                                    .unwrap_or(&readers[0])
                                    .clone();

                                state.config.host = picked.host.clone();
                                state.config.pin = picked.pin.clone();
                                set_window_text(state.edit_host, &picked.host);
                                set_window_text(state.edit_pin, &picked.pin);

                                let save_err = state.config.save(&state.config_path).err();
                                let msg = if readers.len() == 1 {
                                    format!(
                                        "자동 찾기 완료 · {} ({} / PIN {})",
                                        picked.model, picked.host, picked.pin
                                    )
                                } else {
                                    format!(
                                        "자동 찾기 완료 · {} 외 {}대 ({} / PIN {})",
                                        picked.model,
                                        readers.len() - 1,
                                        picked.host,
                                        picked.pin
                                    )
                                };
                                if let Some(e) = save_err {
                                    set_status(
                                        &mut state,
                                        &format!("{msg} (저장 실패: {e})"),
                                        StatusTone::Warning,
                                    );
                                } else {
                                    set_status(&mut state, &msg, StatusTone::Success);
                                }
                                update_tray_tooltip(&state, None);
                            }
                            Ok(_) => {
                                let msg = "리더기를 찾지 못했습니다 (같은 Wi-Fi·서버 실행 확인)";
                                set_status(&mut state, msg, StatusTone::Warning);
                                let tip = format!(
                                    "InkRemote ({} / {})\n{msg}",
                                    state.config.host, state.config.pin
                                );
                                update_tray_tooltip(&state, Some(&tip));
                            }
                            Err(e) => {
                                let msg = format!("자동 찾기 실패: {e}");
                                set_status(&mut state, &msg, StatusTone::Error);
                            }
                        }
                    }
                }
            }
            0
        }
        WM_COMMAND => {
            let id = wparam & 0xFFFF;
            match id {
                IDM_OPEN_SETTINGS => {
                    if let Some(rc) = get_shared(hwnd) {
                        if let Ok(mut state) = rc.try_borrow_mut() {
                            show_settings(&mut state);
                        }
                    }
                }
                IDM_SEND_PREV => {
                    if let Some(rc) = get_shared(hwnd) {
                        if let Ok(state) = rc.try_borrow() {
                            dispatch_action(
                                &state,
                                state.config.host.clone(),
                                state.config.pin.clone(),
                                RemoteAction::Prev,
                            );
                        }
                    }
                }
                IDM_SEND_NEXT => {
                    if let Some(rc) = get_shared(hwnd) {
                        if let Ok(state) = rc.try_borrow() {
                            dispatch_action(
                                &state,
                                state.config.host.clone(),
                                state.config.pin.clone(),
                                RemoteAction::Next,
                            );
                        }
                    }
                }
                IDM_TEST_CONN => {
                    if let Some(rc) = get_shared(hwnd) {
                        if let Ok(mut state) = rc.try_borrow_mut() {
                            set_status(&mut state, "연결 확인 중...", StatusTone::Normal);
                            dispatch_action(
                                &state,
                                state.config.host.clone(),
                                state.config.pin.clone(),
                                RemoteAction::CheckState,
                            );
                        }
                    }
                }
                IDM_DISCOVER => {
                    if let Some(rc) = get_shared(hwnd) {
                        if let Ok(mut state) = rc.try_borrow_mut() {
                            start_discover(&mut state);
                        }
                    }
                }
                IDM_TOGGLE_ENABLED => {
                    if let Some(rc) = get_shared(hwnd) {
                        if let Ok(mut state) = rc.try_borrow_mut() {
                            state.config.enabled = !state.config.enabled;
                            let _ = state.config.save(&state.config_path);
                            let err = apply_hotkeys(&mut state);
                            update_tray_tooltip(&state, None);
                            SendMessageW(
                                state.chk_enabled,
                                BM_SETCHECK,
                                if state.config.enabled {
                                    BST_CHECKED_VAL
                                } else {
                                    BST_UNCHECKED_VAL
                                },
                                0,
                            );
                            if let Some(e) = err {
                                set_status(&mut state, &e, StatusTone::Error);
                            } else if state.config.enabled {
                                set_status(
                                    &mut state,
                                    "단축키가 다시 활성화되었습니다.",
                                    StatusTone::Success,
                                );
                            } else {
                                set_status(
                                    &mut state,
                                    "단축키가 일시 중지되었습니다.",
                                    StatusTone::Warning,
                                );
                            }
                        }
                    }
                }
                IDM_EXIT => {
                    DestroyWindow(hwnd);
                }
                _ => {}
            }
            0
        }
        WM_DESTROY => {
            unregister_hotkeys(hwnd);
            remove_tray_icon(hwnd);
            if let Some(rc) = get_shared(hwnd) {
                let mut state = rc.borrow_mut();
                if !state.settings_hwnd.is_null() {
                    SetWindowLongPtrW(state.settings_hwnd, GWLP_USERDATA, 0);
                    DestroyWindow(state.settings_hwnd);
                    state.settings_hwnd = ptr::null_mut();
                }
                if !state.hicon.is_null() {
                    DestroyIcon(state.hicon);
                    state.hicon = ptr::null_mut();
                }
                if !state.font_regular.is_null() {
                    DeleteObject(state.font_regular as _);
                    state.font_regular = ptr::null_mut();
                }
                if !state.font_bold.is_null() {
                    DeleteObject(state.font_bold as _);
                    state.font_bold = ptr::null_mut();
                }
            }
            PostQuitMessage(0);
            0
        }
        _ => DefWindowProcW(hwnd, msg, wparam, lparam),
    }
}

unsafe extern "system" fn settings_wnd_proc(
    hwnd: HWND,
    msg: u32,
    wparam: WPARAM,
    lparam: LPARAM,
) -> LRESULT {
    match msg {
        WM_CTLCOLORSTATIC => {
            let hdc = wparam as HDC;
            let ctrl = lparam as HWND;
            let ctrl_id = GetDlgCtrlID(ctrl);
            if ctrl_id == IDC_EDIT_PREV || ctrl_id == IDC_EDIT_NEXT {
                SetBkMode(hdc, TRANSPARENT as i32);
                SetTextColor(hdc, 0x001E_293B);
                SetBkColor(hdc, 0x00FF_FFFF);
                return GetSysColorBrush(COLOR_WINDOW) as LRESULT;
            }
            SetBkMode(hdc, TRANSPARENT as i32);
            if ctrl_id == IDC_LBL_STATUS {
                let color: COLORREF = get_shared(hwnd)
                    .and_then(|rc| {
                        rc.try_borrow().ok().map(|s| match s.status_tone {
                            StatusTone::Normal => 0x0047_5569,
                            StatusTone::Success => 0x002E_7D1B,
                            StatusTone::Warning => 0x000B_6BC7,
                            StatusTone::Error => 0x0020_20CC,
                        })
                    })
                    .unwrap_or(0x0047_5569);
                SetTextColor(hdc, color);
            } else {
                SetTextColor(hdc, 0x001F_2937);
            }
            GetSysColorBrush(COLOR_BTNFACE) as LRESULT
        }
        WM_LBUTTONDOWN => {
            if let Some(rc) = get_shared(hwnd) {
                if let Ok(mut state) = rc.try_borrow_mut() {
                    if state.capturing.is_some() {
                        cancel_capture(&mut state);
                    }
                }
            }
            0
        }
        WM_COMMAND => {
            let id = (wparam & 0xFFFF) as i32;
            if let Some(rc) = get_shared(hwnd) {
                if let Ok(mut state) = rc.try_borrow_mut() {
                    match id {
                        IDC_BTN_TEST => test_connection(&mut state),
                        IDC_BTN_DISCOVER => start_discover(&mut state),
                        IDC_BTN_CAPTURE_PREV => start_capture(&mut state, CaptureTarget::Prev),
                        IDC_BTN_CAPTURE_NEXT => start_capture(&mut state, CaptureTarget::Next),
                        IDC_BTN_RESET => {
                            if state.capturing.is_some() {
                                state.capturing = None;
                                let _ = apply_hotkeys(&mut state);
                            }
                            state.pending_prev = HotkeySpec::default_prev();
                            state.pending_next = HotkeySpec::default_next();
                            set_window_text(state.edit_prev, &state.pending_prev.format());
                            set_window_text(state.edit_next, &state.pending_next.format());
                            set_status(
                                &mut state,
                                "기본값(PageUp / PageDown) 선택됨 · '저장 및 적용'을 누르세요",
                                StatusTone::Normal,
                            );
                        }
                        IDC_BTN_SAVE => save_and_apply(&mut state),
                        IDC_BTN_HIDE => hide_settings(&mut state),
                        _ => {}
                    }
                }
            }
            0
        }
        WM_CLOSE => {
            if let Some(rc) = get_shared(hwnd) {
                if let Ok(mut state) = rc.try_borrow_mut() {
                    hide_settings(&mut state);
                }
            }
            0
        }
        _ => DefWindowProcW(hwnd, msg, wparam, lparam),
    }
}

unsafe fn create_ctrl(
    class: &str,
    text: &str,
    ex_style: u32,
    style: u32,
    x: i32,
    y: i32,
    w: i32,
    h: i32,
    parent: HWND,
    id: i32,
    hinst: *mut std::ffi::c_void,
    dpi: u32,
    font: HFONT,
) -> HWND {
    let cls_w = to_wide(class);
    let txt_w = to_wide(text);
    let hwnd = CreateWindowExW(
        ex_style,
        cls_w.as_ptr(),
        txt_w.as_ptr(),
        style,
        scale(x, dpi),
        scale(y, dpi),
        scale(w, dpi),
        scale(h, dpi),
        parent,
        id as isize as _,
        hinst,
        ptr::null(),
    );
    set_font(hwnd, font);
    hwnd
}

unsafe fn build_settings_window(
    hinst: *mut std::ffi::c_void,
    hicon: HICON,
    state: &SharedState,
) {
    let cls_name = to_wide(SETTINGS_CLASS);
    let wc = WNDCLASSEXW {
        cbSize: std::mem::size_of::<WNDCLASSEXW>() as u32,
        style: CS_HREDRAW | CS_VREDRAW,
        lpfnWndProc: Some(settings_wnd_proc),
        cbClsExtra: 0,
        cbWndExtra: 0,
        hInstance: hinst,
        hIcon: hicon,
        hCursor: LoadCursorW(ptr::null_mut(), IDC_ARROW),
        hbrBackground: GetSysColorBrush(COLOR_BTNFACE) as HBRUSH,
        lpszMenuName: ptr::null(),
        lpszClassName: cls_name.as_ptr(),
        hIconSm: hicon,
    };
    RegisterClassExW(&wc);

    let title = to_wide("InkRemote 단축키 설정");
    let style = WS_OVERLAPPED | WS_CAPTION | WS_SYSMENU;

    let screen_dc = GetDC(ptr::null_mut());
    let init_dpi = if !screen_dc.is_null() {
        let d = GetDeviceCaps(screen_dc, LOGPIXELSY as i32) as u32;
        ReleaseDC(ptr::null_mut(), screen_dc);
        if d > 0 { d } else { 96 }
    } else {
        96
    };

    let hwnd = CreateWindowExW(
        0,
        cls_name.as_ptr(),
        title.as_ptr(),
        style,
        CW_USEDEFAULT,
        CW_USEDEFAULT,
        scale(456, init_dpi),
        scale(424, init_dpi),
        ptr::null_mut(),
        ptr::null_mut(),
        hinst,
        ptr::null(),
    );

    let dpi = {
        let d = GetDpiForWindow(hwnd);
        if d > 0 { d } else { init_dpi }
    };

    // Adjust outer size so client area is precisely 440 x 384 logical px.
    let target_w = scale(440, dpi);
    let target_h = scale(384, dpi);
    let mut rc_win: RECT = std::mem::zeroed();
    let mut rc_cli: RECT = std::mem::zeroed();
    windows_sys::Win32::UI::WindowsAndMessaging::GetWindowRect(hwnd, &mut rc_win);
    windows_sys::Win32::UI::WindowsAndMessaging::GetClientRect(hwnd, &mut rc_cli);
    let border_w = (rc_win.right - rc_win.left) - (rc_cli.right - rc_cli.left);
    let border_h = (rc_win.bottom - rc_win.top) - (rc_cli.bottom - rc_cli.top);
    let outer_w = target_w + border_w;
    let outer_h = target_h + border_h;
    let scr_w = GetSystemMetrics(SM_CXSCREEN);
    let scr_h = GetSystemMetrics(SM_CYSCREEN);
    let pos_x = ((scr_w - outer_w) / 2).max(0);
    let pos_y = ((scr_h - outer_h) / 2).max(0);
    SetWindowPos(hwnd, ptr::null_mut(), pos_x, pos_y, outer_w, outer_h, SWP_NOZORDER);

    let font_regular = make_font(dpi, false);
    let font_bold = make_font(dpi, true);

    set_shared(hwnd, state);

    // Group 1: Remote connection
    create_ctrl(
        "BUTTON",
        "리모컨 연결",
        0,
        WS_CHILD | WS_VISIBLE | BS_GROUPBOX as u32,
        16,
        14,
        408,
        118,
        hwnd,
        0,
        hinst,
        dpi,
        font_bold,
    );
    create_ctrl(
        "STATIC",
        "서버 주소 (IP:포트 또는 URL)",
        0,
        WS_CHILD | WS_VISIBLE | SS_LEFT as u32,
        30,
        38,
        240,
        18,
        hwnd,
        0,
        hinst,
        dpi,
        font_regular,
    );
    let edit_host = create_ctrl(
        "EDIT",
        "",
        WS_EX_CLIENTEDGE,
        WS_CHILD | WS_VISIBLE | WS_TABSTOP | ES_AUTOHSCROLL as u32,
        30,
        58,
        268,
        26,
        hwnd,
        IDC_EDIT_HOST,
        hinst,
        dpi,
        font_regular,
    );
    create_ctrl(
        "BUTTON",
        "연결 테스트",
        0,
        WS_CHILD | WS_VISIBLE | WS_TABSTOP | BS_PUSHBUTTON as u32,
        308,
        57,
        100,
        28,
        hwnd,
        IDC_BTN_TEST,
        hinst,
        dpi,
        font_regular,
    );
    create_ctrl(
        "STATIC",
        "PIN 코드",
        0,
        WS_CHILD | WS_VISIBLE | SS_LEFT as u32,
        30,
        94,
        68,
        18,
        hwnd,
        0,
        hinst,
        dpi,
        font_regular,
    );
    let edit_pin = create_ctrl(
        "EDIT",
        "",
        WS_EX_CLIENTEDGE,
        WS_CHILD | WS_VISIBLE | WS_TABSTOP | ES_AUTOHSCROLL as u32,
        100,
        90,
        96,
        26,
        hwnd,
        IDC_EDIT_PIN,
        hinst,
        dpi,
        font_regular,
    );
    create_ctrl(
        "STATIC",
        "(URL 자동 분리)",
        0,
        WS_CHILD | WS_VISIBLE | SS_LEFT as u32,
        204,
        94,
        98,
        18,
        hwnd,
        0,
        hinst,
        dpi,
        font_regular,
    );
    create_ctrl(
        "BUTTON",
        "자동 찾기",
        0,
        WS_CHILD | WS_VISIBLE | WS_TABSTOP | BS_PUSHBUTTON as u32,
        308,
        89,
        100,
        28,
        hwnd,
        IDC_BTN_DISCOVER,
        hinst,
        dpi,
        font_regular,
    );

    // Group 2: Global hotkeys
    create_ctrl(
        "BUTTON",
        "전역 단축키",
        0,
        WS_CHILD | WS_VISIBLE | BS_GROUPBOX as u32,
        16,
        142,
        408,
        134,
        hwnd,
        0,
        hinst,
        dpi,
        font_bold,
    );
    create_ctrl(
        "STATIC",
        "이전 페이지",
        0,
        WS_CHILD | WS_VISIBLE | SS_LEFT as u32,
        30,
        171,
        82,
        18,
        hwnd,
        0,
        hinst,
        dpi,
        font_regular,
    );
    let edit_prev = create_ctrl(
        "EDIT",
        "",
        0,
        WS_CHILD | WS_VISIBLE | WS_BORDER | ES_READONLY as u32 | ES_CENTER as u32,
        116,
        166,
        196,
        26,
        hwnd,
        IDC_EDIT_PREV,
        hinst,
        dpi,
        font_bold,
    );
    create_ctrl(
        "BUTTON",
        "키 변경",
        0,
        WS_CHILD | WS_VISIBLE | WS_TABSTOP | BS_PUSHBUTTON as u32,
        322,
        165,
        86,
        28,
        hwnd,
        IDC_BTN_CAPTURE_PREV,
        hinst,
        dpi,
        font_regular,
    );
    create_ctrl(
        "STATIC",
        "다음 페이지",
        0,
        WS_CHILD | WS_VISIBLE | SS_LEFT as u32,
        30,
        207,
        82,
        18,
        hwnd,
        0,
        hinst,
        dpi,
        font_regular,
    );
    let edit_next = create_ctrl(
        "EDIT",
        "",
        0,
        WS_CHILD | WS_VISIBLE | WS_BORDER | ES_READONLY as u32 | ES_CENTER as u32,
        116,
        202,
        196,
        26,
        hwnd,
        IDC_EDIT_NEXT,
        hinst,
        dpi,
        font_bold,
    );
    create_ctrl(
        "BUTTON",
        "키 변경",
        0,
        WS_CHILD | WS_VISIBLE | WS_TABSTOP | BS_PUSHBUTTON as u32,
        322,
        201,
        86,
        28,
        hwnd,
        IDC_BTN_CAPTURE_NEXT,
        hinst,
        dpi,
        font_regular,
    );
    create_ctrl(
        "BUTTON",
        "기본값 (PageUp / PageDown)",
        0,
        WS_CHILD | WS_VISIBLE | WS_TABSTOP | BS_PUSHBUTTON as u32,
        116,
        237,
        204,
        26,
        hwnd,
        IDC_BTN_RESET,
        hinst,
        dpi,
        font_regular,
    );

    // Enabled checkbox & status label
    let chk_enabled = create_ctrl(
        "BUTTON",
        "단축키 활성화 (트레이 우클릭으로도 전환 가능)",
        0,
        WS_CHILD | WS_VISIBLE | WS_TABSTOP | BS_AUTOCHECKBOX as u32,
        20,
        287,
        380,
        22,
        hwnd,
        IDC_CHK_ENABLED,
        hinst,
        dpi,
        font_regular,
    );

    let lbl_status = create_ctrl(
        "STATIC",
        "",
        0,
        WS_CHILD | WS_VISIBLE | SS_LEFT as u32 | SS_ENDELLIPSIS,
        20,
        314,
        400,
        20,
        hwnd,
        IDC_LBL_STATUS,
        hinst,
        dpi,
        font_regular,
    );

    // Bottom buttons
    create_ctrl(
        "BUTTON",
        "저장 및 적용",
        0,
        WS_CHILD | WS_VISIBLE | WS_TABSTOP | BS_DEFPUSHBUTTON as u32,
        198,
        342,
        110,
        29,
        hwnd,
        IDC_BTN_SAVE,
        hinst,
        dpi,
        font_bold,
    );
    create_ctrl(
        "BUTTON",
        "트레이로 숨기기",
        0,
        WS_CHILD | WS_VISIBLE | WS_TABSTOP | BS_PUSHBUTTON as u32,
        314,
        342,
        110,
        29,
        hwnd,
        IDC_BTN_HIDE,
        hinst,
        dpi,
        font_regular,
    );

    {
        let mut s = state.borrow_mut();
        s.settings_hwnd = hwnd;
        s.font_regular = font_regular;
        s.font_bold = font_bold;
        s.edit_host = edit_host;
        s.edit_pin = edit_pin;
        s.edit_prev = edit_prev;
        s.edit_next = edit_next;
        s.chk_enabled = chk_enabled;
        s.lbl_status = lbl_status;
        sync_settings_controls(&mut s);
    }
}

pub fn run() {
    unsafe {
        let _ = SetProcessDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);

        // Single-instance guard
        let mutex_name = to_wide(MUTEX_NAME);
        let mutex = CreateMutexW(ptr::null(), 1, mutex_name.as_ptr());
        if GetLastError() == ERROR_ALREADY_EXISTS {
            let main_cls = to_wide(MAIN_CLASS);
            let existing = FindWindowW(main_cls.as_ptr(), ptr::null());
            if !existing.is_null() {
                PostMessageW(existing, WM_APP_SHOW_SETTINGS, 0, 0);
            }
            if !mutex.is_null() {
                CloseHandle(mutex);
            }
            return;
        }

        let (config, config_path) = AppConfig::load_or_create();
        let hinst = GetModuleHandleW(ptr::null());
        let hicon = icon::create_app_icon();

        let main_cls = to_wide(MAIN_CLASS);
        let wc = WNDCLASSEXW {
            cbSize: std::mem::size_of::<WNDCLASSEXW>() as u32,
            style: 0,
            lpfnWndProc: Some(main_wnd_proc),
            cbClsExtra: 0,
            cbWndExtra: 0,
            hInstance: hinst,
            hIcon: hicon,
            hCursor: ptr::null_mut(),
            hbrBackground: ptr::null_mut(),
            lpszMenuName: ptr::null(),
            lpszClassName: main_cls.as_ptr(),
            hIconSm: hicon,
        };
        RegisterClassExW(&wc);

        let main_title = to_wide("InkRemoteHotkey");
        let main_hwnd = CreateWindowExW(
            0,
            main_cls.as_ptr(),
            main_title.as_ptr(),
            0,
            0,
            0,
            0,
            0,
            ptr::null_mut(),
            ptr::null_mut(),
            hinst,
            ptr::null(),
        );

        let (tx, rx) = mpsc::channel::<WorkerJob>();
        let last_result: Arc<Mutex<Option<RemoteResult>>> = Arc::new(Mutex::new(None));
        let last_discover: Arc<Mutex<Option<Result<Vec<DiscoveredReader>, String>>>> =
            Arc::new(Mutex::new(None));
        let worker_result = Arc::clone(&last_result);
        let worker_discover = Arc::clone(&last_discover);
        let worker_hwnd = main_hwnd as usize;

        thread::spawn(move || {
            while let Ok(job) = rx.recv() {
                match job {
                    WorkerJob::Http { host, pin, action } => {
                        let res = client::send_request(&host, &pin, action);
                        if let Ok(mut guard) = worker_result.lock() {
                            *guard = Some(res);
                        }
                        PostMessageW(worker_hwnd as HWND, WM_APP_HTTP_RESULT, 0, 0);
                    }
                    WorkerJob::Discover { hint_host } => {
                        let res = client::discover_readers(Some(&hint_host));
                        if let Ok(mut guard) = worker_discover.lock() {
                            *guard = Some(res);
                        }
                        PostMessageW(worker_hwnd as HWND, WM_APP_DISCOVER_RESULT, 0, 0);
                    }
                }
            }
        });

        let state = Rc::new(RefCell::new(AppState {
            pending_prev: config.prev_hotkey,
            pending_next: config.next_hotkey,
            config,
            config_path,
            capturing: None,
            main_hwnd,
            settings_hwnd: ptr::null_mut(),
            hicon,
            font_regular: ptr::null_mut(),
            font_bold: ptr::null_mut(),
            hotkey_error: None,
            edit_host: ptr::null_mut(),
            edit_pin: ptr::null_mut(),
            edit_prev: ptr::null_mut(),
            edit_next: ptr::null_mut(),
            chk_enabled: ptr::null_mut(),
            lbl_status: ptr::null_mut(),
            status_tone: StatusTone::Normal,
            tx,
            last_result,
            last_discover,
        }));

        set_shared(main_hwnd, &state);
        build_settings_window(hinst, hicon, &state);

        {
            let mut s = state.borrow_mut();
            let err = apply_hotkeys(&mut s);
            if let Some(e) = err {
                add_tray_icon(&s, "InkRemote 단축키 경고", &e, true);
                set_status(&mut s, &e, StatusTone::Error);
            } else {
                let info = format!(
                    "이전: {} / 다음: {}\n트레이 아이콘 클릭으로 설정을 열 수 있습니다.",
                    s.config.prev_hotkey.format(),
                    s.config.next_hotkey.format()
                );
                add_tray_icon(&s, "InkRemote 단축키 실행 중", &info, false);
                sync_settings_controls(&mut s);
            }
        }

        let mut msg: MSG = std::mem::zeroed();
        while GetMessageW(&mut msg, ptr::null_mut(), 0, 0) > 0 {
            let is_capturing = state.borrow().capturing.is_some();
            if is_capturing {
                match msg.message {
                    WM_KEYDOWN | WM_SYSKEYDOWN => {
                        let vk = msg.wParam as u32;
                        let mut s = state.borrow_mut();
                        if handle_capture_key(&mut s, vk) {
                            continue;
                        }
                    }
                    WM_KEYUP if msg.wParam as u32 == VK_SNAPSHOT as u32 => {
                        let mut s = state.borrow_mut();
                        if handle_capture_key(&mut s, VK_SNAPSHOT as u32) {
                            continue;
                        }
                    }
                    WM_CHAR | WM_SYSCHAR => continue,
                    _ => {}
                }
            }

            TranslateMessage(&msg);
            DispatchMessageW(&msg);
        }

        if !mutex.is_null() {
            CloseHandle(mutex);
        }
    }
}
