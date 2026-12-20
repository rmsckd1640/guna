package com.guna.interpret;

import com.guna.interpret.AiCallFailed.Kind;
import com.guna.ops.DailyCap;
import com.guna.ops.ErrorReports;
import com.guna.session.InputRules;
import com.guna.session.SessionLimits;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 답 하나를 만들고 저장한다 (설계서 5.1, 5.3). 실행기 안에서 돌고, 예외를 밖으로 던지지 않는다.
 *
 * <p>로그에는 세션 번호, generation, 결과, 상태 코드, 토큰 수, 예외 클래스 이름만 남긴다 (R-22).
 */
@Component
class AnswerWork {

  private static final Logger log = LoggerFactory.getLogger(AnswerWork.class);

  private final AnswerStore store;
  private final CallLog calls;
  private final Interpreter ai;
  private final AnswerRules rules;
  private final SessionLimits limits;
  private final DailyCap cap;
  private final Clock clock;

  AnswerWork(
      AnswerStore store,
      CallLog calls,
      Interpreter ai,
      AnswerRules rules,
      SessionLimits limits,
      DailyCap cap,
      Clock clock) {
    this.store = store;
    this.calls = calls;
    this.ai = ai;
    this.rules = rules;
    this.limits = limits;
    this.cap = cap;
    this.clock = clock;
  }

  void run(String id, int generation) {
    try {
      Optional<AnswerStore.Job> job = store.find(id, generation);
      if (job.isEmpty()) {
        // 그 사이 복구나 다시 시도로 넘어갔다.
        log.info("답 만들기 건너뜀: session={} generation={}", id, generation);
        return;
      }
      runJob(id, generation, job.get());
    } catch (RuntimeException e) {
      log.error(
          "답 만들기 실패: session={} generation={} cause={}", id, generation, e.getClass().getName());
      ErrorReports.exception(e);
      fail(id, generation, Kind.TEMPORARY);
    }
  }

  private void runJob(String id, int generation, AnswerStore.Job job) {
    // 짧은 글은 AI를 부르지 않는다 (R-67).
    if (InputRules.nonSpaceLength(job.aText()) < rules.minText()
        || InputRules.nonSpaceLength(job.bText()) < rules.minText()) {
      save(id, generation, "insufficient", null, "short");
      return;
    }
    Statements statements = new Statements(job.aName(), job.aText(), job.bName(), job.bText());
    int regenerated = 0;
    while (true) {
      // 부르기 직전마다 하루 상한을 본다. 다시 만들기도 센다 (R-51). 부르지 않았으므로 호출 기록은 남기지 않는다.
      if (cap.reached()) {
        log.warn("하루 상한에 닿아 부르지 않음: session={} generation={}", id, generation);
        fail(id, generation, Kind.CAPACITY);
        return;
      }
      long started = System.nanoTime();
      AiReply reply;
      try {
        reply = ai.interpret(statements);
      } catch (AiCallFailed e) {
        record(id, null, started, "error");
        log.warn(
            "AI 호출 실패: session={} generation={} kind={} status={} cause={}",
            id,
            generation,
            e.kind().code(),
            e.status(),
            e.causeClass());
        if (e.kind() == Kind.CAPACITY) {
          // 지출 한도, 인증 실패 등은 다음 날에도 풀리지 않아 운영자가 고친다 (설계서 5.3).
          ErrorReports.alert("AI 호출이 막힘: status=" + e.status());
        }
        fail(id, generation, e.kind());
        return;
      } catch (RuntimeException e) {
        // 부른 뒤 응답을 읽다 실패했을 수 있다. 돈이 나갔을 수 있으므로 기록은 남기고, 처리는 run()에 맡긴다.
        record(id, null, started, "error");
        throw e;
      }
      String outcome = outcome(reply);
      record(id, reply, started, outcome);
      log.info(
          "AI 답: session={} generation={} stop={} outcome={} in={} out={} took={}ms",
          id,
          generation,
          reply.stopReason(),
          outcome,
          reply.inputTokens(),
          reply.outputTokens(),
          reply.took().toMillis());
      switch (outcome) {
        case "ok", "insufficient" -> {
          save(id, generation, outcome, reply.answer(), outcome);
          return;
        }
        case "refusal" -> {
          // 거절도 글 부족과 같은 화면이다 (S-06).
          save(id, generation, "insufficient", null, "refusal");
          return;
        }
        case "format_error" -> {
          AnswerCheck.Problem problem = formatProblem(reply);
          if (regenerated < rules.regenerations() && withinRegenerateTime(job)) {
            regenerated++;
            log.warn(
                "형식이 깨져 다시 만듦: session={} generation={} reason={} field={}",
                id,
                generation,
                problem.reason(),
                problem.field());
            continue;
          }
          log.warn(
              "형식이 깨져 오류로 끝냄: session={} generation={} reason={} field={}",
              id,
              generation,
              problem.reason(),
              problem.field());
          fail(id, generation, Kind.TEMPORARY);
          return;
        }
        default -> {
          // max_tokens 등. 다시 만들어도 같을 수 있어 다시 만들지 않는다.
          fail(id, generation, Kind.TEMPORARY);
          return;
        }
      }
    }
  }

