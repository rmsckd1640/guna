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
 * API 키가 있을 때만 실제 호출 객체를 만든다. local에서 키가 없으면 예시 결과 모드(T-32)가 맡는다. local이 아니면 키가 없을 때 앱이 뜨지 않는다 (설계서
 * 9). 프로필을 고르지 않아도 local이 아니므로, 배포 설정을 빠뜨려도 키 없이 뜨지 않는다. prod가 켜져 있으면 local이 함께 켜져 있어도 검사한다.
 */
@Configuration(proxyBeanMethods = false)
class AiConfig {

  @Bean(destroyMethod = "close")
  @Conditional(HasApiKey.class)
  AnthropicInterpreter anthropicInterpreter(AiProperties properties) {
    return new AnthropicInterpreter(properties);
  }

  @Bean
  @Profile("!local | prod")
  InitializingBean apiKeyRequiredOutsideLocal(AiProperties properties) {
    return () -> {
      if (!properties.hasApiKey()) {
        throw new IllegalStateException("local이 아니면 ANTHROPIC_API_KEY가 있어야 합니다.");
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
