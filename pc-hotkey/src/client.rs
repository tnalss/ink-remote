use std::io::{Read, Write};
use std::net::{TcpStream, ToSocketAddrs};
use std::time::Duration;

const IO_TIMEOUT: Duration = Duration::from_millis(1500);

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum RemoteAction {
    Prev,
    Next,
    CheckState,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct RemoteResult {
    pub action: RemoteAction,
    pub ok: bool,
    pub message: String,
}

pub fn send_request(host: &str, pin: &str, action: RemoteAction) -> RemoteResult {
    let addr = match host.to_socket_addrs().ok().and_then(|mut it| it.next()) {
        Some(a) => a,
        None => {
            return RemoteResult {
                action,
                ok: false,
                message: "잘못된 서버 주소입니다 (예: 192.168.0.147:8765)".to_string(),
            };
        }
    };

    let mut stream = match TcpStream::connect_timeout(&addr, IO_TIMEOUT) {
        Ok(s) => s,
        Err(_) => {
            return RemoteResult {
                action,
                ok: false,
                message: "연결 실패 (IP/PIN 및 리더기 실행 확인)".to_string(),
            };
        }
    };

    let _ = stream.set_read_timeout(Some(IO_TIMEOUT));
    let _ = stream.set_write_timeout(Some(IO_TIMEOUT));

    let (method, path) = match action {
        RemoteAction::Prev => ("POST", format!("/api/{pin}/prev")),
        RemoteAction::Next => ("POST", format!("/api/{pin}/next")),
        RemoteAction::CheckState => ("GET", format!("/api/{pin}/state")),
    };

    let req = if method == "POST" {
        format!(
            "{method} {path} HTTP/1.1\r\nHost: {host}\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        )
    } else {
        format!("{method} {path} HTTP/1.1\r\nHost: {host}\r\nConnection: close\r\n\r\n")
    };

    if stream.write_all(req.as_bytes()).is_err() {
        return RemoteResult {
            action,
            ok: false,
            message: "요청 전송 실패".to_string(),
        };
    }

    let mut buf = Vec::with_capacity(512);
    if stream.read_to_end(&mut buf).is_err() && buf.is_empty() {
        return RemoteResult {
            action,
            ok: false,
            message: "응답 수신 시간 초과".to_string(),
        };
    }

    let raw = String::from_utf8_lossy(&buf);
    parse_response(action, &raw)
}

pub fn parse_response(action: RemoteAction, raw: &str) -> RemoteResult {
    let (header, body) = match raw.split_once("\r\n\r\n") {
        Some((h, b)) => (h, b.trim()),
        None => match raw.split_once("\n\n") {
            Some((h, b)) => (h, b.trim()),
            None => (raw, ""),
        },
    };

    let status_line = header.lines().next().unwrap_or("");
    let status_code = status_line
        .split_whitespace()
        .nth(1)
        .and_then(|s| s.parse::<u16>().ok())
        .unwrap_or(0);

    if status_code != 200 {
        let msg = if status_code == 403 || status_code == 404 {
            format!("응답 오류 (HTTP {status_code} · PIN 확인)")
        } else if status_code == 0 {
            "응답 형식 오류".to_string()
        } else {
            format!("응답 오류 (HTTP {status_code})")
        };
        return RemoteResult {
            action,
            ok: false,
            message: msg,
        };
    }

    if extract_json_bool(body, "needAccessibility") == Some(true) {
        return RemoteResult {
            action,
            ok: false,
            message: "리더기에서 InkRemote 접근성 권한을 켜주세요".to_string(),
        };
    }

    let ok = extract_json_bool(body, "ok").unwrap_or(false);
    if !ok {
        return RemoteResult {
            action,
            ok: false,
            message: "리더기에서 요청을 거부했습니다 (PIN 확인)".to_string(),
        };
    }

    let message = match action {
        RemoteAction::Prev => "< 이전 전송 완료".to_string(),
        RemoteAction::Next => "다음 > 전송 완료".to_string(),
        RemoteAction::CheckState => {
            let model = extract_json_str(body, "model").unwrap_or_else(|| "리더기".to_string());
            let light_on = extract_json_bool(body, "lightOn");
            let brightness = extract_json_i64(body, "brightness");
            match (light_on, brightness) {
                (Some(true), Some(b)) => format!("연결 성공 · {model} (밝기 {b}%)"),
                (Some(false), _) => format!("연결 성공 · {model} (조명 꺼짐)"),
                _ => format!("연결 성공 · {model}"),
            }
        }
    };

    RemoteResult {
        action,
        ok: true,
        message,
    }
}

fn find_json_value<'a>(json: &'a str, key: &str) -> Option<&'a str> {
    let needle = format!("\"{key}\"");
    let pos = json.find(&needle)?;
    let rest = &json[pos + needle.len()..];
    let rest = rest.trim_start().strip_prefix(':')?;
    Some(rest.trim_start())
}

