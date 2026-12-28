import Foundation

/// Split mono Int16 audio near a quiet gap. The next piece begins at this exact sample.
public enum VoiceWave {
    public static let rate = 16000
    public static let maxSamples = 300 * rate
    public static func split(_ pcm: Data, more: Bool) -> Int {
        let total = min(pcm.count / 2, maxSamples)
        guard more && total == maxSamples else { return total }
        let unit = rate / 20
        var best = total
        var lowest = Int.max
        pcm.withUnsafeBytes { (bytes: UnsafeRawBufferPointer) in
            for end in stride(from: total, to: total - 4 * rate, by: -unit) {
                var peak = 0
                for i in (end-unit)..<end {
                    let sample = Int16(littleEndian: bytes.loadUnaligned(fromByteOffset: i * 2, as: Int16.self))
                    peak = max(peak, abs(Int(sample)))
                }
                if peak < lowest { lowest = peak; best = end - unit / 2 }
            }
        }
        return best
    }

    public static func encode(_ pcm: Data) throws -> Data {
        guard pcm.count > 0, pcm.count <= maxSamples * 2, pcm.count % 2 == 0 else { throw WaveError.invalidSize }
        var output = Data(capacity: pcm.count + 44)
        func integer<T: FixedWidthInteger>(_ n: T) {
            withUnsafeBytes(of: n.littleEndian) { output.append(contentsOf: $0) }
        }
        output.append(contentsOf: "RIFF".utf8)
        integer(UInt32(pcm.count + 36))
        output.append(contentsOf: "WAVEfmt ".utf8)
        integer(UInt32(16)); integer(UInt16(1)); integer(UInt16(1))
        integer(UInt32(rate)); integer(UInt32(rate * 2)); integer(UInt16(2)); integer(UInt16(16))
        output.append(contentsOf: "data".utf8)
        integer(UInt32(pcm.count))
        output.append(pcm)
        return output
    }
    public enum WaveError: Error { case invalidSize }
}
