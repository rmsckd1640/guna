package com.guna.session;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** {@code sessions} 테이블. */
@Repository
public class SessionRepository {

  private final JdbcClient jdbc;

  public SessionRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** A가 쓴 새 세션을 {@code waiting}으로 넣는다. 링크와 삭제 기한은 같은 시각이다 (R-40). */
  public void insertWaiting(
      String id, String aName, String aText, String relation, Instant now, Instant expiresAt) {
    jdbc.sql(
            """
            INSERT INTO sessions (id, state, a_name, a_text, relation, created_at, expires_at, view_until)
            VALUES (:id, 'waiting', :aName, :aText, :relation, :now, :expiresAt, :expiresAt)
            """)
        .param("id", id)
        .param("aName", aName)
        .param("aText", aText)
        .param("relation", relation)
        .param("now", Timestamp.from(now))
        .param("expiresAt", Timestamp.from(expiresAt))
        .update();
  }

  /**
   * B의 글을 넣고 {@code generating}으로 바꾼다. {@code waiting}이고 기한 안일 때만 바뀌므로, 동시에 두 번 와도 한 번만 바뀐다 (R-10).
   *
   * @return 바뀌었으면 새 {@code generation}, 아니면 빈 값
   */
  public Optional<Integer> submitB(
      String id, String bName, String bText, Instant now, Instant viewUntil, Instant expiresAt) {
    return jdbc.sql(
            """
            UPDATE sessions
            SET state = 'generating', b_name = :bName, b_text = :bText, b_submitted_at = :now,
                generating_since = :now, generation = generation + 1,
                expires_at = :expiresAt,
                view_until = :viewUntil
            WHERE id = :id AND state = 'waiting' AND view_until > :now
            RETURNING generation
            """)
        .param("id", id)
        .param("bName", bName)
        .param("bText", bText)
        .param("now", Timestamp.from(now))
        .param("viewUntil", Timestamp.from(viewUntil))
        .param("expiresAt", Timestamp.from(expiresAt))
        .query(Integer.class)
        .optional();
  }

  /**
   * {@code error}인 세션을 다시 {@code generating}으로 바꾼다 (R-11). 기한은 늘리지 않는다 (R-48). 지난 오류 종류는 지운다.
   *
   * @return 바뀌었으면 새 {@code generation}, 아니면 빈 값
   */
  public Optional<Integer> retry(String id, Instant now) {
    return jdbc.sql(
            """
            UPDATE sessions
            SET state = 'generating', error_code = NULL, generating_since = :now,
                generation = generation + 1
            WHERE id = :id AND state = 'error' AND view_until > :now
            RETURNING generation
            """)
        .param("id", id)
        .param("now", Timestamp.from(now))
        .query(Integer.class)
        .optional();
  }

  /** 링크가 열려 있는 세션을 읽는다. 기한이 지났으면 삭제 전이라도 없는 것으로 본다 (R-44, R-48). */
  public Optional<SessionRow> findOpen(String id, Instant now) {
    return jdbc.sql(
            """
            SELECT id, state, a_name, b_name, result_status, a_feeling, b_feeling, suggestion, error_code,
                   created_at
            FROM sessions
            WHERE id = :id AND view_until > :now
            """)
        .param("id", id)
        .param("now", Timestamp.from(now))
        .query(SessionRow.class)
        .optional();
  }
}
