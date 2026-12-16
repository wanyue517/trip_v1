package com.qinglv.trip.planning.knowledge;

import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.routing.MultiModalEdge;
import com.qinglv.trip.planning.routing.MultiModalGraph;
import com.qinglv.trip.planning.routing.MultiModalGraphBuilder;
import com.qinglv.trip.planning.service.CityMasterService;
import com.qinglv.trip.planning.skill.AgentSkill;
import com.qinglv.trip.planning.strategy.QueryDomain;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Read-only KnowledgeTool answering "A到B票价多少 / 哪种出行方式最划算 / 高铁还是飞机快"
 * directly from MultiModalGraphBuilder (grounded hub & rail/flight/sleeper/drive pricing).
 */
@Component
@RequiredArgsConstructor
public class TransportCompareTool implements KnowledgeTool {

    private final CityMasterService cityMasterService;
    private final MultiModalGraphBuilder graphBuilder;

    @Override
    public String toolName() {
        return "TransportCompareTool";
    }

    @Override
    public String description() {
        return "对比两座城市之间高铁、普通火车/卧铺、直飞与自驾的真实门到门耗时与参考票价区间。";
    }

    @Override
    public int priority() {
        return 12;
    }

    @Override
    public Set<QueryDomain> supportedDomains() {
        return Set.of(QueryDomain.TRANSPORT);
    }

    @Override
    public boolean supports(AgentSkill.SkillContext ctx, String query) {
        if (query == null || query.isBlank()) return false;
        return query.contains("票价") || query.contains("多少钱") || query.contains("最划算")
                || query.contains("怎么去") || query.contains("高铁还是") || query.contains("飞机还是")
                || query.contains("坐什么") || query.contains("要多久") || query.contains("几个小时")
                || query.contains("出行方案") || query.contains("交通");
    }

    @Override
    public ToolResult execute(AgentSkill.SkillContext ctx, String query) {
        List<String> pair = extractCityPair(ctx, query);
        if (pair.size() < 2) {
            return new ToolResult(toolName(), "", "", List.of());
        }
        String from = pair.get(0);
        String to = pair.get(1);

        MultiModalGraph graph = graphBuilder.build(from, List.of(to), List.of());
        List<MultiModalEdge> edges = graph.edgesBetween(0, 1);
        if (edges == null || edges.isEmpty()) {
            return new ToolResult(toolName(), "", "", List.of());
        }

        List<MultiModalEdge> sorted = edges.stream()
                .sorted(Comparator.comparingInt(e -> e.fareMin().intValue()))
                .toList();

        MultiModalEdge cheapest = sorted.get(0);
        MultiModalEdge fastest = edges.stream()
                .min(Comparator.comparingInt(MultiModalEdge::doorToDoorMinutes))
                .orElse(cheapest);

        StringBuilder facts = new StringBuilder(String.format("%s → %s 多交通方式实时比价与耗时（DB 枢纽与运价模型）：\n", from, to));
        StringBuilder answer = new StringBuilder(String.format("从**%s**到**%s**，各出行方式参考对比如下：\n", from, to));

        for (MultiModalEdge e : sorted) {
            String modeCn = resolveDisplayMode(e);
            int inVeh = e.option() != null && e.option().getDurationMinutes() != null
                    ? e.option().getDurationMinutes() : e.doorToDoorMinutes();
            String dur = formatMinutes(inVeh);
            String door = formatMinutes(e.doorToDoorMinutes());
            String verification = e.option() != null ? e.option().getVerification() : "ESTIMATED";
            boolean live = "LIVE_VERIFIED".equalsIgnoreCase(verification) || "CACHED_VERIFIED".equalsIgnoreCase(verification);
            String priceLabel = live ? "实时参考" : "预估区间";
            String line = String.format("- %s（%s → %s）：单程%s ¥%d–%d，车程/航程约 %s（门到门约 %s）\n",
                    modeCn, e.fromHub().hubName(), e.toHub().hubName(), priceLabel,
                    e.fareMin().intValue(), e.fareMax().intValue(), dur, door);
            facts.append(line);
            answer.append(line);
        }

        String summary = String.format("综合来看：追求性价比首选**%s**（¥%d起），追求省时首选**%s**（门到门约 %s）。",
                resolveDisplayMode(cheapest),
                cheapest.fareMin().intValue(),
                resolveDisplayMode(fastest),
                formatMinutes(fastest.doorToDoorMinutes()));
        facts.append(summary);
        answer.append("\n").append(summary);

        List<Map<String, String>> suggestions = List.of(
                Map.of("label", "规划" + to + "4天行程", "prompt", "从" + from + "出发去" + to + "玩4天"),
                Map.of("label", "看" + to + "省钱方案", "prompt", "从" + from + "出发去" + to + "玩5天，优先高性价比")
        );
        return new ToolResult(toolName(), facts.toString(), answer.toString(), suggestions);
    }

