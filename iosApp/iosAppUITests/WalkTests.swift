import XCTest

/// Walks OpenPost on the simulator by its test tags, against the local dev server (README, «iOS»).
/// Run by e2e/ios.sh, which passes the links and checks the results on the server.
final class WalkTests: XCTestCase {
    let app = XCUIApplication()
    private var environment: [String: String] { ProcessInfo.processInfo.environment }

    override func setUp() {
        continueAfterFailure = false
    }

    // MARK: helpers

    private func el(_ tag: String) -> XCUIElement {
        app.descendants(matching: .any).matching(identifier: tag).firstMatch
    }

    private func prefixed(_ prefix: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "identifier BEGINSWITH %@", prefix)).firstMatch
    }

    @discardableResult
    private func wait(_ element: XCUIElement, _ seconds: TimeInterval = 40, file: StaticString = #filePath, line: UInt = #line) -> XCUIElement {
        if !element.waitForExistence(timeout: seconds) {
            shot("fail-\(line)")
            print(app.debugDescription)
            XCTFail("no element \(element)", file: file, line: line)
        }
        return element
    }

    private func tap(_ tag: String, file: StaticString = #filePath, line: UInt = #line) {
        let element = wait(el(tag), file: file, line: line)
        var swipes = 0
        while !element.isHittable && swipes < 4 {
            app.swipeUp()
            swipes += 1
        }
        element.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
        sleep(1)
    }

    private func write(_ tag: String, _ text: String) {
        tap(tag)
        app.typeText(text)
        sleep(1)
    }

    private func shot(_ name: String) {
        let folder = environment["SHOTS"] ?? NSTemporaryDirectory()
        try? FileManager.default.createDirectory(atPath: folder, withIntermediateDirectories: true)
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: "\(folder)/\(name).png"))
    }

    private func link(_ key: String, file: StaticString = #filePath, line: UInt = #line) {
        guard let text = environment[key], let url = URL(string: text) else {
            return XCTFail("no link \(key)", file: file, line: line)
        }
        app.open(url)
        sleep(4)
    }

    /// iOS offers to keep a typed password; that sheet belongs to the system.
    private func refuseToSavePassword() {
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        for owner in [app, springboard] {
            for title in ["Not Now", "Не сейчас"] where owner.buttons[title].waitForExistence(timeout: 2) {
                owner.buttons[title].tap()
                return
            }
        }
    }

    private func clock() -> String { wait(el("op:editor:time")).label }

    private func drag(_ element: XCUIElement, _ from: CGVector, _ to: CGVector) {
        element.coordinate(withNormalizedOffset: from)
            .press(forDuration: 0.1, thenDragTo: element.coordinate(withNormalizedOffset: to))
        sleep(2)
    }

    // MARK: the walk, in this order

    func test1SignIn() {
        app.launch()
        wait(el("op:connect:login"), 90)
        shot("01-clean-start")
        tap("op:seg:password")
        XCTAssertTrue((wait(el("op:connect:server")).value as? String ?? el("op:connect:server").label).contains("localhost:17280"))
        write("op:connect:email", "anna@example.com")
        write("op:connect:password", "anna-dev-2026")
        let started = Date()
        tap("op:connect:login")
        refuseToSavePassword()
        wait(el("op:tab:Review"), 180)
        print("RESULT sign-in with captcha: \(Int(Date().timeIntervalSince(started))) s")
        shot("02-signed-in")
    }

    func test2ReviewAndEditor() {
        app.launch()
        wait(el("op:tab:Review"), 60)
        tap("op:tab:Review")
        tap("op:f:video")
        let card = wait(prefixed("op:queue:"))
        shot("03-review")
        card.coordinate(withNormalizedOffset: CGVector(dx: 0.2, dy: 0.2)).tap()
        wait(el("op:key:link"))
        shot("04-publication")
        tap("op:open-edits")
        wait(el("op:editor:time"))
        sleep(6)
        let before = clock()
        XCTAssertTrue(before.hasSuffix("00:15"), "duration: \(before)")
        tap("op:editor:play")
        sleep(3)
        let playing = clock()
        XCTAssertNotEqual(playing, before, "does not play")
        shot("05-editor-playing")
        tap("op:editor:play")
        let paused = clock()
        drag(wait(el("op:editor:timeline")), CGVector(dx: 0.2, dy: 0.5), CGVector(dx: 0.9, dy: 0.5))
        let sought = clock()
        XCTAssertNotEqual(sought, paused, "the timeline drag does not seek")
        shot("06-editor-seek")
        print("RESULT player: \(before) → \(playing) → \(sought)")
        tap("op:editor:close")
        wait(el("op:key:link"))
        shot("07-after-done")

        // The place survives a restart, and so does the sign-in (Keychain).
        XCUIDevice.shared.press(.home)
        sleep(2)
        app.terminate()
        app.launch()
        wait(el("op:key:link"), 60)
        shot("08-after-restart")
    }

    func test3Screens() {
        app.launch()
        for (name, tag) in [("home", "op:tile:waiting"), ("tasks", "op:new-task"), ("content", "op:view:week"), ("media", "op:upload"),
                            ("more", "op:more:media"), ("summary", "op:seg:summary"), ("notifications", "op:f:all")] {
            link("LINK_\(name.uppercased())")
            wait(el(tag))
            sleep(2)
            shot("screen-\(name)")
        }
    }

    func test4ApproveByLink() {
        app.launch()
        link("LINK_APPROVE")
        shot("09-before-approve")
        tap("op:approve")
        sleep(4)
        shot("10-approved")
    }

    func test5EditWithArea() {
        app.launch()
        link("LINK_EDIT")
        wait(el("op:editor:time"))
        sleep(6)
        XCTAssertTrue(clock().hasPrefix("00:03"), "opened at t=3: \(clock())")
        tap("op:editor:tool-note")
        write("op:editor:text", "iOS area")
        tap("op:editor:area")
        drag(wait(el("op:editor:frame")), CGVector(dx: 0.3, dy: 0.3), CGVector(dx: 0.6, dy: 0.5))
        shot("11-editor-area")
        tap("op:editor:hint-done")
        tap("op:editor:save")
        sleep(4)
        shot("12-editor-saved")
        tap("op:editor:close")
        wait(el("op:key:link"))
    }

    func test6PictureMark() {
        app.launch()
        link("LINK_MARKS")
        let picture = wait(el("op:marks:picture"))
        sleep(4)
        picture.coordinate(withNormalizedOffset: CGVector(dx: 0.25, dy: 0.25)).tap()
        sleep(2)
        write("op:marks:text", "iOS mark")
        tap("op:marks:save")
        sleep(4)
        shot("13-photo-mark")
    }

    func test7PairByQrLink() {
        app.launch()
        link("LINK_PAIR")
        wait(el("op:connect:code"))
        shot("14-pair-confirm")
        tap("op:connect:login")
        sleep(8)
        link("LINK_CONNECTIONS")
        wait(el("op:add-connection"))
        let rows = app.descendants(matching: .any).matching(NSPredicate(format: "identifier BEGINSWITH %@", "op:connection:"))
        let ids = Set((0..<rows.count).map { rows.element(boundBy: $0).identifier })
        XCTAssertEqual(ids.count, 2, "connections: \(ids)")
        shot("15-connections-two")
    }

    func test8UploadFromPhotos() {
        app.launch()
        link("LINK_MEDIA")
        tap("op:upload")
        sleep(5)
        shot("16-photo-picker")
        // The system picker: its first photo.
        let photo = app.scrollViews.images.firstMatch
        wait(photo, 20)
        photo.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
        sleep(10)
        shot("17-uploaded")
    }
}
