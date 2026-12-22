package com.vanipy.jumpa;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.ContactsContract;
import android.view.View;
import android.widget.CheckBox;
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
import org.robolectric.shadows.ShadowToast;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** One person's page: the contact link, the affiliations, the notes and the promises. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PersonActivityTest {
    private static final Uri PICKED = Uri.parse("content://com.android.contacts/contacts/7");

    private Context ctx;

    @Before
    public void setUp() {
        ctx = RuntimeEnvironment.getApplication();
        ctx.getSharedPreferences("jumpa", Context.MODE_PRIVATE).edit().clear().commit();
        for (File f : ctx.getFilesDir().listFiles()) f.delete();
        ctx.getSharedPreferences("jumpa", Context.MODE_PRIVATE).edit()
                .putBoolean("demoMode", false).commit();
    }

    private void seed(String personJson) throws Exception {
        String json = "{\"version\":1,\"people\":[" + personJson + "]}";
        try (FileOutputStream out = new FileOutputStream(new File(ctx.getFilesDir(), "people.json"))) {
            out.write(json.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static String affiliation(String org, String role, String kind, String start, String end) {
        return "{\"org\":\"" + org + "\",\"role\":\"" + role + "\",\"kind\":\"" + kind
                + "\",\"start\":\"" + start + "\",\"end\":\"" + end + "\"}";
    }

    private static String note(String text, String date) {
        return "{\"text\":\"" + text + "\",\"date\":\"" + date + "\"}";
    }

    private static String promise(String text, String due, boolean done) {
        return "{\"text\":\"" + text + "\",\"due\":\"" + due + "\",\"done\":" + done + "}";
    }

    private static String person(String id, String name, String contact, String contactUri,
                                 String affiliations, String notes, String promises) {
        return "{\"id\":\"" + id + "\",\"name\":\"" + name + "\",\"archived\":false"
                + (contact == null ? "" : ",\"contactName\":\"" + contact + "\",\"contactUri\":\"" + contactUri + "\"")
                + ",\"affiliations\":[" + affiliations + "],\"notes\":[" + notes
                + "],\"promises\":[" + promises + "],\"encounterIds\":[]}";
    }

    private void seedNone() throws Exception {
        try (FileOutputStream out = new FileOutputStream(new File(ctx.getFilesDir(), "people.json"))) {
            out.write("{\"version\":1,\"people\":[]}".getBytes(StandardCharsets.UTF_8));
        }
    }

    private static String plain(String id, String name) {
        return person(id, name, null, null, "", "", "");
    }

    private ActivityController<PersonActivity> start(String id) {
        Intent intent = new Intent(RuntimeEnvironment.getApplication(), PersonActivity.class);
        intent.putExtra("id", id);
        return Robolectric.buildActivity(PersonActivity.class, intent).setup();
    }

    private PersonActivity open() {
        return start("p1").get();
    }

    private Model.Person stored() {
        return new Store(ctx).load().get(0);
    }

    @Test
    public void aPersonWhoIsNotThereIsReportedAndClosesTheScreen() throws Exception {
        seed(plain("p1", "Nadia"));

        ActivityController<PersonActivity> controller = start("missing");

        assertEquals("person not found", ShadowToast.getTextOfLatestToast());
        assertTrue(controller.get().isFinishing());
    }

    @Test
    public void theNameIsTheTitle() throws Exception {
        seed(plain("p1", "Nadia Kusuma"));

        PersonActivity activity = open();

        TextView name = Views.text(activity, "Nadia Kusuma");
        assertEquals(22f, name.getTextSize(), 0.01f);
    }

    @Test
    public void aPersonWithNoContactIsOfferedThePicker() throws Exception {
        seed(plain("p1", "Nadia"));
        PersonActivity activity = open();
        assertTrue(Views.hasText(activity, "link a contact"));

        Views.click(activity, "link a contact");

        Intent started = Shadows.shadowOf(activity).getNextStartedActivityForResult().intent;
        assertEquals(Intent.ACTION_PICK, started.getAction());
        assertEquals(ContactsContract.Contacts.CONTENT_URI, started.getData());
    }

    @Test
    public void noContactsAppIsReportedRatherThanCrashing() throws Exception {
        seed(plain("p1", "Nadia"));
        PersonActivity activity = open();
        Shadows.shadowOf((android.app.Application) ctx).checkActivities(true);

        Views.click(activity, "link a contact");

        assertEquals("no contacts app found", ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void aPickedContactIsLinkedAndSaved() throws Exception {
        seed(plain("p1", "Nadia"));
        PersonActivity activity = open();
        org.robolectric.fakes.RoboCursor cursor = new org.robolectric.fakes.RoboCursor();
        cursor.setColumnNames(java.util.Arrays.asList(ContactsContract.Contacts.DISPLAY_NAME));
        cursor.setResults(new Object[][]{{"Nadia Kusuma"}});
        Shadows.shadowOf(ctx.getContentResolver()).setCursor(PICKED, cursor);

        pick(activity, Activity.RESULT_OK, new Intent().setData(PICKED));

        assertEquals("Nadia Kusuma", stored().contactName);
        assertEquals(PICKED.toString(), stored().contactUri);
        assertTrue("the card now offers the contact", Views.hasText(activity, "open in Contacts"));
    }

    @Test
    public void aContactWithNoNameIsLinkedAsALinkedContact() throws Exception {
        seed(plain("p1", "Nadia"));
        PersonActivity activity = open();

        pick(activity, Activity.RESULT_OK, new Intent().setData(PICKED));

        assertEquals("linked contact", stored().contactName);
    }

    @Test
    public void aContactTheSystemWillNotReadIsStillLinked() throws Exception {
        seed(plain("p1", "Nadia"));
        PersonActivity activity = open();
        android.content.ContentProvider refusing = new android.content.ContentProvider() {
            @Override public boolean onCreate() { return true; }
            @Override public android.database.Cursor query(android.net.Uri uri, String[] projection,
                    String selection, String[] args, String order) {
                throw new SecurityException("the grant does not cover this contact");
            }
            @Override public String getType(android.net.Uri uri) { return null; }
            @Override public android.net.Uri insert(android.net.Uri uri, android.content.ContentValues values) { return null; }
            @Override public int delete(android.net.Uri uri, String selection, String[] args) { return 0; }
            @Override public int update(android.net.Uri uri, android.content.ContentValues values, String selection, String[] args) { return 0; }
        };
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal("com.android.contacts", refusing);

        pick(activity, Activity.RESULT_OK, new Intent().setData(PICKED));

        assertEquals("linked contact", stored().contactName);
    }

    @Test
    public void aPickThatBringsNoDataChangesNothing() throws Exception {
        seed(plain("p1", "Nadia"));
        PersonActivity activity = open();

        pick(activity, Activity.RESULT_OK, null);

        assertNull(stored().contactName);
    }

    @Test
    public void aContactWithNoRowIsLinkedAsALinkedContact() throws Exception {
        seed(plain("p1", "Nadia"));
        PersonActivity activity = open();
        org.robolectric.fakes.RoboCursor cursor = new org.robolectric.fakes.RoboCursor();
        cursor.setColumnNames(java.util.Arrays.asList(ContactsContract.Contacts.DISPLAY_NAME));
        cursor.setResults(new Object[][]{});
        Shadows.shadowOf(ctx.getContentResolver()).setCursor(PICKED, cursor);

        pick(activity, Activity.RESULT_OK, new Intent().setData(PICKED));

        assertEquals("linked contact", stored().contactName);
    }

    @Test
    public void aPickForAPersonWhoIsGoneSaysSoAndCloses() throws Exception {
        seed(plain("p1", "Nadia"));
        ActivityController<PersonActivity> controller = start("p1");
        PersonActivity activity = controller.get();
        seedNone();

        pick(activity, Activity.RESULT_OK, new Intent().setData(PICKED));

        assertEquals("person not found", ShadowToast.getTextOfLatestToast());
        assertTrue(controller.get().isFinishing());
    }

    @Test
    public void anAffiliationWithAnImpossibleEndDateSaysWhatDatesLookLike() throws Exception {
        seed(plain("p1", "Nadia"));
        PersonActivity activity = open();
        Views.click(activity, "+ affiliation");
        AlertDialog dialog = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        View form = dialog.getWindow().getDecorView();
        Views.editTextByHint(form, "company or organization").setText("PT Maju");
        Views.editTextByHint(form, "start, YYYY, YYYY-MM or YYYY-MM-DD (optional)").setText("2024");
        Views.editTextByHint(form, "end, YYYY, YYYY-MM or YYYY-MM-DD (empty = current)").setText("soon");

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        assertEquals("dates look like 2024, 2024-06 or 2024-06-14", ShadowToast.getTextOfLatestToast());
        assertTrue(stored().affiliations.isEmpty());
    }

    @Test
    public void aPickWithNoAddressChangesNothing() throws Exception {
        seed(plain("p1", "Nadia"));
        PersonActivity activity = open();

        pick(activity, Activity.RESULT_OK, new Intent());

        assertNull(stored().contactName);
    }

    @Test
    public void aCancelledPickChangesNothing() throws Exception {
        seed(plain("p1", "Nadia"));
        PersonActivity activity = open();

        pick(activity, Activity.RESULT_CANCELED, new Intent().setData(PICKED));

        assertNull(stored().contactName);
    }

    @Test
    public void aResultForSomethingElseChangesNothing() throws Exception {
        seed(plain("p1", "Nadia"));
        PersonActivity activity = open();

        activity.onActivityResult(99, Activity.RESULT_OK, new Intent().setData(PICKED));
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        assertNull(stored().contactName);
    }

    @Test
    public void aLinkedContactOpensInContacts() throws Exception {
        seed(person("p1", "Nadia", "Nadia Kusuma", "content://com.android.contacts/contacts/7", "", "", ""));
        PersonActivity activity = open();
        assertTrue(Views.hasText(activity, "linked read-only; jumpa never edits phone contacts"));

        Views.click(activity, "open in Contacts");

        Intent started = Shadows.shadowOf(activity).getNextStartedActivity();
        assertEquals(Intent.ACTION_VIEW, started.getAction());
        assertEquals(PICKED, started.getData());
    }

    @Test
    public void aContactTheSystemNoLongerSharesIsReportedByName() throws Exception {
        seed(person("p1", "Nadia", "Nadia Kusuma", "content://com.android.contacts/contacts/7", "", "", ""));
        PersonActivity activity = open();
        Shadows.shadowOf((android.app.Application) ctx).checkActivities(true);

        Views.click(activity, "open in Contacts");

        String toast = ShadowToast.getTextOfLatestToast();
        assertTrue(toast, toast.contains("system no longer shares that contact"));
        assertTrue(toast, toast.contains("Nadia Kusuma"));
    }

    @Test
    public void unlinkingClearsTheLinkAndSaves() throws Exception {
        seed(person("p1", "Nadia", "Nadia Kusuma", "content://com.android.contacts/contacts/7", "", "", ""));
        PersonActivity activity = open();

        Views.click(activity, "unlink");

        assertNull(stored().contactName);
        assertNull(stored().contactUri);
        assertTrue("and the page offers the picker again", Views.hasText(activity, "link a contact"));
    }

    @Test
    public void affiliationsShowTheirYears() throws Exception {
        seed(person("p1", "Nadia", null, null,
                affiliation("PT Maju Bersama", "designer", "employer", "2024", "") + ","
                        + affiliation("CV Kreatif", "junior", "employer", "2021", "2022"), "", ""));
        PersonActivity activity = open();

        assertTrue(Views.hasText(activity, "designer at PT Maju Bersama (employer)"));
        assertTrue(Views.hasText(activity, "current, since 2024"));
        assertTrue(Views.hasText(activity, "2021-2022"));
    }

    @Test
    public void aCurrentAffiliationWithNoStartJustSaysCurrent() throws Exception {
        seed(person("p1", "Nadia", null, null,
                affiliation("Komunitas Sepeda", "", "community", "", ""), "", ""));
        PersonActivity activity = open();

        assertTrue(Views.hasText(activity, "Komunitas Sepeda (community)"));
        assertTrue(Views.hasText(activity, "current"));
    }

    @Test
    public void aLongPressRemovesAnAffiliation() throws Exception {
        seed(person("p1", "Nadia", null, null,
                affiliation("PT Maju Bersama", "designer", "", "2024", ""), "", ""));
        PersonActivity activity = open();

        Views.card(activity, "designer at PT Maju Bersama").performLongClick();

        assertTrue(stored().affiliations.isEmpty());
        assertFalse(Views.hasText(activity, "designer at PT Maju Bersama"));
    }

    @Test
    public void anAffiliationNeedsAName() throws Exception {
        seed(plain("p1", "Nadia"));
        PersonActivity activity = open();
        Views.click(activity, "+ affiliation");
        AlertDialog dialog = (AlertDialog) ShadowAlertDialog.getLatestDialog();

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        assertEquals("name the company or organization", ShadowToast.getTextOfLatestToast());
        assertTrue(stored().affiliations.isEmpty());
    }

    @Test
    public void anAffiliationWithImpossibleDatesSaysWhatDatesLookLike() throws Exception {
        seed(plain("p1", "Nadia"));
        PersonActivity activity = open();
        Views.click(activity, "+ affiliation");
        AlertDialog dialog = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        Views.editTextByHint(dialog.getWindow().getDecorView(), "company or organization").setText("PT Maju");
        Views.editTextByHint(dialog.getWindow().getDecorView(), "start, YYYY, YYYY-MM or YYYY-MM-DD (optional)").setText("2024-13");

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        assertEquals("dates look like 2024, 2024-06 or 2024-06-14", ShadowToast.getTextOfLatestToast());
        assertTrue(stored().affiliations.isEmpty());
    }

    @Test
    public void anAffiliationIsAddedAndSaved() throws Exception {
        seed(plain("p1", "Nadia"));
        PersonActivity activity = open();
        Views.click(activity, "+ affiliation");
        AlertDialog dialog = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        View form = dialog.getWindow().getDecorView();
        Views.editTextByHint(form, "company or organization").setText("PT Maju Bersama");
        Views.editTextByHint(form, "role (optional)").setText("designer");
        Views.editTextByHint(form, "kind: employer, client, community... (optional)").setText("employer");
        Views.editTextByHint(form, "start, YYYY, YYYY-MM or YYYY-MM-DD (optional)").setText("2024");
        Views.editTextByHint(form, "end, YYYY, YYYY-MM or YYYY-MM-DD (empty = current)").setText("");

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        List<Model.Affiliation> saved = stored().affiliations;
        assertEquals(1, saved.size());
        assertEquals("PT Maju Bersama", saved.get(0).org);
        assertEquals("designer", saved.get(0).role);
        assertEquals("employer", saved.get(0).kind);
        assertEquals("2024", saved.get(0).start);
        assertEquals("", saved.get(0).end);
        assertTrue(Views.hasText(activity, "designer at PT Maju Bersama (employer)"));
    }

    @Test
    public void notesAreNewestFirst() throws Exception {
        seed(person("p1", "Nadia", null, null, "", note("older", "2026-01-01") + "," + note("newer", "2026-02-02"), ""));
        PersonActivity activity = open();

        List<String> texts = Views.texts(activity);
        assertTrue(texts.indexOf("newer") < texts.indexOf("older"));
    }

    @Test
    public void aLongPressRemovesANote() throws Exception {
        seed(person("p1", "Nadia", null, null, "", note("met at a meetup", "2026-01-01"), ""));
        PersonActivity activity = open();

        Views.card(activity, "met at a meetup").performLongClick();

        assertTrue(stored().notes.isEmpty());
    }

    @Test
    public void anEmptyNoteAddsNothing() throws Exception {
        seed(plain("p1", "Nadia"));
        PersonActivity activity = open();
        Views.click(activity, "+ note");
        AlertDialog dialog = (AlertDialog) ShadowAlertDialog.getLatestDialog();

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        assertTrue(stored().notes.isEmpty());
    }

    @Test
    public void aNoteIsSavedWithTodaysDate() throws Exception {
        seed(plain("p1", "Nadia"));
        PersonActivity activity = open();
        Views.click(activity, "+ note");
        AlertDialog dialog = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        Views.editTextByHint(dialog.getWindow().getDecorView(), "what should you remember?")
                .setText("  send the checklist  ");

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        assertEquals(1, stored().notes.size());
        assertEquals("send the checklist", stored().notes.get(0).text);
        assertEquals(Model.today(), stored().notes.get(0).date);
        assertTrue(Views.hasText(activity, "send the checklist"));
    }

    @Test
    public void aPromiseShowsItsDueDateAndTickingItSaves() throws Exception {
        seed(person("p1", "Nadia", null, null, "", "", promise("send the checklist", "2026-11", false)));
        PersonActivity activity = open();
        CheckBox box = (CheckBox) Views.text(activity, "send the checklist  -  due 2026-11");
        assertFalse(box.isChecked());

        box.setChecked(true);

        assertTrue(stored().promises.get(0).done);
    }

    @Test
    public void aPromiseWithNoDueDateShowsJustItsText() throws Exception {
        seed(person("p1", "Nadia", null, null, "", "", promise("introduce her", "", false)));

        PersonActivity activity = open();

        assertTrue(Views.hasText(activity, "introduce her"));
    }

    @Test
    public void aLongPressRemovesAPromise() throws Exception {
        seed(person("p1", "Nadia", null, null, "", "", promise("send the checklist", "", false)));
        PersonActivity activity = open();

        Views.card(activity, "send the checklist").performLongClick();

        assertTrue(stored().promises.isEmpty());
    }

    @Test
    public void anEmptyPromiseAddsNothing() throws Exception {
        seed(plain("p1", "Nadia"));
        PersonActivity activity = open();
        Views.click(activity, "+ promise");
        AlertDialog dialog = (AlertDialog) ShadowAlertDialog.getLatestDialog();

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        assertTrue(stored().promises.isEmpty());
    }

    @Test
    public void aPromiseWithAnImpossibleDueDateSaysWhatDatesLookLike() throws Exception {
        seed(plain("p1", "Nadia"));
        PersonActivity activity = open();
        Views.click(activity, "+ promise");
        AlertDialog dialog = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        View form = dialog.getWindow().getDecorView();
        Views.editTextByHint(form, "what did you promise?").setText("send the checklist");
        Views.editTextByHint(form, "due, YYYY, YYYY-MM or YYYY-MM-DD (optional)").setText("soon");

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        assertEquals("due looks like 2026, 2026-12 or 2026-12-31", ShadowToast.getTextOfLatestToast());
        assertTrue(stored().promises.isEmpty());
    }

    @Test
    public void aPromiseIsAddedAndSaved() throws Exception {
        seed(plain("p1", "Nadia"));
        PersonActivity activity = open();
        Views.click(activity, "+ promise");
        AlertDialog dialog = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        View form = dialog.getWindow().getDecorView();
        Views.editTextByHint(form, "what did you promise?").setText("send the checklist");
        Views.editTextByHint(form, "due, YYYY, YYYY-MM or YYYY-MM-DD (optional)").setText("2026-11");

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        assertEquals(1, stored().promises.size());
        assertEquals("send the checklist", stored().promises.get(0).text);
        assertEquals("2026-11", stored().promises.get(0).due);
        assertFalse(stored().promises.get(0).done);
        assertTrue(Views.hasText(activity, "send the checklist  -  due 2026-11"));
    }

    @Test
    public void backClosesTheScreen() throws Exception {
        seed(plain("p1", "Nadia"));
        ActivityController<PersonActivity> controller = start("p1");

        Views.click(controller.get(), "< back");

        assertTrue(controller.get().isFinishing());
    }

    private void pick(PersonActivity activity, int result, Intent data) {
        activity.onActivityResult(41, result, data);
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }
}
