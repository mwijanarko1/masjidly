import MapKit
import UIKit

extension DirectionsApp {
    /// Apple Maps plus every other supported app installed on this device.
    @MainActor
    static var installed: [DirectionsApp] {
        allCases.filter { app in
            guard app != .appleMaps, let url = app.url(to: nil) else {
                return app == .appleMaps
            }
            return UIApplication.shared.canOpenURL(url)
        }
    }

    /// The saved choice, or Apple Maps when that app is no longer installed.
    @MainActor
    static func resolved(_ saved: DirectionsApp) -> DirectionsApp {
        installed.contains(saved) ? saved : .appleMaps
    }

    @MainActor
    func openDirections(to mosque: Mosque) {
        if self == .appleMaps {
            let destination = MKMapItem(
                placemark: MKPlacemark(
                    coordinate: CLLocationCoordinate2D(latitude: mosque.lat, longitude: mosque.lng)
                )
            )
            destination.name = mosque.name
            destination.openInMaps(launchOptions: [
                MKLaunchOptionsDirectionsModeKey: MKLaunchOptionsDirectionsModeDriving
            ])
            return
        }

        guard let url = url(to: mosque) else { return }
        UIApplication.shared.open(url)
    }

    private func url(to mosque: Mosque?) -> URL? {
        let coordinate = mosque.map { "\($0.lat),\($0.lng)" } ?? ""
        var components = URLComponents()

        switch self {
        case .appleMaps:
            return nil
        case .googleMaps:
            components.scheme = "comgooglemaps"
            components.host = ""
            components.queryItems = mosque.map { _ in
                [URLQueryItem(name: "daddr", value: coordinate), URLQueryItem(name: "directionsmode", value: "driving")]
            }
        case .waze:
            components.scheme = "waze"
            components.host = ""
            components.queryItems = mosque.map { _ in
                [URLQueryItem(name: "ll", value: coordinate), URLQueryItem(name: "navigate", value: "yes")]
            }
        case .citymapper:
            components.scheme = "citymapper"
            components.host = "directions"
            components.queryItems = mosque.map {
                [URLQueryItem(name: "endcoord", value: coordinate), URLQueryItem(name: "endname", value: $0.name)]
            }
        }

        return components.url
    }
}
