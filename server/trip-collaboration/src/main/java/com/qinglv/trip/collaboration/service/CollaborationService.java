package com.qinglv.trip.collaboration.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.auth.domain.entity.SysUser;
import com.qinglv.trip.auth.mapper.SysUserMapper;
import com.qinglv.trip.collaboration.domain.entity.TripChecklistItem;
import com.qinglv.trip.collaboration.domain.entity.TripExpense;
import com.qinglv.trip.collaboration.domain.entity.TripShareMember;
import com.qinglv.trip.collaboration.dto.AddChecklistItemRequest;
import com.qinglv.trip.collaboration.dto.AddExpenseRequest;
import com.qinglv.trip.collaboration.dto.CreateShareRequest;
import com.qinglv.trip.collaboration.mapper.TripChecklistItemMapper;
import com.qinglv.trip.collaboration.mapper.TripExpenseMapper;
import com.qinglv.trip.collaboration.mapper.TripShareMemberMapper;
import com.qinglv.trip.collaboration.vo.ChecklistItemVO;
import com.qinglv.trip.collaboration.vo.ExpenseSummaryVO;
import com.qinglv.trip.collaboration.vo.TripShareVO;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.itinerary.domain.entity.Trip;
import com.qinglv.trip.itinerary.mapper.TripMapper;
import com.qinglv.trip.planning.service.DynamicIntelligenceService;
import lombok.Builder;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CollaborationService {

    private final TripMapper tripMapper;
    private final SysUserMapper userMapper;
    private final TripChecklistItemMapper checklistMapper;
    private final TripExpenseMapper expenseMapper;
    private final TripShareMemberMapper shareMapper;
    private final DynamicIntelligenceService intelligenceService;

    public List<ChecklistItemVO> listChecklist(Long userId, Long tripId) {
        requireAccessibleTrip(userId, tripId);
        return checklistMapper.selectList(new LambdaQueryWrapper<TripChecklistItem>()
                        .eq(TripChecklistItem::getTripId, tripId)
                        .orderByAsc(TripChecklistItem::getSortOrder, TripChecklistItem::getCreatedAt))
                .stream()
                .map(this::toChecklistVO)
                .toList();
    }

    @Transactional
    public ChecklistItemVO addChecklistItem(Long userId, Long tripId, AddChecklistItemRequest request) {
        requireAccessibleTrip(userId, tripId);
        TripChecklistItem item = new TripChecklistItem();
        item.setId(IdGenerator.nextId());
        item.setTripId(tripId);
        item.setCategory(normalizeChecklistCategory(request.getCategory()));
        item.setTitle(request.getTitle().trim());
        item.setChecked(false);
        item.setSortOrder(100);
        item.setCreatedAt(Instant.now());
        checklistMapper.insert(item);
        return toChecklistVO(item);
    }

    @Transactional
    public ChecklistItemVO toggleChecklistItem(Long userId, Long tripId, Long itemId) {
        requireAccessibleTrip(userId, tripId);
        TripChecklistItem item = checklistMapper.selectById(itemId);
        if (item == null || !tripId.equals(item.getTripId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "清单项不存在");
        }
        item.setChecked(!Boolean.TRUE.equals(item.getChecked()));
        checklistMapper.updateById(item);
        return toChecklistVO(item);
    }

    @Transactional
    public void deleteChecklistItem(Long userId, Long tripId, Long itemId) {
        requireAccessibleTrip(userId, tripId);
        TripChecklistItem item = checklistMapper.selectById(itemId);
        if (item == null || !tripId.equals(item.getTripId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "清单项不存在");
        }
        checklistMapper.deleteById(itemId);
    }

    public ExpenseSummaryVO getExpenseSummary(Long userId, Long tripId) {
        Trip trip = requireAccessibleTrip(userId, tripId);
        List<TripExpense> rows = expenseMapper.selectList(new LambdaQueryWrapper<TripExpense>()
                .eq(TripExpense::getTripId, tripId)
                .orderByDesc(TripExpense::getSpentAt));
        BigDecimal total = BigDecimal.ZERO;
        Map<String, BigDecimal> byCat = new LinkedHashMap<>();
        for (TripExpense e : rows) {
            total = total.add(e.getAmount());
            byCat.merge(e.getCategory(), e.getAmount(), BigDecimal::add);
        }
        return ExpenseSummaryVO.builder()
                .totalSpent(total)
                .budgetMax(trip.getBudgetMax())
                .byCategory(byCat)
                .items(rows.stream().map(this::toExpenseVO).toList())
                .build();
    }

    @Transactional
    public ExpenseSummaryVO.ExpenseItemVO addExpense(Long userId, Long tripId, AddExpenseRequest request) {
        requireAccessibleTrip(userId, tripId);
        Instant now = Instant.now();
        TripExpense expense = new TripExpense();
        expense.setId(IdGenerator.nextId());
        expense.setTripId(tripId);
        expense.setOwnerId(userId);
        expense.setCategory(normalizeExpenseCategory(request.getCategory()));
        expense.setTitle(request.getTitle().trim());
        expense.setAmount(request.getAmount());
        expense.setCurrency("CNY");
        expense.setSpentAt(now);
        expense.setNote(request.getNote());
        expense.setCreatedAt(now);
        expenseMapper.insert(expense);

        // Anonymized cost feedback loop: incrementally enrich kb_city_cost_profile with real user spend
        Trip parentTrip = tripMapper.selectById(tripId);
        String cityHint = (expense.getNote() != null && expense.getNote().length() <= 10 && !expense.getNote().isBlank())
                ? expense.getNote().trim()
                : (parentTrip != null && parentTrip.getTitle() != null && parentTrip.getTitle().contains("→")
                        ? parentTrip.getTitle().split("→")[1].trim().split("\\s")[0]
                        : null);
        if (cityHint != null && !cityHint.isBlank() && expense.getAmount() != null) {
            try {
                String cat = expense.getCategory();
                if ("HOTEL".equals(cat)) {
                    intelligenceService.recordUserCostSample(cityHint, expense.getAmount(), null, null);
                } else if ("FOOD".equals(cat)) {
                    intelligenceService.recordUserCostSample(cityHint, null, expense.getAmount(), null);
                } else if ("TICKET".equals(cat)) {
                    intelligenceService.recordUserCostSample(cityHint, null, null, expense.getAmount());
                }
            } catch (Exception ignored) {
            }
        }
        return toExpenseVO(expense);
    }

    @Transactional
    public void deleteExpense(Long userId, Long tripId, Long expenseId) {
        requireAccessibleTrip(userId, tripId);
        TripExpense expense = expenseMapper.selectById(expenseId);
        if (expense == null || !tripId.equals(expense.getTripId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "支出记录不存在");
        }
        expenseMapper.deleteById(expenseId);
    }

    @Transactional
    public TripShareVO createShare(Long ownerId, Long tripId, CreateShareRequest request) {
        Trip trip = requireOwnedTrip(ownerId, tripId);
        TripShareMember share = new TripShareMember();
        share.setId(IdGenerator.nextId());
        share.setTripId(trip.getId());
        share.setOwnerId(ownerId);
        String role = (request != null && "EDITOR".equalsIgnoreCase(request.getRole())) ? "EDITOR" : "VIEWER";
        share.setRole(role);
        share.setInviteToken("TRIP-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        share.setCreatedAt(Instant.now());
        shareMapper.insert(share);
        return toShareVO(share);
    }

    public List<TripShareVO> listShares(Long ownerId, Long tripId) {
        requireOwnedTrip(ownerId, tripId);
        return shareMapper.selectList(new LambdaQueryWrapper<TripShareMember>()
                        .eq(TripShareMember::getTripId, tripId)
                        .orderByDesc(TripShareMember::getCreatedAt))
                .stream()
                .map(this::toShareVO)
                .toList();
    }

    @Transactional
    public TripShareVO joinByToken(Long memberUserId, String token) {
        TripShareMember share = shareMapper.selectOne(new LambdaQueryWrapper<TripShareMember>()
                .eq(TripShareMember::getInviteToken, token.trim().toUpperCase()));
        if (share == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "邀请口令无效");
        }
        SysUser user = userMapper.selectById(memberUserId);
        share.setMemberUserId(memberUserId);
        share.setMemberName(user != null ? user.getDisplayName() : "好友");
        share.setJoinedAt(Instant.now());
        shareMapper.updateById(share);
        return toShareVO(share);
    }

    @Transactional
    public void deleteShare(Long ownerId, Long tripId, Long shareId) {
        requireOwnedTrip(ownerId, tripId);
        TripShareMember share = shareMapper.selectById(shareId);
        if (share == null || !tripId.equals(share.getTripId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "共享记录不存在");
        }
        shareMapper.deleteById(shareId);
    }

    private Trip requireOwnedTrip(Long ownerId, Long tripId) {
        Trip trip = tripMapper.selectById(tripId);
        if (trip == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "行程不存在");
        }
        if (!trip.getOwnerId().equals(ownerId)) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        return trip;
    }

    public AaSettlementVO getAaSettlement(Long userId, Long tripId) {
        Trip trip = requireAccessibleTrip(userId, tripId);
        List<TripExpense> rows = expenseMapper.selectList(new LambdaQueryWrapper<TripExpense>()
                .eq(TripExpense::getTripId, tripId));
        List<TripShareMember> shares = shareMapper.selectList(new LambdaQueryWrapper<TripShareMember>()
                .eq(TripShareMember::getTripId, tripId)
                .isNotNull(TripShareMember::getJoinedAt));

        Map<Long, String> memberNames = new LinkedHashMap<>();
        SysUser owner = userMapper.selectById(trip.getOwnerId());
        memberNames.put(trip.getOwnerId(), owner != null && owner.getDisplayName() != null ? owner.getDisplayName() : "发起人");
        for (TripShareMember m : shares) {
            if (m.getMemberUserId() != null) {
                SysUser u = userMapper.selectById(m.getMemberUserId());
                String name = (m.getMemberName() != null && !m.getMemberName().isBlank())
                        ? m.getMemberName()
                        : (u != null && u.getDisplayName() != null ? u.getDisplayName() : "同行好友");
                memberNames.putIfAbsent(m.getMemberUserId(), name);
            }
        }
        for (TripExpense e : rows) {
            if (e.getOwnerId() != null && !memberNames.containsKey(e.getOwnerId())) {
                SysUser u = userMapper.selectById(e.getOwnerId());
                memberNames.put(e.getOwnerId(), u != null && u.getDisplayName() != null ? u.getDisplayName() : "成员");
            }
        }

        Map<Long, BigDecimal> paidByMember = new LinkedHashMap<>();
        for (Long uid : memberNames.keySet()) {
            paidByMember.put(uid, BigDecimal.ZERO);
        }
        BigDecimal total = BigDecimal.ZERO;
        for (TripExpense e : rows) {
            BigDecimal amt = e.getAmount() == null ? BigDecimal.ZERO : e.getAmount();
            total = total.add(amt);
            Long payer = e.getOwnerId() != null ? e.getOwnerId() : trip.getOwnerId();
            paidByMember.merge(payer, amt, BigDecimal::add);
        }

        int headcount = Math.max(1, memberNames.size());
        BigDecimal perPerson = total.divide(BigDecimal.valueOf(headcount), 2, java.math.RoundingMode.HALF_UP);

        // Greedy minimal-transfer AA settlement
        java.util.List<Map.Entry<Long, BigDecimal>> debtors = new java.util.ArrayList<>();
        java.util.List<Map.Entry<Long, BigDecimal>> creditors = new java.util.ArrayList<>();
        for (Map.Entry<Long, BigDecimal> entry : paidByMember.entrySet()) {
            BigDecimal diff = entry.getValue().subtract(perPerson);
            if (diff.compareTo(BigDecimal.valueOf(-0.01)) < 0) {
                debtors.add(Map.entry(entry.getKey(), diff.abs()));
            } else if (diff.compareTo(BigDecimal.valueOf(0.01)) > 0) {
                creditors.add(Map.entry(entry.getKey(), diff));
            }
        }

        java.util.List<TransferItem> transfers = new java.util.ArrayList<>();
        int i = 0, j = 0;
        while (i < debtors.size() && j < creditors.size()) {
            BigDecimal owe = debtors.get(i).getValue();
            BigDecimal receive = creditors.get(j).getValue();
            BigDecimal settle = owe.min(receive).setScale(2, java.math.RoundingMode.HALF_UP);
            if (settle.compareTo(BigDecimal.ZERO) > 0) {
                transfers.add(TransferItem.builder()
                        .fromUser(memberNames.get(debtors.get(i).getKey()))
                        .toUser(memberNames.get(creditors.get(j).getKey()))
                        .amount(settle)
                        .build());
            }
            if (owe.compareTo(receive) > 0) {
                debtors.set(i, Map.entry(debtors.get(i).getKey(), owe.subtract(settle)));
                j++;
            } else if (receive.compareTo(owe) > 0) {
                creditors.set(j, Map.entry(creditors.get(j).getKey(), receive.subtract(settle)));
                i++;
            } else {
                i++;
                j++;
            }
        }

        return AaSettlementVO.builder()
                .totalSpent(total)
                .memberCount(headcount)
                .perPerson(perPerson)
                .transfers(transfers)
                .build();
    }

    public TripRecapVO getTripRecap(Long userId, Long tripId) {
        Trip trip = requireAccessibleTrip(userId, tripId);
        ExpenseSummaryVO exp = getExpenseSummary(userId, tripId);
        BigDecimal budgetMax = trip.getBudgetMax() != null ? trip.getBudgetMax() : BigDecimal.ZERO;
        BigDecimal spent = exp.getTotalSpent() != null ? exp.getTotalSpent() : BigDecimal.ZERO;
        BigDecimal delta = budgetMax.compareTo(BigDecimal.ZERO) > 0 ? budgetMax.subtract(spent) : BigDecimal.ZERO;
        return TripRecapVO.builder()
                .tripId(String.valueOf(trip.getId()))
                .title(trip.getTitle())
                .totalDays(trip.getTotalDays() == null ? 1 : trip.getTotalDays())
                .budgetMin(trip.getBudgetMin())
                .budgetMax(trip.getBudgetMax())
                .totalSpent(spent)
                .budgetSaved(delta)
                .expenseCount(exp.getItems().size())
                .byCategory(exp.getByCategory())
                .build();
    }

    @Data
    @Builder
    public static class AaSettlementVO {
        private BigDecimal totalSpent;
        private int memberCount;
        private BigDecimal perPerson;
        private List<TransferItem> transfers;
    }

    @Data
    @Builder
    public static class TransferItem {
        private String fromUser;
        private String toUser;
        private BigDecimal amount;
    }

    @Data
    @Builder
    public static class TripRecapVO {
        private String tripId;
        private String title;
        private int totalDays;
        private BigDecimal budgetMin;
        private BigDecimal budgetMax;
        private BigDecimal totalSpent;
        private BigDecimal budgetSaved;
        private int expenseCount;
        private Map<String, BigDecimal> byCategory;
    }

    private Trip requireAccessibleTrip(Long userId, Long tripId) {
        Trip trip = tripMapper.selectById(tripId);
        if (trip == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "行程不存在");
        }
        if (trip.getOwnerId().equals(userId)) {
            return trip;
        }
        boolean shared = shareMapper.selectCount(new LambdaQueryWrapper<TripShareMember>()
                .eq(TripShareMember::getTripId, tripId)
                .eq(TripShareMember::getMemberUserId, userId)) > 0;
        if (!shared) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        return trip;
    }

    private String normalizeChecklistCategory(String raw) {
        String up = raw == null ? "OTHER" : raw.trim().toUpperCase();
        return switch (up) {
            case "DOCS", "CLOTHES", "GEAR" -> up;
            default -> "OTHER";
        };
    }

    private String normalizeExpenseCategory(String raw) {
        String up = raw == null ? "OTHER" : raw.trim().toUpperCase();
        return switch (up) {
            case "TRANSPORT", "HOTEL", "FOOD", "TICKET", "SHOPPING" -> up;
            default -> "OTHER";
        };
    }

    private ChecklistItemVO toChecklistVO(TripChecklistItem i) {
        return ChecklistItemVO.builder()
                .itemId(String.valueOf(i.getId()))
                .tripId(String.valueOf(i.getTripId()))
                .category(i.getCategory())
                .title(i.getTitle())
                .checked(Boolean.TRUE.equals(i.getChecked()))
                .sortOrder(i.getSortOrder() == null ? 100 : i.getSortOrder())
                .build();
    }

    private ExpenseSummaryVO.ExpenseItemVO toExpenseVO(TripExpense e) {
        return ExpenseSummaryVO.ExpenseItemVO.builder()
                .expenseId(String.valueOf(e.getId()))
                .tripId(String.valueOf(e.getTripId()))
                .category(e.getCategory())
                .title(e.getTitle())
                .amount(e.getAmount())
                .currency(e.getCurrency())
                .note(e.getNote())
                .spentAt(e.getSpentAt())
                .build();
    }

    private TripShareVO toShareVO(TripShareMember s) {
        return TripShareVO.builder()
                .shareId(String.valueOf(s.getId()))
                .tripId(String.valueOf(s.getTripId()))
                .role(s.getRole())
                .inviteToken(s.getInviteToken())
                .memberName(s.getMemberName())
                .joined(s.getMemberUserId() != null)
                .joinedAt(s.getJoinedAt())
                .build();
    }
}
