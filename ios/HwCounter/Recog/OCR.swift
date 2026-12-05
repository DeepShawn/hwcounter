import Foundation
import Vision
import UIKit

/// 苹果自带的 Vision 文字识别（离线，支持中文）
enum OCR {
    static func recognize(_ image: UIImage) async -> [String] {
        guard let cg = image.cgImage else { return [] }
        let orientation = CGImagePropertyOrientation(image.imageOrientation)
        return await withCheckedContinuation { cont in
            DispatchQueue.global(qos: .userInitiated).async {
                let req = VNRecognizeTextRequest()
                req.recognitionLevel = .accurate
                req.recognitionLanguages = ["zh-Hans", "en-US"]
                req.usesLanguageCorrection = false
                try? VNImageRequestHandler(cgImage: cg, orientation: orientation).perform([req])
                let lines = (req.results ?? []).compactMap { $0.topCandidates(1).first?.string }
                cont.resume(returning: lines)
            }
        }
    }
}

extension CGImagePropertyOrientation {
    init(_ o: UIImage.Orientation) {
        switch o {
        case .up: self = .up
        case .down: self = .down
        case .left: self = .left
        case .right: self = .right
        case .upMirrored: self = .upMirrored
        case .downMirrored: self = .downMirrored
        case .leftMirrored: self = .leftMirrored
        case .rightMirrored: self = .rightMirrored
        @unknown default: self = .up
        }
    }
}

extension OCR {
    /// 座位表照片 → 文字片段（像素坐标，左上角为原点），每个字用 Vision 给出的字符框算横向位置
    static func recognizePieces(_ image: UIImage) async -> [SeatingLogic.Piece] {
        guard let cg = image.cgImage else { return [] }
        let orientation = CGImagePropertyOrientation(image.imageOrientation)
        // Vision 的坐标是相对“显示方向”的图片，宽高按方向换算
        let rotated = [CGImagePropertyOrientation.left, .right, .leftMirrored, .rightMirrored].contains(orientation)
        let W = Double(rotated ? cg.height : cg.width), H = Double(rotated ? cg.width : cg.height)
        return await withCheckedContinuation { cont in
            DispatchQueue.global(qos: .userInitiated).async {
                let req = VNRecognizeTextRequest()
                req.recognitionLevel = .accurate
                req.recognitionLanguages = ["zh-Hans", "en-US"]
                req.usesLanguageCorrection = false
                try? VNImageRequestHandler(cgImage: cg, orientation: orientation).perform([req])
                var out: [SeatingLogic.Piece] = []
                for obs in req.results ?? [] {
                    guard let cand = obs.topCandidates(1).first else { continue }
                    let s = cand.string
                    let b = obs.boundingBox
                    var text = "", xs: [Double] = []
                    var idx = s.startIndex
                    while idx < s.endIndex {
                        let next = s.index(after: idx)
                        let ch = s[idx]
                        if !ch.isWhitespace {
                            text.append(ch)
                            if let box = try? cand.boundingBox(for: idx..<next) { xs.append(Double(box.boundingBox.midX) * W) }
                            else { xs.append(Double(b.minX) * W + Double(b.width) * W * (Double(s.distance(from: s.startIndex, to: idx)) + 0.5) / Double(max(1, s.count))) }
                        } else if let last = text.last, last.isASCII && (last.isLetter || last.isNumber) {
                            text.append(" "); xs.append(xs.last ?? Double(b.minX) * W)
                        }
                        idx = next
                    }
                    if text.trimmingCharacters(in: .whitespaces).isEmpty { continue }
                    out.append(SeatingLogic.Piece(text: text, x: Double(b.minX) * W, y: (1 - Double(b.maxY)) * H,
                                                  w: Double(b.width) * W, h: Double(b.height) * H, charX: xs))
                }
                cont.resume(returning: out)
            }
        }
    }
}

