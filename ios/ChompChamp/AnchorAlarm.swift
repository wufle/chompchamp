import AudioToolbox
import AVFoundation
import Foundation
import UserNotifications

/// The anchor alarm's sound, vibration and lock-screen notification. Mirrors AnchorAlarm.kt: the planner calls `sound`
/// while the alarm should be going off and `stop` when it shouldn't. Needs the audio and location background modes
/// (Info.plist) to carry on with the phone locked.
@MainActor
final class AnchorAlarm: NSObject {
    private var player: AVAudioPlayer?
    private var vibration: Timer?
    private var on = false
    private var said: String?
    private var askedNotifications = false

    /// Ask to show the alarm on the lock screen. Called when the anchor alarm is first set.
    func prepare() {
        guard !askedNotifications else { return }
        askedNotifications = true
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in }
    }

    /// Start, or keep going: call every second while it should sound.
    func sound(title: String, text: String) {
        if !on { on = true; start() }
        if said != "\(title)\n\(text)" {
            said = "\(title)\n\(text)"
            notify(title: title, text: text)
        }
    }

    func stop() {
        guard on else { return }
        on = false
        said = nil
        player?.stop()
        player = nil
        vibration?.invalidate()
        vibration = nil
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
        UNUserNotificationCenter.current().removeDeliveredNotifications(withIdentifiers: [Self.notificationID])
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: [Self.notificationID])
    }

    private func start() {
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .default, options: [.duckOthers])
        try? session.setActive(true)
        if let url = Bundle.main.url(forResource: "alarm", withExtension: "wav"), let p = try? AVAudioPlayer(contentsOf: url) {
            p.numberOfLoops = -1
            p.volume = 1
            p.prepareToPlay()
            p.play()
            player = p
        }
        vibrate()
        let t = Timer(timeInterval: 1.4, target: self, selector: #selector(vibrate), userInfo: nil, repeats: true)
        RunLoop.main.add(t, forMode: .common)
        vibration = t
    }

    @objc private func vibrate() {
        AudioServicesPlaySystemSound(kSystemSoundID_Vibrate)
    }

    private func notify(title: String, text: String) {
        let content = UNMutableNotificationContent()
        content.title = title
        content.body = text
        // No notification sound: the app plays the looping alarm itself.
        let request = UNNotificationRequest(identifier: Self.notificationID, content: content, trigger: nil)
        let center = UNUserNotificationCenter.current()
        center.removeDeliveredNotifications(withIdentifiers: [Self.notificationID])
        center.add(request)
    }

    private static let notificationID = "chompchamp.anchor-alarm"
}
