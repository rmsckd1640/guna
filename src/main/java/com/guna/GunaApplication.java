package com.guna;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class GunaApplication {

  public static void main(String[] args) {
    SpringApplication.run(GunaApplication.class, args);
  }
}
