package com.guna.ops;

import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 접속 기록 (설계서 3.4). 본문과 세션 번호는 넣지 않는다 (R-47). */
@Repository
public class AccessLogRepository {

  private final JdbcClient jdbc;

  public AccessLogRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public void add(String ip, String method, String path, int status, Instant at) {
    jdbc.sql(
            """
            INSERT INTO access_logs (ip, method, path, status, created_at)
            VALUES (:ip, :method, :path, :status, :at)
            """)
        .param("ip", ip)
        .param("method", method)
        .param("path", path)
        .param("status", status)
        .param("at", Timestamp.from(at))
        .update();
  }
}
