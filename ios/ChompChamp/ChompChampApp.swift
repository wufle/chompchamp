import SwiftUI

@main
struct ChompChampApp: App {
    var body: some Scene {
        WindowGroup {
            PlannerView()
                .ignoresSafeArea()
                .preferredColorScheme(.dark)
                .onOpenURL { url in
                    NotificationCenter.default.post(name: .chompOpenFile, object: url)
                }
        }
    }
}
