package com.typerace;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class TypeRaceApplication {

    public static void main(String[] args) {
        SpringApplication.run(TypeRaceApplication.class, args);
    }
}