    private List<String> extractCityPair(AgentSkill.SkillContext ctx, String query) {
        List<KbCityProfile> all = cityMasterService.listAllEnabled();
        // Keep appearance order in user's sentence ("从西安到威海" -> [西安, 威海])
        record Hit(String name, int pos) {}
        List<Hit> hits = new ArrayList<>();
        for (KbCityProfile c : all) {
            int pos = query.indexOf(c.getCityName());
            if (pos >= 0) {
                hits.add(new Hit(c.getCityName(), pos));
            }
        }
        hits.sort(Comparator.comparingInt(Hit::pos));
        Set<String> ordered = new LinkedHashSet<>();
        for (Hit h : hits) ordered.add(h.name());

        if (ordered.size() == 1) {
            String dest = ordered.iterator().next();
            String origin = ctx.getMergedIntent() != null && ctx.getMergedIntent().getOrigin() != null
                    ? ctx.getMergedIntent().getOrigin()
                    : (ctx.getCurrentCity() != null && !ctx.getCurrentCity().isBlank() ? ctx.getCurrentCity() : null);
            if (origin != null && !origin.equals(dest)) {
                return List.of(origin, dest);
            }
        }
        if (ordered.size() >= 2) {
            return new ArrayList<>(ordered).subList(0, 2);
        }
        if (ctx.getMergedIntent() != null
                && ctx.getMergedIntent().getOrigin() != null
                && ctx.getMergedIntent().getMustVisit() != null
                && !ctx.getMergedIntent().getMustVisit().isEmpty()) {
            return List.of(ctx.getMergedIntent().getOrigin(), ctx.getMergedIntent().getMustVisit().get(0));
        }
        return List.of();
    }

    private String resolveDisplayMode(MultiModalEdge e) {
        String provider = e.option() != null ? e.option().getProvider() : null;
        if (provider != null && provider.startsWith("CROSS_CITY_METRO:")) {
            return "跨城地铁·" + provider.substring("CROSS_CITY_METRO:".length());
        }
        if (provider != null && provider.startsWith("INTERCITY_RAIL:")) {
            return "城际铁路·" + provider.substring("INTERCITY_RAIL:".length());
        }
        return com.qinglv.trip.planning.routing.TransportMode.labelOf(e.mode(), e.overnightSleeper());
    }

    private String modeLabel(String mode) {
        if (mode == null) return "高铁";
        return switch (mode.toUpperCase()) {
            case "FLIGHT" -> "直飞";
            case "HSR", "RAIL" -> "高铁";
            case "SLEEPER" -> "夕发朝至卧铺";
            case "TRAIN" -> "普通火车";
            case "DRIVE" -> "自驾";
            default -> mode;
        };
    }

    private String formatMinutes(int mins) {
        int h = mins / 60;
        int m = mins % 60;
        if (h == 0) return m + "分钟";
        return m == 0 ? h + "小时" : h + "小时" + m + "分";
    }
}
