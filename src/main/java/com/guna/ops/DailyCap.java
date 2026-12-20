package com.guna.ops;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * 하루 생성 상한 (R-51, R-52, 설계서 7). 한국 시간 자정 이후 {@code llm_calls}의 줄 수, 곧 실제로 AI를 부른 횟수를 센다. 실패한 호출과 다시
 * 만들기도 센다. {@code llm_calls}를 직접 읽기만 한다(개발 규칙 2의 예외). 세기와 부르기 사이에 다른 호출이 끼면 동시에 도는 수만큼 넘을 수 있다. 비상
 * 장치라 받아들인다.
 *
 * <p>오늘 부른 횟수가 상한의 {@code warn-at} 비율과 상한에 처음 닿으면 오류 추적으로 운영자에게 알린다. 각각 한국 시간 하루에 한 번이다. 앱이 다시 뜨거나
 * 배포 중 두 대가 겹치면 같은 날 한 번 더 갈 수 있다.
 */
@Component
public class DailyCap {

  /** 하루를 나누는 시간대 (R-51). 하루 집계도 같은 기준을 쓴다. */
  static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

  private final JdbcClient jdbc;
  private final GenerationLimits limits;
  private final Clock clock;
  private final AtomicReference<LocalDate> warned = new AtomicReference<>();
  private final AtomicReference<LocalDate> alerted = new AtomicReference<>();

  public DailyCap(JdbcClient jdbc, GenerationLimits limits, Clock clock) {
    this.jdbc = jdbc;
    this.limits = limits;
    this.clock = clock;
  }

  /** 오늘 부른 횟수가 상한에 닿았는지. */
  public boolean reached() {
    LocalDate day = LocalDate.now(clock.withZone(KOREA));
    long count = count(day);
    if (count >= limits.dailyCap()) {
      once(alerted, day, "cap", "하루 상한에 닿음", count);
      return true;
    }
    if (count >= limits.warnCount()) {
      once(warned, day, "warn", "하루 상한의 " + Math.round(limits.warnAt() * 100) + "%에 닿음", count);
    }
    return false;
  }

  // 상한은 자정에 저절로 풀려 운영자가 이슈를 닫을 때가 없다. 날마다 새 이슈(새 메일)가 되게 날짜로 묶는다.
  private void once(
      AtomicReference<LocalDate> last, LocalDate day, String kind, String what, long count) {
    LocalDate before = last.get();
    if (!day.equals(before) && last.compareAndSet(before, day)) {
      ErrorReports.alert(
          what + ": " + day + " " + count + "/" + limits.dailyCap(),
          List.of("daily-cap", kind, day.toString()));
    }
  }

  /** 한국 시간 자정부터 부른 횟수. */
  long today() {
    return count(LocalDate.now(clock.withZone(KOREA)));
  }

  private long count(LocalDate day) {
    Instant midnight = day.atStartOfDay(KOREA).toInstant();
    return jdbc.sql("SELECT count(*) FROM llm_calls WHERE created_at >= :midnight")
        .param("midnight", Timestamp.from(midnight))
        .query(Long.class)
        .single();
  }
}
