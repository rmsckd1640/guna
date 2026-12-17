package com.guna.session;

import com.guna.common.ApiException;
import com.guna.common.InputLimits;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** 글, 별칭, 한 줄을 다듬고 확인한다 (R-01~R-06). */
@Component
public class InputRules {

  public static final String EMPTY_TEXT = "내용을 적어주세요.";
  public static final String NAME_TAKEN = "먼저 쓴 사람과 별칭이 같아요. 다른 별칭을 적어주세요.";
  public static final String DEFAULT_A = "A";
  public static final String DEFAULT_B = "B";

  private static final Pattern STATEMENT_TAG =
      Pattern.compile("</?[ab]_statement>", Pattern.CASE_INSENSITIVE);
  private static final Pattern NAME_DROP = Pattern.compile("[\\r\\n\\t<>]");
  private static final Pattern SPACES = Pattern.compile("\\s+");

  private final InputLimits limits;

  public InputRules(InputLimits limits) {
    this.limits = limits;
  }

  /** 글을 다듬고 확인한다. 태그를 지운 뒤 앞뒤 공백을 빼고 센다 (R-01, R-05). */
  public String text(String raw) {
    String text = removeTags(raw == null ? "" : raw).strip();
    if (text.isEmpty()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, EMPTY_TEXT);
    }
    // 화면이 2,000자에서 더 받지 않으므로, 넘는 글은 화면을 거치지 않은 요청이다 (명세서 1.7).
    if (text.length() > limits.textMax()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, ApiException.DEFAULT_DETAIL);
    }
    return text;
  }

  /** 별칭을 다듬는다. 비면 기본 이름을 쓴다 (R-02, R-03). */
  public String name(String raw, String fallback) {
    if (raw == null) {
      return fallback;
    }
    String name = NAME_DROP.matcher(raw).replaceAll("");
    name = SPACES.matcher(name).replaceAll(" ").strip();
    name = cut(name, limits.nameMax()).strip();
    return name.isEmpty() ? fallback : name;
  }

  /** 한 줄을 다듬는다. 넘으면 자른다. 비면 {@code null} (R-06). */
  public String note(String raw) {
    if (raw == null) {
      return null;
    }
    String note = cut(raw.strip(), limits.noteMax()).strip();
    return note.isEmpty() ? null : note;
  }

  /**
   * B의 별칭과 글을 다듬고 확인한다. 별칭이 A와 같은지 먼저 보고 글을 본다 (R-04). 이미 B가 썼는지({@code 409})는 이 뒤에 상태를 바꿀 때 확인한다.
   */
  public Statement b(String aName, String rawName, String rawText) {
    String name = name(rawName, DEFAULT_B);
    if (name.equals(aName)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, NAME_TAKEN);
    }
    return new Statement(name, text(rawText));
  }

  /** A의 별칭과 글을 다듬고 확인한다. */
  public Statement a(String rawName, String rawText) {
    return new Statement(name(rawName, DEFAULT_A), text(rawText));
  }

  /** 다듬은 별칭과 글. */
  public record Statement(String name, String text) {}

  // 지운 자리에서 태그가 새로 생길 수 있어(<a_<a_statement>statement>) 더 바뀌지 않을 때까지 지운다.
  private static String removeTags(String text) {
    String before;
    do {
      before = text;
      text = STATEMENT_TAG.matcher(text).replaceAll("");
    } while (!text.equals(before));
    return text;
  }

  // 이모지 한가운데서 자르면 깨진 글자가 남으므로 그 앞에서 자른다.
  private static String cut(String s, int max) {
    if (s.length() <= max) {
      return s;
    }
    int end = Character.isHighSurrogate(s.charAt(max - 1)) ? max - 1 : max;
    return s.substring(0, end);
  }
}
