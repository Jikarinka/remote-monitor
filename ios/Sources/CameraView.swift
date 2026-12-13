// SPDX-License-Identifier: MIT
import SwiftUI
import AVKit

enum CameraFacing: String { case front, back }

/// Kontrol kamera "sekali pakai": pilih depan/belakang, lalu ambil foto atau rekam video.
/// Sengaja TIDAK live streaming terus-menerus (lihat MjpegStream lama yang dihapus) — supaya
/// kamera di HP Android tidak menyala terus dan membebani baterai saat tidak dipakai.
final class CameraController: ObservableObject {
    @Published var photo: UIImage?
    @Published var videoURL: URL?
    @Published var isRecording = false
    @Published var busy = false
    @Published var lastError: String?

    private var localVideoFile: URL {
        FileManager.default.temporaryDirectory.appendingPathComponent("remote_monitor_last_video.mp4")
    }

    func takePhoto(settings: ServerSettings, facing: CameraFacing) {
        guard let base = settings.baseURL(scheme: "http") else { return }
        var comps = URLComponents(url: base.appendingPathComponent("camera/photo"), resolvingAgainstBaseURL: false)
        comps?.queryItems = [
            URLQueryItem(name: "token", value: settings.token),
            URLQueryItem(name: "facing", value: facing.rawValue),
        ]
        guard let url = comps?.url else { return }
        busy = true
        lastError = nil
        Task {
            do {
                let config = URLSessionConfiguration.ephemeral
                config.timeoutIntervalForRequest = 15
                let (data, response) = try await URLSession(configuration: config).data(from: url)
                let status = (response as? HTTPURLResponse)?.statusCode ?? -1
                await MainActor.run {
                    self.busy = false
                    if status == 200, let img = UIImage(data: data) {
                        self.photo = img
                    } else {
                        self.lastError = "Gagal ambil foto (HTTP \(status))"
                    }
                }
            } catch {
                await MainActor.run {
                    self.busy = false
                    self.lastError = error.localizedDescription
                }
            }
        }
    }

    func startRecording(settings: ServerSettings, facing: CameraFacing) {
        guard let base = settings.baseURL(scheme: "http") else { return }
        var comps = URLComponents(url: base.appendingPathComponent("camera/video/start"), resolvingAgainstBaseURL: false)
        comps?.queryItems = [
            URLQueryItem(name: "token", value: settings.token),
            URLQueryItem(name: "facing", value: facing.rawValue),
        ]
        guard let url = comps?.url else { return }
        lastError = nil
        isRecording = true
        Task {
            do { _ = try await URLSession.shared.data(from: url) } catch {
                await MainActor.run {
                    self.isRecording = false
                    self.lastError = error.localizedDescription
                }
            }
        }
    }

    func stopRecording(settings: ServerSettings) {
        guard let base = settings.baseURL(scheme: "http") else { return }
        var comps = URLComponents(url: base.appendingPathComponent("camera/video/stop"), resolvingAgainstBaseURL: false)
        comps?.queryItems = [URLQueryItem(name: "token", value: settings.token)]
        guard let stopURL = comps?.url else { return }
        busy = true
        Task {
            _ = try? await URLSession.shared.data(from: stopURL)
            // beri waktu sebentar supaya file selesai ditulis di Android sebelum diunduh
            try? await Task.sleep(nanoseconds: 700_000_000)
            await downloadLatestVideo(settings: settings)
            await MainActor.run {
                self.isRecording = false
                self.busy = false
            }
        }
    }

    private func downloadLatestVideo(settings: ServerSettings) async {
        guard let base = settings.baseURL(scheme: "http") else { return }
        var comps = URLComponents(url: base.appendingPathComponent("camera/video/latest.mp4"), resolvingAgainstBaseURL: false)
        comps?.queryItems = [URLQueryItem(name: "token", value: settings.token)]
        guard let url = comps?.url else { return }
        do {
            let (data, response) = try await URLSession.shared.data(from: url)
            let status = (response as? HTTPURLResponse)?.statusCode ?? -1
            guard status == 200 else {
                await MainActor.run { self.lastError = "Video belum tersedia (HTTP \(status))" }
                return
            }
            try data.write(to: localVideoFile, options: .atomic)
            await MainActor.run { self.videoURL = self.localVideoFile }
        } catch {
            await MainActor.run { self.lastError = error.localizedDescription }
        }
    }
}

struct CameraView: View {
    @EnvironmentObject var settings: ServerSettings
    @StateObject private var controller = CameraController()
    @State private var facing: CameraFacing = .back

    var body: some View {
        VStack(spacing: 12) {
            Picker("Kamera", selection: $facing) {
                Text("Belakang").tag(CameraFacing.back)
                Text("Depan").tag(CameraFacing.front)
            }
            .pickerStyle(.segmented)
            .padding(.horizontal)
            .padding(.top, 8)
            .disabled(controller.isRecording)

            ZStack {
                Color.black
                if let url = controller.videoURL {
                    VideoPlayer(player: AVPlayer(url: url))
                } else if let img = controller.photo {
                    Image(uiImage: img).resizable().scaledToFit()
                } else {
                    Text(controller.lastError ?? "Ambil foto atau rekam video dari HP Android")
                        .foregroundColor(.white)
                        .multilineTextAlignment(.center)
                        .padding()
                }
                if controller.busy {
                    ProgressView().tint(.white)
                }
            }
            .cornerRadius(12)
            .padding(.horizontal)

            if let err = controller.lastError {
                Text(err).font(.caption).foregroundColor(.red).padding(.horizontal)
            }

            HStack(spacing: 16) {
                Button {
                    controller.videoURL = nil
                    controller.takePhoto(settings: settings, facing: facing)
                } label: {
                    Label("Ambil Foto", systemImage: "camera.fill")
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .disabled(controller.isRecording || controller.busy)

                Button {
                    controller.photo = nil
                    if controller.isRecording {
                        controller.stopRecording(settings: settings)
                    } else {
                        controller.videoURL = nil
                        controller.startRecording(settings: settings, facing: facing)
                    }
                } label: {
                    Label(controller.isRecording ? "Berhenti Rekam" : "Mulai Rekam",
                          systemImage: controller.isRecording ? "stop.circle.fill" : "video.fill")
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.bordered)
                .tint(controller.isRecording ? .red : .accentColor)
                .disabled(controller.busy && !controller.isRecording)
            }
            .padding(.horizontal)
            .padding(.bottom, 8)
        }
    }
}
