package net.sourceforge.kolmafia.textui.javascript;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.NativeObject;
import org.mozilla.javascript.ScriptRuntime;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;
import org.mozilla.javascript.TopLevel;

class OrderedScriptableObject extends NativeObject {
  private final Set<Object> keyOrder = new LinkedHashSet<>();

  OrderedScriptableObject(Scriptable scope) {
    ScriptRuntime.setBuiltinProtoAndParent(this, scope, TopLevel.Builtins.Object);
  }

  void defineData(Context cx, String name, Object value) {
    defineOwnProperty(cx, name, new ScriptableObject.DescriptorInfo(true, true, true, value));
    var id = ScriptRuntime.toStringIdOrIndex(name);
    keyOrder.add(id.getStringId() != null ? id.getStringId() : id.getIndex());
  }

  @Override
  public void delete(String name) {
    super.delete(name);
    keyOrder.remove(name);
  }

  @Override
  public void delete(int index) {
    super.delete(index);
    keyOrder.remove(index);
  }

  @Override
  public Object[] getIds() {
    var current = Arrays.asList(super.getIds());
    var ordered = new LinkedHashSet<>(keyOrder);
    ordered.retainAll(new HashSet<>(current));
    ordered.addAll(current);
    return ordered.toArray();
  }
}
