package fixtures.accessors;
import dev.harmonia.api.TemplateCallable;
public final class BeanModel {
  public String getTitle() { return "title"; }
  @TemplateCallable public String greeting(String prefix) { return prefix + getTitle(); }
  public void mutate() {}
  public static String staticMethod() { return "no"; }
}
