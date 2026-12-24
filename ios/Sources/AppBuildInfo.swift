// SPDX-License-Identifier: MIT
import Foundation

/// Penanda build yang terlihat jelas di tab Setting, supaya saat ada laporan bug bisa langsung
/// dipastikan apakah app yang dites memang build terbaru atau cache IPA lama (sumber masalah
/// berulang kali di proyek ini).
enum AppBuildInfo {
    static let marker = "CAMV7-LIVE-RECONNECT"
}
