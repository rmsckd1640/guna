package com.guna.feedback;

import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** {@code feedback} 테이블. */
@Repository
public class FeedbackRepository {

  private final JdbcClient jdbc;

  public FeedbackRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /**
   * 결과가 정상으로 나왔고 링크가 열린 세션일 때만 넣는다. 같은 사람이 이미 답했으면 고친다. 삭제 기한(R-42)을 마지막 응답부터 세려고 {@code
   * created_at}도 고친다.
   *
   * @return 넣거나 고쳤으면 {@code true}
   */
  public boolean upsert(String sessionId, String who, String answer, String note, Instant now) {
    int rows =
        jdbc.sql(
                """
                INSERT INTO feedback (session_id, who, answer, note, created_at)
                SELECT id, :who, :answer, :note, :now
                FROM sessions
                WHERE id = :id AND state = 'done' AND result_status = 'ok' AND view_until > :now
                ON CONFLICT (session_id, who) DO UPDATE
                SET answer = EXCLUDED.answer, note = EXCLUDED.note, created_at = EXCLUDED.created_at
                """)
            .param("id", sessionId)
            .param("who", who)
            .param("answer", answer)
            .param("note", note)
            .param("now", Timestamp.from(now))
            .update();
    return rows > 0;
  }
}
