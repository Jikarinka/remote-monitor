// SPDX-License-Identifier: MIT
import SwiftUI

struct SettingsView: View {
    @EnvironmentObject var settings: ServerSettings
    @EnvironmentObject var events: EventStream
    var initialSetup: Bool = false

    var body: some View {
        NavigationView {
            Form {
                Section("Alamat server (HP Android)") {
                    TextField("Host / IP (mis. 100.x.x.x)", text: $settings.host)
                        .autocapitalization(.none)
                        .keyboardType(.asciiCapable)
                    TextField("Port", text: $settings.port)
                        .keyboardType(.numberPad)
                    TextField("Token", text: $settings.token)
                        .autocapitalization(.none)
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
}
