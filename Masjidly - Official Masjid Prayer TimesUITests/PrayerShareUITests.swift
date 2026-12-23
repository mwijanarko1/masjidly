import XCTest

final class PrayerShareUITests: XCTestCase {
    @MainActor
    func testHomeShareOpensSystemShareSheet() {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = [
            "-AppleLanguages", "(en)",
            "-appLanguage", "english",
            "-hasCompletedOnboarding", "YES",
            "-hasCompletedPrayerFocusOnboarding", "YES",
            "-hasCompletedEnjoymentReviewFlow", "YES",
            "-hideQiblaCompass", "YES"
        ]
        app.launch()

        let whatsNew = app.buttons["Continue"]
        if whatsNew.waitForExistence(timeout: 4) { whatsNew.tap() }
        let updateLater = app.alerts.buttons["Later"]
        if updateLater.exists { updateLater.tap() }

        let menu = app.buttons["Home.MenuButton"].firstMatch
        XCTAssertTrue(menu.wait(for: \.isHittable, toEqual: true, timeout: 15), "Home did not load")
        XCTAssertEqual(menu.label, "Menu")

        let fajr = app.buttons.matching(NSPredicate(
            format: "identifier == %@ OR label BEGINSWITH %@", "PrayerShortcut.Fajr", "Fajr,"
        )).firstMatch
        XCTAssertTrue(fajr.waitForExistence(timeout: 15), "Home did not load prayer times")

        let elements = app.descendants(matching: .any)
        let share = elements.matching(NSPredicate(
            format: "identifier == %@ OR label == %@", "sharePrayerTimesButton", "Share prayer times"
        )).firstMatch
        let compare = elements.matching(NSPredicate(
            format: "identifier == %@ OR label == %@", "Home.CompareButton", "Compare masjid times"
        )).firstMatch
        let settings = elements.matching(NSPredicate(format: "label == %@", "Settings")).firstMatch

        XCTAssertFalse(share.exists, "Share should only appear in the menu")
        XCTAssertFalse(compare.exists, "Compare should only appear in the menu")
        XCTAssertFalse(settings.exists, "Settings should only appear in the menu")
        attachScreenshot(named: "ios-home")

        menu.tap()
        XCTAssertTrue(share.wait(for: \.isHittable, toEqual: true, timeout: 5), "The menu is missing Share prayer times")
        XCTAssertTrue(compare.wait(for: \.isHittable, toEqual: true, timeout: 5), "The menu is missing Compare masjid times")
        XCTAssertTrue(settings.wait(for: \.isHittable, toEqual: true, timeout: 5), "The menu is missing Settings")
        attachScreenshot(named: "ios-home-menu")
        compare.tap()

        let closeCompare = app.buttons["Compare.Close"]
        XCTAssertTrue(closeCompare.wait(for: \.isHittable, toEqual: true, timeout: 5), "Compare did not open")
        closeCompare.tap()
        XCTAssertTrue(menu.wait(for: \.isHittable, toEqual: true, timeout: 5), "Home did not return after closing Compare")

        let close = app.buttons["header.closeButton"].firstMatch
        XCTAssertFalse(close.exists && close.isHittable)
        menu.tap()
        XCTAssertTrue(share.wait(for: \.isHittable, toEqual: true, timeout: 5), "Share was unavailable after returning Home")
        share.tap()

        let preview = app.descendants(matching: .any)
            .matching(NSPredicate(format: "label BEGINSWITH %@", "PNG Image"))
            .firstMatch
        XCTAssertTrue(preview.waitForExistence(timeout: 10), "The system share sheet did not show a PNG")
        XCTAssertTrue(close.wait(for: \.isHittable, toEqual: true, timeout: 5), "The share sheet did not become interactive")
        attachScreenshot(named: "ios-share-sheet")
        close.tap()
    }

    @MainActor
    private func attachScreenshot(named name: String) {
        let attachment = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}
