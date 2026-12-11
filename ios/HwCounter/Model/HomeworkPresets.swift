import Foundation

enum HomeworkIntensity: Int, CaseIterable, Codable, Identifiable {
    case low, medium, high, extraHigh, max, ultra

    var id: Int { rawValue }

    var label: String {
        switch self {
        case .low: "Low"
        case .medium: "Medium"
        case .high: "High"
        case .extraHigh: "Extra high"
        case .max: "Max"
        case .ultra: "Ultra"
        }
    }
}

struct HomeworkScoring: Codable, Equatable {
    let submitted: Double
    let excellent: Double
    let late: Double
    let missing: Double
    let leave: Double
    let escalation: MissingEscalation
    let streakBonus: StreakBonus
    let review: ReviewRules
    let plagiarism: PlagiarismRules

    init(_ rules: Rules) {
        submitted = rules.submitted
        excellent = rules.excellent
        late = rules.late
        missing = rules.missing
        leave = rules.leave
        escalation = rules.escalation
        streakBonus = rules.streakBonus
        review = rules.review
        plagiarism = rules.plagiarism
    }

    func applying(to rules: Rules) -> Rules {
        var updated = rules
        updated.submitted = submitted
        updated.excellent = excellent
        updated.late = late
        updated.missing = missing
        updated.leave = leave
        updated.escalation = escalation
        updated.streakBonus = streakBonus
        updated.review = review
        updated.plagiarism = plagiarism
        return updated
    }
}

struct HomeworkPreset: Codable, Equatable {
    let name: String
    let scoring: HomeworkScoring
}

struct HomeworkPresetLibrary: Codable, Equatable {
    var slots: [HomeworkIntensity: HomeworkPreset] = [:]
    var lastApplied: HomeworkIntensity?

    func activeLevel(for scoring: HomeworkScoring) -> HomeworkIntensity? {
        if let lastApplied, slots[lastApplied]?.scoring == scoring { return lastApplied }
        return HomeworkIntensity.allCases.first { slots[$0]?.scoring == scoring }
    }

    mutating func move(from: HomeworkIntensity, to: HomeworkIntensity) {
        guard from != to, let moved = slots[from] else { return }
        slots[from] = slots[to]
        slots[to] = moved
        if lastApplied == from { lastApplied = to }
        else if lastApplied == to { lastApplied = from }
    }
}
