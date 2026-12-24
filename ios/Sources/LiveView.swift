// SPDX-License-Identifier: MIT
import SwiftUI

/// Mode "Nonton Live": polling berulang ke /camera/live/frame selama tab ini AKTIF dilihat.
/// Kamera di Android baru menyala saat tab ini dibuka, dan mati sendiri (otomatis di sisi
/// server, plus eksplisit lewat /camera/live/stop di sini) begitu ditutup — supaya baterai
/// tidak terkuras kalau lupa ditutup atau app masuk ke latar belakang.
final class LiveFeed: ObservableObject {
    @Published var image: UIImage?
    @Published var connected = false
    @Published var lastError: String?
    @Published var useFrontCamera = false

    private var pollTask: Task<Void, Never>?
    private let interval: TimeInterval = 0.2 // ~5 fps, cukup untuk pemantauan live

    func start(settings: ServerSettings) {
        stop(settings: nil)
        guard let base = settings.baseURL(scheme: "http") else { return }
        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 5
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        let session = URLSession(configuration: config)

        pollTask = Task { [weak self] in
            guard let self else { return }
            while !Task.isCancelled {
                var comps = URLComponents(url: base.appendingPathComponent("camera/live/frame"), resolvingAgainstBaseURL: false)
                comps?.queryItems = [
                    URLQueryItem(name: "token", value: settings.token),
                    URLQueryItem(name: "camera", value: self.useFrontCamera ? "front" : "back"),
                ]
                if let url = comps?.url {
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
                }
                try? await Task.sleep(nanoseconds: UInt64(self.interval * 1_000_000_000))
            }
        }
    }

    func stop(settings: ServerSettings?) {
        pollTask?.cancel()
        pollTask = nil
        connected = false
        image = nil
        if let settings, let base = settings.baseURL(scheme: "http") {
            var comps = URLComponents(url: base.appendingPathComponent("camera/live/stop"), resolvingAgainstBaseURL: false)
            comps?.queryItems = [URLQueryItem(name: "token", value: settings.token)]
            if let url = comps?.url {
                Task { _ = try? await URLSession.shared.data(from: url) }
            }
        }
    }
}

struct LiveView: View {
    @EnvironmentObject var settings: ServerSettings
    @StateObject private var feed = LiveFeed()

    var body: some View {
        VStack(spacing: 12) {
            Picker("Kamera", selection: $feed.useFrontCamera) {
                Text("Belakang").tag(false)
                Text("Depan").tag(true)
            }
            .pickerStyle(.segmented)
            .padding(.horizontal)
            .onChange(of: feed.useFrontCamera) { _ in feed.start(settings: settings) }

            ZStack {
                Color.black
                if let img = feed.image {
                    Image(uiImage: img).resizable().scaledToFit()
                } else {
                    VStack(spacing: 8) {
                        ProgressView()
                        Text(feed.lastError ?? "Menyambungkan live…")
                            .foregroundColor(.white).font(.footnote)
                    }
                }
            }
            .cornerRadius(12)
            .padding(.horizontal)

            HStack {
                Circle().fill(feed.connected ? Color.green : Color.red).frame(width: 10, height: 10)
                Text(feed.connected ? "Live" : "Terputus").font(.caption)
                Spacer()
                Text("Kamera menyala hanya selama tab ini dibuka").font(.caption2).foregroundColor(.secondary)
            }
            .padding(.horizontal)

            Spacer()
        }
        .padding(.top)
        .onAppear { feed.start(settings: settings) }
        .onDisappear { feed.stop(settings: settings) }
    }
}
