package com.guna.interpret;

import static org.assertj.core.api.Assertions.assertThat;

import com.guna.GunaApplication;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * 앱이 꺼질 때 도는 답 만들기를 기다리는지 본다 (설계서 5.4). 앱을 직접 띄우고 끄므로, 앱이 꺼진 뒤에도 결과를 읽을 수 있게 DB 컨테이너는 이 테스트가 따로
 * 관리한다.
 */
class ShutdownWaitTest {

  private static final PostgreSQLContainer postgres =
      new PostgreSQLContainer(DockerImageName.parse("postgres:18"));

  @BeforeAll
  static void startDb() {
    postgres.start();
  }

  @AfterAll
  static void stopDb() {
    postgres.stop();
  }

  @Test
  @DisplayName("앱이 꺼질 때 도는 답 만들기가 끝날 때까지 기다려 결과를 저장한다")
  void waitsForRunningJob() {
    ConfigurableApplicationContext app =
        new SpringApplicationBuilder(GunaApplication.class)
            .run(
                "--spring.datasource.url=" + postgres.getJdbcUrl(),
                "--spring.datasource.username=" + postgres.getUsername(),
                "--spring.datasource.password=" + postgres.getPassword(),
                "--spring.docker.compose.enabled=false",
                "--server.port=0",
                // 예시 결과 모드가 답하기 전에 기다리는 동안 앱을 끈다.
                "--guna.answer.example-delay=3s");
    Instant now = app.getBean(Clock.class).instant();
    String id = UUID.randomUUID().toString();
    app.getBean(JdbcClient.class)
        .sql(
            """
            INSERT INTO sessions (id, state, a_name, a_text, b_name, b_text, created_at,
                b_submitted_at, generating_since, generation, expires_at, view_until)
            VALUES (:id, 'generating', '민준', '약속에 늦어서 서운했어요', '지수', '일이 늦게 끝났어요 미안해요',
                :now, :now, :now, 1, :expires, :viewUntil)
            """)
        .param("id", id)
        .param("now", Timestamp.from(now))
        .param("expires", Timestamp.from(now.plus(Duration.ofDays(90))))
        .param("viewUntil", Timestamp.from(now.plus(Duration.ofDays(7))))
        .update();

    app.getBean(AnswerJobs.class).start(id, 1);
    app.close();

    JdbcClient db =
        JdbcClient.create(
            new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
    assertThat(
            db.sql("SELECT state FROM sessions WHERE id = :id")
                .param("id", id)
                .query(String.class)
                .single())
        .isEqualTo("done");
  }
}
