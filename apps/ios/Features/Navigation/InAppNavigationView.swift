import AVFoundation
import CoreLocation
import MapKit
import SwiftUI

public enum NavTransportMode: String, CaseIterable, Identifiable {
    case driving = "驾车"
    case walking = "步行"
    case transit = "公交"

    public var id: String { rawValue }

    public var mkType: MKDirectionsTransportType {
        switch self {
        case .driving: return .automobile
        case .walking: return .walking
        case .transit: return .transit
        }
    }

    public var icon: String {
        switch self {
        case .driving: return "car.fill"
        case .walking: return "figure.walk"
        case .transit: return "tram.fill"
        }
    }
}

public struct InAppNavigationView: View {
    @Environment(AppState.self) private var appState
    let destinationName: String
    let destinationCoordinate: CLLocationCoordinate2D
    let subtitle: String?

    @State private var locationManager = LocationManager()
    @State private var selectedMode: NavTransportMode = .driving
    @State private var activeRoute: MKRoute?
    @State private var currentStepIndex: Int = 0
    @State private var isCalculating = false
    @State private var routeError: String?
    @State private var voiceEnabled = true
    @State private var cameraPosition: MapCameraPosition = .automatic
    private let synthesizer = AVSpeechSynthesizer()

    public init(destinationName: String, destinationCoordinate: CLLocationCoordinate2D, subtitle: String? = nil) {
        self.destinationName = destinationName
        self.destinationCoordinate = destinationCoordinate
        self.subtitle = subtitle
    }

