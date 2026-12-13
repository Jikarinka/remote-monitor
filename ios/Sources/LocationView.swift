// SPDX-License-Identifier: MIT
import SwiftUI
import MapKit

struct LocationView: View {
    @EnvironmentObject var events: EventStream
    @State private var region = MKCoordinateRegion(
        center: CLLocationCoordinate2D(latitude: -6.2, longitude: 106.8),
        span: MKCoordinateSpan(latitudeDelta: 0.05, longitudeDelta: 0.05)
    )

    var body: some View {
        VStack(spacing: 0) {
            if let loc = events.lastLocation {
                Map(coordinateRegion: $region, annotationItems: [loc]) { l in
                    MapMarker(coordinate: CLLocationCoordinate2D(latitude: l.lat, longitude: l.lon), tint: .blue)
                }
                .onChange(of: loc.time) { _ in
                    region.center = CLLocationCoordinate2D(latitude: loc.lat, longitude: loc.lon)
                }
                HStack {
                    Text("Akurasi ±\(Int(loc.accuracy)) m")
                    Spacer()
                    Text(loc.time, style: .time)
                }
                .font(.caption).foregroundColor(.secondary).padding(8)
            } else {
                Spacer()
                Text("Belum ada data lokasi.").foregroundColor(.secondary)
                Spacer()
            }
        }
    }
}

extension LocationEvent: Identifiable {
    var id: String { "\(lat),\(lon),\(time.timeIntervalSince1970)" }
}
