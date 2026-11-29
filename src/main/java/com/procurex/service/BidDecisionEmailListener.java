
package com.procurex.service;

import com.procurex.event.BidDecisionEmailEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class BidDecisionEmailListener {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(BidDecisionEmailListener.class);

    private final EmailService emailService;

    public BidDecisionEmailListener(EmailService emailService) {
        this.emailService = emailService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void sendBidDecisionEmail(BidDecisionEmailEvent event) {
        try {
            emailService.sendBidDecisionEmail(
                    event.bidderEmail(),
                    event.bidderName(),
                    event.tenderTitle(),
                    event.decision()
            );
        } catch (MailException ex) {
            LOGGER.warn(
                    "Bid decision email delivery failed after commit ({}).",
                    ex.getClass().getSimpleName()
            );
        }
    }
}
