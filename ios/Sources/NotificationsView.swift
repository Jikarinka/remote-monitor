// SPDX-License-Identifier: MIT
import SwiftUI

struct NotificationsView: View {
    @EnvironmentObject var events: EventStream
    @EnvironmentObject var settings: ServerSettings

    var body: some View {
        NavigationView {
            List(events.notifications) { n in
                VStack(alignment: .leading, spacing: 2) {
                    HStack {
                        Text(n.title.isEmpty ? n.pkg : n.title).font(.headline)
                        Spacer()
                        Text(n.time, style: .time).font(.caption).foregroundColor(.secondary)
                    }
                    Text(n.text).font(.subheadline)
                    Text(n.pkg).font(.caption2).foregroundColor(.secondary)
                }
            }
            .navigationTitle("Notifikasi")
            .overlay {
                if events.notifications.isEmpty {
                    Text("Belum ada notifikasi masuk.\nPastikan akses notifikasi sudah diaktifkan di HP Android.")
                        .multilineTextAlignment(.center)
                        .foregroundColor(.secondary)
                        .padding()
                }
            }
            .refreshable { await events.fetchHistory(settings: settings) }
            .onAppear { Task { await events.fetchHistory(settings: settings) } }
        }
    }
}
