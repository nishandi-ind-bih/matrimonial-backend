package com.platform.common.aws;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.ses.SesClient;
import software.amazon.awssdk.services.ses.model.*;

@Service
@Slf4j
public class SesService {

    private final SesClient sesClient;

    @Value("${ses.from-address:noreply@yourdomain.com}")
    private String fromAddress;

    public SesService() {
        this.sesClient = SesClient.builder()
                .region(Region.AP_SOUTH_1)
                .build();
    }

    public void sendOtpEmail(String toEmail, String otp) {
        try {
            SendEmailRequest request = SendEmailRequest.builder()
                    .source(fromAddress)
                    .destination(Destination.builder().toAddresses(toEmail).build())
                    .message(software.amazon.awssdk.services.ses.model.Message.builder()
                            .subject(Content.builder().data("Your verification OTP").charset("UTF-8").build())
                            .body(Body.builder()
                                    .text(Content.builder()
                                            .data("Your OTP is: " + otp + "\nValid for 10 minutes. Do not share.")
                                            .charset("UTF-8")
                                            .build())
                                    .build())
                            .build())
                    .build();

            sesClient.sendEmail(request);
            log.info("OTP email sent (recipient not logged for privacy)");
        } catch (Exception e) {
            log.error("Failed to send OTP email via SES", e);
            throw new RuntimeException("Failed to send OTP email", e);
        }
    }
}
