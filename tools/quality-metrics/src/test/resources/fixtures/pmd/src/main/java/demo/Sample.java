package demo;

public class Sample {
  public void empty() {}

  public int branched(boolean flag) {
    if (flag) {
      return 1;
    }
    return 0;
  }

  public static class Nested {
    public void nestedMethod() {
      System.out.println("n");
    }
  }

  public void overload(int a) {}

  public void overload(int a, int b) {}
}
