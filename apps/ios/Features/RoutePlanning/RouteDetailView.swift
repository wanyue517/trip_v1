import MapKit
import SwiftUI

public struct RouteDetailView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    let plan: PlanCandidate
    let onConfirmed: (TripDetail) -> Void

    @State private var isConfirming = false
    @State private var cameraPosition: MapCameraPosition = .automatic

    private var coordinates: [CLLocationCoordinate2D] {
        plan.payload.nodes.map { CLLocationCoordinate2D(latitude: $0.latitude, longitude: $0.longitude) }
    }

    public var body: some View {
        ZStack(alignment: .bottom) {
            AppColor.bgPage.ignoresSafeArea()

            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: AppSpacing.lg) {
                    // Route Summary Header
                    AppCard {
                        VStack(alignment: .leading, spacing: AppSpacing.sm) {
                            HStack {
                                AppTag(plan.payload.strategyLabel, tone: plan.strategy == "EN_ROUTE_DEPTH" ? .secondary : .primary)
                                AppTag(plan.payload.verificationLabel, tone: .success)
                                Spacer()
                                Text("评分 \(String(format: "%.1f", plan.payload.score))")
                                    .font(AppFont.labelMd)
                                    .foregroundStyle(AppColor.primary)
                            }
                            Text(plan.payload.title)
                                .font(AppFont.headlineMd)
                                .foregroundStyle(AppColor.textPrimary)
                            Text(plan.payload.reasonSummary)
                                .font(AppFont.bodySm)
                                .foregroundStyle(AppColor.textSecondary)

                            HStack(spacing: 16) {
                                Label("\(plan.payload.totalDays)天\(plan.payload.totalNights)晚", systemImage: "calendar")
                                Label("在途约 \(plan.payload.totalTravelMinutes / 60)h", systemImage: "tram.fill")
                                Label("¥\(Int(plan.payload.budget.totalMin))–\(Int(plan.payload.budget.totalMax))", systemImage: "yensign.circle")
                            }
                            .font(AppFont.labelMd)
                            .foregroundStyle(AppColor.textPrimary)
                            .padding(.top, 4)
                        }
                    }

                    // Interactive Route Map
                    VStack(alignment: .leading, spacing: 8) {
                        Text("城际路线总览（示意轨迹）")
                            .font(AppFont.titleLg)
                            .foregroundStyle(AppColor.textPrimary)

                        Map(position: $cameraPosition) {
                            if coordinates.count >= 2 {
                                MapPolyline(coordinates: coordinates)
                                    .stroke(AppColor.skyBlue, style: StrokeStyle(lineWidth: 3.5, dash: [6, 4]))
                            }
                            ForEach(Array(plan.payload.nodes.enumerated()), id: \.element.id) { idx, node in
                                Annotation(node.name, coordinate: CLLocationCoordinate2D(latitude: node.latitude, longitude: node.longitude)) {
                                    VStack(spacing: 2) {
                                        Text("\(idx + 1). \(node.name)")
                                            .font(.system(size: 12, weight: .bold))
                                            .foregroundStyle(.white)
                                            .padding(.horizontal, 8)
                                            .padding(.vertical, 4)
                                            .background(node.source == "ai_recommended" ? AppColor.secondary : AppColor.primary)
                                            .clipShape(Capsule())
                                        Circle()
                                            .fill(node.source == "ai_recommended" ? AppColor.mintTeal : AppColor.skyBlue)
                                            .frame(width: 10, height: 10)
                                    }
                                }
                            }
                        }
                        .frame(height: 220)
                        .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
                    }

                    // City Stops Timeline
                    VStack(alignment: .leading, spacing: 10) {
                        Text("城市节点与亮点")
                            .font(AppFont.titleLg)
                            .foregroundStyle(AppColor.textPrimary)

                        ForEach(Array(plan.payload.nodes.enumerated()), id: \.element.id) { idx, node in
                            AppCard(padding: 14) {
                                VStack(alignment: .leading, spacing: 8) {
                                    HStack {
                                        Text("\(idx + 1). \(node.name)")
                                            .font(AppFont.titleLg)
                                            .foregroundStyle(AppColor.textPrimary)
                                        if node.role == "ORIGIN" {
                                            AppTag("出发地", tone: .neutral)
                                        } else if node.source == "ai_recommended" {
                                            AppTag("AI 顺路推荐", tone: .lavender)
                                        } else {
                                            AppTag("必去城市", tone: .primary)
                                        }
                                        Spacer()
                                        if node.stayNights > 0 {
                                            Text("住 \(node.stayNights) 晚")
                                                .font(AppFont.labelMd)
                                                .foregroundStyle(AppColor.primary)
                                        }
                                    }

                                    if let reason = node.recommendationReason {
                                        Text(reason)
                                            .font(AppFont.bodySm)
                                            .foregroundStyle(AppColor.secondary)
                                    }

                                    if let highlights = node.highlights, !highlights.isEmpty {
                                        Text("推荐地标：" + highlights.joined(separator: " · "))
                                            .font(AppFont.bodySm)
                                            .foregroundStyle(AppColor.textSecondary)
                                    }
                                }
                            }
                        }
                    }

                    // Transport Legs
                    VStack(alignment: .leading, spacing: 10) {
                        Text("城际交通分段")
                            .font(AppFont.titleLg)
                            .foregroundStyle(AppColor.textPrimary)

                        ForEach(plan.payload.legs) { leg in
                            AppCard(padding: 14) {
                                HStack {
                                    VStack(alignment: .leading, spacing: 4) {
                                        Text("\(leg.fromName) → \(leg.toName)")
                                            .font(AppFont.labelLg)
                                            .foregroundStyle(AppColor.textPrimary)
                                        Text("\(leg.fromStation ?? leg.fromName) → \(leg.toStation ?? leg.toName) · 约 \(leg.durationMinutes ?? 90) 分钟")
                                            .font(AppFont.bodySm)
                                            .foregroundStyle(AppColor.textSecondary)
                                    }
                                    Spacer()
                                    if let minP = leg.priceMin {
                                        Text("¥\(Int(minP))起")
                                            .font(AppFont.monoMd)
                                            .foregroundStyle(AppColor.primary)
                                    }
                                }
                            }
                        }
                    }

                    // Budget Breakdown
                    AppCard {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("预算参考拆分（\(plan.payload.budget.currency)）")
                                .font(AppFont.titleLg)
                                .foregroundStyle(AppColor.textPrimary)
                            budgetRow("城际交通", min: plan.payload.budget.transportMin, max: plan.payload.budget.transportMax)
                            budgetRow("酒店住宿", min: plan.payload.budget.hotelMin, max: plan.payload.budget.hotelMax)
                            budgetRow("餐饮与门票", min: plan.payload.budget.foodAndTicketMin, max: plan.payload.budget.foodAndTicketMax)
                            Divider()
                            budgetRow("合计参考", min: plan.payload.budget.totalMin, max: plan.payload.budget.totalMax, bold: true)
                        }
                    }

                    // Warnings
                    if !plan.payload.warnings.isEmpty {
                        VStack(alignment: .leading, spacing: 6) {
                            ForEach(plan.payload.warnings, id: \.self) { warning in
                                Label(warning, systemImage: "info.circle")
                                    .font(AppFont.bodySm)
                                    .foregroundStyle(AppColor.textSecondary)
                            }
                        }
                    }
                }
                .padding(.horizontal, AppSpacing.pageMargin)
                .padding(.top, AppSpacing.md)
                .padding(.bottom, 110)
            }

            // Sticky Confirm CTA
            VStack(spacing: 0) {
                Divider()
                HStack(spacing: 12) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("参考总预算")
                            .font(AppFont.labelSm)
                            .foregroundStyle(AppColor.textSecondary)
                        Text("¥\(Int(plan.payload.budget.totalMin))–\(Int(plan.payload.budget.totalMax))")
                            .font(AppFont.titleLg)
                            .foregroundStyle(AppColor.primary)
                    }
                    Spacer()
                    AppButton("选定这条路线", icon: "checkmark.circle.fill", variant: .primary, isLoading: isConfirming) {
                        isConfirming = true
                        Task {
                            let trip = await appState.confirmTrip(from: plan)
                            isConfirming = false
                            onConfirmed(trip)
                        }
                    }
                }
                .padding(.horizontal, AppSpacing.pageMargin)
                .padding(.vertical, 12)
                .background(Color.white)
            }
        }
        .navigationTitle("路线详情")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func budgetRow(_ label: String, min: Double, max: Double, bold: Bool = false) -> some View {
        HStack {
            Text(label)
                .font(bold ? AppFont.labelLg : AppFont.bodySm)
                .foregroundStyle(bold ? AppColor.textPrimary : AppColor.textSecondary)
            Spacer()
            Text("¥\(Int(min)) – ¥\(Int(max))")
                .font(bold ? AppFont.monoMd : AppFont.bodySm)
                .foregroundStyle(bold ? AppColor.primary : AppColor.textPrimary)
        }
    }
}
