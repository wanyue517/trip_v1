package com.qinglv.trip.collaboration.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.collaboration.domain.entity.TripVoteRecord;
import com.qinglv.trip.collaboration.domain.entity.TripVoteSession;
import com.qinglv.trip.collaboration.mapper.TripVoteRecordMapper;
import com.qinglv.trip.collaboration.mapper.TripVoteSessionMapper;
import com.qinglv.trip.collaboration.vo.TripVoteSummaryVO;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.itinerary.domain.entity.CityStop;
import com.qinglv.trip.itinerary.domain.entity.DayPlan;
import com.qinglv.trip.itinerary.domain.entity.PlanItem;
import com.qinglv.trip.itinerary.domain.entity.Trip;
import com.qinglv.trip.itinerary.domain.entity.TripVersion;
import com.qinglv.trip.itinerary.mapper.CityStopMapper;
import com.qinglv.trip.itinerary.mapper.DayPlanMapper;
import com.qinglv.trip.itinerary.mapper.PlanItemMapper;
import com.qinglv.trip.itinerary.mapper.TripMapper;
import com.qinglv.trip.itinerary.mapper.TripVersionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TripVoteService {

    private final TripVoteSessionMapper sessionMapper;
    private final TripVoteRecordMapper recordMapper;
    private final TripMapper tripMapper;
    private final TripVersionMapper versionMapper;
    private final CityStopMapper cityStopMapper;
    private final DayPlanMapper dayPlanMapper;
    private final PlanItemMapper planItemMapper;

    @Transactional
    public TripVoteSummaryVO createOrReuseSession(Long ownerId, Long tripId, String cityNodeKey) {
        Trip trip = tripMapper.selectById(tripId);
        if (trip == null || !ownerId.equals(trip.getOwnerId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "行程不存在");
        }
        TripVersion ver = versionMapper.selectOne(new LambdaQueryWrapper<TripVersion>()
                .eq(TripVersion::getTripId, tripId)
                .eq(TripVersion::getVersionNo, trip.getCurrentVersion()));
        if (ver == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "行程版本不存在");
        }
        CityStop stop = cityStopMapper.selectOne(new LambdaQueryWrapper<CityStop>()
                .eq(CityStop::getTripVersionId, ver.getId())
                .eq(CityStop::getNodeKey, cityNodeKey));
        if (stop == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "城市节点不存在");
        }

        Instant now = Instant.now();
        TripVoteSession existing = sessionMapper.selectOne(new LambdaQueryWrapper<TripVoteSession>()
                .eq(TripVoteSession::getTripId, tripId)
                .eq(TripVoteSession::getCityNodeKey, cityNodeKey)
                .gt(TripVoteSession::getExpiresAt, now)
                .orderByDesc(TripVoteSession::getCreatedAt)
                .last("LIMIT 1"));

        TripVoteSession session;
        if (existing != null) {
            session = existing;
        } else {
            session = new TripVoteSession();
            session.setId(IdGenerator.nextId());
            session.setToken("vt_" + UUID.randomUUID().toString().replace("-", "").substring(0, 14));
            session.setTripId(tripId);
            session.setCityNodeKey(cityNodeKey);
            session.setCityName(stop.getDisplayName());
            session.setOwnerId(ownerId);
            session.setTitle(stop.getDisplayName() + "行程投票");
            session.setExpiresAt(now.plus(7, ChronoUnit.DAYS));
            session.setCreatedAt(now);
            sessionMapper.insert(session);
        }
        return buildSummary(session);
    }

    public TripVoteSummaryVO getLatestForCity(Long ownerId, Long tripId, String cityNodeKey) {
        Trip trip = tripMapper.selectById(tripId);
        if (trip == null || !ownerId.equals(trip.getOwnerId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "行程不存在");
        }
        TripVoteSession latest = sessionMapper.selectOne(new LambdaQueryWrapper<TripVoteSession>()
                .eq(TripVoteSession::getTripId, tripId)
                .eq(TripVoteSession::getCityNodeKey, cityNodeKey)
                .orderByDesc(TripVoteSession::getCreatedAt)
                .last("LIMIT 1"));
        if (latest == null) {
            return createOrReuseSession(ownerId, tripId, cityNodeKey);
        }
        return buildSummary(latest);
    }

    public TripVoteSummaryVO getPublicSummary(String token) {
        TripVoteSession session = requireActiveSession(token);
        return buildSummary(session);
    }

    @Transactional
    public TripVoteSummaryVO submitPublicVotes(String token, String voterNickname,
                                               List<VoteChoiceInput> choices,
                                               String suggestionTitle, String suggestionNote) {
        TripVoteSession session = requireActiveSession(token);
        String nick = (voterNickname == null || voterNickname.isBlank()) ? "同行伙伴" : voterNickname.trim();
        if (nick.length() > 32) nick = nick.substring(0, 32);

        // Replace previous UP/DOWN votes by same nickname in this session
        recordMapper.delete(new LambdaQueryWrapper<TripVoteRecord>()
                .eq(TripVoteRecord::getSessionId, session.getId())
                .eq(TripVoteRecord::getVoterNickname, nick)
                .in(TripVoteRecord::getVote, List.of("UP", "DOWN")));

        Instant now = Instant.now();
        if (choices != null) {
            for (VoteChoiceInput c : choices) {
                if (c.itemTitle() == null || c.itemTitle().isBlank()) continue;
                String v = c.vote() == null ? "UP" : c.vote().trim().toUpperCase(Locale.ROOT);
                if (!"UP".equals(v) && !"DOWN".equals(v)) continue;
                TripVoteRecord rec = new TripVoteRecord();
                rec.setId(IdGenerator.nextId());
                rec.setSessionId(session.getId());
                rec.setVoterNickname(nick);
                rec.setItemTitle(c.itemTitle().trim());
                rec.setVote(v);
                rec.setCreatedAt(now);
                recordMapper.insert(rec);
            }
        }

        if (suggestionTitle != null && !suggestionTitle.isBlank()) {
            TripVoteRecord sug = new TripVoteRecord();
            sug.setId(IdGenerator.nextId());
            sug.setSessionId(session.getId());
            sug.setVoterNickname(nick);
            sug.setItemTitle(suggestionTitle.trim());
            sug.setVote("SUGGEST");
            sug.setNote(suggestionNote != null ? suggestionNote.trim() : null);
            sug.setCreatedAt(now);
            recordMapper.insert(sug);
        }
        return buildSummary(session);
    }

    private TripVoteSession requireActiveSession(String token) {
        TripVoteSession session = sessionMapper.selectOne(new LambdaQueryWrapper<TripVoteSession>()
                .eq(TripVoteSession::getToken, token)
                .last("LIMIT 1"));
        if (session == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "投票链接不存在");
        }
        if (session.getExpiresAt() != null && session.getExpiresAt().isBefore(Instant.now())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "投票链接已过期");
        }
        return session;
    }

    private TripVoteSummaryVO buildSummary(TripVoteSession session) {
        Trip trip = tripMapper.selectById(session.getTripId());
        List<DayPlan> days = List.of();
        if (trip != null) {
            TripVersion ver = versionMapper.selectOne(new LambdaQueryWrapper<TripVersion>()
                    .eq(TripVersion::getTripId, trip.getId())
                    .eq(TripVersion::getVersionNo, trip.getCurrentVersion()));
            if (ver != null) {
                days = dayPlanMapper.selectList(new LambdaQueryWrapper<DayPlan>()
                        .eq(DayPlan::getTripVersionId, ver.getId())
                        .eq(DayPlan::getNodeKey, session.getCityNodeKey())
                        .orderByAsc(DayPlan::getDayIndex));
            }
        }

        List<TripVoteRecord> records = recordMapper.selectList(new LambdaQueryWrapper<TripVoteRecord>()
                .eq(TripVoteRecord::getSessionId, session.getId())
                .orderByAsc(TripVoteRecord::getCreatedAt));

        Set<String> voters = new LinkedHashSet<>();
        Map<String, List<String>> upByTitle = new LinkedHashMap<>();
        Map<String, Integer> downByTitle = new LinkedHashMap<>();
        List<TripVoteSummaryVO.SuggestionItem> suggestions = new ArrayList<>();

        for (TripVoteRecord r : records) {
            voters.add(r.getVoterNickname());
            if ("UP".equalsIgnoreCase(r.getVote())) {
                upByTitle.computeIfAbsent(r.getItemTitle(), k -> new ArrayList<>()).add(r.getVoterNickname());
            } else if ("DOWN".equalsIgnoreCase(r.getVote())) {
                downByTitle.merge(r.getItemTitle(), 1, Integer::sum);
            } else if ("SUGGEST".equalsIgnoreCase(r.getVote())) {
                suggestions.add(TripVoteSummaryVO.SuggestionItem.builder()
                        .voterNickname(r.getVoterNickname())
                        .itemTitle(r.getItemTitle())
                        .note(r.getNote())
                        .build());
            }
        }

        List<TripVoteSummaryVO.VoteItemTally> tallies = new ArrayList<>();
        Set<String> seenTitles = new LinkedHashSet<>();
        for (DayPlan d : days) {
            String zone = (d.getZoneTitle() != null && !d.getZoneTitle().isBlank())
                    ? d.getZoneTitle() : ("第" + d.getDayIndex() + "天");
            for (PlanItem pi : planItemMapper.selectList(new LambdaQueryWrapper<PlanItem>()
                    .eq(PlanItem::getDayPlanId, d.getId())
                    .orderByAsc(PlanItem::getSeq))) {
                if (pi.getTitle() == null || !seenTitles.add(pi.getTitle())) continue;
                List<String> ups = upByTitle.getOrDefault(pi.getTitle(), List.of());
                tallies.add(TripVoteSummaryVO.VoteItemTally.builder()
                        .title(pi.getTitle())
                        .zoneTitle(zone)
                        .roleTier(pi.getRoleTier() != null ? pi.getRoleTier() : "CORE")
                        .upCount(ups.size())
                        .downCount(downByTitle.getOrDefault(pi.getTitle(), 0))
                        .upVoters(ups)
                        .build());
            }
        }

        return TripVoteSummaryVO.builder()
                .sessionId(String.valueOf(session.getId()))
                .token(session.getToken())
                .sharePath("/api/v1/public/votes/" + session.getToken() + "/page")
                .tripId(String.valueOf(session.getTripId()))
                .cityNodeKey(session.getCityNodeKey())
                .cityName(session.getCityName())
                .title(session.getTitle())
                .totalVoters(voters.size())
                .items(tallies)
                .suggestions(suggestions)
                .build();
    }

    public record VoteChoiceInput(String itemTitle, String vote) {}
}
