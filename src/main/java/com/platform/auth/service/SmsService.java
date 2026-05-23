package com.platform.auth.service;

import com.twilio.Twilio;
import com.twilio.rest.api.v2010.account.Message;
import com.twilio.type.PhoneNumber;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class SmsService {

    @Value("${twilio.account-sid}")
    private String accountSid;

    @Value("${twilio.auth-token}")
    private String authToken;

    @Value("${twilio.from-number}")
    private String fromNumber;

    @Value("${twilio.dlt-entity-id}")
    private String dltEntityId;

    @PostConstruct
    public void init() {
        Twilio.init(accountSid, authToken);
    }

    public void sendOtp(String toMobile, String otp) {
        try {
            Message.creator(
                    new PhoneNumber(toMobile),
                    new PhoneNumber(fromNumber),
                    String.format("Your matrimonial platform OTP is %s. Valid for 10 minutes. Do not share.", otp)
            )
            // DLT registered sender ID required for India
            .create();

            log.info("SMS OTP sent to mobile hash (not logged for privacy)");
        } catch (Exception e) {
            log.error("Failed to send SMS OTP", e);
            throw new RuntimeException("Failed to send OTP via SMS", e);
        }
    }
}
