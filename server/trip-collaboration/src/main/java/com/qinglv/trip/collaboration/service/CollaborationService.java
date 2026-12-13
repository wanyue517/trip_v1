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
