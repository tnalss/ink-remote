use windows_sys::Win32::UI::Input::KeyboardAndMouse::{
    MOD_ALT, MOD_CONTROL, MOD_SHIFT, MOD_WIN, VK_ADD, VK_BACK, VK_CONTROL, VK_DELETE,
    VK_DIVIDE, VK_DOWN, VK_END, VK_ESCAPE, VK_HOME, VK_INSERT, VK_LCONTROL, VK_LEFT, VK_LMENU,
    VK_LSHIFT, VK_LWIN, VK_MEDIA_NEXT_TRACK, VK_MEDIA_PLAY_PAUSE, VK_MEDIA_PREV_TRACK, VK_MENU,
    VK_MULTIPLY, VK_NEXT, VK_NUMPAD0, VK_OEM_1, VK_OEM_2, VK_OEM_3, VK_OEM_4, VK_OEM_5,
    VK_OEM_6, VK_OEM_7, VK_OEM_COMMA, VK_OEM_MINUS, VK_OEM_PERIOD, VK_OEM_PLUS, VK_PAUSE,
    VK_PRIOR, VK_RCONTROL, VK_RETURN, VK_RIGHT, VK_RMENU, VK_RSHIFT, VK_RWIN, VK_SCROLL,
    VK_SHIFT, VK_SNAPSHOT, VK_SPACE, VK_SUBTRACT, VK_TAB, VK_UP, VK_VOLUME_DOWN, VK_VOLUME_MUTE,
    VK_VOLUME_UP,
};

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct HotkeySpec {
    pub modifiers: u32,
    pub vk: u32,
}

impl HotkeySpec {
    pub fn default_prev() -> Self {
        Self {
            modifiers: 0,
            vk: VK_PRIOR as u32,
        }
    }

    pub fn default_next() -> Self {
        Self {
            modifiers: 0,
            vk: VK_NEXT as u32,
        }
    }

    pub fn parse(input: &str) -> Option<Self> {
        let trimmed = input.trim();
        if trimmed.is_empty() {
            return None;
        }

        let mut modifiers = 0u32;
        let mut key_part: Option<&str> = None;

        for raw in trimmed.split('+') {
            let token = raw.trim();
            if token.is_empty() {
                continue;
            }
            match token.to_ascii_lowercase().as_str() {
                "ctrl" | "control" => modifiers |= MOD_CONTROL,
                "alt" | "menu" => modifiers |= MOD_ALT,
                "shift" => modifiers |= MOD_SHIFT,
                "win" | "super" | "meta" => modifiers |= MOD_WIN,
                _ => {
                    if key_part.is_some() {
                        return None;
                    }
                    key_part = Some(token);
                }
            }
        }

        // Handle literal "Num+" where splitting by '+' left an empty trailing token.
        let vk = if key_part.is_none() && trimmed.to_ascii_lowercase().ends_with("num+") {
            VK_ADD as u32
        } else {
            parse_vk(key_part?)?
        };

        Some(Self { modifiers, vk })
    }

    pub fn format(&self) -> String {
        let mut parts: Vec<String> = Vec::with_capacity(5);
        if (self.modifiers & MOD_CONTROL) != 0 {
            parts.push("Ctrl".to_string());
        }
        if (self.modifiers & MOD_ALT) != 0 {
            parts.push("Alt".to_string());
        }
        if (self.modifiers & MOD_SHIFT) != 0 {
            parts.push("Shift".to_string());
        }
        if (self.modifiers & MOD_WIN) != 0 {
            parts.push("Win".to_string());
        }
        parts.push(format_vk(self.vk));
        parts.join("+")
    }
}

pub fn is_modifier_vk(vk: u32) -> bool {
    matches!(
        vk as u16,
        VK_SHIFT
            | VK_CONTROL
            | VK_MENU
            | VK_LSHIFT
            | VK_RSHIFT
            | VK_LCONTROL
            | VK_RCONTROL
            | VK_LMENU
            | VK_RMENU
            | VK_LWIN
            | VK_RWIN
    )
}

