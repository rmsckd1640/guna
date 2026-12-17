package com.guna;

import org.springframework.boot.SpringApplication;

public class TestGunaApplication {

  public static void main(String[] args) {
    SpringApplication.from(GunaApplication::main).with(TestcontainersConfiguration.class).run(args);
  }
}
