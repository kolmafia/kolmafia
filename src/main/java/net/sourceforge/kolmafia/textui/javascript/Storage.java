package net.sourceforge.kolmafia.textui.javascript;

import java.util.LinkedHashMap;

public class Storage {
  private final LinkedHashMap<String, String> values = new LinkedHashMap<>();

  Storage() {}

  public String key(final Integer index) {
    if (index < 0 || index >= values.size()) {
      return null;
    }

    var keys = values.keySet().iterator();
    for (int i = 0; i < index; i++) {
      keys.next();
    }
    return keys.next();
  }

  public String getItem(final String key) {
    return values.get(key);
  }

  public String setItem(final String key, final String value) {
    values.put(key, value);
    return value;
  }

  public void removeItem(final String key) {
    values.remove(key);
  }

  public void clear() {
    values.clear();
  }

  public Integer getLength() {
    return values.size();
  }
}
