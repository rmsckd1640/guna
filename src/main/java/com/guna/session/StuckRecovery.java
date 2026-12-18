package com.guna.session;

import com.guna.interpret.AnswerRules;
import java.sql.Timestamp;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 멈춘 생성 복구 (R-12, 설계서 5.4). 답 만들기가 저장하지 못하고 끝나면(앱이 꺼짐 등) 세션이 {@code generating}에 남는다. 오래 남은 것을
 * {@code error}로 바꿔 다시 시도할 수 있게 한다. 늦게 끝난 이전 작업은 상태와 {@code generation} 조건 때문에 저장되지 않는다. 여러 번 돌아도
 * 결과가 같다.
 */
@Component
public class StuckRecovery {

  private static final Logger log = LoggerFactory.getLogger(StuckRecovery.class);

  private final JdbcClient jdbc;
  private final AnswerRules rules;
  private final Clock clock;

  public StuckRecovery(JdbcClient jdbc, AnswerRules rules, Clock clock) {
    this.jdbc = jdbc;
    this.rules = rules;
    this.clock = clock;
  }

  /** 바꾼 세션 수를 돌려준다. */
  @Scheduled(
      initialDelayString = "${guna.answer.recover-every}",
      fixedDelayString = "${guna.answer.recover-every}")
  public int recover() {
    // 상태는 값으로 넘기지 않고 글자로 적는다. 부분 인덱스를 쓰게 하기 위해서다 (설계서 3.7).
    int changed =
        jdbc.sql(
                """
                UPDATE sessions SET state = 'error', error_code = 'temporary'
                WHERE state = 'generating' AND generating_since < :cutoff
                """)
            .param("cutoff", Timestamp.from(clock.instant().minus(rules.stuckAfter())))
            .update();
    if (changed > 0) {
      log.warn("멈춘 생성을 오류로 바꿈: count={}", changed);
    }
    return changed;
  }
}
