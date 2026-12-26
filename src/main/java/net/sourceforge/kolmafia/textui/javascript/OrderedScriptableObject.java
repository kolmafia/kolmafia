package net.sourceforge.kolmafia.textui.javascript;

import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.mozilla.javascript.BaseFunction;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.NativeObject;
import org.mozilla.javascript.ScriptRuntime;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;
import org.mozilla.javascript.Symbol;
import org.mozilla.javascript.SymbolKey;
import org.mozilla.javascript.Undefined;

class OrderedScriptableObject extends NativeObject {
  private final Set<String> orderedKeys = new LinkedHashSet<>();
  private final BaseFunction iteratorFactory;

  OrderedScriptableObject(Context cx, Scriptable scope) {
    this.setParentScope(scope);
    this.setPrototype(ScriptableObject.getClassPrototype(scope, "Object"));
    this.iteratorFactory =
        new BaseFunction(scope, ScriptableObject.getClassPrototype(scope, "Function")) {
          @Override
          public Object call(Context cx, Scriptable scope, Scriptable thisObj, Object[] args) {
            return new EntryIterator(cx, scope, OrderedScriptableObject.this);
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
    this.orderedKeys.add(name);
  }

  @Override
  public void put(int index, Scriptable start, Object value) {
    super.put(index, start, value);
    this.orderedKeys.add(Integer.toString(index));
  }

  @Override
  public void delete(String name) {
    super.delete(name);
    this.orderedKeys.remove(name);
  }

  @Override
  public void delete(int index) {
    super.delete(index);
    this.orderedKeys.remove(Integer.toString(index));
  }

  @Override
  public boolean defineOwnProperty(Context cx, Object id, DescriptorInfo desc) {
    boolean defined = super.defineOwnProperty(cx, id, desc);
    if (defined && !(id instanceof Symbol)) {
      this.orderedKeys.add(id instanceof Integer index ? Integer.toString(index) : (String) id);
    }
    return defined;
  }

  private static final class EntryIterator extends ScriptableObject {
    private final OrderedScriptableObject owner;
    private final Iterator<String> keys;

    EntryIterator(Context cx, Scriptable scope, OrderedScriptableObject owner) {
      this.owner = owner;
      this.keys = List.copyOf(owner.orderedKeys).iterator();
      this.setParentScope(scope);
      this.setPrototype(ScriptableObject.getClassPrototype(scope, "Object"));
      this.defineProperty(
          "next",
          new BaseFunction(scope, ScriptableObject.getClassPrototype(scope, "Function")) {
            @Override
            public Object call(Context cx, Scriptable scope, Scriptable thisObj, Object[] args) {
              String key = EntryIterator.this.nextKey();
              if (key == null) {
                return result(cx, scope, Undefined.instance, Boolean.TRUE);
              }
              Object value = ScriptRuntime.getObjectElem(EntryIterator.this.owner, key, cx);
              Object pair = cx.newArray(scope, new Object[] {key, value});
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

    private String nextKey() {
      while (this.keys.hasNext()) {
        var key = this.keys.next();
        if (this.owner.orderedKeys.contains(key)) {
          return key;
        }
      }
      return null;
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
