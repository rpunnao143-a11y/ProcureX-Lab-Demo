
package com.procurex.service;

import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class EmailService {

    private final JavaMailSender mailSender;

    public EmailService(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    public void sendBidDecisionEmail(
            String toEmail,
            String bidderName,
            String tenderTitle,
            String decision) {

        SimpleMailMessage message = new SimpleMailMessage();

        message.setTo(toEmail);
        message.setSubject("ProcureX - Bid Status Update");

        message.setText(
                "Hello " + bidderName + ",\n\n" +
                        "Your bid for the tender '" + tenderTitle +
                        "' has been " + decision.toLowerCase() + ".\n\n" +
                        "Please log in to ProcureX to view your bid details.\n\n" +
                        "Regards,\n" +
                        "ProcureX Team"
        );

        mailSender.send(message);
    }
}
