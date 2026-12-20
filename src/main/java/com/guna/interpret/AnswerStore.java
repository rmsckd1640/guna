package com.guna.interpret;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 답 만들기가 읽고 쓰는 {@code sessions}의 칸 (설계서 5.1). 모든 쓰기는 같은 {@code generation}일 때만 바뀐다 (R-13). */
@Repository
class AnswerStore {

  /** 답 만들기에 필요한 것. */
  record Job(
      String aName,
      String aText,
      String bName,
      String bText,
      String relation,
      Instant generatingSince) {}

  private final JdbcClient jdbc;

  AnswerStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** 아직 이 작업이 맡은 생성이면 두 글을 읽는다. 다시 시도나 복구로 넘어갔으면 빈 값. */
  Optional<Job> find(String id, int generation) {
    return jdbc.sql(
            """
            SELECT a_name, a_text, b_name, b_text, relation, generating_since
            FROM sessions
            WHERE id = :id AND state = 'generating' AND generation = :generation
            """)
        .param("id", id)
        .param("generation", generation)
        .query((rs, row) ->
            new Job(
                rs.getString("a_name"),
                rs.getString("a_text"),
                rs.getString("b_name"),
                rs.getString("b_text"),
                rs.getString("relation"),
                rs.getTimestamp("generating_since").toInstant()))
        .optional();
  }

  /**
   * 답을 저장하고 결과를 볼 기한을 답이 온 때부터 다시 잡는다 (R-48). 이미 닫힌 링크는 다시 열지 않는다 (R-44).
   *
   * @return 저장했으면 {@code true}. 아니면 답을 버린다.
   */
  boolean done(
      String id,
      int generation,
      String resultStatus,
      Answer answer,
      Instant now,
      Instant resultUntil) {
    boolean ok = "ok".equals(resultStatus);
    return jdbc.sql(
                """
                UPDATE sessions
                SET state = 'done', result_status = :resultStatus, a_feeling = :aFeeling,
                    b_feeling = :bFeeling, suggestion = :suggestion, completed_at = :now,
                    view_until = :resultUntil
                WHERE id = :id AND state = 'generating' AND generation = :generation
                  AND view_until > :now
                """)
            .param("id", id)
            .param("generation", generation)
            .param("resultStatus", resultStatus)
            .param("aFeeling", ok ? answer.aFeeling() : null)
            .param("bFeeling", ok ? answer.bFeeling() : null)
            .param("suggestion", ok ? answer.suggestion() : null)
            .param("now", Timestamp.from(now))
            .param("resultUntil", Timestamp.from(resultUntil))
            .update()
        == 1;
  }

  /** 오류로 바꾼다. 기한은 보지도 바꾸지도 않는다 (설계서 5.1). */
  boolean error(String id, int generation, String errorCode) {
    return jdbc.sql(
                """
                UPDATE sessions
                SET state = 'error', error_code = :errorCode
                WHERE id = :id AND state = 'generating' AND generation = :generation
                """)
            .param("id", id)
            .param("generation", generation)
            .param("errorCode", errorCode)
            .update()
        == 1;
  }
}
