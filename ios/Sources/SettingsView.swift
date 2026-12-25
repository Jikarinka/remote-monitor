// SPDX-License-Identifier: MIT
import SwiftUI

/// URL APK terbaru: selalu sama (tag rilis "android-latest" di-overwrite tiap kali repo
/// di-build ulang), jadi tombol "Perbarui" ini otomatis mengambil kode Android paling baru
/// yang ada, tanpa perlu diganti manual tiap kali ada perubahan.
private let latestAndroidApkURL = "https://github.com/Jikarinka/remote-monitor/releases/download/android-latest/RemoteMonitor.apk"

struct SettingsView: View {
    @EnvironmentObject var settings: ServerSettings
    @EnvironmentObject var events: EventStream
    var initialSetup: Bool = false
    @State private var updateStatus: String?
    @State private var updating = false

    var body: some View {
        NavigationView {
            Form {
                Section("Alamat server (HP Android)") {
                    TextField("Host / IP (mis. 100.x.x.x)", text: $settings.host)
                        .autocapitalization(.none)
                        .keyboardType(.asciiCapable)
                    TextField("Port", text: $settings.port)
                        .keyboardType(.numberPad)
                    TextField("Username", text: $settings.username)
                        .autocapitalization(.none)
                    SecureField("Password", text: $settings.password)
                }
                Section {
                    HStack {
                        Circle()
                            .fill(events.connected ? Color.green : Color.red)
                            .frame(width: 10, height: 10)
                        Text(events.connected ? "Terhubung" : (events.lastError ?? "Belum terhubung"))
                            .font(.footnote).foregroundColor(.secondary)
                    }
                    Button("Hubungkan sekarang") { events.connect(settings: settings) }
                        .disabled(!settings.isConfigured)
                }

                Section("Update HP Android dari jarak jauh") {
                    Button {
                        triggerAndroidUpdate()
                    } label: {
                        if updating {
                            HStack { ProgressView(); Text("Mengirim perintah update…") }
                        } else {
                            Text("Perbarui Aplikasi Android")
                        }
                    }
                    .disabled(!settings.isConfigured || updating)
                    if let updateStatus {
                        Text(updateStatus).font(.footnote).foregroundColor(.secondary)
                    }
                    Text("Butuh persiapan sekali di HP Android sebelum dipakai jarak jauh: izin pasang app, Accessibility Service aktif, dan layar tidak terkunci PIN. Lihat tombol 4 & 5 di app Android.")
                        .font(.caption2).foregroundColor(.secondary)
                }

                Section("Info build") {
                    // Dicek saat melaporkan bug: kalau angka ini beda dari yang disebutkan,
                    // berarti app belum ter-update ke build terbaru (biasanya karena cache
                    // unduhan lama), bukan bug baru.
                    Text("Build \(AppBuildInfo.marker)")
                        .font(.footnote).foregroundColor(.secondary)
                }
            }
            .navigationTitle(initialSetup ? "Pengaturan awal" : "Setting")
        }
    }

    private func triggerAndroidUpdate() {
        guard let base = settings.baseURL(scheme: "http") else { return }
        var comps = URLComponents(url: base.appendingPathComponent("system/update"), resolvingAgainstBaseURL: false)
        comps?.queryItems = settings.authQueryItems + [
            URLQueryItem(name: "url", value: latestAndroidApkURL),
        ]
        guard let url = comps?.url else { return }

        updating = true
        updateStatus = "Mengirim perintah…"
        Task {
            defer { updating = false }
            do {
                let config = URLSessionConfiguration.ephemeral
                config.timeoutIntervalForRequest = 15
                let (_, response) = try await URLSession(configuration: config).data(from: url)
                let status = (response as? HTTPURLResponse)?.statusCode ?? -1
                updateStatus = status == 200
                    ? "Perintah terkirim. HP Android akan unduh & pasang sendiri dalam 1-2 menit."
                    : "Gagal mengirim perintah (HTTP \(status))"
            } catch {
                updateStatus = "Gagal: \(error.localizedDescription)"
            }
        }
    }
}
