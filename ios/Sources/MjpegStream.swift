// SPDX-License-Identifier: MIT
import UIKit

/// Live view kamera lewat polling berulang ke /camera/snapshot.jpg (bukan streaming
/// multipart/MJPEG satu koneksi panjang). Sengaja dipilih begini: URLSession/CFNetwork di iOS
/// punya penanganan khusus untuk content-type "multipart/x-mixed-replace" yang tidak konsisten
/// — koneksi sering tiba-tiba dilaporkan "cancelled" tanpa alasan jelas, terlepas dari ATS atau
/// servernya. Polling snapshot biasa (JPEG normal, tanpa chunking/multipart) sepenuhnya
/// menghindari masalah itu dan terbukti jauh lebih stabil untuk kebutuhan pemantauan ~beberapa
/// frame per detik.
final class MjpegStream: ObservableObject {
    @Published var image: UIImage?
    @Published var connected = false
    @Published var lastError: String?

    private var pollTask: Task<Void, Never>?
    private let interval: TimeInterval = 0.3

    func start(settings: ServerSettings) {
        stop()
        guard let base = settings.baseURL(scheme: "http") else { return }
        var comps = URLComponents(url: base.appendingPathComponent("camera/snapshot.jpg"), resolvingAgainstBaseURL: false)
        comps?.queryItems = [URLQueryItem(name: "token", value: settings.token)]
        guard let url = comps?.url else { return }

        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 5
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        let session = URLSession(configuration: config)

        pollTask = Task { [weak self] in
            guard let self else { return }
            while !Task.isCancelled {
                do {
                    let (data, response) = try await session.data(from: url)
                    let status = (response as? HTTPURLResponse)?.statusCode ?? -1
                    if status == 200, let img = UIImage(data: data) {
                        await MainActor.run {
                            self.image = img
                            self.connected = true
                            self.lastError = nil
                        }
                    } else {
                        await MainActor.run {
                            self.connected = false
                            self.lastError = "HTTP \(status)"
                        }
                    }
                } catch {
                    if Task.isCancelled { break }
                    await MainActor.run {
                        self.connected = false
                        self.lastError = error.localizedDescription
                    }
                }
                try? await Task.sleep(nanoseconds: UInt64(self.interval * 1_000_000_000))
            }
        }
    }

    func stop() {
        pollTask?.cancel()
        pollTask = nil
        connected = false
    }
}