    private var usableSteps: [MKRoute.Step] {
        guard let route = activeRoute else { return [] }
        return route.steps.filter { !$0.instructions.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
    }

    public var body: some View {
        ZStack(alignment: .bottom) {
            // Full-bleed live MapKit navigation canvas
            Map(position: $cameraPosition) {
                UserAnnotation()

                Annotation(destinationName, coordinate: destinationCoordinate) {
                    VStack(spacing: 2) {
                        Text(destinationName)
                            .font(.system(size: 12, weight: .bold))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 5)
                            .background(AppColor.primary)
                            .clipShape(Capsule())
                        Image(systemName: "mappin.circle.fill")
                            .font(.system(size: 24))
                            .foregroundStyle(AppColor.primary)
                    }
                }

                if let route = activeRoute {
                    MapPolyline(route.polyline)
                        .stroke(AppColor.skyBlue, lineWidth: 5)
                }
            }
            .mapControls {
                MapUserLocationButton()
                MapCompass()
            }
            .ignoresSafeArea(edges: .bottom)

            // Top turn-by-turn instruction banner
            VStack {
                if !usableSteps.isEmpty {
                    let step = usableSteps[min(currentStepIndex, usableSteps.count - 1)]
                    HStack(spacing: 12) {
                        Image(systemName: "arrow.turn.up.right")
                            .font(.system(size: 22, weight: .bold))
                            .foregroundStyle(.white)
                            .frame(width: 44, height: 44)
                            .background(AppColor.primary)
                            .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))

                        VStack(alignment: .leading, spacing: 2) {
                            Text(step.instructions)
                                .font(AppFont.labelLg)
                                .foregroundStyle(AppColor.textPrimary)
                                .lineLimit(2)
                            Text("本段约 \(formatDistance(step.distance)) · 步骤 \(currentStepIndex + 1)/\(usableSteps.count)")
                                .font(AppFont.labelSm)
                                .foregroundStyle(AppColor.textSecondary)
                        }

                        Spacer()

                        Button(action: {
                            voiceEnabled.toggle()
                            if voiceEnabled { speak(step.instructions) }
                        }) {
                            Image(systemName: voiceEnabled ? "speaker.wave.2.fill" : "speaker.slash.fill")
                                .font(.system(size: 16))
                                .foregroundStyle(voiceEnabled ? AppColor.primary : AppColor.textTertiary)
                                .frame(width: 38, height: 38)
                                .background(AppColor.bgSoft)
                                .clipShape(Circle())
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(14)
                    .background(Color.white.opacity(0.96))
                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
                    .shadow(color: AppColor.textPrimary.opacity(0.14), radius: 14, x: 0, y: 6)
                    .padding(.horizontal, AppSpacing.pageMargin)
                    .padding(.top, 8)
                }
                Spacer()
            }

            // Bottom route control card
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 8) {
                    ForEach(NavTransportMode.allCases) { mode in
                        Button(action: {
                            selectedMode = mode
                            let signalCode: String = switch mode {
                            case .driving: "DRIVE"
                            case .transit: "TRANSIT"
                            case .walking: "WALK"
                            }
                            Task {
                                await calculateRoute()
                                if !appState.useOfflineDemoMode {
                                    await appState.apiClient.recordTransitSignal(mode: signalCode)
                                }
                            }
                        }) {
                            HStack(spacing: 4) {
                                Image(systemName: mode.icon)
                                    .font(.system(size: 13))
                                Text(mode.rawValue)
                                    .font(AppFont.labelMd)
                            }
                            .foregroundStyle(selectedMode == mode ? .white : AppColor.textPrimary)
                            .padding(.horizontal, 12)
                            .frame(height: 34)
                            .background(selectedMode == mode ? AppColor.primary : AppColor.bgSoft)
                            .clipShape(Capsule())
                        }
                        .buttonStyle(.plain)
                    }

                    Spacer()

                    Button(action: openInExternalMaps) {
                        Label("外部导航", systemImage: "arrow.up.right.square")
                            .font(AppFont.labelMd)
                            .foregroundStyle(AppColor.primary)
                    }
                    .buttonStyle(.plain)
                }

                if isCalculating {
                    HStack(spacing: 8) {
                        ProgressView().tint(AppColor.skyBlue)
                        Text("正在规划路线…")
                            .font(AppFont.bodySm)
                            .foregroundStyle(AppColor.textSecondary)
                    }
                } else if let route = activeRoute {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("前往 \(destinationName)")
                                .font(AppFont.titleLg)
                                .foregroundStyle(AppColor.textPrimary)
                            Text("预计 \(formatDuration(route.expectedTravelTime)) · \(formatDistance(route.distance))")
                                .font(AppFont.labelMd)
                                .foregroundStyle(AppColor.primary)
                        }
                        Spacer()
                        if usableSteps.count > 1 {
                            AppButton("下一步指引", icon: "chevron.right", variant: .secondary) {
                                currentStepIndex = (currentStepIndex + 1) % usableSteps.count
                                if voiceEnabled {
                                    speak(usableSteps[currentStepIndex].instructions)
                                }
                            }
                        }
                    }
                } else if let routeError {
                    Text(routeError)
                        .font(AppFont.bodySm)
                        .foregroundStyle(AppColor.warning)
                }
            }
            .padding(AppSpacing.lg)
            .background(Color.white)
            .clipShape(RoundedRectangle(cornerRadius: AppRadius.xxl, style: .continuous))
            .shadow(color: AppColor.textPrimary.opacity(0.14), radius: 18, x: 0, y: -4)
            .padding(.horizontal, 12)
            .padding(.bottom, 12)
        }
        .navigationTitle("前往下一站")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            if appState.currentUser.preferences.cityTransitPref == "TRANSIT" {
                selectedMode = .transit
            }
            locationManager.requestSingleLocation()
            // Wait up to 2.0s for a real GPS fix before calculating route
            for _ in 0..<10 {
                if locationManager.currentLocation != nil { break }
                try? await Task.sleep(nanoseconds: 200_000_000)
            }
            await calculateRoute()
        }
        .onChange(of: locationManager.currentLocation) { oldLoc, newLoc in
            if oldLoc == nil, newLoc != nil, activeRoute == nil {
                Task { await calculateRoute() }
            }
        }
    }

    private func calculateRoute() async {
        isCalculating = true
        routeError = nil
        defer { isCalculating = false }

        let request = MKDirections.Request()
        if let userLoc = locationManager.currentLocation {
            request.source = MKMapItem(placemark: MKPlacemark(coordinate: userLoc.coordinate))
        } else {
            request.source = MKMapItem.forCurrentLocation()
        }
        request.destination = MKMapItem(placemark: MKPlacemark(coordinate: destinationCoordinate))
        request.transportType = selectedMode.mkType

        let directions = MKDirections(request: request)
        do {
            let response = try await directions.calculate()
            if let first = response.routes.first {
                activeRoute = first
                currentStepIndex = 0
                cameraPosition = .rect(first.polyline.boundingMapRect.insetBy(dx: -8000, dy: -8000))
                if voiceEnabled, let firstStep = usableSteps.first {
                    speak("路线已规划完成，预计耗时\(formatDuration(first.expectedTravelTime))。\(firstStep.instructions)")
                }
            } else {
                routeError = "暂无可用路线"
            }
        } catch {
            routeError = "暂无跨城路线"
            cameraPosition = .region(MKCoordinateRegion(
                center: destinationCoordinate,
                span: MKCoordinateSpan(latitudeDelta: 0.25, longitudeDelta: 0.25)
            ))
        }
    }

    private func openInExternalMaps() {
        let encodedName = destinationName.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? destinationName
        if let amapURL = URL(string: "iosamap://path?sourceApplication=QingLvTrip&dlat=\(destinationCoordinate.latitude)&dlon=\(destinationCoordinate.longitude)&dname=\(encodedName)&dev=0&t=0"),
           UIApplication.shared.canOpenURL(amapURL) {
            UIApplication.shared.open(amapURL)
            return
        }
        let item = MKMapItem(placemark: MKPlacemark(coordinate: destinationCoordinate))
        item.name = destinationName
        item.openInMaps(launchOptions: [MKLaunchOptionsDirectionsModeKey: MKLaunchOptionsDirectionsModeDriving])
    }

    private func speak(_ text: String) {
        let utterance = AVSpeechUtterance(string: text)
        utterance.voice = AVSpeechSynthesisVoice(language: "zh-CN")
        utterance.rate = 0.5
        synthesizer.stopSpeaking(at: .immediate)
        synthesizer.speak(utterance)
    }

    private func formatDistance(_ meters: CLLocationDistance) -> String {
        if meters >= 1000 {
            return String(format: "%.1f 公里", meters / 1000.0)
        }
        return "\(Int(meters)) 米"
    }

    private func formatDuration(_ seconds: TimeInterval) -> String {
        let mins = max(1, Int(seconds / 60))
        if mins >= 60 {
            return "\(mins / 60) 小时 \(mins % 60) 分钟"
        }
        return "\(mins) 分钟"
    }
}
