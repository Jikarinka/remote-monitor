// SPDX-License-Identifier: MIT
import UIKit
import AVKit

enum CaptureState: Equatable {
    case idle
    case working(String)
    case error(String)
}

/// Kontrol kamera gaya "kamera pada umumnya": pilih depan/belakang, lalu ambil FOTO sekali
/// jepret atau REKAM VIDEO berdurasi pendek — bukan live streaming terus-menerus. Setiap
/// panggilan ke HP Android membuat kamera di sana menyala sebentar lalu mati lagi.
@MainActor
final class CameraCapture: ObservableObject {
    @Published var useFrontCamera = false
    @Published var state: CaptureState = .idle
    @Published var photo: UIImage?
    @Published var videoURL: URL?

    private var session: URLSession {
        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 45
        return URLSession(configuration: config)
    }

    func takePhoto(settings: ServerSettings) {
        guard let base = settings.baseURL(scheme: "http") else { return }
        var comps = URLComponents(url: base.appendingPathComponent("camera/photo"), resolvingAgainstBaseURL: false)
        comps?.queryItems = [
            URLQueryItem(name: "token", value: settings.token),
            URLQueryItem(name: "camera", value: useFrontCamera ? "front" : "back"),
        ]
        guard let url = comps?.url else { return }

        state = .working("Mengambil foto…")
        videoURL = nil
        Task {
            do {
                let (data, response) = try await session.data(from: url)
                let status = (response as? HTTPURLResponse)?.statusCode ?? -1
                if status == 200, let img = UIImage(data: data) {
                    photo = img
                    state = .idle
                } else {
                    state = .error("Gagal ambil foto (HTTP \(status))")
                }
            } catch {
                state = .error(error.localizedDescription)
            }
        }
    }

    func recordVideo(settings: ServerSettings, seconds: Int) {
        guard let base = settings.baseURL(scheme: "http") else { return }
        var comps = URLComponents(url: base.appendingPathComponent("camera/video"), resolvingAgainstBaseURL: false)
        comps?.queryItems = [
            URLQueryItem(name: "token", value: settings.token),
            URLQueryItem(name: "camera", value: useFrontCamera ? "front" : "back"),
            URLQueryItem(name: "seconds", value: String(seconds)),
        ]
        guard let url = comps?.url else { return }

        state = .working("Merekam \(seconds) detik…")
        photo = nil
        Task {
            do {
                let (data, response) = try await session.data(from: url)
                let status = (response as? HTTPURLResponse)?.statusCode ?? -1
                if status == 200 {
                    let tmp = FileManager.default.temporaryDirectory
                        .appendingPathComponent("capture_\(Int(Date().timeIntervalSince1970)).mp4")
                    try data.write(to: tmp)
                    videoURL = tmp
                    state = .idle
                } else {
                    state = .error("Gagal rekam video (HTTP \(status))")
                }
            } catch {
                state = .error(error.localizedDescription)
            }
        }
    }
}
