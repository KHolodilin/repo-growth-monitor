package demo;

public interface Shapes {
  int sides();
}

enum Color {
  RED,
  GREEN
}

record Point(int x, int y) {
  Point {
    if (x < 0 || y < 0) {
      throw new IllegalArgumentException();
    }
  }

  public Point normalized() {
    return new Point(Math.abs(x), Math.abs(y));
  }
}

record Empty() {}
