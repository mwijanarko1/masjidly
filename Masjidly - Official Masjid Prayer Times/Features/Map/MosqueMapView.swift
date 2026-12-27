import CoreLocation
import MapKit
import SwiftUI

private func mapLS(_ key: String, locale: Locale) -> String {
    LocaleBundle.string(forKey: key, locale: locale)
}

/// Every visible mosque on a map, with the closest one to the user picked out.
struct MosqueMapView: View {
    let mosques: [Mosque]
    let homeMosque: Mosque?
    let timeTheme: HomeDesign.TimeTheme
    let settings: SettingsStore
    let locationProvider: ClosestMosqueLocationProvider
    let onOpenMosque: (Mosque) -> Void

    @State private var selectedID: String?
    @State private var locationServicesOff = false
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL

    private var locale: Locale { settings.resolvedLocale }
    private var appearance: HomeDesign.ResolvedTheme { settings.resolvedAppearance(for: timeTheme) }
    private var visibleMosques: [Mosque] { MosqueDefaults.visibleMosques(mosques) }

    private var userLocation: CLLocation? {
        locationProvider.isAuthorized ? locationProvider.currentLocation : nil
    }

    private var closest: Mosque? {
        guard let userLocation else { return nil }
        return ClosestMosquePromptDecision.closestMosque(
            in: mosques,
            userLatitude: userLocation.coordinate.latitude,
            userLongitude: userLocation.coordinate.longitude
        )
    }

    /// The tapped mosque, or the closest one when nothing is tapped.
    private var cardMosque: Mosque? {
        visibleMosques.first { $0.id == selectedID } ?? closest
    }

    private var focus: MosqueMapFocus? {
        if let userLocation, let closest {
            return .user(
                userLocation.coordinate,
                closest: CLLocationCoordinate2D(latitude: closest.lat, longitude: closest.lng)
            )
        }
        return (homeMosque ?? visibleMosques.first).map {
            .home(CLLocationCoordinate2D(latitude: $0.lat, longitude: $0.lng))
        }
    }

    var body: some View {
        ZStack {
            AtmosphericSkyBackground(sky: appearance.sky)
                .ignoresSafeArea()

            VStack(spacing: 0) {
                headerBar
                    .padding(.horizontal, 20)
                    .padding(.vertical, 12)

                MosqueMapRepresentable(
                    mosques: visibleMosques,
                    closestID: closest?.id,
                    showsUserLocation: locationProvider.isAuthorized,
                    focus: focus,
                    selectedID: $selectedID
                )

                // Below the map, not over it: Apple's logo and legal link stay visible.
                if !locationProvider.isAuthorized || cardMosque != nil {
                    bottomPanel
                }
            }
        }
        .preferredColorScheme(appearance.usesLightForeground ? .dark : .light)
        .accessibilityIdentifier("Map.Root")
        .onAppear { locationProvider.start() }
        .task(id: locationProvider.authorizationStatus) {
            // Read off the main thread: CoreLocation warns that this call can block.
            locationServicesOff = await Task.detached { !CLLocationManager.locationServicesEnabled() }.value
        }
    }

    private var headerBar: some View {
        ZStack {
            Text(mapLS("map.title", locale: locale))
                .appFont(size: 20, weight: .medium)
                .foregroundStyle(appearance.textColor)
                .accessibilityAddTraits(.isHeader)

            HStack {
                Spacer()
                Button {
                    dismiss()
                } label: {
                    Image(systemName: "xmark")
                        .appFont(size: 16, weight: .bold)
                        .foregroundColor(appearance.textColor)
                        .frame(width: 44, height: 44)
                        .homeGlass(in: Circle(), fallback: appearance.textColor.opacity(0.1))
                }
                .buttonStyle(.hapticPlain)
                .accessibilityIdentifier("Map.Close")
                .accessibilityLabel(Text(mapLS("compare.close", locale: locale)))
            }
        }
    }

