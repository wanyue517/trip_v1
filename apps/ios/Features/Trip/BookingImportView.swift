import PhotosUI
import SwiftUI
import UIKit
import Vision

public struct BookingBatchItemInput: Encodable {
    public let imageIndex: Int
    public let ocrText: String
}

public struct ParsedBookingCardDTO: Codable, Identifiable {
    public var id: Int { imageIndex }
    public let imageIndex: Int
    public let kind: String
    public let status: String
    public let importable: Bool
    public let title: String
    public let summary: String
    public let message: String
    public let matchedLegKey: String?
    public let matchedNodeKey: String?
    public let matchedCityName: String?
    public let serviceNo: String?
    public let fromStation: String?
    public let toStation: String?
    public let travelDate: String?
    public let departureTime: String?
    public let arrivalTime: String?
    public let hotelName: String?
    public let hotelLat: Double?
    public let hotelLng: Double?
    public let checkInDate: String?
    public let checkOutDate: String?
    public let coveredDays: [Int]?
}

public struct BookingLegPreviewDTO: Codable, Identifiable {
    public var id: String { legKey }
    public let legKey: String
    public let fromName: String
    public let toName: String
    public let mode: String
    public let imported: Bool
    public let carrierNo: String?
    public let fromStation: String?
    public let toStation: String?
    public let timeRange: String
}

public struct BookingDayPreviewDTO: Codable, Identifiable {
    public var id: Int { dayIndex }
    public let dayIndex: Int
    public let date: String
    public let cityName: String
    public let imported: Bool
    public let hotelName: String
}

public struct BookingBatchParseResponse: Codable {
    public let tripId: String
    public let tripTitle: String
    public let startDate: String
    public let endDate: String
    public let matchedCount: Int
    public let invalidCount: Int
    public let cards: [ParsedBookingCardDTO]
    public let legTimeline: [BookingLegPreviewDTO]
    public let dayTimeline: [BookingDayPreviewDTO]
}

public struct BookingConfirmResponse: Codable {
    public let tripId: String
    public let updatedLegs: Int
    public let updatedHotels: Int
    public let replannedStops: Int
}

