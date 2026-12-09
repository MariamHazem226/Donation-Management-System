package com.givinghands.givinghands.service.impl;

import com.givinghands.givinghands.entity.Campaign;
import com.givinghands.givinghands.entity.User;
import com.givinghands.givinghands.notification.EmailTemplateName;
import com.givinghands.givinghands.notification.NotificationEventType;
import com.givinghands.givinghands.notification.NotificationRecipient;
import com.givinghands.givinghands.notification.NotificationRequest;
import com.givinghands.givinghands.notification.TemplateContext;
import com.givinghands.givinghands.repository.CampaignRepository;
import com.givinghands.givinghands.repository.UserRepository;
import com.givinghands.givinghands.service.NewsletterNotificationService;
import com.givinghands.givinghands.service.InAppNotificationService;
import com.givinghands.givinghands.util.EmailTemplateUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class NewsletterNotificationServiceImpl implements NewsletterNotificationService {

    private static final Logger log = LoggerFactory.getLogger(NewsletterNotificationServiceImpl.class);

    private final UserRepository userRepository;
    private final CampaignRepository campaignRepository;
    private final InAppNotificationService notificationService;

    public NewsletterNotificationServiceImpl(UserRepository userRepository,
                                             CampaignRepository campaignRepository,
                                             InAppNotificationService notificationService) {
        this.userRepository = userRepository;
        this.campaignRepository = campaignRepository;
        this.notificationService = notificationService;
    }

    @Override
    public void notifyCampaignApprovedActive(Long campaignId) {
        Campaign campaign = loadCampaign(campaignId);
        var subscribers = findRecipients();
        if (subscribers.isEmpty()) {
            log.debug("No active newsletter subscribers for campaign approved notification");
            return;
        }

        for (User sub : subscribers) {
            if (sub.getEmail() == null || sub.getEmail().isBlank()) continue;

            TemplateContext ctx = EmailTemplateUtil.baseContext()
                    .put("title", "New Active Campaign")
                    .put("subtitle", "A campaign you may care about is now live")
                    .put("campaignTitle", campaign.getTitle())
                    .put("campaignId", campaign.getId())
                    .put("goalAmount", campaign.getGoalAmount())
                    .put("currentAmount", campaign.getCurrentAmount())
                    .put("deadline", campaign.getDeadline());

            notificationService.deliver(new NotificationRequest(
                    NotificationEventType.NEWSLETTER_CAMPAIGN_APPROVED_ACTIVE,
                    EmailTemplateName.CAMPAIGN_APPROVED_ACTIVE,
                    new NotificationRecipient(sub.getEmail(), sub.getName()),
                    ctx
            ));
        }
        log.info("Queued campaign-approved-active emails for {} subscriber(s), campaignId={}",
                subscribers.size(), campaignId);
    }

    @Override
    public void notifyCampaignGoalReached(Long campaignId) {
        Campaign campaign = loadCampaign(campaignId);
        var subscribers = findRecipients();
        if (subscribers.isEmpty()) {
            return;
        }

        for (User sub : subscribers) {
            if (sub.getEmail() == null || sub.getEmail().isBlank()) continue;

            TemplateContext ctx = EmailTemplateUtil.baseContext()
                    .put("title", "Goal Reached")
                    .put("subtitle", "A campaign you follow reached its fundraising goal")
                    .put("campaignTitle", campaign.getTitle())
                    .put("campaignId", campaign.getId())
                    .put("goalAmount", campaign.getGoalAmount())
                    .put("currentAmount", campaign.getCurrentAmount())
                    .put("deadline", campaign.getDeadline());

            notificationService.deliver(new NotificationRequest(
                    NotificationEventType.NEWSLETTER_CAMPAIGN_GOAL_REACHED,
                    EmailTemplateName.CAMPAIGN_GOAL_REACHED,
                    new NotificationRecipient(sub.getEmail(), sub.getName()),
                    ctx
            ));
        }
        log.info("Queued goal-reached emails for {} subscriber(s), campaignId={}",
                subscribers.size(), campaignId);
    }

    @Override
    public void notifyVolunteerOpportunityAvailable(Long campaignId) {
        Campaign campaign = loadCampaign(campaignId);
        if (!campaign.isAllowVolunteers()) {
            log.debug("Skipping volunteer opportunity email — volunteering disabled for campaign {}", campaignId);
            return;
        }

        var subscribers = findRecipients();
        if (subscribers.isEmpty()) {
            return;
        }

        for (User sub : subscribers) {
            if (sub.getEmail() == null || sub.getEmail().isBlank()) continue;

            TemplateContext ctx = EmailTemplateUtil.baseContext()
                    .put("title", "New Volunteer Opportunity")
                    .put("subtitle", "A campaign is accepting volunteer applications")
                    .put("campaignTitle", campaign.getTitle())
                    .put("campaignId", campaign.getId());

            notificationService.deliver(new NotificationRequest(
                    NotificationEventType.NEWSLETTER_NEW_VOLUNTEER_OPPORTUNITIES_AVAILABLE,
                    EmailTemplateName.NEW_VOLUNTEER_OPPORTUNITY,
                    new NotificationRecipient(sub.getEmail(), sub.getName()),
                    ctx
            ));
        }
        log.info("Queued volunteer-opportunity emails for {} subscriber(s), campaignId={}",
                subscribers.size(), campaignId);
    }

    /**
     * Newsletter-type events have no account for a NewsletterSubscriber, so in-platform they go to
     * every registered USER account (decision for M2 section 2.5). One row per user per event.
     */
    private List<User> findRecipients() {
        return userRepository.findAll().stream()
                .filter(u -> u.getRole() != null && "USER".equalsIgnoreCase(u.getRole().trim()))
                .toList();
    }

    private Campaign loadCampaign(Long campaignId) {
        return campaignRepository.findById(campaignId)
                .orElseThrow(() -> new RuntimeException("Campaign not found: " + campaignId));
    }
}