    private var bottomPanel: some View {
        VStack(spacing: 8) {
            if !locationProvider.isAuthorized {
                panel { locationRow }
            }
            if let cardMosque {
                panel { mosqueCard(cardMosque) }
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .frame(maxWidth: 560)
    }

    private func panel(@ViewBuilder content: () -> some View) -> some View {
        let shape = RoundedRectangle(cornerRadius: 20, style: .continuous)
        return content()
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                LinearGradient(colors: appearance.sky.baseColors, startPoint: .top, endPoint: .bottom),
                in: shape
            )
            .overlay(shape.stroke(appearance.textColor.opacity(0.2), lineWidth: 1))
    }

    private var locationRow: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(mapLS(locationServicesOff ? "map.location_services_off" : "map.enable_location.message", locale: locale))
                .appFont(size: 14, weight: .regular)
                .foregroundStyle(appearance.textColor)
            // No button when the device switch is off: iOS offers no link to it.
            if !locationServicesOff {
                actionButton(
                    mapLS("map.enable_location", locale: locale),
                    systemImage: "location.fill",
                    identifier: "Map.EnableLocation"
                ) {
                    // iOS only asks once; after a refusal the switch lives in Settings.
                    if locationProvider.authorizationStatus == .notDetermined {
                        locationProvider.requestWhenInUseAuthorizationIfNeeded()
                    } else if let url = URL(string: UIApplication.openSettingsURLString) {
                        openURL(url)
                    }
                }
            }
        }
    }

    private func mosqueCard(_ mosque: Mosque) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            VStack(alignment: .leading, spacing: 3) {
                if mosque.id == closest?.id {
                    Label(mapLS("map.closest", locale: locale), systemImage: "star.fill")
                        .appFont(size: 12, weight: .bold)
                        .foregroundStyle(appearance.textColor.opacity(0.8))
                }
                Text(mosque.name)
                    .appFont(size: 18, weight: .medium)
                    .foregroundStyle(appearance.textColor)
                Text(mosque.address)
                    .appFont(size: 13, weight: .regular)
                    .foregroundStyle(appearance.textColor.opacity(0.75))
                    .lineLimit(2)
                if let distance = distanceText(to: mosque) {
                    Text(distance)
                        .appFont(size: 13, weight: .medium)
                        .foregroundStyle(appearance.textColor)
                        .accessibilityIdentifier("Map.Distance")
                }
            }
            .accessibilityElement(children: .combine)
            .accessibilityIdentifier("Map.Card")

            HStack(spacing: 8) {
                actionButton(
                    mapLS("map.view_times", locale: locale),
                    systemImage: "clock",
                    identifier: "Map.ViewTimes"
                ) {
                    onOpenMosque(mosque)
                    dismiss()
                }
                actionButton(
                    mapLS("settings.closest_mosque.directions", locale: locale),
                    systemImage: "arrow.triangle.turn.up.right.diamond",
                    identifier: "Map.Directions"
                ) {
                    DirectionsApp.resolved(settings.directionsApp).openDirections(to: mosque)
                }
            }
        }
    }

    private func actionButton(
        _ title: String,
        systemImage: String,
        identifier: String,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Label(title, systemImage: systemImage)
                .appFont(size: 15, weight: .medium)
                .foregroundStyle(appearance.textColor)
                .frame(maxWidth: .infinity, minHeight: 44)
                .homeGlass(in: Capsule(), fallback: appearance.textColor.opacity(0.12))
        }
        .buttonStyle(.hapticPlain)
        .accessibilityIdentifier(identifier)
    }

    /// Straight-line distance, in the units of the device's region.
    private func distanceText(to mosque: Mosque) -> String? {
        guard let userLocation else { return nil }
        let meters = userLocation.distance(from: CLLocation(latitude: mosque.lat, longitude: mosque.lng))
        var components = Locale.Components(locale: locale)
        components.region = Locale.current.region
        return Measurement(value: meters, unit: UnitLength.meters)
            .formatted(.measurement(width: .abbreviated, usage: .road).locale(Locale(components: components)))
    }
}

/// Where the camera should be. The map moves only when the key changes, so a
/// user who has panned away is not pulled back by location updates.
enum MosqueMapFocus {
    case home(CLLocationCoordinate2D)
    case user(CLLocationCoordinate2D, closest: CLLocationCoordinate2D)

    var key: String {
        switch self {
        case .home(let center): "home \(center.latitude) \(center.longitude)"
        case .user: "user"
        }
    }
}

private final class MosqueAnnotation: MKPointAnnotation {
    let mosqueID: String
    let isClosest: Bool

    init(mosque: Mosque, isClosest: Bool) {
        mosqueID = mosque.id
        self.isClosest = isClosest
        super.init()
        coordinate = CLLocationCoordinate2D(latitude: mosque.lat, longitude: mosque.lng)
        title = mosque.name
    }

    func sharesAddress(with other: MosqueAnnotation) -> Bool {
        abs(coordinate.latitude - other.coordinate.latitude) < 0.0001
            && abs(coordinate.longitude - other.coordinate.longitude) < 0.0001
    }
}

private struct MosqueMapRepresentable: UIViewRepresentable {
    let mosques: [Mosque]
    let closestID: String?
    let showsUserLocation: Bool
    let focus: MosqueMapFocus?
    @Binding var selectedID: String?

    func makeCoordinator() -> Coordinator { Coordinator(selectedID: $selectedID) }

    func makeUIView(context: Context) -> MKMapView {
        let map = MKMapView()
        map.delegate = context.coordinator
        map.pointOfInterestFilter = .excludingAll
        map.register(MKMarkerAnnotationView.self, forAnnotationViewWithReuseIdentifier: Coordinator.pinID)
        map.register(
            MKMarkerAnnotationView.self,
            forAnnotationViewWithReuseIdentifier: MKMapViewDefaultClusterAnnotationViewReuseIdentifier
        )
        return map
    }

