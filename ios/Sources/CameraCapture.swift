// SPDX-License-Identifier: MIT
import UIKit
import AVKit
import Photos

enum CaptureState: Equatable {
    case idle
    case working(String)
    case error(String)
    case saved(String)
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
        config.timeoutIntervalForResource = 240 // jaring pengaman kalau transfer video lambat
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
        let startedAt = Date()
        Task {
            do {
                let (data, response) = try await session.data(from: url)
                let status = (response as? HTTPURLResponse)?.statusCode ?? -1
                let elapsed = Int(Date().timeIntervalSince(startedAt))
                let sizeKB = data.count / 1024
                if status == 200 {
                    let tmp = FileManager.default.temporaryDirectory
                        .appendingPathComponent("capture_\(Int(Date().timeIntervalSince1970)).mp4")
                    try data.write(to: tmp)
                    videoURL = tmp
                    // Elapsed & ukuran file ditampilkan supaya kalau ini lambat lagi, kita punya
                    // angka pasti tanpa perlu buka log Android — dari sini kelihatan langsung
                    // apakah masalahnya ukuran file (besar) atau jaringan (kecil tapi lambat).
                    state = .saved("Video diterima dalam \(elapsed) detik (\(sizeKB) KB)")
                } else {
                    state = .error("Gagal rekam video (HTTP \(status), \(elapsed)s)")
                }
            } catch {
                state = .error(error.localizedDescription)
            }
        }
    }

    /// Simpan foto atau video yang sedang ditampilkan ke app Foto bawaan iPhone.
    /// Minta izin "Tambah Foto" (write-only) sekali saat pertama dipakai.
    func saveCurrentToPhotos() {
        if let photo {
            PHPhotoLibrary.requestAuthorization(for: .addOnly) { [weak self] status in
                Task { @MainActor in
                    guard status == .authorized || status == .limited else {
                        self?.state = .error("Tidak ada izin akses ke app Foto")
                        return
                    }
                    do {
                        try await PHPhotoLibrary.shared().performChanges {
                            PHAssetChangeRequest.creationRequestForAsset(from: photo)
                        }
                        self?.state = .saved("Foto disimpan ke galeri")
                    } catch {
                        self?.state = .error("Gagal simpan foto: \(error.localizedDescription)")
                    }
                }
            }
        } else if let videoURL {
            PHPhotoLibrary.requestAuthorization(for: .addOnly) { [weak self] status in
                Task { @MainActor in
                    guard status == .authorized || status == .limited else {
                        self?.state = .error("Tidak ada izin akses ke app Foto")
                        return
                    }
                    do {
                        try await PHPhotoLibrary.shared().performChanges {
                            PHAssetChangeRequest.creationRequestForAssetFromVideo(atFileURL: videoURL)
                        }
                        self?.state = .saved("Video disimpan ke galeri")
                    } catch {
                        self?.state = .error("Gagal simpan video: \(error.localizedDescription)")
                    }
                }
            }
        }
    }
}
