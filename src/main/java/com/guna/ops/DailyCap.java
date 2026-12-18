package com.guna.ops;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * 하루 생성 상한 (R-51, R-52, 설계서 7). 한국 시간 자정 이후 {@code llm_calls}의 줄 수, 곧 실제로 AI를 부른 횟수를 센다. 실패한 호출과 다시
 * 만들기도 센다. {@code llm_calls}를 직접 읽기만 한다(개발 규칙 2의 예외). 세기와 부르기 사이에 다른 호출이 끼면 동시에 도는 수만큼 넘을 수 있다. 비상
 * 장치라 받아들인다.
 */
@Component
public class DailyCap {

  /** 하루를 나누는 시간대 (R-51). 하루 집계도 같은 기준을 쓴다. */
  static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

  private final JdbcClient jdbc;
  private final GenerationLimits limits;
  private final Clock clock;

  public DailyCap(JdbcClient jdbc, GenerationLimits limits, Clock clock) {
    this.jdbc = jdbc;
    this.limits = limits;
    this.clock = clock;
  }

  /** 오늘 부른 횟수가 상한에 닿았는지. */
  public boolean reached() {
    return today() >= limits.dailyCap();
  }

  /** 한국 시간 자정부터 부른 횟수. */
  long today() {
    Instant midnight = LocalDate.now(clock.withZone(KOREA)).atStartOfDay(KOREA).toInstant();
    return jdbc.sql("SELECT count(*) FROM llm_calls WHERE created_at >= :midnight")
        .param("midnight", Timestamp.from(midnight))
        .query(Long.class)
        .single();
  }
}
