package com.vanipy.jumpa;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.Spinner;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** The handoff preview: what it accepts, and what it does with each answer. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class EncounterActivityTest {
    private static final String GOOD = "jumpa://encounter/demo-v1";

    private Context ctx;
    private File demo;

    @Before
    public void setUp() {
        ctx = RuntimeEnvironment.getApplication();
        ctx.getSharedPreferences("jumpa", Context.MODE_PRIVATE).edit().clear().commit();
        for (File f : ctx.getFilesDir().listFiles()) f.delete();
        demo = new File(ctx.getFilesDir(), "people-demo.json");
    }

    private ActivityController<EncounterActivity> start(String uri) {
        Intent intent = new Intent(Intent.ACTION_VIEW, uri == null ? null : Uri.parse(uri));
        return Robolectric.buildActivity(EncounterActivity.class, intent).setup();
    }

    private EncounterActivity good() {
        return start(GOOD).get();
    }

    private void seed(String json) throws Exception {
        try (FileOutputStream out = new FileOutputStream(demo)) {
            out.write(json.getBytes(StandardCharsets.UTF_8));
        }
    }

    private String person(String id, String name, boolean archived, boolean saved) {
        return "{\"id\":\"" + id + "\",\"name\":\"" + name + "\",\"archived\":" + archived
                + ",\"affiliations\":[],\"notes\":[],\"promises\":[],\"encounterIds\":"
                + (saved ? "[\"" + Encounter.ID + "\"]" : "[]") + "}";
    }

    private String people(String... entries) {
        StringBuilder sb = new StringBuilder("{\"version\":1,\"people\":[");
        for (int i = 0; i < entries.length; i++) sb.append(i == 0 ? "" : ",").append(entries[i]);
        return sb.append("]}").toString();
    }

    private AlertDialog dialog() {
        return (AlertDialog) ShadowAlertDialog.getLatestDialog();
    }

    @Test
    public void aHandoffWithNoAddressIsRefused() {
        EncounterActivity activity = start(null).get();

        assertNotNull(dialog());
        assertTrue(((TextView) dialog().findViewById(android.R.id.message)).getText().toString()
                .startsWith("Unsupported handoff."));
        assertFalse("and the form is not built", Views.hasText(activity, "Save to demo people"));
    }

    @Test
    public void anAddressTooLongIsRefused() {
        start("jumpa://encounter/demo-v1?" + "x".repeat(600));

        assertNotNull(dialog());
        assertTrue(((TextView) dialog().findViewById(android.R.id.message)).getText().toString()
                .startsWith("Unsupported handoff."));
    }

    @Test
    public void anotherSchemeIsRefused() {
        start("https://encounter/demo-v1");

        assertTrue(((TextView) dialog().findViewById(android.R.id.message)).getText().toString()
                .startsWith("Unsupported handoff."));
    }

    @Test
    public void anotherHostIsRefused() {
        start("jumpa://other/demo-v1");

        assertTrue(((TextView) dialog().findViewById(android.R.id.message)).getText().toString()
                .startsWith("Unsupported handoff."));
    }

    @Test
    public void anotherPathIsRefused() {
        start("jumpa://encounter/demo-v2");

        assertTrue(((TextView) dialog().findViewById(android.R.id.message)).getText().toString()
                .startsWith("Unsupported handoff."));
    }

    @Test
    public void aQueryOnTheAddressIsRefused() {
        start("jumpa://encounter/demo-v1?name=x");

        assertTrue(((TextView) dialog().findViewById(android.R.id.message)).getText().toString()
                .startsWith("Unsupported handoff."));
    }

    @Test
    public void aFragmentOnTheAddressIsRefused() {
        start("jumpa://encounter/demo-v1#top");

        assertTrue(((TextView) dialog().findViewById(android.R.id.message)).getText().toString()
                .startsWith("Unsupported handoff."));
    }

    @Test
    public void closingTheRefusalClosesTheScreen() {
        ActivityController<EncounterActivity> controller = start("https://elsewhere/");
        AlertDialog dialog = dialog();

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        assertTrue("the screen is finished", controller.get().isFinishing());
    }

    @Test
    public void cancellingTheRefusalClosesTheScreenToo() {
        ActivityController<EncounterActivity> controller = start("https://elsewhere/");

        dialog().cancel();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        assertTrue(controller.get().isFinishing());
    }

    @Test
    public void demoPeopleThatCannotBeReadStopThePreviewBeforeItStarts() throws Exception {
        assertTrue("a directory where the file goes", demo.mkdirs());

        EncounterActivity activity = good();

        assertTrue(((TextView) dialog().findViewById(android.R.id.message)).getText().toString()
                .startsWith("Could not read demo people."));
        assertFalse(Views.hasText(activity, "Save to demo people"));

        dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        assertTrue("closing the refusal closes the screen", activity.isFinishing());
    }

    @Test
    public void cancellingTheUnreadableDemoRefusalAlsoClosesTheScreen() throws Exception {
        assertTrue("a directory where the file goes", demo.mkdirs());
        ActivityController<EncounterActivity> controller = start(GOOD);

        dialog().cancel();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        assertTrue(controller.get().isFinishing());
    }

    @Test
    public void thePreviewNamesTheDemoPeopleAndTheCreateOption() throws Exception {
        seed(people(person("a", "Nadia", false, false), person("b", "Bagus", true, false)));

        EncounterActivity activity = good();

        Spinner target = Views.all(activity.findViewById(android.R.id.content), Spinner.class).get(0);
        assertEquals(3, target.getAdapter().getCount());
        assertEquals("Create a new demo person", target.getAdapter().getItem(0));
        assertEquals("Nadia", target.getAdapter().getItem(1));
        assertEquals("Bagus (archived)", target.getAdapter().getItem(2));
        assertEquals("nothing is saved until the button is pressed", "", Views.status(activity).getText().toString());
    }

    @Test
    public void cancelClosesWithoutSaving() throws Exception {
        seed(people());
        ActivityController<EncounterActivity> controller = start(GOOD);
        EncounterActivity activity = controller.get();

        Views.click(activity, "< cancel");

        assertTrue(activity.isFinishing());
        assertTrue(new Store(ctx).load().isEmpty());
    }

    @Test
    public void savingCreatesANewDemoPersonWithTheNote() throws Exception {
        seed(people());
        EncounterActivity activity = good();
        Views.editTextByDescription(activity.findViewById(android.R.id.content), "name for a new demo person")
                .setText("Rani Demo");

        Views.click(activity, "Save to demo people");
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        assertTrue(Views.status(activity).getText().toString().startsWith("Saved to demo people: Rani Demo."));
        List<Model.Person> people = new Store(ctx).load();
        assertEquals(1, people.size());
        assertEquals("Rani Demo", people.get(0).name);
        assertEquals(1, people.get(0).notes.size());
        assertTrue(people.get(0).notes.get(0).text.contains("not proof of attendance"));
        assertEquals(Encounter.ID, people.get(0).encounterIds.get(0));
        assertNotNull("and the saved dialog is up", dialog());

        dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        assertTrue("closing it closes the screen", activity.isFinishing());
    }

    @Test
    public void savingToAnExistingPersonAddsTheNoteToThem() throws Exception {
        seed(people(person("a", "Nadia", false, false)));
        EncounterActivity activity = good();
        Spinner target = Views.all(activity.findViewById(android.R.id.content), Spinner.class).get(0);
        target.setSelection(1);

        Views.click(activity, "Save to demo people");
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        List<Model.Person> people = new Store(ctx).load();
        assertEquals("no new person", 1, people.size());
        assertEquals(1, people.get(0).notes.size());
        assertEquals(Encounter.ID, people.get(0).encounterIds.get(0));
    }

    @Test
    public void aConfirmedEncounterSaysItWasConfirmed() throws Exception {
        seed(people());
        EncounterActivity activity = good();
        Views.editTextByDescription(activity.findViewById(android.R.id.content), "name for a new demo person")
                .setText("Rani Demo");
        View root = activity.findViewById(android.R.id.content);
        Views.all(root, android.widget.CheckBox.class).get(0).setChecked(true);

        Views.click(activity, "Save to demo people");
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        assertTrue(new Store(ctx).load().get(0).notes.get(0).text.contains("confirmed by you"));
    }

    @Test
    public void anEmptyNameIsRefusedBeforeAnythingIsRead() throws Exception {
        seed(people());
        EncounterActivity activity = good();
        Views.editTextByDescription(activity.findViewById(android.R.id.content), "name for a new demo person")
                .setText("   ");

        Views.click(activity, "Save to demo people");

        assertEquals("name must be 1 to 120 characters", Views.status(activity).getText().toString());
        assertTrue(new Store(ctx).load().isEmpty());
    }

    @Test
    public void aBadDateIsRefused() throws Exception {
        seed(people());
        EncounterActivity activity = good();
        View root = activity.findViewById(android.R.id.content);
        Views.editTextByDescription(root, "name for a new demo person").setText("Rani Demo");
        Views.editTextByDescription(root, "encounter date, YYYY-MM-DD (optional)").setText("2026-02-30");

        Views.click(activity, "Save to demo people");

        assertTrue(Views.status(activity).getText().toString().startsWith("use a real date"));
        assertTrue(new Store(ctx).load().isEmpty());
    }

    @Test
    public void anEncounterAlreadySavedSaysSoAndCannotBeSavedAgain() throws Exception {
        seed(people(person("a", "Nadia", false, true)));

        EncounterActivity activity = good();

        assertTrue(Views.status(activity).getText().toString()
                .startsWith("This demo encounter is already saved."));
        assertFalse("the button is off", Views.text(activity, "Save to demo people").isEnabled());
    }

    @Test
    public void anEncounterSavedWhileThePreviewWasOpenIsNotAddedTwice() throws Exception {
        seed(people());
        EncounterActivity activity = good();
        View root = activity.findViewById(android.R.id.content);
        Views.editTextByDescription(root, "name for a new demo person").setText("Rani Demo");
        // something else saves the same encounter between the preview opening and the button
        seed(people(person("z", "Someone", false, true)));

        Views.click(activity, "Save to demo people");
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        assertEquals("Already saved. No duplicate added.", Views.status(activity).getText().toString());
        assertFalse("and the button is off now", Views.text(activity, "Save to demo people").isEnabled());
    }

    @Test
    public void aPersonWhoLeftWhileThePreviewWasOpenIsReported() throws Exception {
        seed(people(person("a", "Nadia", false, false)));
        EncounterActivity activity = good();
        Spinner target = Views.all(activity.findViewById(android.R.id.content), Spinner.class).get(0);
        target.setSelection(1);
        seed(people());

        Views.click(activity, "Save to demo people");

        assertEquals("That demo person is no longer available. Cancel and open the preview again.",
                Views.status(activity).getText().toString());
    }

    @Test
    public void aSaveThatCannotLandSaysNothingWasMarkedComplete() throws Exception {
        seed(people());
        EncounterActivity activity = good();
        Views.editTextByDescription(activity.findViewById(android.R.id.content), "name for a new demo person")
                .setText("Rani Demo");
        // the temporary file the save writes through cannot be created
        assertTrue(new File(ctx.getFilesDir(), "people-demo.json.tmp").mkdirs());

        Views.click(activity, "Save to demo people");
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        assertTrue(Views.status(activity).getText().toString()
                .startsWith("Could not save the demo encounter."));
        assertTrue("the button stays available to try again",
                Views.text(activity, "Save to demo people").isEnabled());
    }

    @Test
    public void aReadThatFailsAtTheMomentOfSavingSaysNothingWasSaved() throws Exception {
        seed(people());
        EncounterActivity activity = good();
        Views.editTextByDescription(activity.findViewById(android.R.id.content), "name for a new demo person")
                .setText("Rani Demo");
        // the file the re-read needs becomes unreadable, so the save never starts
        demo.delete();
        assertTrue(demo.mkdirs());

        Views.click(activity, "Save to demo people");

        assertEquals("Could not read demo people. Nothing saved.", Views.status(activity).getText().toString());
        assertNull("no saved dialog", dialog());
    }
}
