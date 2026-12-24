// SPDX-License-Identifier: MIT
import Foundation

struct NotifEvent: Identifiable {
    let id = UUID()
    let pkg: String
    let title: String
    let text: String
    let time: Date
}

struct LocationEvent {
    let lat: Double
    let lon: Double
    let accuracy: Double
    let time: Date
}

/// Terhubung ke /events (WebSocket) di server Android dan menyebarkan notifikasi + lokasi
/// yang masuk sebagai state yang bisa dipakai langsung oleh SwiftUI.
final class EventStream: NSObject, ObservableObject, URLSessionWebSocketDelegate {
    @Published var connected = false
    @Published var notifications: [NotifEvent] = []
    @Published var lastLocation: LocationEvent?
    @Published var lastError: String?

    private var task: URLSessionWebSocketTask?
    private var session: URLSession?
    private var reconnectWorkItem: DispatchWorkItem?

    func connect(settings: ServerSettings) {
        disconnect()
        guard let base = settings.baseURL(scheme: "ws") else { return }
        var comps = URLComponents(url: base.appendingPathComponent("events"), resolvingAgainstBaseURL: false)
        comps?.queryItems = [URLQueryItem(name: "token", value: settings.token)]
        guard let url = comps?.url else { return }

        let config = URLSessionConfiguration.default
        config.waitsForConnectivity = true
        let session = URLSession(configuration: config, delegate: self, delegateQueue: nil)
        self.session = session
        let task = session.webSocketTask(with: url)
        self.task = task
        task.resume()
        listen(settings: settings)
    }

    /// Ambil riwayat notifikasi dari file di HP Android (/notifications/history). Dipanggil
    /// setiap kali tab Notifikasi dibuka, supaya notifikasi yang terlewat saat WebSocket putus
    /// tetap terlihat — bukan hanya yang kebetulan datang live lewat koneksi yang sedang aktif.
    func fetchHistory(settings: ServerSettings) async {
        guard let base = settings.baseURL(scheme: "http") else { return }
        var comps = URLComponents(url: base.appendingPathComponent("notifications/history"), resolvingAgainstBaseURL: false)
        comps?.queryItems = [URLQueryItem(name: "token", value: settings.token)]
        guard let url = comps?.url else { return }
        do {
            let config = URLSessionConfiguration.ephemeral
            config.requestCachePolicy = .reloadIgnoringLocalCacheData
            let (data, _) = try await URLSession(configuration: config).data(from: url)
            guard let arr = try JSONSerialization.jsonObject(with: data) as? [[String: Any]] else { return }
            let items: [NotifEvent] = arr.compactMap { obj in
                guard let pkg = obj["package"] as? String else { return nil }
                return NotifEvent(
                    pkg: pkg,
                    title: obj["title"] as? String ?? "",
                    text: obj["text"] as? String ?? "",
                    time: Date(timeIntervalSince1970: (obj["time"] as? Double ?? 0) / 1000)
                )
            }
            self.notifications = items.reversed() // server simpan lama->baru, UI tampilkan baru->lama
        } catch {
            // Gagal ambil riwayat (mis. belum terhubung) — biarkan daftar yang ada saat ini,
            // live push lewat WebSocket tetap jalan seperti biasa.
        }
    }

    func disconnect() {
        reconnectWorkItem?.cancel()
        task?.cancel(with: .goingAway, reason: nil)
        task = nil
        session = nil
        connected = false
    }

    private func listen(settings: ServerSettings) {
        task?.receive { [weak self] result in
            guard let self else { return }
            switch result {
            case .failure:
                DispatchQueue.main.async {
                    self.connected = false
                    // Pesan ramah, bukan teks error teknis ("socket not connected" dsb) —
                    // putus sebentar lalu tersambung lagi itu wajar untuk koneksi lewat
                    // Tailscale/WiFi, dan reconnect di bawah ini otomatis menanganinya.
                    self.lastError = "Menyambung ulang…"
                }
                self.scheduleReconnect(settings: settings)
            case .success(let message):
                if case .string(let text) = message { self.handle(text) }
                self.listen(settings: settings)
            }
        }
    }

    private func scheduleReconnect(settings: ServerSettings) {
        let item = DispatchWorkItem { [weak self] in self?.connect(settings: settings) }
        reconnectWorkItem = item
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.5, execute: item)
    }

    private func handle(_ text: String) {
        guard let data = text.data(using: .utf8),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let type = obj["type"] as? String else { return }

        switch type {
        case "notification":
            let ev = NotifEvent(
                pkg: obj["package"] as? String ?? "",
                title: obj["title"] as? String ?? "",
                text: obj["text"] as? String ?? "",
                time: Date(timeIntervalSince1970: (obj["time"] as? Double ?? 0) / 1000)
            )
            DispatchQueue.main.async {
                self.notifications.insert(ev, at: 0)
                if self.notifications.count > 200 { self.notifications.removeLast() }
            }
        case "location":
            let ev = LocationEvent(
                lat: obj["lat"] as? Double ?? 0,
                lon: obj["lon"] as? Double ?? 0,
                accuracy: obj["accuracy"] as? Double ?? 0,
                time: Date(timeIntervalSince1970: (obj["time"] as? Double ?? 0) / 1000)
            )
            DispatchQueue.main.async { self.lastLocation = ev }
        default: break
        }
    }

    func urlSession(_ session: URLSession, webSocketTask: URLSessionWebSocketTask, didOpenWithProtocol proto: String?) {
        DispatchQueue.main.async { self.connected = true; self.lastError = nil }
    }

    func urlSession(_ session: URLSession, webSocketTask: URLSessionWebSocketTask, didCloseWith closeCode: URLSessionWebSocketTask.CloseCode, reason: Data?) {
        DispatchQueue.main.async {
            self.connected = false
            self.lastError = "Menyambung ulang…"
        }
    }
}
