package com.guna.ops;

import io.sentry.ISerializer;
import io.sentry.Sentry;
import java.io.IOException;
import java.io.StringWriter;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 테스트 동안 Sentry를 켜고, 보내려던 사건을 {@link ErrorScrubber}를 거친 JSON으로 모은다. 네트워크로는 보내지 않는다. 끝나면 {@link
 * #close()}로 끈다.
 */
public final class SentryEvents implements AutoCloseable {

  private final List<String> json = new CopyOnWriteArrayList<>();

  private SentryEvents() {}

  public static SentryEvents start() {
    SentryEvents events = new SentryEvents();
    ErrorScrubber scrubber = new ErrorScrubber();
    Sentry.init(options -> {
      options.setDsn("https://key@example.invalid/1");
      ISerializer serializer = options.getSerializer();
      options.setBeforeSend((event, hint) -> {
        StringWriter out = new StringWriter();
        try {
          serializer.serialize(scrubber.execute(event, hint), out);
        } catch (IOException e) {
          throw new IllegalStateException(e);
        }
        events.json.add(out.toString());
        return null;
      });
    });
    return events;
  }

  /** 지금까지 모은 사건. */
  public List<String> all() {
    return List.copyOf(json);
  }

  @Override
  public void close() {
    Sentry.close();
  }
}
