import UIKit

@main
class AppDelegate: UIResponder, UIApplicationDelegate {
    var window: UIWindow?

    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        // Bump the persisted launch counter on every cold launch (AppLifecycle demo).
        let defaults = UserDefaults.standard
        defaults.set(defaults.integer(forKey: LifecycleViewController.launchCountKey) + 1,
                     forKey: LifecycleViewController.launchCountKey)

        let window = UIWindow(frame: UIScreen.main.bounds)
        window.rootViewController = UINavigationController(rootViewController: HomeViewController())
        window.makeKeyAndVisible()
        self.window = window

        if let url = launchOptions?[.url] as? URL { route(url) }
        return true
    }

    func application(_ app: UIApplication, open url: URL,
                     options: [UIApplication.OpenURLOptionsKey: Any] = [:]) -> Bool {
        route(url)
        return true
    }

    /// Route `maestrodemo://<host>` to a fresh OpenLink landing screen.
    private func route(_ url: URL) {
        guard let nav = window?.rootViewController as? UINavigationController else { return }
        nav.popToRootViewController(animated: false)
        nav.pushViewController(OpenLinkViewController(landedHost: url.host ?? url.path), animated: false)
    }
}
