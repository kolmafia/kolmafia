package net.sourceforge.kolmafia.textui.javascript;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import org.mozilla.javascript.BaseFunction;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.NativeObject;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;
import org.mozilla.javascript.Symbol;
import org.mozilla.javascript.SymbolKey;
import org.mozilla.javascript.Undefined;

class OrderedScriptableObject extends NativeObject {
  private final Map<String, Object> orderedEntries = new LinkedHashMap<>();
  private final BaseFunction iteratorFactory;

  OrderedScriptableObject(Context cx, Scriptable scope) {
    this.setParentScope(scope);
    this.setPrototype(ScriptableObject.getClassPrototype(scope, "Object"));
    this.iteratorFactory =
        new BaseFunction(scope, ScriptableObject.getClassPrototype(scope, "Function")) {
          @Override
          public Object call(Context cx, Scriptable scope, Scriptable thisObj, Object[] args) {
            return new EntryIterator(cx, scope, orderedEntries.entrySet().iterator());
          }
        };
  }

  @Override
  public boolean has(Symbol key, Scriptable start) {
    return key == SymbolKey.ITERATOR || super.has(key, start);
  }

  @Override
  public Object get(Symbol key, Scriptable start) {
    if (key == SymbolKey.ITERATOR) {
      return this.iteratorFactory;
    }
    return super.get(key, start);
  }

  @Override
  public void put(String name, Scriptable start, Object value) {
    super.put(name, start, value);
    this.update(name, value);
  }

  @Override
  public void put(int index, Scriptable start, Object value) {
    super.put(index, start, value);
    this.update(Integer.toString(index), value);
  }

  @Override
  public void delete(String name) {
    super.delete(name);
    this.remove(name);
  }

  @Override
  public void delete(int index) {
    super.delete(index);
    this.remove(Integer.toString(index));
  }

  @Override
  public boolean defineOwnProperty(Context cx, Object id, DescriptorInfo desc) {
    boolean defined = super.defineOwnProperty(cx, id, desc);
    if (defined && !(id instanceof Symbol)) {
      String name = id instanceof Integer index ? Integer.toString(index) : (String) id;
      if (desc.hasValue()) {
        this.update(name, desc.value);
      } else if (desc.isAccessorDescriptor()) {
        this.remove(name);
      }
    }
    return defined;
  }

  private void update(String name, Object value) {
    if (value == null || Undefined.isUndefined(value)) {
      this.remove(name);
      return;
    }
    this.orderedEntries.put(name, value);
  }

  private void remove(String name) {
    this.orderedEntries.remove(name);
  }

  private static final class EntryIterator extends ScriptableObject {
    private final Iterator<Map.Entry<String, Object>> entries;

    EntryIterator(Context cx, Scriptable scope, Iterator<Map.Entry<String, Object>> entries) {
      this.entries = entries;
      this.setParentScope(scope);
      this.setPrototype(ScriptableObject.getClassPrototype(scope, "Object"));
      this.defineProperty(
          "next",
          new BaseFunction(scope, ScriptableObject.getClassPrototype(scope, "Function")) {
            @Override
            public Object call(Context cx, Scriptable scope, Scriptable thisObj, Object[] args) {
              if (!EntryIterator.this.entries.hasNext()) {
                return result(cx, scope, Undefined.instance, Boolean.TRUE);
              }
              Map.Entry<String, Object> entry = EntryIterator.this.entries.next();
              Object pair = cx.newArray(scope, new Object[] {entry.getKey(), entry.getValue()});
              return result(cx, scope, pair, Boolean.FALSE);
            }
          },
          DONTENUM | READONLY);
      this.defineProperty(
          SymbolKey.ITERATOR,
          new BaseFunction(scope, ScriptableObject.getClassPrototype(scope, "Function")) {
            @Override
            public Object call(Context cx, Scriptable scope, Scriptable thisObj, Object[] args) {
              return EntryIterator.this;
            }
          },
          DONTENUM | READONLY);
    }

    private static Scriptable result(Context cx, Scriptable scope, Object value, boolean done) {
      Scriptable result = cx.newObject(scope);
      result.put("value", result, value);
      result.put("done", result, done);
      return result;
    }

    @Override
    public String getClassName() {
      return "Object";
    }
  }
}
