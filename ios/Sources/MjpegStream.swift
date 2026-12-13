// SPDX-License-Identifier: MIT
import UIKit

/// Membaca /camera/mjpeg (multipart/x-mixed-replace) secara streaming dan memotongnya
/// menjadi frame JPEG satu per satu. iOS tidak punya pemutar bawaan untuk MJPEG, jadi
/// parsing boundary dilakukan manual di sini.
final class MjpegStream: NSObject, ObservableObject, URLSessionDataDelegate {
    @Published var image: UIImage?
    @Published var connected = false
    @Published var lastError: String?

    private var session: URLSession?
    private var task: URLSessionDataTask?
    private var buffer = Data()
    private let boundaryMarker = "--remotemonitorframe".data(using: .utf8)!

    func start(settings: ServerSettings) {
        stop()
        guard let base = settings.baseURL(scheme: "http") else { return }
        var comps = URLComponents(url: base.appendingPathComponent("camera/mjpeg"), resolvingAgainstBaseURL: false)
        comps?.queryItems = [URLQueryItem(name: "token", value: settings.token)]
        guard let url = comps?.url else { return }

        let config = URLSessionConfiguration.default
        config.timeoutIntervalForRequest = 20
        let session = URLSession(configuration: config, delegate: self, delegateQueue: nil)
        self.session = session
        buffer.removeAll()
        let task = session.dataTask(with: url)
        self.task = task
        task.resume()
    }

    func stop() {
        task?.cancel()
        task = nil
        session = nil
        connected = false
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive response: URLResponse, completionHandler: @escaping (URLSession.ResponseDisposition) -> Void) {
        let ok = (response as? HTTPURLResponse)?.statusCode == 200
        DispatchQueue.main.async {
            self.connected = ok
            if !ok { self.lastError = "HTTP \((response as? HTTPURLResponse)?.statusCode ?? -1)" }
        }
        completionHandler(ok ? .allow : .cancel)
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        buffer.append(data)
        extractFrames()
        if buffer.count > 4_000_000 { buffer.removeAll() } // jaga-jaga kalau boundary tidak pernah cocok
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        DispatchQueue.main.async {
            self.connected = false
            self.lastError = error?.localizedDescription
        }
    }

    private func extractFrames() {
        // Cari penanda akhir header multipart ("\r\n\r\n") lalu boundary berikutnya untuk tahu
        // panjang JPEG-nya, lalu decode dan buang bagian yang sudah dipakai dari buffer.
        while true {
            guard let headerEnd = buffer.range(of: "\r\n\r\n".data(using: .utf8)!) else { break }
            let headerData = buffer.subdata(in: buffer.startIndex..<headerEnd.lowerBound)
            guard let header = String(data: headerData, encoding: .utf8) else {
                buffer.removeAll(); return
            }
            var contentLength: Int? = nil
            for line in header.split(separator: "\r\n") {
                if line.lowercased().hasPrefix("content-length:") {
                    contentLength = Int(line.split(separator: ":")[1].trimmingCharacters(in: .whitespaces))
                }
            }
            let bodyStart = headerEnd.upperBound
            guard let length = contentLength else {
                // Header tanpa Content-Length yang dikenali; buang sampai boundary berikutnya.
                if let next = buffer.range(of: boundaryMarker, in: bodyStart..<buffer.endIndex) {
                    buffer.removeSubrange(buffer.startIndex..<next.lowerBound)
                    continue
                } else { break }
            }
            let bodyEnd = buffer.index(bodyStart, offsetBy: length, limitedBy: buffer.endIndex)
            guard let bodyEnd, buffer.distance(from: bodyStart, to: bodyEnd) == length else { break }
            let jpegData = buffer.subdata(in: bodyStart..<bodyEnd)
            if let img = UIImage(data: jpegData) {
                DispatchQueue.main.async { self.image = img }
            }
            buffer.removeSubrange(buffer.startIndex..<bodyEnd)
        }
    }
}
