package com.guna.ops;

import static org.assertj.core.api.Assertions.assertThat;

import com.guna.TestcontainersConfiguration;
import io.sentry.Sentry;
import io.sentry.SentryOptions;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;

/** 주소(DSN)가 있을 때 앱이 오류 추적을 어떤 설정으로 켜는지 본다. 실제로 보내지는 않는다. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "sentry.dsn=https://key@example.invalid/1")
@DirtiesContext
class ErrorTrackingSetupTest {

  @AfterAll
  static void tearDown() {
    Sentry.close();
  }

  @Test
  @DisplayName("오류 추적은 지우기를 거치고 본문, 개인정보, 성능 추적, 로그 보내기 없이 켜진다")
  void setup() {
    SentryOptions options = Sentry.getCurrentScopes().getOptions();

    assertThat(Sentry.isEnabled()).isTrue();
    assertThat(options.getBeforeSend()).isInstanceOf(ErrorScrubber.class);
    assertThat(options.getMaxRequestBodySize()).isEqualTo(SentryOptions.RequestSize.NONE);
    assertThat(options.isSendDefaultPii()).isFalse();
    assertThat(options.getTracesSampleRate()).isNull();
    assertThat(options.getLogs().isEnabled()).isFalse();
    assertThat(options.getInAppIncludes()).contains("com.guna");
    assertThat(options.getEnvironment()).isEqualTo("local");
  }
}
