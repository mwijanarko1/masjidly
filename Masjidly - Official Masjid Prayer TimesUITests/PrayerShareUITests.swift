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

        XCTAssertTrue(app.buttons["Settings"].firstMatch.waitForExistence(timeout: 15), "Home did not load")
        let share = app.buttons["sharePrayerTimesButton"]
        XCTAssertTrue(share.waitForExistence(timeout: 15), "Home is missing the prayer-times share button")
        let close = app.buttons["header.closeButton"].firstMatch
        XCTAssertFalse(close.exists && close.isHittable)
        attachScreenshot(named: "ios-home")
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
