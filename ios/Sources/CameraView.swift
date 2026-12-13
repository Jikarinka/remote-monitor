// SPDX-License-Identifier: MIT
import SwiftUI

struct CameraView: View {
    @EnvironmentObject var settings: ServerSettings
    @StateObject private var stream = MjpegStream()

    var body: some View {
        VStack {
            ZStack {
                Color.black
                if let img = stream.image {
                    Image(uiImage: img).resizable().scaledToFit()
                } else {
                    Text(stream.lastError ?? "Menyambung ke kamera…")
                        .foregroundColor(.white)
                }
            }
            HStack {
                Circle().fill(stream.connected ? Color.green : Color.red).frame(width: 10, height: 10)
                Text(stream.connected ? "Live" : "Terputus").font(.caption)
                Spacer()
                Button("Sambung ulang") { stream.start(settings: settings) }
            }
            .padding(8)
        }
        .onAppear { stream.start(settings: settings) }
        .onDisappear { stream.stop() }
    }
}
