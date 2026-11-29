
package com.procurex.service;

import com.procurex.event.BidDecisionEmailEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailException;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class BidDecisionEmailListenerTest {

    @Mock
    private EmailService emailService;

    private BidDecisionEmailListener listener;

    @BeforeEach
    void setUp() {
        listener = new BidDecisionEmailListener(emailService);
    }

    @Test
    void sendsAcceptedDecisionEmail() {
        BidDecisionEmailEvent event = new BidDecisionEmailEvent(
                "owner@example.com",
                "Owner Personal Name",
                "Test Tender",
                "ACCEPTED"
        );

        listener.sendBidDecisionEmail(event);

        verify(emailService).sendBidDecisionEmail(
                "owner@example.com",
                "Owner Personal Name",
                "Test Tender",
                "ACCEPTED"
        );
    }

    @Test
    void sendsRejectedDecisionEmail() {
        BidDecisionEmailEvent event = new BidDecisionEmailEvent(
                "owner@example.com",
                "Owner Personal Name",
                "Test Tender",
                "REJECTED"
        );

        listener.sendBidDecisionEmail(event);

        verify(emailService).sendBidDecisionEmail(
                "owner@example.com",
                "Owner Personal Name",
                "Test Tender",
                "REJECTED"
        );
    }

    @Test
    void catchesMailExceptionWithoutPropagatingIt() {
        BidDecisionEmailEvent event = new BidDecisionEmailEvent(
                "owner@example.com",
                "Owner Personal Name",
                "Test Tender",
                "ACCEPTED"
        );

        doThrow(new MailException("Test mail failure") {})
                .when(emailService)
                .sendBidDecisionEmail(
                        "owner@example.com",
                        "Owner Personal Name",
                        "Test Tender",
                        "ACCEPTED"
                );

        assertDoesNotThrow(() -> listener.sendBidDecisionEmail(event));

        verify(emailService).sendBidDecisionEmail(
                "owner@example.com",
                "Owner Personal Name",
                "Test Tender",
                "ACCEPTED"
        );
    }
}
