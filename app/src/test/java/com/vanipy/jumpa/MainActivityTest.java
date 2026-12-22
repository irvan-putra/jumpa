package com.vanipy.jumpa;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowToast;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** The people list: what it shows, and what each control does. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class MainActivityTest {
    private Context ctx;
    private SharedPreferences prefs;

    @Before
    public void setUp() {
        ctx = RuntimeEnvironment.getApplication();
        prefs = ctx.getSharedPreferences("jumpa", Context.MODE_PRIVATE);
        prefs.edit().clear().commit();
        for (File f : ctx.getFilesDir().listFiles()) f.delete();
    }

    private MainActivity open() {
        return Robolectric.buildActivity(MainActivity.class).setup().get();
    }

    private void seed(String json) throws Exception {
        try (FileOutputStream out = new FileOutputStream(new File(ctx.getFilesDir(), "people.json"))) {
            out.write(json.getBytes(StandardCharsets.UTF_8));
        }
        prefs.edit().putBoolean("demoMode", false).commit();
    }

    private String person(String id, String name, boolean archived, int open, int done, String contact) {
        StringBuilder promises = new StringBuilder();
        for (int i = 0; i < open; i++) {
            promises.append(i == 0 ? "" : ",").append("{\"text\":\"p").append(i).append("\",\"due\":\"\",\"done\":false}");
        }
        for (int i = 0; i < done; i++) {
            promises.append(promises.length() == 0 ? "" : ",").append("{\"text\":\"d").append(i).append("\",\"due\":\"\",\"done\":true}");
        }
        return "{\"id\":\"" + id + "\",\"name\":\"" + name + "\",\"archived\":" + archived
                + (contact == null ? "" : ",\"contactName\":\"" + contact + "\",\"contactUri\":\"content://c/" + id + "\"")
                + ",\"affiliations\":[{\"org\":\"PT Maju Bersama\",\"role\":\"designer\",\"kind\":\"\",\"start\":\"2024\",\"end\":\"\"}],"
                + "\"notes\":[],\"promises\":[" + promises + "],\"encounterIds\":[]}";
    }

    private void save(String... people) throws Exception {
        StringBuilder sb = new StringBuilder("{\"version\":1,\"people\":[");
        for (int i = 0; i < people.length; i++) sb.append(i == 0 ? "" : ",").append(people[i]);
        seed(sb.append("]}").toString());
    }

    @Test
    public void anEmptyListSaysHowToAddSomeone() throws Exception {
        save();
        MainActivity activity = open();

        assertTrue(Views.hasText(activity, "no people yet - tap + person"));
        assertFalse("no demo banner for real people", Views.hasText(activity, "demo people - fictional, nothing real stored"));
    }

    @Test
    public void theDemoPeopleAreListedWithTheirDetails() {
        MainActivity activity = open();

        assertTrue("the banner says the people are fictional",
                Views.hasText(activity, "demo people - fictional, nothing real stored"));
        assertTrue(Views.hasText(activity, "Nadia Kusuma"));
        assertTrue(Views.texts(activity).toString(),
                Views.hasText(activity, "product designer at PT Maju Bersama (employer)"));
        assertTrue("one open promise reads as one", Views.hasText(activity, "1 promise open"));
    }

    @Test
    public void twoOpenPromisesReadAsPromises() throws Exception {
        save(person("a", "Nadia", false, 2, 1, null));

        MainActivity activity = open();

        assertTrue(Views.hasText(activity, "2 promises open"));
    }

    @Test
    public void aLinkedContactIsNamedOnTheCard() throws Exception {
        save(person("a", "Bagus", false, 0, 0, "Bagus Wibowo"));

        MainActivity activity = open();

        assertTrue(Views.texts(activity).toString(), Views.hasText(activity, "linked to Bagus Wibowo"));
    }

    @Test
    public void anOpenPromiseAndAContactShareTheLine() throws Exception {
        save(person("a", "Bagus", false, 1, 0, "Bagus Wibowo"));

        MainActivity activity = open();

        assertTrue(Views.texts(activity).toString(),
                Views.hasText(activity, "1 promise open  ·  linked to Bagus Wibowo"));
    }

    @Test
    public void aPersonWithNoCurrentAffiliationHasNoSubtitle() throws Exception {
        seed("{\"version\":1,\"people\":[{\"id\":\"a\",\"name\":\"Sinta\",\"affiliations\":[],\"notes\":[],\"promises\":[],\"encounterIds\":[]}]}");

        MainActivity activity = open();

        assertTrue(Views.hasText(activity, "Sinta"));
        assertEquals("just the name", 1, Views.all(activity.findViewById(android.R.id.content), TextView.class)
                .stream().filter(t -> "Sinta".contentEquals(t.getText())).count());
    }

    @Test
    public void tappingACardOpensThatPerson() throws Exception {
        save(person("abc", "Nadia", false, 0, 0, null));
        MainActivity activity = open();

        Views.card(activity, "Nadia").performClick();

        Intent started = Shadows.shadowOf(activity).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(PersonActivity.class.getName(), started.getComponent().getClassName());
        assertEquals("abc", started.getStringExtra("id"));
    }

    @Test
    public void aLongPressArchivesAndTheArchiveViewShowsIt() throws Exception {
        save(person("abc", "Nadia", false, 0, 0, null));
        MainActivity activity = open();

        Views.card(activity, "Nadia").performLongClick();

        assertEquals("archived Nadia", ShadowToast.getTextOfLatestToast());
        assertFalse("the active list no longer shows her", Views.hasText(activity, "Nadia"));

        Views.click(activity, "archive");
        assertTrue("the archive view does", Views.hasText(activity, "Nadia"));
        assertEquals("active", Views.text(activity, "active").getText().toString());

        Views.click(activity, "active");
        assertFalse("and back to the active people", Views.hasText(activity, "Nadia"));
        assertEquals("archive", Views.text(activity, "archive").getText().toString());
    }

    @Test
    public void aLongPressInTheArchiveRestores() throws Exception {
        save(person("abc", "Nadia", true, 0, 0, null));
        MainActivity activity = open();
        Views.click(activity, "archive");
        assertTrue(Views.hasText(activity, "Nadia"));

        Views.card(activity, "Nadia").performLongClick();

        assertEquals("restored Nadia", ShadowToast.getTextOfLatestToast());
        assertTrue("the archive view is now empty and says so", Views.hasText(activity, "no archived people"));
    }

    @Test
    public void theDemoButtonTurnsTheDemoSetOffAndOn() {
        MainActivity activity = open();
        assertEquals("demo: on", Views.text(activity, "demo: on").getText().toString());

        Views.click(activity, "demo: on");

        assertEquals("demo: off", Views.text(activity, "demo: off").getText().toString());
        assertFalse("the banner goes with it",
                Views.hasText(activity, "demo people - fictional, nothing real stored"));
        assertTrue(Views.hasText(activity, "no people yet - tap + person"));
        assertFalse(prefs.getBoolean("demoMode", true));

        Views.click(activity, "demo: off");
        assertEquals("demo: on", Views.text(activity, "demo: on").getText().toString());
        assertTrue(prefs.getBoolean("demoMode", false));
    }

    @Test
    public void addingAPersonSavesAndListsThem() throws Exception {
        save();
        MainActivity activity = open();
        Views.click(activity, "+ person");
        AlertDialog dialog = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        assertNotNull(dialog);

        EditText input = Views.editTextByHint(dialog.getWindow().getDecorView(), "name");
        input.setText("  Rani Demo  ");
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        assertTrue(Views.texts(activity).toString(),
                Views.hasText(activity, "Rani Demo"));
        List<Model.Person> people = new Store(ctx).load();
        assertEquals(1, people.size());
        assertEquals("Rani Demo", people.get(0).name);
        assertFalse("and it has an id", people.get(0).id.isEmpty());
    }

    @Test
    public void anEmptyNameAddsNobody() throws Exception {
        save();
        MainActivity activity = open();
        Views.click(activity, "+ person");
        AlertDialog dialog = (AlertDialog) ShadowAlertDialog.getLatestDialog();

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        assertTrue(new Store(ctx).load().isEmpty());
        assertTrue(Views.hasText(activity, "no people yet - tap + person"));
    }

    @Test
    public void cancellingAddsNobody() throws Exception {
        save();
        MainActivity activity = open();
        Views.click(activity, "+ person");
        AlertDialog dialog = (AlertDialog) ShadowAlertDialog.getLatestDialog();

        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();

        assertTrue(new Store(ctx).load().isEmpty());
        assertNull("no dialog left open", ShadowAlertDialog.getLatestDialog() == dialog ? null : "closed");
    }
}
