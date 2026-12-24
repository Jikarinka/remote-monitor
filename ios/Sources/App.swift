// SPDX-License-Identifier: MIT
import SwiftUI

@main
struct RemoteMonitorApp: App {
    @StateObject private var settings = ServerSettings()
    @StateObject private var events = EventStream()

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(settings)
                .environmentObject(events)
        }
    }
}

struct RootView: View {
    @EnvironmentObject var settings: ServerSettings
    @EnvironmentObject var events: EventStream

    var body: some View {
        if settings.isConfigured {
            TabView {
                NotificationsView()
                    .tabItem { Label("Notifikasi", systemImage: "bell") }
                LocationView()
                    .tabItem { Label("Lokasi", systemImage: "mappin.and.ellipse") }
                CameraView()
                    .tabItem { Label("Kamera", systemImage: "camera") }
                LiveView()
                    .tabItem { Label("Live", systemImage: "dot.radiowaves.left.and.right") }
                SettingsView()
                    .tabItem { Label("Setting", systemImage: "gearshape") }
            }
            .onAppear { events.connect(settings: settings) }
        } else {
            SettingsView(initialSetup: true)
        }
    }
}
