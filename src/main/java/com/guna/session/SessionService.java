package com.guna.session;

import com.guna.common.ApiException;
import java.time.Clock;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** 세션을 만들고 바꾼다. */
@Service
public class SessionService {

  /** 세션이 없거나 기한이 지남 (명세서 1.7). 이유와 상관없이 같은 문장이다. */
  public static final String NOT_FOUND = "페이지를 찾을 수 없어요. 주소가 맞는지 확인해주세요.";

  private final InputRules rules;
  private final SessionIds ids;
  private final SessionRepository sessions;
  private final SessionLimits limits;
  private final Clock clock;

  public SessionService(
      InputRules rules,
      SessionIds ids,
      SessionRepository sessions,
      SessionLimits limits,
      Clock clock) {
    this.rules = rules;
    this.ids = ids;
    this.sessions = sessions;
    this.limits = limits;
    this.clock = clock;
  }

  /** A의 글로 세션을 만들고 번호를 돌려준다 (A-01). */
  public String create(String rawName, String rawText, String rawRelation) {
    InputRules.Statement a = rules.a(rawName, rawText);
    String relation = Relation.from(rawRelation).map(Relation::value).orElse(null);
    Instant now = clock.instant();
    String id = ids.next();
    sessions.insertWaiting(id, a.name(), a.text(), relation, now, now.plus(limits.waitForB()));
    return id;
  }

  /** 세션 상태를 읽는다 (A-02). */
  public SessionResponse get(String id) {
    return sessions
        .findOpen(id, clock.instant())
        .map(SessionResponse::from)
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, NOT_FOUND));
  }
}
