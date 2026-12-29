use std::fs;
use std::io;
use std::path::{Path, PathBuf};

use crate::hotkey::HotkeySpec;

pub const DEFAULT_HOST: &str = "192.168.0.147:8765";
pub const DEFAULT_PORT: &str = "8765";
pub const DEFAULT_PIN: &str = "5551";

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct AppConfig {
    pub host: String,
    pub pin: String,
    pub prev_hotkey: HotkeySpec,
    pub next_hotkey: HotkeySpec,
    pub enabled: bool,
}

impl Default for AppConfig {
    fn default() -> Self {
        Self {
            host: DEFAULT_HOST.to_string(),
            pin: DEFAULT_PIN.to_string(),
            prev_hotkey: HotkeySpec::default_prev(),
            next_hotkey: HotkeySpec::default_next(),
            enabled: true,
        }
    }
}

pub fn normalize_host_and_pin(raw_host: &str, raw_pin: &str) -> (String, String) {
    let mut host = raw_host.trim().to_string();
    let mut pin = raw_pin.trim().to_string();

    // Strip scheme if a full URL was pasted.
    for prefix in ["http://", "https://", "HTTP://", "HTTPS://"] {
        if let Some(rest) = host.strip_prefix(prefix) {
            host = rest.to_string();
            break;
        }
    }

    // Split authority and path.
    let (authority, path_opt) = match host.find('/') {
        Some(idx) => {
            let auth = host[..idx].trim().to_string();
            let path = host[idx..].to_string();
            (auth, Some(path))
        }
        None => (host.trim().to_string(), None),
    };

    // If URL path contains /r/<pin> or /api/<pin>, extract PIN.
    if let Some(path) = path_opt {
        let mut extracted_pin: Option<&str> = None;
        for marker in ["/r/", "/api/"] {
            if let Some(pos) = path.find(marker) {
                let after = &path[pos + marker.len()..];
                let end = after
                    .find(|c| c == '/' || c == '?' || c == '#')
                    .unwrap_or(after.len());
                let candidate = after[..end].trim();
                if !candidate.is_empty() {
                    extracted_pin = Some(candidate);
                    break;
                }
            }
        }
        if let Some(ep) = extracted_pin {
            pin = ep.to_string();
        }
    }

    let mut clean_host = authority.trim_end_matches('/').to_string();
    if !clean_host.is_empty() && !has_port(&clean_host) {
        clean_host.push(':');
        clean_host.push_str(DEFAULT_PORT);
    }

    (clean_host, pin)
}

fn has_port(host: &str) -> bool {
    if let Some(after_bracket) = host.strip_prefix('[') {
        after_bracket.contains("]:")
    } else {
        host.contains(':')
    }
}

pub fn config_path() -> PathBuf {
    let dir = std::env::current_exe()
        .ok()
        .and_then(|p| p.parent().map(|parent| parent.to_path_buf()))
        .or_else(|| std::env::current_dir().ok())
        .unwrap_or_else(|| PathBuf::from("."));
    dir.join("config.ini")
}

impl AppConfig {
    pub fn to_ini(&self) -> String {
        format!(
            "# InkRemote 단축키 설정 파일\r\n\
             host={}\r\n\
             pin={}\r\n\
             prev_hotkey={}\r\n\
             next_hotkey={}\r\n\
             enabled={}\r\n",
            self.host,
            self.pin,
            self.prev_hotkey.format(),
            self.next_hotkey.format(),
            self.enabled
        )
    }

    pub fn from_ini(content: &str) -> Self {
        let mut cfg = Self::default();
        for raw_line in content.lines() {
            let line = raw_line.trim().trim_start_matches('\u{feff}');
            if line.is_empty() || line.starts_with('#') || line.starts_with(';') {
                continue;
            }
            if let Some((k, v)) = line.split_once('=') {
                let key = k.trim().to_ascii_lowercase();
                let val = v.trim();
                match key.as_str() {
                    "host" if !val.is_empty() => cfg.host = val.to_string(),
                    "pin" if !val.is_empty() => cfg.pin = val.to_string(),
                    "prev_hotkey" => {
                        if let Some(spec) = HotkeySpec::parse(val) {
                            cfg.prev_hotkey = spec;
                        }
                    }
                    "next_hotkey" => {
                        if let Some(spec) = HotkeySpec::parse(val) {
                            cfg.next_hotkey = spec;
                        }
                    }
                    "enabled" => {
                        cfg.enabled = match val.to_ascii_lowercase().as_str() {
                            "false" | "0" | "no" | "off" => false,
                            _ => true,
                        };
                    }
                    _ => {}
                }
            }
        }
        let (host, pin) = normalize_host_and_pin(&cfg.host, &cfg.pin);
        if !host.is_empty() {
            cfg.host = host;
        }
        if !pin.is_empty() {
            cfg.pin = pin;
        }
        cfg
    }

    pub fn load_or_create() -> (Self, PathBuf) {
        let path = config_path();
        if let Ok(content) = fs::read_to_string(&path) {
            (Self::from_ini(&content), path)
        } else {
            let cfg = Self::default();
            let _ = cfg.save(&path);
            (cfg, path)
        }
    }

    pub fn save(&self, path: &Path) -> io::Result<()> {
        fs::write(path, self.to_ini())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn normalizes_full_r_url() {
        let (h, p) = normalize_host_and_pin("http://192.168.0.147:8765/r/5551", "9999");
        assert_eq!(h, "192.168.0.147:8765");
        assert_eq!(p, "5551");
    }

    #[test]
    fn normalizes_api_url() {
        let (h, p) = normalize_host_and_pin("http://10.0.0.5:9000/api/1234/next", "");
        assert_eq!(h, "10.0.0.5:9000");
        assert_eq!(p, "1234");
    }

    #[test]
    fn appends_default_port_for_bare_ip() {
        let (h, p) = normalize_host_and_pin("192.168.0.200", "4321");
        assert_eq!(h, "192.168.0.200:8765");
        assert_eq!(p, "4321");
    }

    #[test]
    fn keeps_normal_host_and_port() {
        let (h, p) = normalize_host_and_pin("192.168.0.147:8765", "5551");
        assert_eq!(h, "192.168.0.147:8765");
        assert_eq!(p, "5551");
    }

    #[test]
    fn ini_round_trip() {
        let cfg = AppConfig {
            host: "192.168.1.50:8888".to_string(),
            pin: "7777".to_string(),
            prev_hotkey: HotkeySpec::parse("Ctrl+Left").unwrap(),
            next_hotkey: HotkeySpec::parse("Ctrl+Right").unwrap(),
            enabled: false,
        };
        let ini = cfg.to_ini();
        let parsed = AppConfig::from_ini(&ini);
        assert_eq!(parsed, cfg);
    }

    #[test]
    fn default_config_uses_page_up_down() {
        let cfg = AppConfig::default();
        assert_eq!(cfg.prev_hotkey.format(), "PageUp");
        assert_eq!(cfg.next_hotkey.format(), "PageDown");
    }
}
