package com.guna.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.guna.TestcontainersConfiguration;
import com.guna.ops.SentryEvents;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.TaskScheduler;

/** 앱이 실제로 쓰는 예약 실행기에서 작업이 실패하면 오류 추적으로 보내는지 본다. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class ScheduledErrorTest {

  private static final String TEXT = "예약 작업 예외에 섞인 글";

  @Autowired TaskScheduler scheduler;

  @Test
  @DisplayName("예약 작업이 실패하면 메시지를 지운 예외를 오류 추적으로 보낸다 (설계서 8)")
  void reportsScheduledFailure() throws InterruptedException {
    try (SentryEvents events = SentryEvents.start()) {
      scheduler.schedule(
          () -> {
            throw new IllegalStateException(TEXT);
          },
          Instant.now());

      Instant until = Instant.now().plus(Duration.ofSeconds(5));
      while (events.all().isEmpty() && Instant.now().isBefore(until)) {
        Thread.sleep(50);
      }

      assertThat(events.all())
          .singleElement()
          .asString()
          .contains("\"type\":\"IllegalStateException\"")
          .doesNotContain(TEXT);
    }
  }
}
