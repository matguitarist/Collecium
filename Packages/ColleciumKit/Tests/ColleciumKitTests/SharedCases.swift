import Foundation

/// The files in shared/, which the Kotlin tests read too.
enum Shared {
    static let folder = URL(filePath: #filePath).deletingLastPathComponent().appending(path: "../../../../shared").standardized

    static func data(_ path: String) throws -> Data { try Data(contentsOf: folder.appending(path: path)) }
    static func json<T: Decodable>(_ path: String) throws -> T { try JSONDecoder().decode(T.self, from: data(path)) }

    /// A folder of its own for each test.
    static func scratch() -> URL { FileManager.default.temporaryDirectory.appending(path: "ColleciumKitTests-\(UUID().uuidString)") }
}
