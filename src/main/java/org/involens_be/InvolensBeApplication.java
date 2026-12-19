package org.involens_be;

import lombok.extern.slf4j.Slf4j;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@Slf4j
public class InvolensBeApplication {

    /** Launches the application. */
    public static void main(String[] args) {
        log.info("Start launching the application.");
        SpringApplication.run(InvolensBeApplication.class, args);
    }

}
