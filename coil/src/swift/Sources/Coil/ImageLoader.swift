@_spi(coil3$annotation$InternalCoilApi) import CoilCore
import CoilSingleton
import Foundation
import KotlinRuntimeSupport

#if canImport(UIKit)
import UIKit
public typealias PlatformImage = UIImage
#else
import AppKit
public typealias PlatformImage = NSImage
#endif

/// Access Coil's shared loader or configure a separate one with `makeBuilder()`.
public struct ImageLoader: Sendable {
    public static let shared = ImageLoader()

    private init() {}

    /// Resolve the Kotlin singleton in the calling task. Its exported protocol isn't Sendable.
    public var loader: any CoilCore.ImageLoader {
        SingletonImageLoader.shared.get(context: PlatformContext.Companion.shared.INSTANCE)
    }

    public func image(from url: URL) async throws -> PlatformImage {
        try await loader.image(from: url)
    }

    public func image(for request: ImageRequest) async throws -> PlatformImage {
        try await loader.image(for: request)
    }

    public func image(for request: CoilCore.request.ImageRequest) async throws -> PlatformImage {
        try await loader.image(for: request)
    }

    public static func makeBuilder() -> CoilCore.ImageLoader.Builder {
        CoilCore.ImageLoader.Builder(context: PlatformContext.Companion.shared.INSTANCE)
    }
}

extension CoilCore.ImageLoader {
    /// Loads an image from a network, file, or data URL.
    public func image(from url: URL) async throws -> PlatformImage {
        try await image(for: ImageRequest(url: url))
    }

    /// Loads and scales an image. Cancelling the calling task cancels the request.
    public func image(for request: ImageRequest) async throws -> PlatformImage {
        try Task.checkCancellation()
        return try await image(for: request.makeBuilder().build())
    }

    /// Executes a fully configured Coil request and returns its native image.
    public func image(for request: CoilCore.request.ImageRequest) async throws -> PlatformImage {
        try Task.checkCancellation()
        let result = try await execute(request: request)
        try Task.checkCancellation()
        if let failure = result as? CoilCore.request.ErrorResult {
            throw KotlinError(wrapped: failure.throwable)
        }
        guard let image = result.image else { throw ImageError.invalidImage }
        return try image.platformImage()
    }
}

extension CoilCore.Image {
    public func platformImage() throws -> PlatformImage {
        let width = Int(self.width)
        guard let provider = CGDataProvider(data: try rgbaPixels()),
              let image = CGImage(
                  width: width, height: Int(self.height),
                  bitsPerComponent: 8, bitsPerPixel: 32, bytesPerRow: width * 4,
                  space: CGColorSpaceCreateDeviceRGB(),
                  bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.premultipliedLast.rawValue),
                  provider: provider, decode: nil, shouldInterpolate: true, intent: .defaultIntent
              ) else {
            throw ImageError.invalidImage
        }
        #if canImport(UIKit)
        return UIImage(cgImage: image)
        #else
        return NSImage(cgImage: image, size: .zero)
        #endif
    }
}

public enum ImageError: Error {
    case invalidSize
    case invalidImage
}
