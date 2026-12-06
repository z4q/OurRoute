import XCTest
@testable import OurRoute

final class ProfileAndCommandTests: XCTestCase {
    func testProfileIdentifierRemovesUnsafeCharacters() {
        XCTAssertEqual(VPNModel.safeProfileIdentifier("My VPN/../Home"), "My-VPN-..-Home")
        XCTAssertEqual(VPNModel.safeProfileIdentifier("../"), "WireGuard-profile")
        XCTAssertEqual(VPNModel.safeProfileIdentifier("  -._  "), "WireGuard-profile")
        XCTAssertEqual(VPNModel.safeProfileIdentifier("東京"), "WireGuard-profile")
        XCTAssertEqual(VPNModel.safeProfileIdentifier(String(repeating: "a", count: 80)).count, 64)
    }

    func testEndpointReadingAndMissingFile() throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: directory) }
        let file = directory.appendingPathComponent("profile.conf")
        try "[Peer]\nendpoint = vpn.example.com:51820\n".write(to: file, atomically: true, encoding: .utf8)
        XCTAssertEqual(VPNModel.wireGuardEndpoint(at: file), "vpn.example.com:51820")
        try "[Peer]\nEndpoint =   \n".write(to: file, atomically: true, encoding: .utf8)
        XCTAssertNil(VPNModel.wireGuardEndpoint(at: file))
        XCTAssertNil(VPNModel.wireGuardEndpoint(at: directory.appendingPathComponent("missing.conf")))
    }

    func testStatusParserTrimsLineEndingsFromProtectedGroups() {
        let result = VPNModel.parseEngineStatus("STATUS tunnel=1 interface=utun11 pf=enabled anchor=7102,7103\n")
        XCTAssertEqual(result["anchor"], "7102,7103")
        XCTAssertEqual(result["pf"], "enabled")
        XCTAssertEqual(result["interface"], "utun11")
        XCTAssertEqual(Set((result["anchor"] ?? "").split(separator: ",").map(String.init)), Set(["7102", "7103"]))
    }

    func testEngineVersionResetAndFutureUpdates() {
        func needs(_ version: Int?, _ generation: Int?, _ target: Int, _ targetGeneration: Int) -> Bool {
            VPNModel.isEngineUpdateNeeded(installedVersion: version, installedGeneration: generation,
                                          bundledVersion: target, bundledGeneration: targetGeneration)
        }
        XCTAssertTrue(needs(60, nil, 0, 2))
        XCTAssertFalse(needs(0, 2, 0, 2))
        XCTAssertTrue(needs(0, 2, 1, 2))
        XCTAssertFalse(needs(1, 2, 0, 2))
        XCTAssertFalse(needs(0, 3, 0, 2))
        XCTAssertTrue(needs(nil, nil, 0, 2))
    }

    func testShellQuotePreservesArgumentsWithoutExecutingThem() throws {
        let values = ["", "space and ' quote", "$(printf unsafe)", "line\nbreak", "a;echo unsafe"]
        for value in values {
            let process = Process()
            process.executableURL = URL(fileURLWithPath: "/bin/sh")
            process.arguments = ["-c", "printf '%s' " + VPNModel.shellQuote(value)]
            let output = Pipe()
            process.standardOutput = output
            try process.run()
            let data = output.fileHandleForReading.readDataToEndOfFile()
            process.waitUntilExit()
            XCTAssertEqual(process.terminationStatus, 0)
            XCTAssertEqual(String(data: data, encoding: .utf8), value)
        }
    }
}
