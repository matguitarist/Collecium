import Foundation

/// A title as it's compared: no accents, case, punctuation, or article in front. "Legend of Zelda, The" is
/// "The Legend of Zelda", and a slash or "&" is "and". Held to shared/title-keys.json, with the Kotlin side.
public enum TitleKey {
    public static func of(_ title: String) -> String {
        var words = ""
        for scalar in title.lowercased().decomposedStringWithCompatibilityMapping.unicodeScalars {
            if scalar == "/" || scalar == "&" { words += " and " } else if !scalar.isMark { words.unicodeScalars.append(scalar) }
        }
        var rest = Substring(words).drop { $0.isWhitespace }
        if let article = ["the ", "a ", "an "].first(where: rest.hasPrefix) { rest = rest.dropFirst(article.count) }
        var key = String.UnicodeScalarView()
        while let scalar = rest.unicodeScalars.first {
            let after = ", the"
            if rest.hasPrefix(after), !(rest.dropFirst(after.count).first.map { $0.isLetter || $0.isNumber } ?? false) {
                rest = rest.dropFirst(after.count)
                continue
            }
            if scalar.isLetterOrNumber { key.append(scalar) }
            rest.unicodeScalars.removeFirst()
        }
        return String(key)
    }

    /// Without what's in square brackets, which some lists use for the edition.
    public static func bare(_ title: String) -> String {
        var rest = title
        while let open = rest.firstIndex(of: "["), let close = rest[open...].firstIndex(of: "]") {
            rest.replaceSubrange(open...close, with: " ")
        }
        return of(rest)
    }
}

extension Unicode.Scalar {
    var isMark: Bool {
        switch properties.generalCategory {
        case .nonspacingMark, .spacingMark, .enclosingMark: true
        default: false
        }
    }

    var isLetterOrNumber: Bool {
        switch properties.generalCategory {
        case .uppercaseLetter, .lowercaseLetter, .titlecaseLetter, .modifierLetter, .otherLetter, .decimalNumber, .letterNumber, .otherNumber: true
        default: false
        }
    }
}
