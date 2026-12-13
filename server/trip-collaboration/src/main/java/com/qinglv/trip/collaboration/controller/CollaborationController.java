package com.qinglv.trip.collaboration.controller;

import com.qinglv.trip.collaboration.dto.AddChecklistItemRequest;
import com.qinglv.trip.collaboration.dto.AddExpenseRequest;
import com.qinglv.trip.collaboration.dto.CreateShareRequest;
import com.qinglv.trip.collaboration.service.CollaborationService;
import com.qinglv.trip.collaboration.vo.ChecklistItemVO;
import com.qinglv.trip.collaboration.vo.ExpenseSummaryVO;
import com.qinglv.trip.collaboration.vo.TripShareVO;
import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.security.SecurityContextHelper;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CollaborationController {

    private final CollaborationService collaborationService;

    @GetMapping("/trips/{tripId}/checklist")
    public R<List<ChecklistItemVO>> listChecklist(@PathVariable("tripId") Long tripId) {
        return R.ok(collaborationService.listChecklist(SecurityContextHelper.requireCurrentUserId(), tripId));
    }

    @PostMapping("/trips/{tripId}/checklist")
    public R<ChecklistItemVO> addChecklistItem(@PathVariable("tripId") Long tripId,
                                               @Valid @RequestBody AddChecklistItemRequest request) {
        return R.ok(collaborationService.addChecklistItem(SecurityContextHelper.requireCurrentUserId(), tripId, request));
    }

    @PatchMapping("/trips/{tripId}/checklist/{itemId}/toggle")
    public R<ChecklistItemVO> toggleChecklistItem(@PathVariable("tripId") Long tripId,
                                                  @PathVariable("itemId") Long itemId) {
        return R.ok(collaborationService.toggleChecklistItem(SecurityContextHelper.requireCurrentUserId(), tripId, itemId));
    }

    @DeleteMapping("/trips/{tripId}/checklist/{itemId}")
    public R<Void> deleteChecklistItem(@PathVariable("tripId") Long tripId,
                                       @PathVariable("itemId") Long itemId) {
        collaborationService.deleteChecklistItem(SecurityContextHelper.requireCurrentUserId(), tripId, itemId);
        return R.ok(null);
    }

    @GetMapping("/trips/{tripId}/expenses")
    public R<ExpenseSummaryVO> getExpenses(@PathVariable("tripId") Long tripId) {
        return R.ok(collaborationService.getExpenseSummary(SecurityContextHelper.requireCurrentUserId(), tripId));
    }

    @GetMapping("/trips/{tripId}/expenses/settlement")
    public R<CollaborationService.AaSettlementVO> getAaSettlement(@PathVariable("tripId") Long tripId) {
        return R.ok(collaborationService.getAaSettlement(SecurityContextHelper.requireCurrentUserId(), tripId));
    }

    @GetMapping("/trips/{tripId}/recap")
    public R<CollaborationService.TripRecapVO> getTripRecap(@PathVariable("tripId") Long tripId) {
        return R.ok(collaborationService.getTripRecap(SecurityContextHelper.requireCurrentUserId(), tripId));
    }

    @PostMapping("/trips/{tripId}/expenses")
    public R<ExpenseSummaryVO.ExpenseItemVO> addExpense(@PathVariable("tripId") Long tripId,
                                                        @Valid @RequestBody AddExpenseRequest request) {
        return R.ok(collaborationService.addExpense(SecurityContextHelper.requireCurrentUserId(), tripId, request));
    }

    @DeleteMapping("/trips/{tripId}/expenses/{expenseId}")
    public R<Void> deleteExpense(@PathVariable("tripId") Long tripId,
                                 @PathVariable("expenseId") Long expenseId) {
        collaborationService.deleteExpense(SecurityContextHelper.requireCurrentUserId(), tripId, expenseId);
        return R.ok(null);
    }

    @PostMapping("/trips/{tripId}/shares")
    public R<TripShareVO> createShare(@PathVariable("tripId") Long tripId,
                                      @RequestBody(required = false) CreateShareRequest request) {
        return R.ok(collaborationService.createShare(SecurityContextHelper.requireCurrentUserId(), tripId, request));
    }

    @GetMapping("/trips/{tripId}/shares")
    public R<List<TripShareVO>> listShares(@PathVariable("tripId") Long tripId) {
        return R.ok(collaborationService.listShares(SecurityContextHelper.requireCurrentUserId(), tripId));
    }

    @PostMapping("/shares/{token}/join")
    public R<TripShareVO> joinByToken(@PathVariable("token") String token) {
        return R.ok(collaborationService.joinByToken(SecurityContextHelper.requireCurrentUserId(), token));
    }

    @DeleteMapping("/trips/{tripId}/shares/{shareId}")
    public R<Void> deleteShare(@PathVariable("tripId") Long tripId,
                               @PathVariable("shareId") Long shareId) {
        collaborationService.deleteShare(SecurityContextHelper.requireCurrentUserId(), tripId, shareId);
        return R.ok(null);
    }
}
