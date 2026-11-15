package com.givinghands.givinghands.service.impl;

import com.givinghands.givinghands.dto.DonationDTO;
import com.givinghands.givinghands.entity.Campaign;
import com.givinghands.givinghands.entity.Donation;
import com.givinghands.givinghands.notification.NotificationEvents;
import com.givinghands.givinghands.notification.NotificationPublisher;
import com.givinghands.givinghands.repository.CampaignRepository;
import com.givinghands.givinghands.repository.DonationRepository;
import com.givinghands.givinghands.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Focused tests for DR-02 / C-05 (MR-03) and DR-03 / C-06 (MR-04). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DonationServiceImplTest {

    @Mock DonationRepository donationRepository;
    @Mock UserRepository userRepository;
    @Mock CampaignRepository campaignRepository;
    @Mock NotificationPublisher notificationPublisher;

    @InjectMocks DonationServiceImpl service;

    private Campaign campaign;

    @BeforeEach
    void setUp() {
        campaign = new Campaign();
        campaign.setId(5L);
        campaign.setTitle("Clean Water");
        campaign.setStatus("APPROVED");
        campaign.setGoalAmount(100.0);
        campaign.setCurrentAmount(0.0);
        campaign.setDeadline(LocalDate.now().plusDays(30));

        when(userRepository.existsById(1L)).thenReturn(true);
        when(campaignRepository.findById(5L)).thenReturn(Optional.of(campaign));
        when(campaignRepository.save(any(Campaign.class))).thenAnswer(inv -> inv.getArgument(0));
        when(donationRepository.save(any(Donation.class))).thenAnswer(inv -> {
            Donation d = inv.getArgument(0);
            d.setId(100L);
            return d;
        });
    }

    private DonationDTO donation(Double amount) {
        DonationDTO dto = new DonationDTO();
        dto.setUserId(1L);
        dto.setCampaignId(5L);
        dto.setAmount(amount);
        return dto;
    }

    // F-05
    @ParameterizedTest
    @ValueSource(doubles = {-50.0, 0.0})
    void zeroOrNegativeAmountIsRejected(double amount) {
        assertThrows(RuntimeException.class, () -> service.submitDonation(donation(amount)));
        verify(donationRepository, never()).save(any(Donation.class));
        assertEquals(0.0, campaign.getCurrentAmount());
    }

    // F-05
    @Test
    void missingAmountIsRejected() {
        assertThrows(RuntimeException.class, () -> service.submitDonation(donation(null)));
        verify(donationRepository, never()).save(any(Donation.class));
    }

    // F-06
    @ParameterizedTest
    @ValueSource(strings = {"PENDING", "REJECTED"})
    void campaignThatIsNotApprovedIsRejected(String status) {
        campaign.setStatus(status);
        assertThrows(RuntimeException.class, () -> service.submitDonation(donation(10.0)));
        verify(donationRepository, never()).save(any(Donation.class));
    }

    // F-07
    @Test
    void campaignPastDeadlineIsRejected() {
        campaign.setDeadline(LocalDate.now().minusDays(1));
        assertThrows(RuntimeException.class, () -> service.submitDonation(donation(10.0)));
        verify(donationRepository, never()).save(any(Donation.class));
    }

    // F-08
    @Test
    void unknownUserIsRejected() {
        when(userRepository.existsById(1L)).thenReturn(false);
        assertThrows(RuntimeException.class, () -> service.submitDonation(donation(10.0)));
        verify(donationRepository, never()).save(any(Donation.class));
    }

    // F-08
    @Test
    void unknownCampaignIsRejected() {
        when(campaignRepository.findById(5L)).thenReturn(Optional.empty());
        assertThrows(RuntimeException.class, () -> service.submitDonation(donation(10.0)));
        verify(donationRepository, never()).save(any(Donation.class));
    }

    // F-09
    @Test
    void validDonationIsSavedAndIncreasesTheCampaignTotal() {
        service.submitDonation(donation(25.0));

        verify(donationRepository, times(1)).save(any(Donation.class));
        assertEquals(25.0, campaign.getCurrentAmount());
        verify(notificationPublisher, times(1))
                .publish(eq(NotificationEvents.USER_DONATION_SUBMITTED), any());
    }

    // F-10 (only checks the annotation; real rollback is checked in the integration run on SQL Server)
    @Test
    void submitDonationIsTransactional() throws NoSuchMethodException {
        assertNotNull(DonationServiceImpl.class
                .getMethod("submitDonation", DonationDTO.class)
                .getAnnotation(Transactional.class));
    }

    // F-11
    @Test
    void notificationFailureDoesNotCancelTheDonation() {
        doThrow(new RuntimeException("mail down")).when(notificationPublisher).publish(anyString(), any());

        service.submitDonation(donation(25.0));

        assertEquals(25.0, campaign.getCurrentAmount());
        verify(donationRepository, times(1)).save(any(Donation.class));
    }

    // F-12, F-13
    @Test
    void goalEventsArePublishedOnlyWhenTheGoalIsFirstReached() {
        service.submitDonation(donation(60.0));
        verify(notificationPublisher, never()).publish(eq(NotificationEvents.ADMIN_CAMPAIGN_GOAL_REACHED), any());

        service.submitDonation(donation(40.0));
        verify(notificationPublisher, times(1)).publish(eq(NotificationEvents.ADMIN_CAMPAIGN_GOAL_REACHED), any());
        verify(notificationPublisher, times(1)).publish(eq(NotificationEvents.NEWSLETTER_CAMPAIGN_GOAL_REACHED), any());

        service.submitDonation(donation(10.0));
        verify(notificationPublisher, times(1)).publish(eq(NotificationEvents.ADMIN_CAMPAIGN_GOAL_REACHED), any());
        verify(notificationPublisher, times(1)).publish(eq(NotificationEvents.NEWSLETTER_CAMPAIGN_GOAL_REACHED), any());
        assertEquals(110.0, campaign.getCurrentAmount());
    }

    // F-14
    @Test
    void singleDonationThatJumpsPastTheGoalPublishesOnce() {
        service.submitDonation(donation(150.0));
        verify(notificationPublisher, times(1)).publish(eq(NotificationEvents.ADMIN_CAMPAIGN_GOAL_REACHED), any());
    }
}
