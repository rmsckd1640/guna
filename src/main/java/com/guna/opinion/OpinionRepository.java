package com.guna.opinion;

import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** {@code opinions} 테이블. */
@Repository
public class OpinionRepository {

  private final JdbcClient jdbc;

  public OpinionRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public void insert(String text, Instant now) {
    jdbc.sql("INSERT INTO opinions (text, created_at) VALUES (:text, :now)")
        .param("text", text)
        .param("now", Timestamp.from(now))
        .update();
  }
}
