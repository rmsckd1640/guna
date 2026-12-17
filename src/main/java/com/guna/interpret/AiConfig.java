package com.guna.interpret;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.type.AnnotatedTypeMetadata;

/** API 키가 있을 때만 실제 호출 객체를 만든다. 키가 없으면 예시 결과 모드(T-32)가 맡는다. */
@Configuration(proxyBeanMethods = false)
class AiConfig {

  @Bean(destroyMethod = "close")
  @Conditional(HasApiKey.class)
  AnthropicInterpreter anthropicInterpreter(AiProperties properties) {
    return new AnthropicInterpreter(properties);
  }

  static class HasApiKey implements Condition {
    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
      String key = context.getEnvironment().getProperty("guna.ai.api-key");
      return key != null && !key.isBlank();
    }
  }
}
