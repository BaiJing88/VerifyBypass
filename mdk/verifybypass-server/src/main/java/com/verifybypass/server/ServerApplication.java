package com.verifybypass.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class ServerApplication {
    public static void main(String[] args) {
        SpringApplication.run(ServerApplication.class, args);
        System.out.println("VerifyBypass Server started.");
        System.out.println("Check application.properties for port and admin settings.");
    }
}
