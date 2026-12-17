package com.guna;

import com.guna.interpret.AnswerJobs;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * 답 만들기를 부르지 않고, 불린 세션 번호와 generation만 적어 둔다. 통합 테스트가 모두 같은 설정 조합을 쓰면 스프링 컨텍스트와 DB 컨테이너를 한 번만 띄운다.
 */
@TestConfiguration(proxyBeanMethods = false)
public class RecordingAnswerJobs {

  private static final ConcurrentLinkedQueue<String> STARTED = new ConcurrentLinkedQueue<>();

  @Bean
  @Primary
  AnswerJobs recordingAnswerJobs() {
    return (id, generation) -> STARTED.add(id + ":" + generation);
  }

  /** 이 세션에서 시작된 답 만들기. {@code "번호:generation"} 모양이다. */
  public static List<String> started(String id) {
    return STARTED.stream().filter(s -> s.startsWith(id + ":")).toList();
  }
}
