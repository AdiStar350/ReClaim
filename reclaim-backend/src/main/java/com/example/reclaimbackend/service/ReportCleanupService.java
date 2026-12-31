package com.example.reclaimbackend.service;

import com.example.reclaimbackend.model.Claim;
import com.example.reclaimbackend.model.ClosureReasons;
import com.example.reclaimbackend.model.Item;
import com.example.reclaimbackend.repository.ClaimRepository;
import com.example.reclaimbackend.repository.ItemRepository;
import com.example.reclaimbackend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Tidies up what hangs off a report when it closes or is deleted:
 * waiting claims, and private found reports aimed at it.
 * Call these inside a transaction.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ReportCleanupService {

    private final ItemRepository itemRepository;
    private final ClaimRepository claimRepository;
    private final UserRepository userRepository;
    private final PushNotificationService pushNotificationService;

    /**
     * Declines every claim still pending on an item and tells the claimants.
     */
    public void declinePendingClaims(Item item) {
        for (Claim pending : claimRepository.findByItemIdAndStatus(item.getId(), "PENDING")) {
            pending.setStatus("REJECTED");
            pending.setClosureReason(ClosureReasons.CLAIM_DECLINED);
            pending.setDecisionAcknowledged(false);
            claimRepository.save(pending);
            notifyClaimant(pending, item, false);
        }
    }

    /**
     * Closes the open private found reports aimed at a lost report that is going away.
     * Only its owner could act on them, so they would be stuck open otherwise.
     */
    public void closePrivateReportsFor(Item lostItem) {
        for (Item targeted : itemRepository.findByTargetLostReportIdIn(
                List.of(lostItem.getId()))) {
            if ("CLOSED".equalsIgnoreCase(targeted.getStatus())) {
                continue;
            }
            targeted.setStatus("CLOSED");
            targeted.setClosureReason(ClosureReasons.LOST_REPORT_CLOSED);
            itemRepository.save(targeted);
            declinePendingClaims(targeted);
        }
    }

    /**
     * Deletes a report and its claims. The photo is separate, because
     * a file delete cannot be undone if the transaction fails.
     */
    public void deleteReport(Item item) {
        closePrivateReportsFor(item);
        claimRepository.deleteByItemId(item.getId());
        itemRepository.deleteById(item.getId());
    }

    /**
     * Tells the claimant the decision. A failed push does not undo it.
     */
    public void notifyClaimant(Claim claim, Item item, boolean approved) {
        try {
            if (claim.getClaimantId() != null) {
                userRepository.findById(claim.getClaimantId()).ifPresent(claimant ->
                        pushNotificationService.notifyClaimDecision(
                                claimant, item, claim, approved));
            }
        } catch (Exception e) {
            log.warn("Claim-decision notification failed for claim {}: {}",
                    claim.getId(), e.getMessage());
        }
    }
}
