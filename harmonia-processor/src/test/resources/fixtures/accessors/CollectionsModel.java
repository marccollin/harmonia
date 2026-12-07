package fixtures.accessors;
import java.util.List;
import java.util.Map;
public final class CollectionsModel {
  public int[] array() { return new int[0]; }
  public List<String> list() { return List.of(); }
  public Map<String, String> map() { return Map.of(); }
  public String get(int value) { return Integer.toString(value); }
}
