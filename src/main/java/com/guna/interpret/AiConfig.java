package com.guna.interpret;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * API 키가 있을 때만 실제 호출 객체를 만든다. local에서 키가 없으면 예시 결과 모드(T-32)가 맡는다. 운영({@code prod})에서 키가 없으면 앱이 뜨지
 * 않는다 (설계서 9).
 */
@Configuration(proxyBeanMethods = false)
class AiConfig {

  @Bean(destroyMethod = "close")
  @Conditional(HasApiKey.class)
  AnthropicInterpreter anthropicInterpreter(AiProperties properties) {
    return new AnthropicInterpreter(properties);
  }

  @Bean
  @Profile("prod")
  InitializingBean apiKeyRequiredInProd(AiProperties properties) {
    return () -> {
      if (!properties.hasApiKey()) {
        throw new IllegalStateException("prod에서는 ANTHROPIC_API_KEY가 있어야 합니다.");
      }
    };
  }

  static class HasApiKey implements Condition {
    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
      String key = context.getEnvironment().getProperty("guna.ai.api-key");
      return key != null && !key.isBlank();
    }
  }
}
