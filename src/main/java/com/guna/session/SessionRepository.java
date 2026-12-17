package com.guna.session;

import java.sql.Timestamp;
import java.time.Instant;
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
}
