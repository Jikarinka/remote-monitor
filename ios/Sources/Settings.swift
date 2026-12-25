// SPDX-License-Identifier: MIT
import Foundation

/// Alamat server (HP Android) dan kredensial (username/password), disimpan di UserDefaults.
/// host bisa berupa IP Tailscale (100.x.x.x) atau IP LAN biasa.
final class ServerSettings: ObservableObject {
    @Published var host: String {
        didSet { UserDefaults.standard.set(host, forKey: "host") }
    }
    @Published var port: String {
        didSet { UserDefaults.standard.set(port, forKey: "port") }
    }
    @Published var username: String {
        didSet { UserDefaults.standard.set(username, forKey: "username") }
    }
    @Published var password: String {
        didSet { UserDefaults.standard.set(password, forKey: "password") }
    }

    init() {
        host = UserDefaults.standard.string(forKey: "host") ?? ""
        port = UserDefaults.standard.string(forKey: "port") ?? "8765"
        username = UserDefaults.standard.string(forKey: "username") ?? ""
        password = UserDefaults.standard.string(forKey: "password") ?? ""
    }

    var isConfigured: Bool { !host.isEmpty && !username.isEmpty && !password.isEmpty }
    func baseURL(scheme: String) -> URL? { URL(string: "\(scheme)://\(host):\(port)") }

    /// Item query standar untuk login (?user=...&pass=...), dipakai di semua endpoint.
    var authQueryItems: [URLQueryItem] {
        [URLQueryItem(name: "user", value: username), URLQueryItem(name: "pass", value: password)]
    }
}