fn parse_vk(token: &str) -> Option<u32> {
    let lower = token.to_ascii_lowercase();

    // Hex fallback: VK_0xNN
    if let Some(hex) = lower.strip_prefix("vk_0x") {
        let val = u32::from_str_radix(hex, 16).ok()?;
        if (1..=0xFE).contains(&val) {
            return Some(val);
        }
        return None;
    }

    // Named keys
    let named = match lower.as_str() {
        "scrolllock" | "scrlk" | "scroll" => Some(VK_SCROLL as u32),
        "pause" | "break" => Some(VK_PAUSE as u32),
        "printscreen" | "prtsc" | "prtscn" | "snapshot" => Some(VK_SNAPSHOT as u32),
        "left" => Some(VK_LEFT as u32),
        "right" => Some(VK_RIGHT as u32),
        "up" => Some(VK_UP as u32),
        "down" => Some(VK_DOWN as u32),
        "pageup" | "pgup" | "prior" => Some(VK_PRIOR as u32),
        "pagedown" | "pgdn" | "next" => Some(VK_NEXT as u32),
        "home" => Some(VK_HOME as u32),
        "end" => Some(VK_END as u32),
        "insert" | "ins" => Some(VK_INSERT as u32),
        "delete" | "del" => Some(VK_DELETE as u32),
        "space" | "spacebar" => Some(VK_SPACE as u32),
        "tab" => Some(VK_TAB as u32),
        "enter" | "return" => Some(VK_RETURN as u32),
        "backspace" | "bksp" => Some(VK_BACK as u32),
        "esc" | "escape" => Some(VK_ESCAPE as u32),
        "medianext" => Some(VK_MEDIA_NEXT_TRACK as u32),
        "mediaprev" => Some(VK_MEDIA_PREV_TRACK as u32),
        "mediaplaypause" => Some(VK_MEDIA_PLAY_PAUSE as u32),
        "volumeup" => Some(VK_VOLUME_UP as u32),
        "volumedown" => Some(VK_VOLUME_DOWN as u32),
        "volumemute" => Some(VK_VOLUME_MUTE as u32),
        "numplus" | "num+" => Some(VK_ADD as u32),
        "numminus" | "num-" => Some(VK_SUBTRACT as u32),
        "nummul" | "num*" => Some(VK_MULTIPLY as u32),
        "numdiv" | "num/" => Some(VK_DIVIDE as u32),
        "[" => Some(VK_OEM_4 as u32),
        "]" => Some(VK_OEM_6 as u32),
        ";" => Some(VK_OEM_1 as u32),
        "'" => Some(VK_OEM_7 as u32),
        "," => Some(VK_OEM_COMMA as u32),
        "." => Some(VK_OEM_PERIOD as u32),
        "/" => Some(VK_OEM_2 as u32),
        "-" => Some(VK_OEM_MINUS as u32),
        "=" => Some(VK_OEM_PLUS as u32),
        "`" => Some(VK_OEM_3 as u32),
        "\\" => Some(VK_OEM_5 as u32),
        _ => None,
    };
    if named.is_some() {
        return named;
    }

    // Function keys F1..F24
    if let Some(num_str) = lower.strip_prefix('f') {
        if let Ok(n) = num_str.parse::<u32>() {
            if (1..=24).contains(&n) {
                return Some(0x70 + (n - 1));
            }
        }
    }

    // Numpad Num0..Num9
    if let Some(num_str) = lower.strip_prefix("num") {
        if num_str.len() == 1 {
            let b = num_str.as_bytes()[0];
            if b.is_ascii_digit() {
                return Some(VK_NUMPAD0 as u32 + (b - b'0') as u32);
            }
        }
    }

    // Single ASCII letter or digit
    if token.len() == 1 {
        let b = token.as_bytes()[0].to_ascii_uppercase();
        if b.is_ascii_uppercase() || b.is_ascii_digit() {
            return Some(b as u32);
        }
    }

    None
}

