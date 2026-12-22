package com.vanipy.jumpa;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * What a person looks like on disk, and the small formatting the screens rely on.
 *
 * org.json is the phone's own class, not a stub: it only answers inside the Android runtime, which
 * is what Robolectric puts the test in.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ModelJsonTest {

    @Test
    public void todayIsADateTheFieldsAccept() {
        String today = Model.today();

        assertTrue("and a date the date fields take back", Model.dateOk(today));
        assertTrue(today.matches("\\d{4}-\\d{2}-\\d{2}"));
    }

    @Test
    public void aNewIdIsAUuid() {
        assertTrue(Model.newId().matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"));
    }

    @Test
    public void aWholeDateIsADateTheAppTakes() {
        // The app writes a note's date with Model.today(), which is YYYY-MM-DD. A field that checks
        // dates has to take back what the app writes.
        assertTrue("a whole date", Model.dateOk("2026-12-22"));
        assertTrue("the app's own today", Model.dateOk(Model.today()));
    }

    @Test
    public void aDayThatDoesNotExistIsNotADate() {
        assertFalse(Model.dateOk("2026-02-31"));
        assertFalse(Model.dateOk("2026-06-31"));
        assertFalse(Model.dateOk("2026-13-01"));
    }

    @Test
    public void theCoarseShapesStillWork() {
        assertTrue(Model.dateOk("2026"));
        assertTrue(Model.dateOk("2026-12"));
    }

    @Test
    public void aShapeThatIsNotADateIsRefused() {
        assertFalse(Model.dateOk("2026-6"));
        assertFalse(Model.dateOk("2026-12-2"));
        assertFalse(Model.dateOk("22-12-2026"));
        assertFalse(Model.dateOk("December 2026"));
    }

    @Test
    public void noDateIsAllowed() {
        assertTrue(Model.dateOk(null));
        assertTrue(Model.dateOk(""));
    }

    @Test
    public void anOpenEndIsCurrentEvenWhenItIsNull() {
        Model.Affiliation a = new Model.Affiliation();
        a.end = null;

        assertTrue(a.isCurrent());
    }

    @Test
    public void aRangeWithNoStartStillShowsTheEnd() {
        Model.Affiliation a = new Model.Affiliation();
        a.start = "";
        a.end = "2019";

        assertEquals("2019", a.range());
    }

    @Test
    public void aNullStartIsTreatedAsUnknown() {
        Model.Affiliation a = new Model.Affiliation();
        a.start = null;
        a.end = "2019";

        assertEquals("2019", a.range());

        Model.Affiliation open = new Model.Affiliation();
        open.start = null;
        open.end = "";
        assertEquals("", open.range());
    }

    @Test
    public void theKindIsShownWhenItIsKnown() {
        Model.Affiliation a = new Model.Affiliation();
        a.org = "Yayasan Cahaya";
        a.role = "volunteer lead";
        a.kind = "organization";

        assertEquals("volunteer lead at Yayasan Cahaya (organization)", a.describe());
    }

    @Test
    public void theNewestCurrentStartWinsEvenWhenItComesFirst() {
        Model.Person p = new Model.Person();
        Model.Affiliation newest = new Model.Affiliation();
        newest.org = "PT Maju Bersama";
        newest.start = "2024";
        Model.Affiliation older = new Model.Affiliation();
        older.org = "CV Kreatif";
        older.start = "2023";
        p.affiliations.add(newest);
        p.affiliations.add(older);

        assertEquals("PT Maju Bersama", p.currentAffiliation().org);
    }

    @Test
    public void theSubtitleIsTheCurrentAffiliation() {
        Model.Person p = new Model.Person();
        Model.Affiliation a = new Model.Affiliation();
        a.org = "PT Maju Bersama";
        a.role = "designer";
        a.start = "2024";
        p.affiliations.add(a);

        assertEquals("designer at PT Maju Bersama", p.subtitle());
    }

    @Test
    public void aLinkedContactSurvivesTheRoundTrip() throws Exception {
        Model.Person p = new Model.Person();
        p.id = "p1";
        p.name = "Nadia";
        p.archived = true;
        p.updated = 42L;
        p.contactUri = "content://com.android.contacts/1";
        p.contactName = "Nadia Kusuma";
        Model.Affiliation a = new Model.Affiliation();
        a.org = "PT Maju Bersama";
        a.role = "designer";
        a.kind = "employer";
        a.start = "2024";
        a.end = "";
        p.affiliations.add(a);
        Model.Note n = new Model.Note();
        n.text = "met at a meetup";
        n.date = "2026-10-02";
        p.notes.add(n);
        Model.Promise pr = new Model.Promise();
        pr.text = "send the checklist";
        pr.due = "2026-11";
        pr.done = true;
        p.promises.add(pr);
        p.encounterIds.add(Encounter.ID);

        JSONObject json = Model.personToJson(p);
        Model.Person back = Model.personFromJson(json);

        assertEquals("p1", back.id);
        assertEquals("Nadia", back.name);
        assertTrue(back.archived);
        assertEquals(42L, back.updated);
        assertEquals("content://com.android.contacts/1", back.contactUri);
        assertEquals("Nadia Kusuma", back.contactName);
        assertEquals(1, back.affiliations.size());
        assertEquals("employer", back.affiliations.get(0).kind);
        assertEquals("met at a meetup", back.notes.get(0).text);
        assertEquals("2026-11", back.promises.get(0).due);
        assertTrue(back.promises.get(0).done);
        assertEquals(Encounter.ID, back.encounterIds.get(0));
    }

    @Test
    public void aPersonWithNoContactLinkHasNone() throws Exception {
        Model.Person p = new Model.Person();
        p.id = "p2";
        p.name = "Bagus";

        JSONObject json = Model.personToJson(p);
        Model.Person back = Model.personFromJson(json);

        assertFalse("the key is not written when there is no link", json.has("contactUri"));
        assertNull(back.contactUri);
        assertNull(back.contactName);
    }

    @Test
    public void aStoredPersonWithNoListsReadsAsEmpty() throws Exception {
        JSONObject json = new JSONObject();
        json.put("id", "p3");
        json.put("name", "Sinta");

        Model.Person back = Model.personFromJson(json);

        assertTrue(back.affiliations.isEmpty());
        assertTrue(back.notes.isEmpty());
        assertTrue(back.promises.isEmpty());
        assertTrue(back.encounterIds.isEmpty());
        assertNotNull(back.name);
    }

    @Test
    public void aStoredPersonWithOnlyAnIdGetsOneAndABlankName() throws Exception {
        Model.Person back = Model.personFromJson(new JSONObject());

        assertNotNull("a person always has an id", back.id);
        assertFalse(back.id.isEmpty());
        assertEquals("", back.name);
        assertFalse(back.archived);
        assertEquals(0L, back.updated);
    }

    @Test
    public void aLaterStartWinsWhenItIsFurtherDownTheList() {
        Model.Person p = new Model.Person();
        Model.Affiliation older = new Model.Affiliation();
        older.org = "CV Kreatif";
        older.start = "2023";
        Model.Affiliation newer = new Model.Affiliation();
        newer.org = "PT Maju Bersama";
        newer.start = "2024";
        p.affiliations.add(older);
        p.affiliations.add(newer);

        assertEquals("PT Maju Bersama", p.currentAffiliation().org);
    }
}
