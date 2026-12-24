import Foundation
import SwiftUI

@main
struct ChompChampApp: App {
    var body: some Scene {
        WindowGroup {
            PlannerView()
                .ignoresSafeArea()
                .preferredColorScheme(.dark)
                .onOpenURL { url in
                    if SharedMark.isLink(url) {
                        PendingLink.shared = url
                        NotificationCenter.default.post(name: .chompOpenSharedMark, object: url)
                    } else {
                        NotificationCenter.default.post(name: .chompOpenFile, object: url)
                    }
                }
                .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { activity in
                    guard let url = activity.webpageURL, SharedMark.isLink(url) else { return }
                    PendingLink.shared = url
                    NotificationCenter.default.post(name: .chompOpenSharedMark, object: url)
                }
        }
    }
}
