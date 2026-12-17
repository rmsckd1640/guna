package com.guna.interpret;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

/**
 * 어떤 AI를 쓸지 여기 한 곳에서 정한다 (설계서 9).
 *
 * <ul>
 *   <li>키가 있으면 실제 호출.
 *   <li>키가 없고 local이면 예시 결과. prod가 함께 켜져 있으면 local로 보지 않는다.
 *   <li>그 밖에는 앱이 뜨지 않는다. 프로필을 고르지 않아도 local이 아니므로, 배포 설정을 빠뜨려도 키 없이 예시 결과가 나가지 않는다.
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
class AiConfig {

  static final Profiles LOCAL_ONLY = Profiles.of("local & !prod");

  @Bean
  Interpreter interpreter(AiProperties properties, AnswerRules rules, Environment environment) {
    if (properties.hasApiKey()) {
      return new AnthropicInterpreter(properties);
    }
    if (environment.acceptsProfiles(LOCAL_ONLY)) {
      return new ExampleInterpreter(rules.exampleDelay());
    }
    throw new IllegalStateException("local이 아니면 ANTHROPIC_API_KEY가 있어야 합니다.");
  }
}
