package com.vanipy.jumpa;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** The shared look: every helper sets what the screens rely on. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class UiTest {
    private Context ctx;

    @Before
    public void setUp() {
        ctx = RuntimeEnvironment.getApplication();
    }

    @Test
    public void dpScalesWithTheScreenDensity() {
        float density = ctx.getResources().getDisplayMetrics().density;
        assertEquals((int) (12 * density), Ui.dp(ctx, 12));
    }

    @Test
    public void aColumnIsVerticalWithTheSharedPadding() {
        LinearLayout column = Ui.column(ctx);

        assertEquals(LinearLayout.VERTICAL, column.getOrientation());
        assertEquals(Ui.dp(ctx, 12), column.getPaddingLeft());
        assertEquals(Ui.dp(ctx, 4), column.getPaddingTop());
        assertEquals(Ui.dp(ctx, 12), column.getPaddingRight());
        assertEquals(Ui.dp(ctx, 12), column.getPaddingBottom());
    }

    @Test
    public void aCardIsARoundedWhiteBoxWithMargins() {
        LinearLayout card = Ui.card(ctx);

        assertTrue(card.getBackground() instanceof GradientDrawable);
        assertEquals(0xFFFFFFFF, ((GradientDrawable) card.getBackground()).getColor().getDefaultColor());
        assertEquals(Ui.dp(ctx, 14), card.getPaddingLeft());
        assertEquals(Ui.dp(ctx, 12), card.getPaddingTop());
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) card.getLayoutParams();
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, lp.width);
        assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, lp.height);
        assertEquals(Ui.dp(ctx, 8), lp.topMargin);
    }

    @Test
    public void aHeadingIsSmallMutedAndBold() {
        TextView heading = Ui.heading(ctx, "notes");

        assertEquals("notes", heading.getText().toString());
        assertEquals(12f, heading.getTextSize(), 0.01f);
        assertEquals(Ui.MUTED, heading.getCurrentTextColor());
        assertEquals(Typeface.DEFAULT_BOLD, heading.getTypeface());
        assertEquals(Ui.dp(ctx, 14), heading.getPaddingTop());
    }

    @Test
    public void aLineIsTheBodyText() {
        TextView line = Ui.line(ctx, "Nadia");

        assertEquals("Nadia", line.getText().toString());
        assertEquals(16f, line.getTextSize(), 0.01f);
        assertEquals(Ui.TEXT, line.getCurrentTextColor());
        assertEquals(Typeface.DEFAULT_BOLD, line.getTypeface());
    }

    @Test
    public void mutedTextIsSmallAndQuiet() {
        TextView muted = Ui.muted(ctx, "since 2024");

        assertEquals("since 2024", muted.getText().toString());
        assertEquals(13f, muted.getTextSize(), 0.01f);
        assertEquals(Ui.MUTED, muted.getCurrentTextColor());
    }

    @Test
    public void aButtonIsInkColouredAndPadded() {
        TextView button = Ui.button(ctx, "+ person");

        assertEquals("+ person", button.getText().toString());
        assertEquals(14f, button.getTextSize(), 0.01f);
        assertEquals(Ui.INK, button.getCurrentTextColor());
        assertEquals(Typeface.DEFAULT_BOLD, button.getTypeface());
        assertEquals(Ui.dp(ctx, 14), button.getPaddingLeft());
        assertEquals(Ui.dp(ctx, 10), button.getPaddingTop());
    }
}
