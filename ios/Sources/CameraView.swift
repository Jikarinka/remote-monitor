// SPDX-License-Identifier: MIT
import SwiftUI
import AVKit

struct CameraView: View {
    @EnvironmentObject var settings: ServerSettings
    @StateObject private var capture = CameraCapture()
    @State private var videoSeconds = 5

    private let durations = [5, 10, 15, 30]

    var body: some View {
        VStack(spacing: 16) {
            Picker("Kamera", selection: $capture.useFrontCamera) {
                Text("Belakang").tag(false)
                Text("Depan").tag(true)
            }
            .pickerStyle(.segmented)
            .padding(.horizontal)

            ZStack {
                RoundedRectangle(cornerRadius: 12).fill(Color.black)
                if let photo = capture.photo {
                    Image(uiImage: photo).resizable().scaledToFit().cornerRadius(12)
                } else if let videoURL = capture.videoURL {
                    VideoPlayer(player: AVPlayer(url: videoURL))
                        .cornerRadius(12)
                        .onAppear {
                            AVPlayer(url: videoURL).play()
                        }
                } else {
                    switch capture.state {
                    case .working(let msg):
                        VStack(spacing: 8) {
                            ProgressView()
                            Text(msg).foregroundColor(.white).font(.footnote)
                        }
                    case .error(let msg):
                        Text(msg).foregroundColor(.red).font(.footnote).padding()
                    case .saved, .idle:
                        if capture.photo == nil && capture.videoURL == nil {
                            Text("Belum ada foto/video.\nTekan tombol di bawah.")
                                .multilineTextAlignment(.center)
                                .foregroundColor(.secondary)
                        }
                    }
                }
            }
            .frame(maxWidth: .infinity, minHeight: 320)
            .padding(.horizontal)

            if capture.photo != nil || capture.videoURL != nil {
                HStack {
                    Button {
                        capture.saveCurrentToPhotos()
                    } label: {
                        Label("Simpan ke Galeri", systemImage: "square.and.arrow.down")
                    }
                    if case .saved(let msg) = capture.state {
                        Text(msg).font(.caption).foregroundColor(.green)
                    }
                }
                .padding(.horizontal)
            }

            Button {
                capture.takePhoto(settings: settings)
            } label: {
                Label("Ambil Foto", systemImage: "camera.fill")
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
            .padding(.horizontal)

            HStack {
                Picker("Durasi", selection: $videoSeconds) {
                    ForEach(durations, id: \.self) { d in Text("\(d) detik").tag(d) }
                }
                .pickerStyle(.menu)

                Button {
                    capture.recordVideo(settings: settings, seconds: videoSeconds)
                } label: {
                    Label("Rekam Video", systemImage: "video.fill")
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.bordered)
            }
            .padding(.horizontal)

            Spacer()
        }
        .padding(.top)
    }
}
