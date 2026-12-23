package com.guna.session;

import com.guna.common.ApiException;
import com.guna.common.InputLimits;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** 글, 별칭, 한 줄, 의견을 다듬고 확인한다 (R-01~R-06, R-08). */
@Component
public class InputRules {

  public static final String EMPTY_TEXT = "내용을 적어주세요.";
  public static final String NAME_TAKEN = "먼저 쓴 사람과 별칭이 같아요. 다른 별칭을 적어주세요.";
  public static final String DEFAULT_A = "A";
  public static final String DEFAULT_B = "B";

  private static final Pattern STATEMENT_TAG =
      Pattern.compile("</?[ab]_statement>", Pattern.CASE_INSENSITIVE);
  // 줄바꿈(LF, CR, U+2028, U+2029, 화면에서 줄바꿈처럼 보일 수 있는 U+0085), 탭, 꺾쇠 (R-02)
  private static final Pattern NAME_DROP = Pattern.compile("[\\r\\n\\u2028\\u2029\\u0085\\t<>]");
  // 화면(JS trim)과 같은 공백: 유니코드 공백 문자, 탭 등, 줄 끝, BOM.
  private static final String JS_SPACE = "\\p{Zs}\\t\\n\\u000B\\f\\r\\u2028\\u2029\\uFEFF";
  private static final Pattern SPACES = Pattern.compile("[" + JS_SPACE + "]+");

  private final InputLimits limits;

  public InputRules(InputLimits limits) {
    this.limits = limits;
  }

  /** 글을 다듬고 확인한다. 태그를 지운 뒤 앞뒤 공백을 빼고 센다 (R-01, R-05). */
  public String text(String raw) {
    return checked(trim(removeTags(raw == null ? "" : raw)), limits.textMax());
  }

  /** 의견을 다듬고 확인한다. AI에게 보내지 않으므로 태그는 그대로 둔다 (R-08). */
  public String opinion(String raw) {
    return checked(trim(raw == null ? "" : raw), limits.opinionMax());
  }

  private static String checked(String text, int max) {
    if (text.isEmpty()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, EMPTY_TEXT);
    }
    // 화면이 정한 글자 수에서 더 받지 않으므로, 넘는 글은 화면을 거치지 않은 요청이다 (명세서 1.7).
    if (text.length() > max) {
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
    name = trim(SPACES.matcher(name).replaceAll(" "));
    name = trim(cut(name, limits.nameMax()));
    return name.isEmpty() ? fallback : name;
  }

  /** 한 줄을 다듬는다. 넘으면 자른다. 비면 {@code null} (R-06). */
  public String note(String raw) {
    if (raw == null) {
      return null;
    }
    String note = trim(cut(trim(raw), limits.noteMax()));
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

  /** 가운데를 포함한 모든 공백(R-01과 같은 기준)을 뺀 글자 수 (R-67). */
  public static int nonSpaceLength(String text) {
    return SPACES.matcher(text).replaceAll("").length();
  }

  /** 앞뒤 공백을 화면의 {@code trim()}과 같게 뺀다. */
  static String trim(String s) {
    int start = 0;
    int end = s.length();
    while (start < end && isJsSpace(s.charAt(start))) {
      start++;
    }
    while (end > start && isJsSpace(s.charAt(end - 1))) {
      end--;
    }
    return s.substring(start, end);
  }

  private static boolean isJsSpace(char c) {
    return Character.getType(c) == Character.SPACE_SEPARATOR
        || c == '\t'
        || c == '\n'
        || c == '\u000B'
        || c == '\f'
        || c == '\r'
        || c == '\u2028'
        || c == '\u2029'
        || c == '\uFEFF';
  }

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
