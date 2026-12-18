package com.guna.session;

import com.guna.common.ApiException;
import com.guna.interpret.AnswerJobs;
import com.guna.interpret.Interpreter;
import com.guna.ops.DailyCap;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** 세션을 만들고 바꾼다. */
@Service
public class SessionService {

  private static final Logger log = LoggerFactory.getLogger(SessionService.class);

  /** 세션이 없거나 기한이 지남 (명세서 1.7). 이유와 상관없이 같은 문장이다. */
  public static final String NOT_FOUND = "페이지를 찾을 수 없어요. 주소가 맞는지 확인해주세요.";

  /** B가 이미 씀 (명세서 1.7). */
  public static final String ALREADY_SUBMITTED = "이미 두 사람 모두 작성을 마쳤어요.";

  /** 오류 상태가 아닌데 다시 시도 (명세서 1.7). */
  public static final String CANNOT_RETRY = "지금은 다시 시도할 수 없어요.";

  private final InputRules rules;
  private final SessionIds ids;
  private final SessionRepository sessions;
  private final SessionLimits limits;
  private final Clock clock;
  private final AnswerJobs answers;
  private final Interpreter ai;
  private final DailyCap cap;

  public SessionService(
      InputRules rules,
      SessionIds ids,
      SessionRepository sessions,
      SessionLimits limits,
      Clock clock,
      AnswerJobs answers,
      Interpreter ai,
      DailyCap cap) {
    this.rules = rules;
    this.ids = ids;
    this.sessions = sessions;
    this.limits = limits;
    this.clock = clock;
    this.answers = answers;
    this.ai = ai;
    this.cap = cap;
  }

  /** A의 글로 세션을 만들고 번호를 돌려준다 (A-01). */
  public String create(String rawName, String rawText, String rawRelation) {
    InputRules.Statement a = rules.a(rawName, rawText);
    String relation = Relation.from(rawRelation).map(Relation::value).orElse(null);
    // 하루 상한에 닿았으면 새 세션을 받지 않는다 (R-52). 글을 고치면 되는 오류(400)를 먼저 알린다.
    if (cap.reached()) {
      // 운영자가 원인을 알 수 있게 남긴다. 아직 세션 번호가 없다.
      log.warn("하루 상한에 닿아 새 세션을 받지 않음");
      throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, ApiException.SERVER_DETAIL);
    }
    Instant now = clock.instant();
    String id = ids.next();
    sessions.insertWaiting(id, a.name(), a.text(), relation, now, now.plus(limits.waitForB()));
    return id;
  }

  /**
   * B의 글을 받고 답 만들기를 시작한다 (A-03). 오류는 404, 별칭·글(400), 409 순서로 확인한다. 별칭을 A와 비교하려면 세션을 먼저 읽어야 하고, 글을
   * 고치면 되는 오류를 이미 쓴 세션보다 먼저 알려 주기 위해서다.
   */
  public SessionResponse submitB(String id, String rawName, String rawText) {
    SessionRow session = findOpen(id);
    InputRules.Statement b = rules.b(session.aName(), rawName, rawText);
    Instant now = clock.instant();
    // 보관 기한은 만든 때부터 센다 (R-41). 만든 때는 바뀌지 않으므로 먼저 읽은 값을 써도 된다.
    Instant expiresAt = session.createdAt().plus(limits.keep());
    int generation =
        sessions
            .submitB(id, b.name(), b.text(), now, now.plus(limits.analysis()), expiresAt)
            .orElseThrow(() -> conflictOrNotFound(id, ALREADY_SUBMITTED));
    answers.start(id, generation);
    return get(id);
  }

  /** 오류로 끝난 세션의 답 만들기를 다시 시작한다 (A-04). */
  public SessionResponse retry(String id) {
    int generation =
        sessions.retry(id, clock.instant()).orElseThrow(() -> conflictOrNotFound(id, CANNOT_RETRY));
    answers.start(id, generation);
    return get(id);
  }

  // 바뀐 줄이 없으면 세션이 열려 있는지 다시 본다. 열려 있으면 상태가 맞지 않은 것이다.
  private ApiException conflictOrNotFound(String id, String conflict) {
    return sessions.findOpen(id, clock.instant()).isPresent()
        ? new ApiException(HttpStatus.CONFLICT, conflict)
        : notFound();
  }

  private SessionRow findOpen(String id) {
    return sessions.findOpen(id, clock.instant()).orElseThrow(SessionService::notFound);
  }

  private static ApiException notFound() {
    return new ApiException(HttpStatus.NOT_FOUND, NOT_FOUND);
  }

  /** 세션 상태를 읽는다 (A-02). */
  public SessionResponse get(String id) {
    return SessionResponse.from(findOpen(id), ai.example());
  }
}
