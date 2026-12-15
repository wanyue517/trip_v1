package com.qinglv.trip.planning.strategy.impl;

import com.qinglv.trip.common.util.JsonCodec;
import com.qinglv.trip.planning.domain.entity.IntentSnapshot;
import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.mapper.IntentSnapshotMapper;
import com.qinglv.trip.planning.service.CityMasterService;
import com.qinglv.trip.planning.service.IntentParseService;
import com.qinglv.trip.planning.skill.AgentSkill;
import com.qinglv.trip.planning.skill.AgentSkillRegistry;
import com.qinglv.trip.planning.strategy.IntentClassification;
import com.qinglv.trip.planning.strategy.IntentMode;
import com.qinglv.trip.planning.strategy.IntentModeStrategy;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;

@Component
@RequiredArgsConstructor
public class DiscoverDestinationStrategy implements IntentModeStrategy {

    private final AgentSkillRegistry skillRegistry;
    private final CityMasterService cityMasterService;
    private final IntentParseService intentParseService;
    private final IntentSnapshotMapper intentSnapshotMapper;
    private final JsonCodec jsonCodec;

    @Override
    public IntentMode mode() {
        return IntentMode.DISCOVER_DESTINATION;
    }

    @Override
    public String classifierDescription() {
        return "用户想寻找/推荐目的地、按主题或省份探索（如沿海城市、下雪滑雪、暖和城市、大熊猫、江南、山西、云南、换个方向推荐等），尚未敲定具体单个城市组合。";
    }

    @Override
    public AgentSkill.SkillResult handle(AgentSkill.SkillContext ctx, IntentClassification classification) {
        TravelIntent merged = ctx.getMergedIntent();
        String target = classification.regionOrTheme();
        String text = ctx.getLatestUserText() == null ? "" : ctx.getLatestUserText();

        // When user switches discovery direction (e.g. from Northeast snow -> "有没有沿海城市推荐一下"),
        // clear stale mustVisit cities while preserving origin, days, travelers, and budget!
        if (classification.resetPreviousDestinations() && merged.getMustVisit() != null && !merged.getMustVisit().isEmpty()) {
            merged.setMustVisit(new ArrayList<>());
            intentParseService.recalculateMissingAndAssumptions(merged);
            persistUpdatedSnapshot(ctx.getIntentSnapshotId(), merged);
        } else if (target != null && merged.getMustVisit() != null) {
            // Strip bare province/region names (e.g. "山西省", "黑龙江") from mustVisit
            String cleanTarget = target.replace("省", "").replace("自治区", "");
            boolean removed = merged.getMustVisit().removeIf(c ->
                    c.replace("省", "").replace("自治区", "").equals(cleanTarget));
            if (merged.getMustVisit().size() == 1 && merged.getOrigin() == null) {
                String firstCity = merged.getMustVisit().get(0);
                if (text.contains(firstCity + "到" + cleanTarget) || text.contains(firstCity + "去" + cleanTarget)) {
                    merged.setOrigin(firstCity);
                    merged.setMustVisit(new ArrayList<>());
                    removed = true;
                }
            }
            if (removed) {
                intentParseService.recalculateMissingAndAssumptions(merged);
                persistUpdatedSnapshot(ctx.getIntentSnapshotId(), merged);
            }
        }

        ctx.setDetectedRegion(target != null && !target.isBlank() ? target : "热门目的地");
        return skillRegistry.findEnabledSkill("SKILL_REGION_RECOMMEND")
                .orElseThrow()
                .execute(ctx);
    }

    private void persistUpdatedSnapshot(Long snapshotId, TravelIntent intent) {
        if (snapshotId == null) return;
        IntentSnapshot snap = intentSnapshotMapper.selectById(snapshotId);
        if (snap != null) {
            snap.setPayloadJson(jsonCodec.toJson(intent));
            intentSnapshotMapper.updateById(snap);
        }
    }
}
