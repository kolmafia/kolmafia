package net.sourceforge.kolmafia.textui.javascript;

import java.util.ArrayList;
import java.util.HashMap;

public class Storage {
  private final HashMap<String, String> values = new HashMap<>();
  private final ArrayList<String> keys = new ArrayList<>();

  Storage() {}

  public String key(final Integer index) {
    return index >= 0 && index < keys.size() ? keys.get(index) : null;
  }

  public String getItem(final String key) {
    return values.get(key);
  }

  public String setItem(final String key, final String value) {
    if (!values.containsKey(key)) {
      keys.add(key);
    }
    values.put(key, value);
    return value;
  }

  public void removeItem(final String key) {
    values.remove(key);
    keys.remove(key);
  }

  public void clear() {
    values.clear();
    keys.clear();
  }

  public Integer getLength() {
    return values.size();
  }
}
