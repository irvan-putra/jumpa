package com.vanipy.jumpa;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Finding things on a screen whose layout is built in code. */
final class Views {
    private Views() {
    }

    static <T extends View> List<T> all(View root, Class<T> type) {
        List<T> out = new ArrayList<>();
        collect(root, type, out);
        return out;
    }

    private static <T extends View> void collect(View view, Class<T> type, List<T> out) {
        if (type.isInstance(view)) out.add(type.cast(view));
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), type, out);
        }
    }

    static TextView text(Activity activity, String label) {
        for (TextView t : all(activity.findViewById(android.R.id.content), TextView.class)) {
            if (label.contentEquals(t.getText())) return t;
        }
        throw new AssertionError("no text '" + label + "' on screen");
    }

    static boolean hasText(Activity activity, String label) {
        for (TextView t : all(activity.findViewById(android.R.id.content), TextView.class)) {
            if (label.contentEquals(t.getText())) return true;
        }
        return false;
    }

    static List<String> texts(Activity activity) {
        List<String> out = new ArrayList<>();
        for (TextView t : all(activity.findViewById(android.R.id.content), TextView.class)) {
            out.add(t.getText().toString());
        }
        return out;
    }

    static void click(Activity activity, String label) {
        text(activity, label).performClick();
    }

    /** The card that carries this name: the click and long-press live on the card, not the name. */
    static View card(Activity activity, String name) {
        TextView label = text(activity, name);
        View parent = (View) label.getParent();
        while (parent != null && !(parent instanceof android.widget.LinearLayout)) {
            parent = (View) parent.getParent();
        }
        if (parent == null) throw new AssertionError("no card around '" + name + "'");
        return parent;
    }

    static android.widget.EditText editTextByDescription(View root, String label) {
        for (android.widget.EditText e : all(root, android.widget.EditText.class)) {
            if (label.contentEquals(e.getContentDescription())) return e;
        }
        throw new AssertionError("no field described as '" + label + "'");
    }

    /** The screen's status line: the only selectable text on these pages. */
    static TextView status(Activity activity) {
        for (TextView t : all(activity.findViewById(android.R.id.content), TextView.class)) {
            if (t.isTextSelectable()) return t;
        }
        throw new AssertionError("no status line on screen");
    }

    static android.widget.EditText editTextByHint(View root, String hint) {
        for (android.widget.EditText e : all(root, android.widget.EditText.class)) {
            if (hint.contentEquals(e.getHint())) return e;
        }
        throw new AssertionError("no field with hint '" + hint + "'");
    }
}
