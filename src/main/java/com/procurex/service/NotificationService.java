package com.procurex.service;

import com.procurex.dto.NotificationResponse;
import com.procurex.entity.Notification;
import com.procurex.exception.ResourceNotFoundException;
import com.procurex.repository.NotificationRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;

    public NotificationService(NotificationRepository notificationRepository) {
        this.notificationRepository = notificationRepository;
    }

    @Transactional(readOnly = true)
    public List<NotificationResponse> getMyNotifications(String email) {

        return notificationRepository
                .findByRecipient_EmailOrderByCreatedAtDesc(email)
                .stream()
                .map(notification -> new NotificationResponse(
                        notification.getId(),
                        notification.getType(),
                        notification.getMessage(),
                        notification.isRead(),
                        notification.getCreatedAt(),
                        notification.getBid() != null
                                ? notification.getBid().getId()
                                : null
                ))
                .toList();
    }

    public long getUnreadCount(String email) {
        return notificationRepository
                .countByRecipient_EmailAndReadFalse(email);
    }

    @Transactional
    public void markAsRead(Long notificationId, String email) {
        Notification notification = notificationRepository
                .findById(notificationId)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Notification not found with ID: " + notificationId));

        if (!notification.getRecipient().getEmail().equals(email)) {
            throw new AccessDeniedException("You cannot access this notification");
        }

        notification.setRead(true);
    }

    @Transactional
    public void markAllAsRead(String email) {
        List<Notification> notifications =
                notificationRepository
                        .findByRecipient_EmailOrderByCreatedAtDesc(email);

        for (Notification notification : notifications) {
            notification.setRead(true);
        }
    }
}