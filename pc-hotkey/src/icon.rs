use std::ptr;

use windows_sys::Win32::Graphics::Gdi::{
    CreateBitmap, CreateDIBSection, DeleteObject, BITMAPINFO, BITMAPINFOHEADER, BI_RGB,
    DIB_RGB_COLORS, HBITMAP,
};
use windows_sys::Win32::UI::WindowsAndMessaging::{CreateIconIndirect, HICON, ICONINFO};

const SIZE: i32 = 32;

/// Creates a 32x32 RGBA tray/window icon in memory (no external .ico file required).
/// Visual: dark slate rounded square with a bright cyan border and crisp white chevron (`>`).
pub unsafe fn create_app_icon() -> HICON {
    let bmi = BITMAPINFO {
        bmiHeader: BITMAPINFOHEADER {
            biSize: std::mem::size_of::<BITMAPINFOHEADER>() as u32,
            biWidth: SIZE,
            biHeight: -SIZE, // top-down
            biPlanes: 1,
            biBitCount: 32,
            biCompression: BI_RGB,
            biSizeImage: 0,
            biXPelsPerMeter: 0,
            biYPelsPerMeter: 0,
            biClrUsed: 0,
            biClrImportant: 0,
        },
        bmiColors: [std::mem::zeroed(); 1],
    };

    let mut bits_ptr: *mut std::ffi::c_void = ptr::null_mut();
    let color_bmp: HBITMAP = CreateDIBSection(
        ptr::null_mut(),
        &bmi,
        DIB_RGB_COLORS,
        &mut bits_ptr,
        ptr::null_mut(),
        0,
    );
    if color_bmp.is_null() || bits_ptr.is_null() {
        return ptr::null_mut();
    }

    let pixels = std::slice::from_raw_parts_mut(bits_ptr as *mut u32, (SIZE * SIZE) as usize);
    let mut mask = [0u8; (SIZE * SIZE / 8) as usize];

    for y in 0..SIZE {
        for x in 0..SIZE {
            let fx = x as f32 + 0.5;
            let fy = y as f32 + 0.5;
            let sdf = rounded_rect_sdf(fx, fy, 16.0, 16.0, 14.0, 14.0, 6.0);
            let idx = (y * SIZE + x) as usize;

            if sdf > 0.75 {
                pixels[idx] = 0x0000_0000;
                mask[idx / 8] |= 1 << (7 - (idx % 8));
                continue;
            }

            // Base fill (#1E293B) with subtle vertical gradient
            let t = fy / SIZE as f32;
            let bg_r = (30.0 - 8.0 * t) as f32;
            let bg_g = (41.0 - 10.0 * t) as f32;
            let bg_b = (59.0 - 12.0 * t) as f32;

            // Crisp sky-blue border (#38BDF8) along outer ring
            let border_alpha = if sdf > -2.1 {
                ((sdf + 2.1) / 0.8).clamp(0.0, 1.0)
            } else {
                0.0
            };

            let mut r = bg_r * (1.0 - border_alpha) + 56.0 * border_alpha;
            let mut g = bg_g * (1.0 - border_alpha) + 189.0 * border_alpha;
            let mut b = bg_b * (1.0 - border_alpha) + 248.0 * border_alpha;

            // White right-pointing chevron (`>`) centered at (16.5, 16.0)
            let d1 = dist_to_segment(fx, fy, 12.5, 9.5, 20.5, 16.0);
            let d2 = dist_to_segment(fx, fy, 20.5, 16.0, 12.5, 22.5);
            let chevron_d = d1.min(d2);
            let chevron_a = (2.15 - chevron_d).clamp(0.0, 1.0);
            if chevron_a > 0.0 {
                r = r * (1.0 - chevron_a) + 248.0 * chevron_a;
                g = g * (1.0 - chevron_a) + 250.0 * chevron_a;
                b = b * (1.0 - chevron_a) + 252.0 * chevron_a;
            }

            let outer_a = (0.75 - sdf).clamp(0.0, 1.0);
            let a = (outer_a * 255.0).round().clamp(0.0, 255.0) as u32;
            // Premultiplied BGRA
            let pr = ((r * outer_a).round().clamp(0.0, 255.0)) as u32;
            let pg = ((g * outer_a).round().clamp(0.0, 255.0)) as u32;
            let pb = ((b * outer_a).round().clamp(0.0, 255.0)) as u32;
            pixels[idx] = (a << 24) | (pr << 16) | (pg << 8) | pb;
        }
    }

    let mask_bmp: HBITMAP = CreateBitmap(SIZE, SIZE, 1, 1, mask.as_ptr() as *const _);
    let icon_info = ICONINFO {
        fIcon: 1,
        xHotspot: 0,
        yHotspot: 0,
        hbmMask: mask_bmp,
        hbmColor: color_bmp,
    };

    let hicon = CreateIconIndirect(&icon_info);
    if !color_bmp.is_null() {
        DeleteObject(color_bmp as _);
    }
    if !mask_bmp.is_null() {
        DeleteObject(mask_bmp as _);
    }
    hicon
}

fn rounded_rect_sdf(px: f32, py: f32, cx: f32, cy: f32, hx: f32, hy: f32, r: f32) -> f32 {
    let dx = (px - cx).abs() - (hx - r);
    let dy = (py - cy).abs() - (hy - r);
    let outside = (dx.max(0.0) * dx.max(0.0) + dy.max(0.0) * dy.max(0.0)).sqrt();
    let inside = dx.max(dy).min(0.0);
    outside + inside - r
}

fn dist_to_segment(px: f32, py: f32, x1: f32, y1: f32, x2: f32, y2: f32) -> f32 {
    let vx = x2 - x1;
    let vy = y2 - y1;
    let len_sq = vx * vx + vy * vy;
    if len_sq == 0.0 {
        return ((px - x1).powi(2) + (py - y1).powi(2)).sqrt();
    }
    let t = (((px - x1) * vx + (py - y1) * vy) / len_sq).clamp(0.0, 1.0);
    let proj_x = x1 + t * vx;
    let proj_y = y1 + t * vy;
    ((px - proj_x).powi(2) + (py - proj_y).powi(2)).sqrt()
}
