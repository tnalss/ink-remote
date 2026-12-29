#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod client;
mod config;
mod hotkey;
mod icon;
mod ui;

fn main() {
    ui::run();
}
