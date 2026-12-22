package net.sourceforge.kolmafia.textui.javascript;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.NativeObject;
import org.mozilla.javascript.ScriptRuntime;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;
import org.mozilla.javascript.TopLevel;

class OrderedScriptableObject extends NativeObject {
  private final List<Object> keyOrder = new ArrayList<>();

  OrderedScriptableObject(Scriptable scope) {
    ScriptRuntime.setBuiltinProtoAndParent(this, scope, TopLevel.Builtins.Object);
  }

  void defineData(Context cx, String name, Object value) {
    defineOwnProperty(cx, name, new ScriptableObject.DescriptorInfo(true, true, true, value));
    var id = ScriptRuntime.toStringIdOrIndex(name);
    if (id.getStringId() != null) {
      keyOrder.add(id.getStringId());
    } else {
      keyOrder.add(id.getIndex());
    }
  }

  @Override
  public Object[] getIds() {
    Object[] current = super.getIds();
    Set<Object> remaining = new HashSet<>(List.of(current));
    List<Object> ordered = new ArrayList<>(current.length);
    for (Object key : keyOrder) {
      if (remaining.remove(key)) {
        ordered.add(key);
      }
    }
    for (Object id : current) {
      if (remaining.remove(id)) {
        ordered.add(id);
      }
    }
    return ordered.toArray();
  }
}