/// Optional one-stop batch ticket & hotel screenshot importer using on-device Apple Vision OCR.
public struct BookingImportView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    let trip: TripDetail
    let onImported: () -> Void

    @State private var pickerItems: [PhotosPickerItem] = []
    @State private var thumbnails: [Int: UIImage] = [:]
    @State private var isScanning = false
    @State private var isConfirming = false
    @State private var parseResult: BookingBatchParseResponse?
    @State private var activeCards: [ParsedBookingCardDTO] = []
    @State private var errorMessage: String?

    private var validCards: [ParsedBookingCardDTO] {
        activeCards.filter { $0.importable && $0.status != "INVALID" }
    }

    private var invalidCards: [ParsedBookingCardDTO] {
        activeCards.filter { !$0.importable || $0.status == "INVALID" }
    }

    public var body: some View {
        ZStack(alignment: .bottom) {
            AppAmbientBackground()

            VStack(spacing: 0) {
                AppPageHeader(title: "导入车票与酒店", onBack: { dismiss() })

                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: AppSpacing.lg) {
                        uploadActionCard

                        if isScanning {
                            AppCard {
                                HStack(spacing: 12) {
                                    ProgressView()
                                    Text("正在识别票据并校验行程…")
                                        .font(AppFont.bodyMd)
                                        .foregroundStyle(AppColor.textSecondary)
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)
                            }
                        }

                        if let errorMessage {
                            Text(errorMessage)
                                .font(AppFont.bodySm)
                                .foregroundStyle(Color(hex: 0xDC2626))
                                .padding(12)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(Color(hex: 0xDC2626).opacity(0.08))
                                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                        }

                        // 1. Per-card invalid diagnostics (never lumped together)
                        if !invalidCards.isEmpty {
                            VStack(alignment: .leading, spacing: 10) {
                                Text("未通过校验（\(invalidCards.count)）")
                                    .font(AppFont.sectionTitle)
                                    .foregroundStyle(Color(hex: 0xDC2626))

                                ForEach(invalidCards) { card in
                                    invalidCardRow(card)
                                }
                            }
                        }

                        // 2. Per-card matched / warning tickets & hotels
                        if !validCards.isEmpty {
                            VStack(alignment: .leading, spacing: 10) {
                                Text("已识别待录入（\(validCards.count)）")
                                    .font(AppFont.sectionTitle)
                                    .foregroundStyle(AppColor.textPrimary)

                                ForEach(validCards) { card in
                                    validCardRow(card)
                                }
                            }
                        }

                        // 3. Visual timeline alignment preview (legs + D1..DN hotels)
                        if let res = parseResult {
                            timelinePreviewCard(res)
                        }
                    }
                    .padding(.horizontal, AppSpacing.pageMargin)
                    .padding(.top, AppSpacing.xs)
                    .padding(.bottom, 110)
                }
            }

            if !validCards.isEmpty {
                bottomConfirmBar
            }
        }
        .toolbar(.hidden, for: .navigationBar)
        .onChange(of: pickerItems) { _, newItems in
            guard !newItems.isEmpty else { return }
            Task { await processSelectedImages(newItems) }
        }
    }

    private var uploadActionCard: some View {
        AppCard {
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 10) {
                    Image(systemName: "doc.viewfinder.fill")
                        .font(.system(size: 22, weight: .semibold))
                        .foregroundStyle(AppColor.primary)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(trip.title)
                            .font(AppFont.cardTitle)
                            .foregroundStyle(AppColor.textPrimary)
                        Text("\(trip.startDate ?? "") · \(trip.totalDays)天")
                            .font(AppFont.caption)
                            .foregroundStyle(AppColor.textSecondary)
                    }
                    Spacer()
                }

                PhotosPicker(
                    selection: $pickerItems,
                    maxSelectionCount: 12,
                    matching: .images
                ) {
                    HStack(spacing: 8) {
                        Image(systemName: "photo.stack")
                        Text(parseResult == nil ? "批量选择车票/酒店截图" : "重新选择截图")
                            .font(AppFont.labelLg)
                    }
                    .foregroundStyle(.white)
                    .frame(maxWidth: .infinity)
                    .frame(height: 46)
                    .background(AppColor.primary)
                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
                }
            }
        }
    }

    private func invalidCardRow(_ card: ParsedBookingCardDTO) -> some View {
        AppCard {
            HStack(alignment: .top, spacing: 12) {
                thumbnailView(index: card.imageIndex)
                VStack(alignment: .leading, spacing: 4) {
                    HStack {
                        Text(card.title)
                            .font(AppFont.labelMd)
                            .foregroundStyle(AppColor.textPrimary)
                        Spacer()
                        Button {
                            activeCards.removeAll { $0.imageIndex == card.imageIndex }
                        } label: {
                            Image(systemName: "xmark.circle.fill")
                                .foregroundStyle(AppColor.textTertiary)
                        }
                        .buttonStyle(.plain)
                    }
                    Text(card.message)
                        .font(AppFont.bodySm)
                        .foregroundStyle(Color(hex: 0xDC2626))
                }
            }
        }
    }

    private func validCardRow(_ card: ParsedBookingCardDTO) -> some View {
        let isWarn = card.status == "WARNING"
        return AppCard {
            HStack(alignment: .top, spacing: 12) {
                thumbnailView(index: card.imageIndex)
                VStack(alignment: .leading, spacing: 4) {
                    HStack {
                        Text(card.title)
                            .font(AppFont.labelMd)
                            .foregroundStyle(AppColor.textPrimary)
                        Spacer()
                        Text(kindLabel(card.kind))
                            .font(AppFont.micro)
                            .foregroundStyle(isWarn ? AppColor.warning : AppColor.primary)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background((isWarn ? AppColor.warningContainer : AppColor.primaryContainer))
                            .clipShape(Capsule())
                    }
                    if !card.summary.isEmpty {
                        Text(card.summary)
                            .font(AppFont.caption)
                            .foregroundStyle(AppColor.textSecondary)
                    }
                    Text(card.message)
                        .font(AppFont.bodySm)
                        .foregroundStyle(isWarn ? AppColor.warning : AppColor.secondary)
                }
            }
        }
    }

    private func timelinePreviewCard(_ res: BookingBatchParseResponse) -> some View {
        AppCard {
            VStack(alignment: .leading, spacing: 14) {
                Text("行程对号入座预览")
                    .font(AppFont.cardTitle)
                    .foregroundStyle(AppColor.textPrimary)

                if !res.legTimeline.isEmpty {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("城际交通")
                            .font(AppFont.labelSm)
                            .foregroundStyle(AppColor.textSecondary)
                        ForEach(res.legTimeline) { leg in
                            HStack(spacing: 10) {
                                Image(systemName: TransportModeVisual.from(leg.mode).symbol)
                                    .font(.system(size: 13, weight: .semibold))
                                    .foregroundStyle(leg.imported ? AppColor.primary : AppColor.textTertiary)
                                    .frame(width: 22)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text("\(leg.fromName) → \(leg.toName)")
                                        .font(AppFont.labelMd)
                                        .foregroundStyle(AppColor.textPrimary)
                                    Text("\(leg.fromStation ?? "") → \(leg.toStation ?? "")")
                                        .font(AppFont.micro)
                                        .foregroundStyle(AppColor.textSecondary)
                                }
                                Spacer()
                                VStack(alignment: .trailing, spacing: 2) {
                                    if let no = leg.carrierNo, !no.isEmpty {
                                        Text(no)
                                            .font(AppFont.labelSm)
                                            .foregroundStyle(AppColor.primary)
                                    }
                                    Text(leg.timeRange)
                                        .font(AppFont.micro)
                                        .foregroundStyle(leg.imported ? AppColor.textPrimary : AppColor.textTertiary)
                                }
                            }
                            .padding(.vertical, 4)
                        }
                    }
                }

                Divider()

                VStack(alignment: .leading, spacing: 8) {
                    Text("每日住宿")
                        .font(AppFont.labelSm)
                        .foregroundStyle(AppColor.textSecondary)
                    ForEach(res.dayTimeline) { day in
                        HStack(spacing: 10) {
                            Text("D\(day.dayIndex)")
                                .font(AppFont.labelSm)
                                .foregroundStyle(day.imported ? .white : AppColor.textSecondary)
                                .frame(width: 30, height: 24)
                                .background(day.imported ? AppColor.primary : Color(hex: 0xF1F5F9))
                                .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                            VStack(alignment: .leading, spacing: 2) {
                                Text("\(day.date) · \(day.cityName)")
                                    .font(AppFont.micro)
                                    .foregroundStyle(AppColor.textSecondary)
                                Text(day.hotelName)
                                    .font(AppFont.labelMd)
                                    .foregroundStyle(day.imported ? AppColor.textPrimary : AppColor.textTertiary)
                            }
                            Spacer()
                        }
                        .padding(.vertical, 3)
                    }
                }
            }
        }
    }

    private var bottomConfirmBar: some View {
        VStack(spacing: 0) {
            Divider()
            Button {
                Task { await confirmImport() }
            } label: {
                HStack(spacing: 8) {
                    if isConfirming {
                        ProgressView().tint(.white)
                    }
                    Text(isConfirming ? "同步并重排中…" : "确认同步 \(validCards.count) 项并重排日程")
                        .font(AppFont.labelLg)
                }
                .foregroundStyle(.white)
                .frame(maxWidth: .infinity)
                .frame(height: 50)
                .background(AppColor.primary)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
            }
            .disabled(isConfirming)
            .padding(.horizontal, AppSpacing.pageMargin)
            .padding(.vertical, 12)
            .background(AppColor.surfaceCard)
        }
    }

    @ViewBuilder
    private func thumbnailView(index: Int) -> some View {
        if let img = thumbnails[index] {
            Image(uiImage: img)
                .resizable()
                .scaledToFill()
                .frame(width: 48, height: 48)
                .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
        } else {
            RoundedRectangle(cornerRadius: 8, style: .continuous)
                .fill(Color(hex: 0xF1F5F9))
                .frame(width: 48, height: 48)
                .overlay(Text("#\(index)").font(AppFont.micro).foregroundStyle(AppColor.textSecondary))
        }
    }

    private func kindLabel(_ kind: String) -> String {
        switch kind {
        case "RAIL_TICKET": return "火车票"
        case "FLIGHT_TICKET": return "机票"
        case "HOTEL_BOOKING": return "酒店"
        default: return "未识别"
        }
    }

    private func processSelectedImages(_ items: [PhotosPickerItem]) async {
        isScanning = true
        errorMessage = nil
        var batchInputs: [BookingBatchItemInput] = []
        var thumbs: [Int: UIImage] = [:]

        for (idx, item) in items.enumerated() {
            let oneBased = idx + 1
            if let data = try? await item.loadTransferable(type: Data.self),
               let uiImage = UIImage(data: data) {
                thumbs[oneBased] = uiImage
                let rawText = await Self.recognizeChineseText(in: uiImage)
                let sanitized = Self.maskSensitiveNumbers(rawText)
                batchInputs.append(BookingBatchItemInput(imageIndex: oneBased, ocrText: sanitized))
            } else {
                batchInputs.append(BookingBatchItemInput(imageIndex: oneBased, ocrText: ""))
            }
        }
        thumbnails = thumbs

        do {
            let res = try await appState.apiClient.parseBookingBatch(tripId: trip.tripId, items: batchInputs)
            parseResult = res
            activeCards = res.cards
        } catch {
            errorMessage = error.localizedDescription
        }
        isScanning = false
    }

    private func confirmImport() async {
        isConfirming = true
        errorMessage = nil
        do {
            _ = try await appState.apiClient.confirmBookingImport(tripId: trip.tripId, cards: validCards)
            onImported()
            dismiss()
        } catch {
            errorMessage = error.localizedDescription
        }
        isConfirming = false
    }

    private static func recognizeChineseText(in image: UIImage) async -> String {
        guard let cgImage = image.cgImage else { return "" }
        return await withCheckedContinuation { continuation in
            DispatchQueue.global(qos: .userInitiated).async {
                let request = VNRecognizeTextRequest()
                request.recognitionLevel = .accurate
                request.recognitionLanguages = ["zh-Hans", "en-US"]
                request.usesLanguageCorrection = true
                let handler = VNImageRequestHandler(cgImage: cgImage, options: [:])
                do {
                    try handler.perform([request])
                    let lines = (request.results ?? []).compactMap { $0.topCandidates(1).first?.string }
                    continuation.resume(returning: lines.joined(separator: "\n"))
                } catch {
                    continuation.resume(returning: "")
                }
            }
        }
    }

    private static func maskSensitiveNumbers(_ text: String) -> String {
        // Mask 18-digit Chinese ID numbers & 11-digit mobile numbers on-device before upload
        let idMasked = text.replacingOccurrences(of: "\\b\\d{17}[\\dXx]\\b", with: "[ID]", options: .regularExpression)
        return idMasked.replacingOccurrences(of: "\\b1[3-9]\\d{9}\\b", with: "[PHONE]", options: .regularExpression)
    }
}
