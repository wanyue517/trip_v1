import SwiftUI
import UIKit

/// V3.0 High-Resolution Poster Generator (City Zone Poster & Night China Footprint Poster)
public struct CityZonePosterSheet: View {
    @Environment(\.dismiss) private var dismiss
    public let guide: CityGuide

    @State private var renderedImage: UIImage?

    public init(guide: CityGuide) {
        self.guide = guide
    }

    public var body: some View {
        NavigationStack {
            ZStack {
                AppAmbientBackground()

                ScrollView(showsIndicators: false) {
                    VStack(spacing: 16) {
                        posterCanvas
                            .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
                            .shadow(color: AppColor.shadowCard, radius: 14, x: 0, y: 6)

                        if let img = renderedImage {
                            let swiftImg = Image(uiImage: img)
                            ShareLink(item: swiftImg, preview: SharePreview("\(guide.cityName)片区攻略", image: swiftImg)) {
                                Label("分享片区长图", systemImage: "square.and.arrow.up")
                                    .font(AppFont.labelLg)
                                    .foregroundStyle(.white)
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 46)
                                    .background(AppColor.primaryGradient)
                                    .clipShape(Capsule())
                            }
                        }
                    }
                    .padding(16)
                }
            }
            .navigationTitle("片区长图")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
            .onAppear {
                renderPoster()
            }
        }
    }

    private var posterCanvas: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                VStack(alignment: .leading, spacing: 4) {
                    Text("\(guide.cityName) · 城市片区攻略")
                        .font(.system(size: 20, weight: .bold))
                        .foregroundStyle(.white)
                    Text("\(guide.days.count) 个顺路片区 · 轻旅生成")
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(.white.opacity(0.85))
                }
                Spacer()
                Image(systemName: "map.fill")
                    .font(.system(size: 24))
                    .foregroundStyle(.white.opacity(0.9))
            }
            .padding(16)
            .background(AppColor.primaryGradient)
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))

            ForEach(guide.days) { day in
                let cores = day.items.filter { !$0.isNearbyAlt }
                let alts = day.items.filter { $0.isNearbyAlt }
                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        Text("D\(day.dayIndex) · \(day.zoneTitle ?? day.summary)")
                            .font(.system(size: 15, weight: .bold))
                            .foregroundStyle(AppColor.textPrimary)
                        Spacer()
                        if let sub = day.zoneSubtitle {
                            Text(sub)
                                .font(.system(size: 11, weight: .semibold))
                                .foregroundStyle(AppColor.primary)
                        }
                    }

                    ForEach(cores) { item in
                        HStack(spacing: 6) {
                            Circle()
                                .fill(AppColor.primary)
                                .frame(width: 6, height: 6)
                            Text(item.title)
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(AppColor.textPrimary)
                            Spacer()
                            if item.constraints?.reservationRequired == true {
                                Text("需预约")
                                    .font(.system(size: 10, weight: .bold))
                                    .foregroundStyle(AppColor.orange)
                            }
                        }
                    }

                    if !alts.isEmpty {
                        Text("顺路备选：" + alts.map(\.title).joined(separator: " / "))
                            .font(.system(size: 11.5))
                            .foregroundStyle(AppColor.textSecondary)
                            .lineLimit(2)
                    }
                }
                .padding(12)
                .background(Color.white)
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
            }
        }
        .padding(16)
        .background(Color(hex: 0xF4F7FB))
    }

    @MainActor
    private func renderPoster() {
        let renderer = ImageRenderer(content: posterCanvas.frame(width: 360))
        renderer.scale = 3.0
        renderedImage = renderer.uiImage
    }
}