fn format_vk(vk: u32) -> String {
    match vk as u16 {
        VK_SCROLL => "ScrollLock".to_string(),
        VK_PAUSE => "Pause".to_string(),
        VK_SNAPSHOT => "PrintScreen".to_string(),
        VK_LEFT => "Left".to_string(),
        VK_RIGHT => "Right".to_string(),
        VK_UP => "Up".to_string(),
        VK_DOWN => "Down".to_string(),
        VK_PRIOR => "PageUp".to_string(),
        VK_NEXT => "PageDown".to_string(),
        VK_HOME => "Home".to_string(),
        VK_END => "End".to_string(),
        VK_INSERT => "Insert".to_string(),
        VK_DELETE => "Delete".to_string(),
        VK_SPACE => "Space".to_string(),
        VK_TAB => "Tab".to_string(),
        VK_RETURN => "Enter".to_string(),
        VK_BACK => "Backspace".to_string(),
        VK_ESCAPE => "Esc".to_string(),
        VK_MEDIA_NEXT_TRACK => "MediaNext".to_string(),
        VK_MEDIA_PREV_TRACK => "MediaPrev".to_string(),
        VK_MEDIA_PLAY_PAUSE => "MediaPlayPause".to_string(),
        VK_VOLUME_UP => "VolumeUp".to_string(),
        VK_VOLUME_DOWN => "VolumeDown".to_string(),
        VK_VOLUME_MUTE => "VolumeMute".to_string(),
        VK_ADD => "Num+".to_string(),
        VK_SUBTRACT => "Num-".to_string(),
        VK_MULTIPLY => "Num*".to_string(),
        VK_DIVIDE => "Num/".to_string(),
        VK_OEM_4 => "[".to_string(),
        VK_OEM_6 => "]".to_string(),
        VK_OEM_1 => ";".to_string(),
        VK_OEM_7 => "'".to_string(),
        VK_OEM_COMMA => ",".to_string(),
        VK_OEM_PERIOD => ".".to_string(),
        VK_OEM_2 => "/".to_string(),
        VK_OEM_MINUS => "-".to_string(),
        VK_OEM_PLUS => "=".to_string(),
        VK_OEM_3 => "`".to_string(),
        VK_OEM_5 => "\\".to_string(),
        0x70..=0x87 => format!("F{}", vk - 0x70 + 1),
        0x60..=0x69 => format!("Num{}", vk - 0x60),
        0x30..=0x39 | 0x41..=0x5A => (vk as u8 as char).to_string(),
        _ => format!("VK_0x{vk:02X}"),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn defaults_are_page_up_and_page_down() {
        assert_eq!(HotkeySpec::default_prev().format(), "PageUp");
        assert_eq!(HotkeySpec::default_next().format(), "PageDown");
    }

    #[test]
    fn round_trip_common_keys() {
        let cases = [
            "PageUp",
            "PageDown",
            "ScrollLock",
            "Pause",
            "Ctrl+Alt+Right",
            "Alt+]",
            "F9",
            "Shift+Win+Num5",
            "VK_0xD8",
            "MediaNext",
        ];
        for s in cases {
            let parsed = HotkeySpec::parse(s).unwrap_or_else(|| panic!("failed to parse {s}"));
            assert_eq!(parsed.format(), s);
        }
        assert_eq!(
            HotkeySpec::parse("VK_0xB0").map(|h| h.format()),
            Some("MediaNext".to_string())
        );
    }

    #[test]
    fn parses_aliases_and_case_insensitive() {
        assert_eq!(
            HotkeySpec::parse("pgup"),
            Some(HotkeySpec::default_prev())
        );
        assert_eq!(
            HotkeySpec::parse("PgDn"),
            Some(HotkeySpec::default_next())
        );
        assert_eq!(
            HotkeySpec::parse("scrlk"),
            HotkeySpec::parse("ScrollLock")
        );
        assert_eq!(
            HotkeySpec::parse("ctrl + alt + right"),
            HotkeySpec::parse("Ctrl+Alt+Right")
        );
    }

    #[test]
    fn rejects_invalid_specs() {
        assert_eq!(HotkeySpec::parse(""), None);
        assert_eq!(HotkeySpec::parse("Ctrl+Alt"), None);
        assert_eq!(HotkeySpec::parse("A+B"), None);
        assert_eq!(HotkeySpec::parse("VK_0x00"), None);
        assert_eq!(HotkeySpec::parse("NotAKey"), None);
    }
}
