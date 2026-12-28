package com.pixvouch;

import com.pixvouch.config.CaptureProperties;
import com.pixvouch.config.JwtProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties({JwtProperties.class, CaptureProperties.class})
public class PixVouchApplication {

    public static void main(String[] args) {
        SpringApplication.run(PixVouchApplication.class, args);
    }
}