  /** {@code end_turn} 답의 형식이 맞지 않는 이유. 맞으면 {@code null}. 글 내용은 담지 않는다 (R-22). */
  static AnswerCheck.Problem formatProblem(AiReply reply) {
    if (reply.formatFailed()) {
      return new AnswerCheck.Problem("json", null);
    }
    return AnswerCheck.problem(reply.answer());
  }

  /** 앞뒤 공백과 줄바꿈만 지운다. 내용은 고치지 않는다 (설계서 5.3). */
  private static Answer stripped(Answer answer) {
    if (answer == null) {
      return null;
    }
    return new Answer(
        answer.status(),
        answer.message(),
        strip(answer.aFeeling()),
        strip(answer.bFeeling()),
        strip(answer.suggestion()));
  }

  private static String strip(String text) {
    return text == null ? null : text.strip();
  }

  /** 호출 하나의 결과. {@code llm_calls.outcome}에 그대로 들어간다 (설계서 3.3, 5.3). */
  private static String outcome(AiReply reply) {
    return switch (reply.stopReason()) {
      case "refusal" -> "refusal";
      case "end_turn" ->
          formatProblem(reply) == null ? AnswerCheck.status(reply.answer()) : "format_error";
      default -> "error";
    };
  }

  /**
   * 실제로 부른 호출을 기록한다 (R-70). 예시 결과 모드는 부른 것이 아니라 남기지 않는다. 기록이 실패해도 답 저장은 막지 않는다.
   *
   * @param reply 응답을 받지 못했으면 {@code null}
   */
  private void record(String id, AiReply reply, long startedNanos, String outcome) {
    if (ai.example()) {
      return;
    }
    long latencyMs = (System.nanoTime() - startedNanos) / 1_000_000;
    try {
      calls.add(
          new CallLog.Call(
              id,
              ai.model(),
              ai.promptVersion(),
              reply == null ? null : reply.inputTokens(),
              reply == null ? null : reply.outputTokens(),
              reply == null ? null : reply.cacheReadTokens(),
              reply == null ? null : reply.cacheWriteTokens(),
              latencyMs,
              reply == null ? null : reply.stopReason(),
              outcome,
              clock.instant()));
    } catch (RuntimeException e) {
      log.error("호출 기록 실패: session={} cause={}", id, e.getClass().getName());
      ErrorReports.exception(e);
    }
  }

  /** 시작하지 못한 작업을 오류로 바꾼다. 예외를 던지지 않는다. */
  void giveUp(String id, int generation) {
    fail(id, generation, Kind.TEMPORARY);
  }

  private boolean withinRegenerateTime(AnswerStore.Job job) {
    return clock.instant().isBefore(job.generatingSince().plus(rules.regenerateWithin()));
  }

  private void save(String id, int generation, String status, Answer answer, String why) {
    Instant now = clock.instant();
    boolean saved =
        store.done(id, generation, status, stripped(answer), now, now.plus(limits.resultView()));
    log.info(
        "답 저장: session={} generation={} result={} why={} saved={}",
        id,
        generation,
        status,
        why,
        saved);
  }

  private void fail(String id, int generation, Kind kind) {
    try {
      boolean saved = store.error(id, generation, kind.code());
      log.info(
          "오류 저장: session={} generation={} error={} saved={}", id, generation, kind.code(), saved);
    } catch (RuntimeException e) {
      // 여기서도 실패하면 멈춘 생성 복구(T-34)가 정리한다.
      log.error(
          "오류 저장 실패: session={} generation={} cause={}", id, generation, e.getClass().getName());
      ErrorReports.exception(e);
    }
  }
}