extension OCR {
    /// 登记表照片 → 文字片段（像素坐标，显示方向，左上角为原点）。照片歪了时每个字的位置沿着这一行的走向排
    static func recognizeStatPieces(_ image: UIImage) async -> [StatPhoto.Piece] {
        guard let cg = image.cgImage else { return [] }
        let orientation = CGImagePropertyOrientation(image.imageOrientation)
        let rotated = [CGImagePropertyOrientation.left, .right, .leftMirrored, .rightMirrored].contains(orientation)
        let W = Double(rotated ? cg.height : cg.width), H = Double(rotated ? cg.width : cg.height)
        func px(_ p: CGPoint) -> (Double, Double) { (Double(p.x) * W, (1 - Double(p.y)) * H) }
        return await withCheckedContinuation { cont in
            DispatchQueue.global(qos: .userInitiated).async {
                let req = VNRecognizeTextRequest()
                req.recognitionLevel = .accurate
                req.recognitionLanguages = ["zh-Hans", "en-US"]
                req.usesLanguageCorrection = false
                try? VNImageRequestHandler(cgImage: cg, orientation: orientation).perform([req])
                var out: [StatPhoto.Piece] = []
                for obs in req.results ?? [] {
                    guard let cand = obs.topCandidates(1).first else { continue }
                    let s = cand.string
                    if s.trimmingCharacters(in: .whitespaces).isEmpty { continue }
                    let tl = px(obs.topLeft), tr = px(obs.topRight), br = px(obs.bottomRight), bl = px(obs.bottomLeft)
                    let h = (hypot(tl.0 - bl.0, tl.1 - bl.1) + hypot(tr.0 - br.0, tr.1 - br.1)) / 2
                    let part = StatPhoto.Part(text: s, lx: (tl.0 + bl.0) / 2, ly: (tl.1 + bl.1) / 2, rx: (tr.0 + br.0) / 2, ry: (tr.1 + br.1) / 2, h: h)
                    guard var piece = StatPhoto.join([part]) else { continue }
                    // Vision 给出了每个字的框（且是一个字一个框）时用它，比按字宽估算准
                    let lineW = hypot(part.rx - part.lx, part.ry - part.ly)
                    var xs: [Double] = [], ys: [Double] = [], good = s.count >= 2
                    var idx = s.startIndex
                    while idx < s.endIndex && good {
                        let next = s.index(after: idx)
                        if let r = try? cand.boundingBox(for: idx..<next) {
                            let a = px(r.topLeft), b = px(r.topRight), c = px(r.bottomRight), d = px(r.bottomLeft)
                            let cx = (a.0 + b.0 + c.0 + d.0) / 4, cy = (a.1 + b.1 + c.1 + d.1) / 4
                            if !s[idx].isWhitespace && (hypot(b.0 - a.0, b.1 - a.1) > 0.6 * lineW || (xs.last.map { cx < $0 - 0.2 * h } ?? false)) { good = false }
                            xs.append(cx); ys.append(cy)
                        } else { good = false }
                        idx = next
                    }
                    if good && xs.count == Array(piece.text).count { piece.charX = xs; piece.charY = ys }
                    out.append(piece)
                }
                cont.resume(returning: out)
            }
        }
    }

    /// 照片 → 笔迹图（按显示方向摆正、缩到最长边 maxSide）和缩放比例（笔迹图像素 / 照片像素）
    static func inkOf(_ image: UIImage, maxSide: Double = 1600) -> (StatPhoto.Ink, Double)? {
        guard let cg = image.cgImage else { return nil }
        let rotated = [UIImage.Orientation.left, .right, .leftMirrored, .rightMirrored].contains(image.imageOrientation)
        let W = Double(rotated ? cg.height : cg.width), H = Double(rotated ? cg.width : cg.height)
        let k = min(1, maxSide / max(W, H, 1))
        let w = max(1, Int(W * k)), h = max(1, Int(H * k))
        let fmt = UIGraphicsImageRendererFormat()
        fmt.scale = 1; fmt.opaque = true
        let upright = UIGraphicsImageRenderer(size: CGSize(width: w, height: h), format: fmt).image { ctx in
            UIColor.white.setFill(); ctx.fill(CGRect(x: 0, y: 0, width: w, height: h))
            image.draw(in: CGRect(x: 0, y: 0, width: w, height: h))
        }
        guard let ucg = upright.cgImage else { return nil }
        var gray = [UInt8](repeating: 255, count: w * h)
        let ok = gray.withUnsafeMutableBytes { buf -> Bool in
            guard let ctx = CGContext(data: buf.baseAddress, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w,
                                      space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.none.rawValue) else { return false }
            ctx.interpolationQuality = .medium
            ctx.draw(ucg, in: CGRect(x: 0, y: 0, width: w, height: h))
            return true
        }
        return ok ? (StatPhoto.Ink.fromGray(gray, w, h), Double(w) / W) : nil
    }
}
