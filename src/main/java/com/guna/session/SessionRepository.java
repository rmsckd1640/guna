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

  /** 링크가 열려 있는 세션을 읽는다. 기한이 지났으면 삭제 전이라도 없는 것으로 본다 (R-44, R-48). */
  public Optional<SessionRow> findOpen(String id, Instant now) {
    return jdbc.sql(
            """
            SELECT id, state, a_name, b_name, result_status, a_feeling, b_feeling, suggestion, error_code
            FROM sessions
            WHERE id = :id AND view_until > :now
            """)
        .param("id", id)
        .param("now", Timestamp.from(now))
        .query(SessionRow.class)
        .optional();
  }
}
