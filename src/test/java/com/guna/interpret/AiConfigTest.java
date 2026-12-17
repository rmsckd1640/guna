package com.guna.interpret;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

/** 키와 환경에 따라 호출 객체를 만드는지 본다 (설계서 9). */
class AiConfigTest {

  @Configuration(proxyBeanMethods = false)
  @EnableConfigurationProperties({AiProperties.class, AnswerRules.class})
  static class Props {}

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withUserConfiguration(Props.class, AiConfig.class)
          .withPropertyValues(
              "guna.ai.model=claude-sonnet-5-5",
              "guna.ai.timeout=60s",
              "guna.ai.max-retries=2",
              "guna.ai.max-tokens=16000",
              "guna.ai.effort=medium",
              "guna.answer.min-text=10",
              "guna.answer.regenerations=1",
              "guna.answer.regenerate-within=2m",
              "guna.answer.stuck-after=5m",
              "guna.answer.recover-every=1m",
              "guna.answer.example-delay=0s");

  @Test
  @DisplayName("키가 있으면 호출 객체를 만든다")
  void withKey() {
    runner
        .withPropertyValues("guna.ai.api-key=test-key")
        .run(context -> {
          assertThat(context).hasSingleBean(Interpreter.class);
          assertThat(context.getBean(Interpreter.class)).isInstanceOf(AnthropicInterpreter.class);
        });
  }

  @Test
  @DisplayName("local에서 키가 없으면 예시 결과를 주는 객체로 뜬다")
  void withoutKeyLocal() {
    runner
        .withPropertyValues("guna.ai.api-key=", "spring.profiles.active=local")
        .run(context -> {
          assertThat(context).hasNotFailed();
          assertThat(context.getBean(Interpreter.class)).isInstanceOf(ExampleInterpreter.class);
          assertThat(context.getBean(Interpreter.class).example()).isTrue();
        });
  }

  @Test
  @DisplayName("prod에서 키가 없으면 앱이 뜨지 않는다")
  void withoutKeyProd() {
    runner
        .withPropertyValues("guna.ai.api-key=", "spring.profiles.active=prod")
        .run(AiConfigTest::failedForMissingKey);
  }

  @Test
  @DisplayName("local과 prod가 함께 켜져도 키가 없으면 앱이 뜨지 않는다")
  void withoutKeyLocalAndProd() {
    runner
        .withPropertyValues("guna.ai.api-key=", "spring.profiles.active=local,prod")
        .run(AiConfigTest::failedForMissingKey);
  }

  @Test
  @DisplayName("프로필을 고르지 않았는데 키가 없으면 앱이 뜨지 않는다")
  void withoutKeyNoProfile() {
    // gradle test가 시스템 속성으로 local을 고르므로 여기서 비운다.
    runner
        .withPropertyValues("guna.ai.api-key=", "spring.profiles.active=")
        .run(AiConfigTest::failedForMissingKey);
  }

  private static void failedForMissingKey(AssertableApplicationContext context) {
    assertThat(context).hasFailed();
    assertThat(context.getStartupFailure())
        .rootCause()
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("ANTHROPIC_API_KEY");
  }

  @Test
  @DisplayName("prod에서 키가 있으면 뜬다")
  void withKeyProd() {
    runner
        .withPropertyValues("guna.ai.api-key=test-key", "spring.profiles.active=prod")
        .run(context -> assertThat(context).hasNotFailed());
  }
}
