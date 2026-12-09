package com.givinghands.givinghands.service.impl;

import com.givinghands.givinghands.entity.Campaign;
import com.givinghands.givinghands.entity.Donation;
import com.givinghands.givinghands.entity.User;
import com.givinghands.givinghands.entity.Volunteer;
import com.givinghands.givinghands.notification.NotificationEventType;
import com.givinghands.givinghands.notification.NotificationRequest;
import com.givinghands.givinghands.repository.CampaignRepository;
import com.givinghands.givinghands.repository.DonationRepository;
import com.givinghands.givinghands.repository.UserRepository;
import com.givinghands.givinghands.repository.VolunteerRepository;
import com.givinghands.givinghands.service.InAppNotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * MR-17: every event reaches the expected recipient(s) through the in-platform channel.
 * ORG_WELCOME_APPROVED is covered here at service level; the listener deliberately skips it (P-02).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class NotificationRecipientsTest {

    @Mock InAppNotificationService inApp;
    @Mock UserRepository userRepository;
    @Mock CampaignRepository campaignRepository;
    @Mock DonationRepository donationRepository;
    @Mock VolunteerRepository volunteerRepository;

    private User donor, org, admin1, admin2, user2;
    private Campaign campaign;

    @BeforeEach
    void setUp() {
        donor = user(1L, "donor@example.com", "USER");
        user2 = user(2L, "user2@example.com", "USER");
        org = user(3L, "org@example.com", "ORGANIZATION");
        admin1 = user(4L, "admin1@example.com", "ADMIN");
        admin2 = user(5L, "admin2@example.com", "ADMIN");

        campaign = new Campaign();
        campaign.setId(9L);
        campaign.setTitle("Clean Water");
        campaign.setGoalAmount(1000.0);
        campaign.setCurrentAmount(1000.0);
        campaign.setDeadline(LocalDate.now().plusDays(10));
        campaign.setStatus("APPROVED");
        campaign.setAllowVolunteers(true);
        campaign.setCreator(org);

        when(campaignRepository.findById(9L)).thenReturn(Optional.of(campaign));
        when(userRepository.findById(3L)).thenReturn(Optional.of(org));
        when(userRepository.findAll()).thenReturn(List.of(donor, user2, org, admin1, admin2));
    }

    private static User user(Long id, String email, String role) {
        User u = new User();
        u.setId(id);
        u.setEmail(email);
        u.setName(email);
        u.setRole(role);
        return u;
    }

    private List<NotificationRequest> delivered(int expected) {
        ArgumentCaptor<NotificationRequest> cap = ArgumentCaptor.forClass(NotificationRequest.class);
        verify(inApp, times(expected)).deliver(cap.capture());
        return cap.getAllValues();
    }

    private Volunteer volunteer() {
        Volunteer v = new Volunteer();
        v.setId(20L);
        v.setUser(donor);
        v.setCampaign(campaign);
        when(volunteerRepository.findById(20L)).thenReturn(Optional.of(v));
        return v;
    }

    // ---------------------------------------------------------------- user events

    @Test
    void donationSubmitted_goesToTheDonor() {
        Donation d = new Donation();
        d.setId(30L);
        d.setUserId(1L);
        d.setCampaignId(9L);
        d.setAmount(50.0);
        d.setDate(LocalDate.now());
        when(donationRepository.findById(30L)).thenReturn(Optional.of(d));
        when(userRepository.findById(1L)).thenReturn(Optional.of(donor));

        new UserNotificationServiceImpl(donationRepository, volunteerRepository, userRepository,
                campaignRepository, inApp).notifyDonationSubmitted(30L);

        NotificationRequest r = delivered(1).get(0);
        assertEquals(NotificationEventType.USER_DONATION_SUBMITTED, r.eventType());
        assertEquals("donor@example.com", r.recipient().email());
        assertEquals(9L, r.context().asMap().get("campaignId"));
    }

    @Test
    void volunteerApprovedAndRejected_goToTheApplicant() {
        volunteer();
        UserNotificationServiceImpl svc = new UserNotificationServiceImpl(donationRepository,
                volunteerRepository, userRepository, campaignRepository, inApp);

        svc.notifyVolunteerApproved(20L);
        svc.notifyVolunteerRejected(20L);

        List<NotificationRequest> sent = delivered(2);
        assertEquals(NotificationEventType.USER_VOLUNTEER_APPROVED, sent.get(0).eventType());
        assertEquals(NotificationEventType.USER_VOLUNTEER_REJECTED, sent.get(1).eventType());
        sent.forEach(r -> assertEquals("donor@example.com", r.recipient().email()));
    }

    // ----------------------------------------------------------- organization events

    @Test
    void organizationEvents_goToTheCampaignOrganization() {
        volunteer();
        OrganizationNotificationServiceImpl svc = new OrganizationNotificationServiceImpl(
                volunteerRepository, campaignRepository, userRepository, inApp);

        svc.notifyVolunteerApplied(20L);
        svc.notifyCampaignApproved(9L);
        svc.notifyCampaignRejected(9L);
        svc.notifyOrganizationRegistered(3L);
        svc.notifyOrganizationWelcomeApproved(3L);

        List<NotificationRequest> sent = delivered(5);
        assertEquals(NotificationEventType.ORG_VOLUNTEER_APPLIED, sent.get(0).eventType());
        assertEquals(NotificationEventType.ORG_CAMPAIGN_APPROVED, sent.get(1).eventType());
        assertEquals(NotificationEventType.ORG_CAMPAIGN_REJECTED, sent.get(2).eventType());
        assertEquals(NotificationEventType.ORG_REGISTRATION_WELCOME, sent.get(3).eventType());
        assertEquals(NotificationEventType.ORG_WELCOME_APPROVED, sent.get(4).eventType());
        sent.forEach(r -> assertEquals("org@example.com", r.recipient().email()));
        assertEquals(9L, sent.get(0).context().asMap().get("campaignId"));
    }

    // ---------------------------------------------------------------- admin events

    @Test
    void adminEvents_reachEveryAdminAndNobodyElse() {
        AdminNotificationServiceImpl svc = new AdminNotificationServiceImpl(userRepository, campaignRepository, inApp);

        svc.notifyCampaignGoalReached(9L);
        svc.notifyNewCampaignRequest(9L);
        svc.notifyNewOrganizationRegistered(3L);

        List<NotificationRequest> sent = delivered(6); // 3 events x 2 admins
        for (NotificationEventType type : List.of(NotificationEventType.ADMIN_CAMPAIGN_GOAL_REACHED,
                NotificationEventType.ADMIN_NEW_CAMPAIGN_REQUEST, NotificationEventType.ADMIN_NEW_ORG_REGISTERED)) {
            List<String> recipients = sent.stream().filter(r -> r.eventType() == type)
                    .map(r -> r.recipient().email()).toList();
            assertEquals(List.of("admin1@example.com", "admin2@example.com"), recipients, type.name());
        }
    }

    // ------------------------------------------------------------ newsletter events

    @Test
    void newsletterEvents_goToRegisteredUserAccountsOnly() {
        NewsletterNotificationServiceImpl svc = new NewsletterNotificationServiceImpl(
                userRepository, campaignRepository, inApp);

        svc.notifyCampaignApprovedActive(9L);
        svc.notifyCampaignGoalReached(9L);
        svc.notifyVolunteerOpportunityAvailable(9L);

        List<NotificationRequest> sent = delivered(6); // 3 events x 2 USER accounts
        sent.forEach(r -> assertTrue(
                r.recipient().email().equals("donor@example.com") || r.recipient().email().equals("user2@example.com"),
                "unexpected recipient " + r.recipient().email()));
    }

    @Test
    void volunteerOpportunity_isSkippedWhenVolunteeringIsDisabled() {
        campaign.setAllowVolunteers(false);
        new NewsletterNotificationServiceImpl(userRepository, campaignRepository, inApp)
                .notifyVolunteerOpportunityAvailable(9L);
        verify(inApp, never()).deliver(any());
    }
}
