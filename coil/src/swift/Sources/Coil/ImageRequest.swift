import CoilCore
import Foundation

/// An image to load and its target size in pixels.
public struct ImageRequest: Sendable, Hashable {
    public enum Scale: Sendable {
        /// Keep the whole image inside the target size.
        case fit
        /// Cover the target size without cropping the result.
        case fill
    }

    public var url: URL
    /// Leave this unset to request the original size, subject to Coil's bitmap size limit.
    public var size: CGSize?
    public var scale: Scale

    public init(url: URL, size: CGSize? = nil, scale: Scale = .fit) {
        self.url = url
        self.size = size
        self.scale = scale
    }

    /// Customize the underlying Coil request before calling `build()`.
    public func makeBuilder() throws -> CoilCore.request.ImageRequest.Builder {
        let context = PlatformContext.Companion.shared.INSTANCE
        let builder = CoilCore.request.ImageRequest.Builder(context: context)
            .data(data: url.absoluteString)
        if let size {
            let width = try dimension(size.width)
            let height = try dimension(size.height)
            _ = builder.size(width: width, height: height)
                .scale(scale: scale == .fill ? .FILL : .FIT)
                // An upscaled image is unsampled and could otherwise satisfy an original-size request.
                .memoryCacheKeyExtra(key: "coil#swiftSize", value: "\(width)x\(height)")
        }
        return builder
    }

    private func dimension(_ value: CGFloat) throws -> Int32 {
        guard let pixels = Int32(exactly: value.rounded(.up)), pixels > 0 else {
            throw ImageError.invalidSize
        }
        return pixels
    }
}