    func updateUIView(_ map: MKMapView, context: Context) {
        let coordinator = context.coordinator
        map.showsUserLocation = showsUserLocation

        // Coordinates and names too, so a refreshed directory moves its pins.
        let key = mosques.map { "\($0.id)|\($0.lat)|\($0.lng)|\($0.name)" } + [closestID ?? ""]
        if key != coordinator.annotationKey {
            coordinator.annotationKey = key
            map.removeAnnotations(map.annotations.filter { $0 is MosqueAnnotation })
            map.addAnnotations(mosques.map { MosqueAnnotation(mosque: $0, isClosest: $0.id == closestID) })
        }

        if let focus, focus.key != coordinator.focusKey {
            coordinator.focusKey = focus.key
            apply(focus, to: map)
        }
    }

    private func apply(_ focus: MosqueMapFocus, to map: MKMapView) {
        switch focus {
        case .home(let center):
            map.setRegion(
                MKCoordinateRegion(center: center, latitudinalMeters: 8000, longitudinalMeters: 8000),
                animated: false
            )
        case .user(let user, let closest):
            let points = [MKMapPoint(user), MKMapPoint(closest)]
            let minimumSide = 1500 * MKMapPointsPerMeterAtLatitude(user.latitude)
            var rect = points.reduce(MKMapRect.null) {
                $0.union(MKMapRect(origin: $1, size: MKMapSize(width: 0, height: 0)))
            }
            rect = rect.insetBy(
                dx: -max(0, minimumSide - rect.width) / 2,
                dy: -max(0, minimumSide - rect.height) / 2
            )
            map.setVisibleMapRect(
                rect,
                edgePadding: UIEdgeInsets(top: 60, left: 50, bottom: 40, right: 50),
                animated: false
            )
        }
    }

    final class Coordinator: NSObject, MKMapViewDelegate {
        static let pinID = "mosque"

        var annotationKey: [String] = []
        var focusKey: String?
        private let selectedID: Binding<String?>

        init(selectedID: Binding<String?>) {
            self.selectedID = selectedID
        }

        func mapView(_ mapView: MKMapView, viewFor annotation: MKAnnotation) -> MKAnnotationView? {
            if let cluster = annotation as? MKClusterAnnotation {
                let view = mapView.dequeueReusableAnnotationView(
                    withIdentifier: MKMapViewDefaultClusterAnnotationViewReuseIdentifier,
                    for: cluster
                )
                (view as? MKMarkerAnnotationView)?.markerTintColor = .systemTeal
                return view
            }
            guard let mosque = annotation as? MosqueAnnotation else { return nil }
            let view = mapView.dequeueReusableAnnotationView(withIdentifier: Self.pinID, for: mosque)
            guard let marker = view as? MKMarkerAnnotationView else { return view }
            marker.markerTintColor = mosque.isClosest ? .systemOrange : .systemTeal
            marker.glyphImage = UIImage(systemName: mosque.isClosest ? "star.fill" : "moon.fill")
            // The closest mosque never hides inside a cluster.
            marker.clusteringIdentifier = mosque.isClosest ? nil : Self.pinID
            marker.displayPriority = mosque.isClosest ? .required : .defaultHigh
            return marker
        }

        func mapView(_ mapView: MKMapView, didSelect annotation: MKAnnotation) {
            if let cluster = annotation as? MKClusterAnnotation {
                let members = cluster.memberAnnotations
                    .compactMap { $0 as? MosqueAnnotation }
                    .sorted { $0.mosqueID < $1.mosqueID }
                guard let first = members.first else { return }
                guard members.allSatisfy(first.sharesAddress) else {
                    mapView.showAnnotations(cluster.memberAnnotations, animated: true)
                    return
                }
                selectNext(of: members, after: selectedID.wrappedValue)
                // Deselected so that the next tap on the same bubble registers.
                mapView.deselectAnnotation(cluster, animated: false)
            } else if let mosque = annotation as? MosqueAnnotation {
                let covered = mapView.annotations
                    .compactMap { $0 as? MosqueAnnotation }
                    .filter { $0 !== mosque && $0.sharesAddress(with: mosque) }
                    .sorted { $0.mosqueID < $1.mosqueID }
                guard mosque.isClosest, !covered.isEmpty else {
                    selectedID.wrappedValue = mosque.mosqueID
                    return
                }
                // The star covers the others at its address. With nothing picked, the card shows the star's.
                selectNext(of: [mosque] + covered, after: selectedID.wrappedValue ?? mosque.mosqueID)
                mapView.deselectAnnotation(mosque, animated: false)
            }
        }

        /// Mosques at one address never separate by zooming, so each tap picks the next one.
        private func selectNext(of members: [MosqueAnnotation], after id: String?) {
            let current = members.firstIndex { $0.mosqueID == id } ?? -1
            selectedID.wrappedValue = members[(current + 1) % members.count].mosqueID
        }

        func mapView(_ mapView: MKMapView, didDeselect annotation: MKAnnotation) {
            guard let id = (annotation as? MosqueAnnotation)?.mosqueID else { return }
            // Deferred: deselection can arrive while SwiftUI is updating the view. Another
            // pin may have been selected by then, so only clear the one that was deselected.
            Task { @MainActor in
                if self.selectedID.wrappedValue == id { self.selectedID.wrappedValue = nil }
            }
        }
    }
}
