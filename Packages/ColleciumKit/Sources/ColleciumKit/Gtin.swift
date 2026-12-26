/// The number under a retail barcode: UPC-A, EAN-13, EAN-8 or GTIN-14. AndroidLib's Gtin, in Swift.
public enum Gtin {
    /// Its digits, or nil when the count or the check digit is wrong. A 13-digit code that starts with 0 is its
    /// 12-digit UPC, so both spellings are one code.
    public static func normalized(_ text: String) -> String? {
        let digits = text.filter { ("0"..."9").contains($0) }
        guard [8, 12, 13, 14].contains(digits.count), let check = digits.last?.wholeNumberValue else { return nil }
        // From the right, weights 3, 1, 3, …
        let sum = digits.dropLast().reversed().enumerated().reduce(0) { $0 + ($1.element.wholeNumberValue ?? 0) * ($1.offset % 2 == 0 ? 3 : 1) }
        guard (10 - sum % 10) % 10 == check else { return nil }
        return digits.count == 13 && digits.hasPrefix("0") ? String(digits.dropFirst()) : digits
    }
}
