import CoreLocation
import Foundation

/// CoreLocation bridge for the planner's GPS: continuous fixes while the app is open, and
/// background updates while a trip is recording (setting on) or the anchor alarm is set.
final class LocationService: NSObject, CLLocationManagerDelegate {
    /// A fix for the planner: lat, lon, t (ms), acc (m), and speed (m/s) / course (degrees) when known.
    var onFix: (([String: Any]) -> Void)?
    /// 1 when location is denied or restricted (the planner shows its permission dialog).
    var onError: ((Int) -> Void)?
    var onLog: ((String) -> Void)?

    private let manager = CLLocationManager()
    private var running = false
    private var backgroundWanted = false
    private var loggedFix = false

    override init() {
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyBest
        manager.distanceFilter = kCLDistanceFilterNone
        manager.pausesLocationUpdatesAutomatically = false
        manager.activityType = .otherNavigation
    }

    func start() {
        running = true
        loggedFix = false
        switch manager.authorizationStatus {
        case .notDetermined:
            log("location permission asked")
            manager.requestWhenInUseAuthorization()
        case .authorizedWhenInUse, .authorizedAlways:
            beginUpdates()
        case .denied, .restricted:
            running = false
            log("location denied")
            onError?(1)
        @unknown default:
            running = false
        }
    }

    func stop() {
        running = false
        manager.stopUpdatingLocation()
        backgroundWanted = false
        setBackgroundUpdates(false)
        log("location stopped")
    }

    /// Keep GPS updates coming with the screen off, while a trip is recording (setting on) or the anchor alarm is set.
    func setBackground(_ on: Bool) {
        backgroundWanted = on
        guard running else { return }
        if isAuthorized { applyBackground() } else { log("background recording waits for permission") }
    }

    private var isAuthorized: Bool {
        manager.authorizationStatus == .authorizedWhenInUse || manager.authorizationStatus == .authorizedAlways
    }

    private func beginUpdates() {
        applyBackground()
        manager.startUpdatingLocation()
        log("location started")
    }

    /// Only turn background updates on while location is on: iOS expects the background mode in Info.plist.
    private func applyBackground() {
        let on = backgroundWanted && running && isAuthorized
        if manager.allowsBackgroundLocationUpdates != on {
            manager.allowsBackgroundLocationUpdates = on
            log("background updates \(on ? "on" : "off")")
        }
        manager.showsBackgroundLocationIndicator = on
    }

    private func setBackgroundUpdates(_ on: Bool) {
        if manager.allowsBackgroundLocationUpdates != on {
            manager.allowsBackgroundLocationUpdates = on
        }
        manager.showsBackgroundLocationIndicator = on
    }

    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        switch manager.authorizationStatus {
        case .authorizedWhenInUse, .authorizedAlways:
            guard running else { return }
            beginUpdates()
        case .denied, .restricted:
            guard running else { return }
            running = false
            backgroundWanted = false
            manager.stopUpdatingLocation()
            setBackgroundUpdates(false)
            log("location denied")
            onError?(1)
        default:
            break
        }
    }

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard running, let loc = locations.last else { return }
        let c = loc.coordinate
        guard CLLocationCoordinate2DIsValid(c), loc.horizontalAccuracy >= 0 else { return }
        var fix: [String: Any] = [
            "lat": c.latitude,
            "lon": c.longitude,
            "t": Int(loc.timestamp.timeIntervalSince1970 * 1000),
            "acc": loc.horizontalAccuracy,
        ]
        if loc.speed >= 0 { fix["speed"] = loc.speed }
        if loc.course >= 0 { fix["course"] = loc.course }
        if !loggedFix {
            loggedFix = true
            log(String(format: "first fix %.5f, %.5f ±%.0f m", c.latitude, c.longitude, loc.horizontalAccuracy))
        }
        onFix?(fix)
    }

    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        // Denied is reported by locationManagerDidChangeAuthorization; a missing fix is not an error for the planner.
    }

    private func log(_ text: String) {
        onLog?(text)
    }
}
