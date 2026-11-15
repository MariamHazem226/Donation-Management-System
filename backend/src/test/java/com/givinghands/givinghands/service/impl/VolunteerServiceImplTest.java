package com.givinghands.givinghands.service.impl;

import com.givinghands.givinghands.dto.VolunteerDTO;
import com.givinghands.givinghands.entity.Campaign;
import com.givinghands.givinghands.entity.User;
import com.givinghands.givinghands.entity.Volunteer;
import com.givinghands.givinghands.exception.ConflictException;
import com.givinghands.givinghands.notification.NotificationPublisher;
import com.givinghands.givinghands.repository.CampaignRepository;
import com.givinghands.givinghands.repository.UserRepository;
import com.givinghands.givinghands.repository.VolunteerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Focused tests for DR-01 / C-04 (MR-02): duplicate volunteer application. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class VolunteerServiceImplTest {

    @Mock VolunteerRepository volunteerRepository;
    @Mock UserRepository userRepository;
    @Mock CampaignRepository campaignRepository;
    @Mock NotificationPublisher notificationPublisher;

    @InjectMocks VolunteerServiceImpl service;

    private User user;
    private Campaign campaign;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(1L);
        user.setName("Sara");
        user.setEmail("sara@example.com");
        user.setRole("USER");

        campaign = new Campaign();
        campaign.setId(5L);
        campaign.setTitle("Clean Water");
        campaign.setStatus("APPROVED");
        campaign.setAllowVolunteers(true);

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(campaignRepository.findById(5L)).thenReturn(Optional.of(campaign));
    }

    private VolunteerDTO request() {
        VolunteerDTO dto = new VolunteerDTO();
        dto.setUserId(1L);
        dto.setCampaignId(5L);
        dto.setWhyJoin("I want to help");
        return dto;
    }

    // F-01
    @Test
    void firstApplicationIsSavedAsPendingAndPublishesOneEvent() {
        when(volunteerRepository.existsByUser_IdAndCampaign_Id(1L, 5L)).thenReturn(false);
        when(volunteerRepository.save(any(Volunteer.class))).thenAnswer(inv -> {
            Volunteer v = inv.getArgument(0);
            v.setId(10L);
            return v;
        });

        VolunteerDTO result = service.applyVolunteer(request());

        assertEquals("PENDING", result.getStatus());
        verify(volunteerRepository, times(1)).save(any(Volunteer.class));
        verify(notificationPublisher, times(1)).publish(anyString(), any());
    }

    // F-02
    @Test
    void secondApplicationThrowsConflictAndSavesNothing() {
        when(volunteerRepository.existsByUser_IdAndCampaign_Id(1L, 5L)).thenReturn(true);

        ConflictException ex = assertThrows(ConflictException.class, () -> service.applyVolunteer(request()));

        assertEquals("You have already applied to this campaign", ex.getMessage());
        verify(volunteerRepository, never()).save(any(Volunteer.class));
        verify(notificationPublisher, never()).publish(anyString(), any());
    }

    // F-04
    @Test
    void constraintViolationFromConcurrentRequestBecomesConflict() {
        when(volunteerRepository.existsByUser_IdAndCampaign_Id(1L, 5L)).thenReturn(false);
        when(volunteerRepository.save(any(Volunteer.class)))
                .thenThrow(new DataIntegrityViolationException("uq_volunteers_user_campaign"));

        assertThrows(ConflictException.class, () -> service.applyVolunteer(request()));
        verify(notificationPublisher, never()).publish(anyString(), any());
    }
}
