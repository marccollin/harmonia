package fixtures.accessors;
public final class ForbiddenMembers {
  public static String staticValue() { return "static"; }
  public void update() {}
  public String toString() { return "forbidden"; }
}
