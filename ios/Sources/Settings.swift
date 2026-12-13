// SPDX-License-Identifier: MIT
import Foundation

/// Alamat server (HP Android) dan token, disimpan di UserDefaults.
/// host bisa berupa IP Tailscale (100.x.x.x) atau IP LAN biasa.
final class ServerSettings: ObservableObject {
    @Published var host: String {
        didSet { UserDefaults.standard.set(host, forKey: "host") }
    }
    @Published var port: String {
        didSet { UserDefaults.standard.set(port, forKey: "port") }
    }
    @Published var token: String {
        didSet { UserDefaults.standard.set(token, forKey: "token") }
    }

    init() {
        host = UserDefaults.standard.string(forKey: "host") ?? ""
        port = UserDefaults.standard.string(forKey: "port") ?? "8765"
        token = UserDefaults.standard.string(forKey: "token") ?? ""
    }

    var isConfigured: Bool { !host.isEmpty && !token.isEmpty }
    func baseURL(scheme: String) -> URL? { URL(string: "\(scheme)://\(host):\(port)") }
}
