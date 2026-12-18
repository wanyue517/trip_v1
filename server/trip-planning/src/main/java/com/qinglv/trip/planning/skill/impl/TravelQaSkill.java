package com.qinglv.trip.planning.skill.impl;

import com.qinglv.trip.planning.domain.model.AgentBlock;
import com.qinglv.trip.planning.knowledge.KnowledgeToolRegistry;
import com.qinglv.trip.planning.knowledge.UniversalQaQueryEngine;
import com.qinglv.trip.planning.service.AgentMessageBuilder;
import com.qinglv.trip.planning.skill.AgentSkill;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class TravelQaSkill implements AgentSkill {

    private static final Set<String> OUTBOUND_KEYWORDS = Set.of(
            "日本", "东京", "大阪", "京都", "北海道", "韩国", "首尔", "济州岛",
            "泰国", "曼谷", "普吉", "清迈", "新加坡", "马来西亚", "越南", "巴厘岛",
            "马尔代夫", "欧洲", "巴黎", "伦敦", "瑞士", "意大利", "美国", "澳洲", "澳大利亚", "出国", "出境"
    );

    private final AgentMessageBuilder messageBuilder;
    private final UniversalQaQueryEngine universalQaQueryEngine;

    @Override
    public String skillId() {
        return "SKILL_TRAVEL_QA";
    }

    @Override
    public String displayName() {
        return "DB-First 旅行知识库顾问";
    }

    @Override
    public String category() {
        return "DIALOG";
    }

    @Override
    public int defaultPriority() {
        return 30;
    }

    @Override
    public String routerDescription() {
        return "用户查两地票价/交通比价、问最近热门城市/景点榜单、查天气穿衣/闭馆规则/方案对比，不触发路线规划时直接基于知识工具作答。";
    }

    @Override
    public SkillResult execute(SkillContext context) {
        String query = context.getLatestUserText() == null ? "" : context.getLatestUserText().trim();

        // 1. Outbound travel boundary guard
        String outboundHit = OUTBOUND_KEYWORDS.stream().filter(query::contains).findFirst().orElse(null);
        if (outboundHit != null) {
            String msg = "目前轻旅专注国内 390+ 城市的深度规划（暂未覆盖「" + outboundHit
                    + "」等出境路线）。如果你喜欢类似氛围，国内也有很多平替好去处，比如古建风情可以看西安/洛阳/山西，看海度假可以看三亚/厦门/青岛，想看哪类直接告诉我～";
            List<AgentBlock> blocks = List.of(
                    AgentBlock.builder()
                            .blockId("blk_" + UUID.randomUUID().toString().substring(0, 8))
                            .blockType("TEXT")
                            .payload(Map.of("text", msg))
                            .build(),
                    AgentBlock.builder()
                            .blockId("blk_" + UUID.randomUUID().toString().substring(0, 8))
                            .blockType("FOLLOWUP_SUGGESTIONS")
                            .payload(Map.of("suggestions", List.of(
                                    Map.of("label", "看国内古建平替", "prompt", "推荐国内古建文化浓厚的城市玩5天"),
                                    Map.of("label", "看国内海岛度假", "prompt", "推荐国内海边度假城市玩5天")
                            )))
                            .build()
            );
            return SkillResult.builder().blocks(blocks).summaryText(msg).build();
        }

        // 2. Run Universal Structured QA Query Engine (LLM Query Plan -> Parallel DB/Service Primitives -> Clean Facts)
        KnowledgeToolRegistry.AggregatedKnowledge knowledge = universalQaQueryEngine.planAndExecute(context, query);

        List<AgentBlock> blocks = messageBuilder.buildGroundedQaBlocks(
                context.getMergedIntent(),
                query,
                context.getRecentHistory(),
                knowledge.combinedFacts(),
                knowledge.fallbackAnswer(),
                knowledge.suggestions()
        );
        String summary = blocks.stream()
                .filter(b -> "TEXT".equals(b.getBlockType()))
                .map(b -> b.getPayload().get("text"))
                .filter(java.util.Objects::nonNull)
                .map(Object::toString)
                .findFirst()
                .orElse("已为你查好相关信息。");
        return SkillResult.builder().blocks(blocks).summaryText(summary).build();
    }
}
