package demo;

import java.util.List;

public class Java25Syntax {
  public String describe(Object value) {
    return switch (value) {
      case String s when s.isBlank() -> "blank";
      case String s -> "str:" + s;
      case Integer i -> "int:" + i;
      case null -> "null";
      default -> "other";
    };
  }

  public List<String> names() {
    return List.of("a", "b");
  }
}
