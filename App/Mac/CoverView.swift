import AppShellDesign
import ColleciumKit
import SwiftUI

/// A cover in its own shape, or its platform's tile until there is one.
struct CoverView: View {
    let name: String?
    let platform: String?
    let maxPixels: Int
    @Environment(\.covers) private var covers
    @State private var image: CGImage?

    var body: some View {
        ZStack {
            if let image {
                Image(decorative: image, scale: 2).resizable().scaledToFit()
                    .clipShape(.rect(cornerRadius: Space.xs))
                    .overlay { RoundedRectangle(cornerRadius: Space.xs).strokeBorder(.primary.opacity(0.12), lineWidth: 0.5) } // grid: ok a hairline
            } else {
                RoundedRectangle(cornerRadius: Space.xs).fill(.quaternary.opacity(0.6)).aspectRatio(1, contentMode: .fit)
                    .overlay { GeometryReader { box in PlatformTile(platform ?? "", size: box.size.width * 0.45).frame(width: box.size.width, height: box.size.height) } }
            }
        }
        .accessibilityHidden(true)
        .task(id: name) {
            guard let name else { return image = nil }
            let key = "\(name)@\(maxPixels)" as NSString
            if let kept = Self.memory.object(forKey: key) { return image = kept }
            image = nil
            guard let read = await covers?.image(name, maxPixels: maxPixels), !Task.isCancelled else { return }
            Self.memory.setObject(read, forKey: key, cost: read.bytesPerRow * read.height)
            image = read
        }
    }

    private static let memory: NSCache<NSString, CGImage> = {
        let cache = NSCache<NSString, CGImage>()
        cache.totalCostLimit = 256 * 1024 * 1024
        return cache
    }()
}

/// A platform's two letters on its color, as on the phone.
struct PlatformTile: View {
    let name: String
    var size: CGFloat

    init(_ name: String, size: CGFloat = 20) {
        self.name = name
        self.size = size
    }

    var body: some View {
        let platform = Platform.named(name)
        let ink: Color = platform?.inkIsWhite ?? true ? .white : .black
        Text(verbatim: platform?.symbol ?? (name.isEmpty ? "?" : String(name.prefix(2))))
            .font(.system(size: size * 0.5, weight: .bold)).foregroundStyle(ink)
            .frame(width: size, height: size)
            .background(Color(hex: platform?.color ?? 0x5C5A57), in: .rect(cornerRadius: size * 0.22))
            .accessibilityHidden(true)
    }
}

nonisolated func platformLabel(_ name: String) -> String {
    name.isEmpty ? String(localized: "No Platform") : Platform.named(name)?.label ?? name
}

extension Completeness {
    var name: LocalizedStringKey {
        switch self {
        case .loose: "Loose"
        case .complete: "Complete"
        case .new: "New"
        case .digital: "Digital"
        }
    }
}

nonisolated extension Money {
    /// For a total, where cents say nothing.
    func rounded(_ locale: Locale) -> String {
        amount.formatted(.currency(code: currency).presentation(.narrow).precision(.fractionLength(0)).locale(locale))
    }
}
