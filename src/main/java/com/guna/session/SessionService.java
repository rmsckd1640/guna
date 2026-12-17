package com.guna.session;

import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;

/** 세션을 만들고 바꾼다. */
@Service
public class SessionService {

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
}
