package com.lokvanta;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class LokvantaApplication {
    public static void main(String[] args) {
        SpringApplication.run(LokvantaApplication.class, args);
    }
}
