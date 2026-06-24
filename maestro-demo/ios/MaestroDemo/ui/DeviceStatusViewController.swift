import UIKit
import CoreLocation

/// Device/system status panel. Orientation updates on layout (setOrientation);
/// location updates via CLLocationManager (setLocation). Airplane mode and proxy
/// are not controllable on the iOS simulator, so they're shown as unsupported.
class DeviceStatusViewController: BaseCapabilityViewController, CLLocationManagerDelegate {
    private let orient = UILabel()
    private let loc = UILabel()
    private let perm = UILabel()
    private let air = UILabel()
    private let proxy = UILabel()
    private let locationManager = CLLocationManager()
    private var lastOrientation = ""

    init() { super.init(title: "Device") }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    override func viewDidLoad() {
        super.viewDidLoad()
        orient.accessibilityIdentifier = "orient__state"
        loc.accessibilityIdentifier = "loc__state"
        perm.accessibilityIdentifier = "perm__state"
        air.accessibilityIdentifier = "air__state"
        proxy.accessibilityIdentifier = "proxy__state"
        for l in [orient, loc, perm, air, proxy] {
            l.font = .systemFont(ofSize: 16)
            l.numberOfLines = 0
        }
        loc.text = "Location: unknown"
        air.text = "Airplane mode: not supported on iOS simulator"
        proxy.text = "Proxy: not supported on iOS simulator"
        updatePermission()

        setContent(topStack([orient, loc, perm, air, proxy]))
        setResult("Device status panel")

        locationManager.delegate = self
        locationManager.requestWhenInUseAuthorization()
        locationManager.startUpdatingLocation()
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        let name = view.bounds.width > view.bounds.height ? "landscape" : "portrait"
        if name != lastOrientation {
            lastOrientation = name
            orient.text = "Orientation: \(name)"
        }
    }

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let l = locations.last else { return }
        loc.text = String(format: "Location: %.3f, %.3f", l.coordinate.latitude, l.coordinate.longitude)
    }

    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        updatePermission()
        switch manager.authorizationStatus {
        case .authorizedWhenInUse, .authorizedAlways: manager.startUpdatingLocation()
        default: break
        }
    }

    private func updatePermission() {
        let status: String
        switch locationManager.authorizationStatus {
        case .authorizedWhenInUse, .authorizedAlways: status = "granted"
        case .denied, .restricted: status = "denied"
        default: status = "not determined"
        }
        perm.text = "Location permission: \(status)"
    }
}
