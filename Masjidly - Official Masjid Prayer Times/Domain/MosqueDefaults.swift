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
        normalizedCountryGroupingKey(mosque.countryCode ?? "")
    }

    /// Canonical country grouping key: trimmed/uppercased, with blank and the
    /// literal sentinel all mapping to lowercase `unknown` (the form
    /// `countryGroupingKey(for:)` emits for mosques without a country code).
    static func normalizedCountryGroupingKey(_ key: String) -> String {
        let trimmed = key.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty || trimmed.uppercased() == "UNKNOWN" { return "unknown" }
        return trimmed.uppercased()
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
        let normalized = normalizedCountryGroupingKey(key)
        return visibleMosques(mosques).filter { countryGroupingKey(for: $0) == normalized }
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
        // Pass 2: labels that still collide after the country-name suffix (e.g. two
        // groups sharing a country name) fall back to the country code, then to the
        // grouping key itself, so every option label stays distinct.
        var labels = Dictionary(uniqueKeysWithValues: grouped.keys.map { ($0, displayLabel(for: $0)) })
        // Loop until no duplicates remain (bounded): a fallback label can itself
        // collide with another city's literal name, needing a further pass.
        for pass in 0..<max(2, grouped.count) {
            let labelCounts = Dictionary(grouping: labels.values, by: { $0.lowercased() }).mapValues(\.count)
            var changed = false
            for key in grouped.keys where labelCounts[labels[key]!.lowercased(), default: 0] > 1 {
                let mosque = grouped[key]!.first
                let code = mosque?.countryCode?.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
                let fallback: String
                if pass == 0, let code, !code.isEmpty, !labels[key]!.contains(code) {
                    fallback = "\(labels[key]!) · \(code)"
                } else {
                    fallback = "\(labels[key]!) · \(key)"
                }
                if fallback != labels[key] { labels[key] = fallback; changed = true }
            }
            if !changed { break }
        }
        let keys = grouped.keys.sorted { lhs, rhs in
            let order = labels[lhs]!.localizedCaseInsensitiveCompare(labels[rhs]!)
            return order == .orderedAscending || (order == .orderedSame && lhs < rhs)
        }
        return keys.map { key in (key, labels[key]!) }
    }

    static func mosques(inCityGroupingKey key: String, mosques: [Mosque]) -> [Mosque] {
        let visible = visibleMosques(mosques)
        // Exact group membership first: picker option IDs are current keys, and a
        // no-country group's key (`slug:<city>`) must return only its own mosques,
        // never the legacy match-all fallback across countries.
        let exact = visible.filter { $0.cityGroupingKey == key }
        if !exact.isEmpty { return exact }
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
        var explicitScope = false
        if let countryKey, !countryKey.isEmpty {
            explicitScope = true
            let normalized = normalizedCountryGroupingKey(countryKey)
            scoped = visible.filter { countryGroupingKey(for: $0) == normalized }
        } else {
            scoped = visible
        }
        // With an explicit country scope, an exact match inside that scope is a
        // current picker ID and wins. This matters in the `unknown` scope, which
        // contains both blank-code rows (`slug:<city>`) and literal-`unknown`-code
        // rows (`slug:UNKNOWN:<city>`): legacy candidate counting would see two
        // candidates for `slug:<city>` and wrongly drop a still-valid selection.
        if explicitScope, scoped.contains(where: { $0.cityGroupingKey == key }) {
            return key
        }
        // Unscoped, current-format keys match themselves. Legacy-form keys must NOT
        // take this shortcut: a legacy `slug:<city>` is textually identical to the
        // current key of a no-country mosque with that slug, so an exact match
        // could silently return the blank-country group instead of the user's group.
        if !isLegacyCityKey(key), scoped.contains(where: { $0.cityGroupingKey == key }) {
            return key
        }
        guard isLegacyCityKey(key) else { return nil }
        let candidates = scoped.filter { legacyCityKey(for: $0) == key }
        let keys = Set(candidates.map(\.cityGroupingKey))
        return keys.count == 1 ? keys.first : nil
    }

    /// The legacy (pre-country-scope) grouping key a mosque would have produced:
    /// `slug:<citySlug>` when it has a slug, else `name:<label>`. Derived from the
    /// mosque's own fields so labels containing colons still match.
    private static func legacyCityKey(for mosque: Mosque) -> String {
        if let slug = mosque.citySlug, !slug.isEmpty {
            return "slug:\(slug)"
        }
        let label = mosque.cityName ?? mosque.cityDisplayName
        return "name:\(label.lowercased())"
    }

    private static func matchesLegacyCityKey(_ mosque: Mosque, _ key: String) -> Bool {
        legacyCityKey(for: mosque) == key
    }

    /// Legacy keys carry no country segment: `slug:<citySlug>`, or `name:<label>`
    /// where the label is not preceded by a country scope (`name:<CC>:<label>`).
    /// City slugs never contain `:`, but name labels may, so for `name:` keys only
    /// a leading country scope marks the current format: a two-letter uppercase
    /// code, or the `UNKNOWN` sentinel emitted for `countryCode == "unknown"`.
    private static func isLegacyCityKey(_ key: String) -> Bool {
        if key.hasPrefix("slug:") {
            return !key.dropFirst("slug:".count).contains(":")
        }
        if key.hasPrefix("name:") {
            let rest = key.dropFirst("name:".count)
            if rest.hasPrefix("UNKNOWN:") { return false }
            let scope = rest.prefix(3)
            let isScoped = scope.count == 3 && scope.last == ":"
                && scope.prefix(2).allSatisfy { $0.isLetter && $0.isUppercase }
            return !isScoped
        }
        return false
    }

    private static func cityLabel(for key: String, grouped: [String: [Mosque]]) -> String {
        grouped[key]?.first?.cityName
            ?? grouped[key]?.first?.cityDisplayName
            ?? key
    }
}
