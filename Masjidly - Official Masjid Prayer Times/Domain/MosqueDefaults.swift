import Foundation

enum MosqueDefaults {
    static let defaultSlug = "muslim-welfare-house"

    static func visibleMosques(_ all: [Mosque]) -> [Mosque] {
        all.filter { !$0.isHiddenResolved }.sorted { $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending }
    }

    static func resolveSelectedMosque(mosques: [Mosque], selectedId: String?, selectedSlug: String?) -> Mosque? {
        let visible = visibleMosques(mosques)
        guard !visible.isEmpty else { return nil }
        if let id = selectedId, let m = visible.first(where: { $0.id == id }) {
            return m
        }
        if let slug = selectedSlug, let m = visible.first(where: { $0.slug == slug }) {
            return m
        }
        return visible.first(where: { $0.slug == defaultSlug }) ?? visible[0]
    }

    // MARK: - Country

    /// Stable key for grouping mosques by country.
    static func countryGroupingKey(for mosque: Mosque) -> String {
        let code = mosque.countryCode?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return code.isEmpty ? "unknown" : code.uppercased()
    }

    /// Distinct countries for pickers (sorted by display label).
    static func countryOptions(from mosques: [Mosque]) -> [(key: String, label: String)] {
        let visible = visibleMosques(mosques)
        let grouped = Dictionary(grouping: visible, by: { countryGroupingKey(for: $0) })
        let keys = grouped.keys.sorted { lhs, rhs in
            countryLabel(for: lhs, grouped: grouped)
                .localizedCaseInsensitiveCompare(countryLabel(for: rhs, grouped: grouped)) == .orderedAscending
        }
        return keys.map { key in (key, countryLabel(for: key, grouped: grouped)) }
    }

    /// Filter mosques to those belonging to the given country grouping key.
    static func mosques(inCountryGroupingKey key: String, mosques: [Mosque]) -> [Mosque] {
        visibleMosques(mosques).filter { countryGroupingKey(for: $0) == key }
    }

    private static func countryLabel(for key: String, grouped: [String: [Mosque]]) -> String {
        grouped[key]?.first?.countryName
            ?? grouped[key]?.first?.countryCode
            ?? key
    }

    // MARK: - City

    /// Distinct cities for settings / onboarding pickers (sorted by display label).
    /// When `countryKey` is non-nil, only mosques within that country are considered.
    static func cityOptions(from mosques: [Mosque], countryKey: String? = nil) -> [(key: String, label: String)] {
        let filtered: [Mosque]
        if let countryKey, !countryKey.isEmpty {
            filtered = Self.mosques(inCountryGroupingKey: countryKey, mosques: mosques)
        } else {
            filtered = visibleMosques(mosques)
        }
        guard !filtered.isEmpty else { return [] }
        let grouped = Dictionary(grouping: filtered, by: { $0.cityGroupingKey })
        // Same-named cities in different countries (e.g. Nottingham GB/US) get a
        // country suffix so unfiltered pickers can tell the groups apart.
        let baseLabels = grouped.keys.map { cityLabel(for: $0, grouped: grouped) }
        let counts = Dictionary(grouping: baseLabels, by: { $0.lowercased() }).mapValues(\.count)
        func displayLabel(for key: String) -> String {
            let base = cityLabel(for: key, grouped: grouped)
            guard counts[base.lowercased(), default: 0] > 1,
                  let mosque = grouped[key]?.first else { return base }
            let country = mosque.countryName?.trimmingCharacters(in: .whitespacesAndNewlines)
            let code = mosque.countryCode?.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
            let suffix = (country?.isEmpty == false ? country : nil)
                ?? (code?.isEmpty == false ? code : nil)
            return suffix.map { "\(base) (\($0))" } ?? base
        }
        let keys = grouped.keys.sorted { lhs, rhs in
            displayLabel(for: lhs)
                .localizedCaseInsensitiveCompare(displayLabel(for: rhs)) == .orderedAscending
        }
        return keys.map { key in (key, displayLabel(for: key)) }
    }

    static func mosques(inCityGroupingKey key: String, mosques: [Mosque]) -> [Mosque] {
        let visible = visibleMosques(mosques)
        if let resolved = resolvedCityGroupingKey(key, mosques: visible) {
            return visible.filter { $0.cityGroupingKey == resolved }
        }
        // Unresolved legacy key in an unscoped list (same city slug in several
        // countries): preserve the pre-fix behaviour of matching every mosque
        // whose slug/name the legacy key named. Country-scoped callers resolve
        // the key to a single country via `resolvedCityGroupingKey(_:countryKey:mosques:)`.
        return visible.filter { matchesLegacyCityKey($0, key) }
    }

    /// Resolves a stored city grouping key to a current `Mosque.cityGroupingKey`.
    /// Current keys match themselves. Legacy keys (`slug:<city>` / `name:<label>`,
    /// written before keys gained a country scope) are matched against the slug or
    /// name they named; when `countryKey` is given that scope disambiguates, otherwise
    /// the match must be unique across `mosques`.
    static func resolvedCityGroupingKey(
        _ key: String,
        countryKey: String? = nil,
        mosques: [Mosque]
    ) -> String? {
        let visible = visibleMosques(mosques)
        let scoped: [Mosque]
        if let countryKey, !countryKey.isEmpty {
            scoped = visible.filter { countryGroupingKey(for: $0) == countryKey.uppercased() }
        } else {
            scoped = visible
        }
        if scoped.contains(where: { $0.cityGroupingKey == key }) {
            return key
        }
        guard isLegacyCityKey(key) else { return nil }
        let candidates = scoped.filter { matchesLegacyCityKey($0, key) }
        let keys = Set(candidates.map(\.cityGroupingKey))
        return keys.count == 1 ? keys.first : nil
    }

    /// Legacy keys carry no country segment: `slug:<citySlug>` or `name:<label>`.
    private static func isLegacyCityKey(_ key: String) -> Bool {
        if key.hasPrefix("slug:") {
            return !key.dropFirst("slug:".count).contains(":")
        }
        if key.hasPrefix("name:") {
            return !key.dropFirst("name:".count).contains(":")
        }
        return false
    }

    private static func matchesLegacyCityKey(_ mosque: Mosque, _ key: String) -> Bool {
        if key.hasPrefix("slug:") {
            guard let slug = mosque.citySlug, !slug.isEmpty else { return false }
            return "slug:\(slug)" == key
        }
        if key.hasPrefix("name:") {
            guard mosque.citySlug == nil || mosque.citySlug?.isEmpty == true else { return false }
            let label = mosque.cityName ?? mosque.cityDisplayName
            return "name:\(label.lowercased())" == key
        }
        return false
    }

    private static func cityLabel(for key: String, grouped: [String: [Mosque]]) -> String {
        grouped[key]?.first?.cityName
            ?? grouped[key]?.first?.cityDisplayName
            ?? key
    }
}
