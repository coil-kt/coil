import Coil
import CoreGraphics
import Foundation
import Testing

// A 2 x 1 PNG with an opaque red pixel and a half-transparent green pixel.
private let png = "iVBORw0KGgoAAAANSUhEUgAAAAIAAAABCAYAAAD0In+KAAAAD0lEQVR4nGP4z8DwHwgbABB5A359Y87XAAAAAElFTkSuQmCC"
private let url = URL(string: "data:image/png;base64," + png)!

@Test @MainActor func loadImage() async throws {
    let loader = ImageLoader.shared
    let task = Task { try await loader.image(from: url) }
    let image = try await task.value
    #expect(image.size == CGSize(width: 2, height: 1))
    #if canImport(UIKit)
    let cgImage = try #require(image.cgImage)
    #else
    let cgImage = try #require(image.cgImage(forProposedRect: nil, context: nil, hints: nil))
    #endif
    let bytes = try #require(cgImage.dataProvider?.data)
    #expect(bytes as Data == Data([255, 0, 0, 255, 0, 128, 0, 128]))
}

@Test func resizeImage() async throws {
    var request = ImageRequest(url: url, size: CGSize(width: 8, height: 8))
    let fit = try await ImageLoader.shared.image(for: request)
    #expect(fit.size == CGSize(width: 8, height: 4))

    request.scale = .fill
    let fill = try await ImageLoader.shared.image(for: request)
    #expect(fill.size == CGSize(width: 16, height: 8))

    let original = try await ImageLoader.shared.image(from: url)
    #expect(original.size == CGSize(width: 2, height: 1))
}

@Test func invalidSize() async {
    let request = ImageRequest(url: url, size: .zero)
    await #expect(throws: ImageError.invalidSize) {
        try await ImageLoader.shared.image(for: request)
    }
}

@Test func invalidData() async {
    let invalid = URL(string: "data:image/png;base64,AAAA")!
    await #expect(throws: (any Error).self) {
        try await ImageLoader.shared.image(from: invalid)
    }
}

@Test func cancellation() async {
    let task = Task {
        withUnsafeCurrentTask { $0?.cancel() }
        _ = try await ImageLoader.shared.image(from: url)
    }
    await #expect(throws: CancellationError.self) {
        try await task.value
    }
}

@Test func useExportedBuilders() async throws {
    let loader = ImageLoader.makeBuilder().build()
    defer { loader.shutdown() }
    let request = try ImageRequest(url: url).makeBuilder()
        .size(width: 6, height: 6)
        .build()
    let image = try await loader.image(for: request)
    #expect(image.size == CGSize(width: 6, height: 3))
}
