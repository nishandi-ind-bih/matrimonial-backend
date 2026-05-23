package com.platform;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class MatrimonialApplication {

    public static void main(String[] args) {
        SpringApplication.run(MatrimonialApplication.class, args);
    }
}
