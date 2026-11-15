package com.givinghands.givinghands.service.impl;

import com.givinghands.givinghands.dto.DonationDTO;
import com.givinghands.givinghands.entity.Campaign;
import com.givinghands.givinghands.entity.Donation;
import com.givinghands.givinghands.repository.CampaignRepository;
import com.givinghands.givinghands.repository.DonationRepository;
import com.givinghands.givinghands.repository.UserRepository;
import com.givinghands.givinghands.notification.NotificationEvents;
import com.givinghands.givinghands.notification.NotificationPublisher;
import com.givinghands.givinghands.service.DonationService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DonationServiceImpl implements DonationService {

    private static final Logger log = LoggerFactory.getLogger(DonationServiceImpl.class);

    private final DonationRepository donationRepository;
    private final UserRepository userRepository;
    private final CampaignRepository campaignRepository;
    private final NotificationPublisher notificationPublisher;

    @Override
    @Transactional
    public DonationDTO submitDonation(DonationDTO dto) {
        if (dto.getUserId() == null) {
            throw new RuntimeException("User id is required");
        }
        if (dto.getCampaignId() == null) {
            throw new RuntimeException("Campaign id is required");
        }
        Double amount = dto.getAmount();
        if (amount == null || amount.isNaN() || amount.isInfinite() || amount <= 0) {
            throw new RuntimeException("Donation amount must be greater than 0");
        }
        if (!userRepository.existsById(dto.getUserId())) {
            throw new RuntimeException("User not found");
        }

        Long campaignId = dto.getCampaignId();
        Campaign campaign = campaignRepository.findById(campaignId)
                .orElseThrow(() -> new RuntimeException("Campaign not found"));
        if (!"APPROVED".equalsIgnoreCase(campaign.getStatus())) {
            throw new RuntimeException("This campaign is not accepting donations");
        }
        if (campaign.getDeadline() != null && campaign.getDeadline().isBefore(LocalDate.now())) {
            throw new RuntimeException("This campaign has ended");
        }

        // Total before this donation, used to detect the moment the goal is first reached.
        double previousAmount = campaign.getCurrentAmount() == null ? 0 : campaign.getCurrentAmount();

        Donation donation = new Donation();
        donation.setUserId(dto.getUserId());
        donation.setCampaignId(campaignId);
        donation.setAmount(amount);
        donation.setDate(LocalDate.now());
        donation.setStatus("COMPLETED");

        Donation saved = donationRepository.save(donation);

        updateCampaignFunding(campaignId, amount);

        Campaign updatedCampaign = campaignRepository.findById(campaignId)
                .orElseThrow(() -> new RuntimeException("Campaign not found"));
        Double goal = updatedCampaign.getGoalAmount();
        Double newAmount = updatedCampaign.getCurrentAmount();
        boolean goalJustReached = goal != null && newAmount != null
                && previousAmount < goal && newAmount >= goal;

        // A notification problem must not cancel a valid donation (same approach as AdminServiceImpl).
        try {
            notificationPublisher.publish(
                    NotificationEvents.USER_DONATION_SUBMITTED,
                    Map.of(NotificationEvents.DONATION_ID, saved.getId())
            );
            if (goalJustReached) {
                Map<String, Object> goalPayload = Map.of(NotificationEvents.CAMPAIGN_ID, campaignId);
                notificationPublisher.publish(NotificationEvents.NEWSLETTER_CAMPAIGN_GOAL_REACHED, goalPayload);
                notificationPublisher.publish(NotificationEvents.ADMIN_CAMPAIGN_GOAL_REACHED, goalPayload);
            }
        } catch (RuntimeException e) {
            log.error("Donation id={} saved but notification dispatch failed: {}", saved.getId(), e.getMessage(), e);
        }

        return toDTO(saved);
    }

    @Override
    public List<DonationDTO> getDonationHistory(Long userId) {
        return donationRepository.findByUserId(userId)
                .stream().map(this::toDTO).collect(Collectors.toList());
    }

    @Override
    public void updateCampaignFunding(Long campaignId, Double amount) {
        if (amount == null || amount <= 0) {
            throw new RuntimeException("Donation amount must be greater than 0");
        }
        Campaign campaign = campaignRepository.findById(campaignId)
                .orElseThrow(() -> new RuntimeException("Campaign not found"));
        double updated = (campaign.getCurrentAmount() == null ? 0 : campaign.getCurrentAmount()) + amount;
        campaign.setCurrentAmount(updated);
        campaignRepository.save(campaign);
    }

    private DonationDTO toDTO(Donation d) {
        DonationDTO dto = new DonationDTO();
        dto.setId(d.getId());
        dto.setUserId(d.getUserId());
        dto.setCampaignId(d.getCampaignId());
        dto.setAmount(d.getAmount());
        dto.setDate(d.getDate());
        dto.setStatus(d.getStatus());
        // Enrich DTO with campaign title for profile donation history
        Campaign c = campaignRepository.findById(d.getCampaignId()).orElse(null);
        if (c != null) dto.setCampaignTitle(c.getTitle());
        return dto;
    }
}
