import SwiftUI
import UIKit

struct EffortRail: View {
    @Environment(\.liquidAppearance) private var theme
    @Environment(\.layoutDirection) private var direction
    @GestureState private var dragPosition: CGFloat?
    let title: String
    let labels: [String]
    @Binding var index: Int
    var emphaticLast = false

    private let inset: CGFloat = 17

    var body: some View {
        VStack(spacing: 2) {
            GeometryReader { proxy in
                let trackWidth = max(1, proxy.size.width - 2 * inset)
                let last = CGFloat(max(1, labels.count - 1))
                let progress = dragPosition ?? CGFloat(index) / last
                let highlighted = Int((progress * last).rounded())
                let position = x(progress, trackWidth)
                let origin = x(0, trackWidth)
                let tint = emphaticLast && highlighted == labels.count - 1
                    ? Color(hex: theme.dark ? 0xFFB55E : 0xA84908) : theme.accent

                ZStack(alignment: .topLeading) {
                    Capsule().fill(theme.enabled ? theme.track : Color.secondary.opacity(0.2))
                        .frame(width: trackWidth, height: 8)
                        .position(x: proxy.size.width / 2, y: 22)
                    Capsule().fill(tint.opacity(0.52))
                        .frame(width: abs(position - origin), height: 8)
                        .position(x: (origin + position) / 2, y: 22)
                    ForEach(labels.indices, id: \.self) { stop in
                        Button { choose(stop) } label: {
                            Circle()
                                .fill(stop <= highlighted ? tint : Color.secondary)
                                .frame(width: 4, height: 4)
                                .frame(width: min(44, trackWidth / last), height: 44)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .position(x: x(CGFloat(stop) / last, trackWidth), y: 22)
                    }
                    Capsule()
                        .fill(theme.enabled ? theme.lens : Color(uiColor: .systemBackground))
                        .frame(width: dragPosition == nil ? 29 : 34, height: 30)
                        .overlay { Capsule().strokeBorder(tint, lineWidth: 2) }
                        .overlay { Capsule().fill(tint).frame(width: 3, height: 12) }
                        .shadow(color: .black.opacity(0.14), radius: 4, y: 2)
                        .position(x: position, y: 22)
                        .allowsHitTesting(false)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .contentShape(Rectangle())
                .simultaneousGesture(
                    DragGesture(minimumDistance: 6)
                        .updating($dragPosition) { event, value, transaction in
                            guard isHorizontal(event) else { return }
                            transaction.animation = nil
                            value = fraction(at: event.location.x, width: trackWidth)
                        }
                        .onEnded { event in
                            guard isHorizontal(event) else { return }
                            choose(Int((fraction(at: event.location.x, width: trackWidth) * last).rounded()), feedback: false)
                        }
                )
                .animation(theme.motion && dragPosition == nil ? LiquidMotion.settle.animation : nil, value: index)
                .onChange(of: highlighted) { _ in
                    if dragPosition != nil { UISelectionFeedbackGenerator().selectionChanged() }
                }
            }
            .frame(height: 44)

            HStack(spacing: 2) {
                ForEach(labels.indices, id: \.self) { stop in
                    Button { choose(stop) } label: {
                        Text(labels[stop])
                            .font(.caption.weight(stop == index ? .semibold : .regular))
                            .foregroundStyle(stop == index ? .primary : .secondary)
                            .lineLimit(2)
                            .minimumScaleFactor(0.85)
                            .multilineTextAlignment(.center)
                            .frame(maxWidth: .infinity, minHeight: 34)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(title)
        .accessibilityValue(labels.indices.contains(index) ? labels[index] : "")
        .accessibilityAdjustableAction { adjustment in
            switch adjustment {
            case .increment: choose(min(index + 1, labels.count - 1))
            case .decrement: choose(max(0, index - 1))
            @unknown default: break
            }
        }
    }

    private func x(_ progress: CGFloat, _ width: CGFloat) -> CGFloat {
        inset + (direction == .rightToLeft ? 1 - progress : progress) * width
    }

    private func fraction(at x: CGFloat, width: CGFloat) -> CGFloat {
        let ratio = min(1, max(0, (x - inset) / width))
        return direction == .rightToLeft ? 1 - ratio : ratio
    }

    private func isHorizontal(_ event: DragGesture.Value) -> Bool {
        abs(event.translation.width) > abs(event.translation.height)
    }

    private func choose(_ stop: Int, feedback: Bool = true) {
        guard stop != index, labels.indices.contains(stop) else { return }
        index = stop
        if feedback { UISelectionFeedbackGenerator().selectionChanged() }
    }
}