fn extract_json_bool(json: &str, key: &str) -> Option<bool> {
    let val = find_json_value(json, key)?;
    if val.starts_with("true") {
        Some(true)
    } else if val.starts_with("false") {
        Some(false)
    } else {
        None
    }
}

fn extract_json_str(json: &str, key: &str) -> Option<String> {
    let val = find_json_value(json, key)?.strip_prefix('"')?;
    let mut out = String::new();
    let mut escaped = false;
    for ch in val.chars() {
        if escaped {
            out.push(ch);
            escaped = false;
        } else if ch == '\\' {
            escaped = true;
        } else if ch == '"' {
            return Some(out);
        } else {
            out.push(ch);
        }
    }
    None
}

fn extract_json_i64(json: &str, key: &str) -> Option<i64> {
    let val = find_json_value(json, key)?;
    let end = val
        .find(|c: char| !c.is_ascii_digit() && c != '-')
        .unwrap_or(val.len());
    val[..end].parse::<i64>().ok()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_state_light_on() {
        let raw = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n\r\n\
                   {\"ok\":true,\"model\":\"RIDIPAPER\",\"showLight\":true,\"lightOn\":true,\"brightness\":13,\"color\":8,\"swapKeys\":false}";
        let res = parse_response(RemoteAction::CheckState, raw);
        assert!(res.ok);
        assert_eq!(res.message, "연결 성공 · RIDIPAPER (밝기 13%)");
    }

    #[test]
    fn parses_state_light_off() {
        let raw = "HTTP/1.1 200 OK\r\n\r\n{\"ok\":true,\"model\":\"RIDIPAPER\",\"lightOn\":false,\"brightness\":13}";
        let res = parse_response(RemoteAction::CheckState, raw);
        assert!(res.ok);
        assert_eq!(res.message, "연결 성공 · RIDIPAPER (조명 꺼짐)");
    }

    #[test]
    fn parses_need_accessibility() {
        let raw = "HTTP/1.1 200 OK\r\n\r\n{\"ok\":false,\"needAccessibility\":true}";
        let res = parse_response(RemoteAction::Next, raw);
        assert!(!res.ok);
        assert_eq!(res.message, "리더기에서 InkRemote 접근성 권한을 켜주세요");
    }

    #[test]
    fn parses_http_404() {
        let raw = "HTTP/1.1 404 Not Found\r\n\r\nnot found";
        let res = parse_response(RemoteAction::Prev, raw);
        assert!(!res.ok);
        assert!(res.message.contains("404"));
    }

    #[test]
    fn parses_page_turn_ok() {
        let raw = "HTTP/1.1 200 OK\r\n\r\n{\"ok\":true}";
        assert_eq!(parse_response(RemoteAction::Prev, raw).message, "< 이전 전송 완료");
        assert_eq!(parse_response(RemoteAction::Next, raw).message, "다음 > 전송 완료");
    }
}
