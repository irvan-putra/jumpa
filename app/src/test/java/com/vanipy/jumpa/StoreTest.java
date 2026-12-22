package com.vanipy.jumpa;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.content.SharedPreferences;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The store on disk: the demo set, the real set, and what happens when the file under it is not
 * what the app wrote.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class StoreTest {
    private Context ctx;
    private File files;

    @Before
    public void setUp() {
        ctx = RuntimeEnvironment.getApplication();
        SharedPreferences prefs = ctx.getSharedPreferences("jumpa", Context.MODE_PRIVATE);
        prefs.edit().clear().commit();
        files = ctx.getFilesDir();
        for (File f : files.listFiles()) f.delete();
    }

    private File demoFile() {
        return new File(files, "people-demo.json");
    }

    private File realFile() {
        return new File(files, "people.json");
    }

    @Test
    public void aFreshInstallStartsWithDemoPeopleAndWritesThem() {
        Store store = new Store(ctx);

        assertTrue("the prototype starts in demo mode", store.demoMode());
        List<Model.Person> people = store.load();

        assertEquals(3, people.size());
        assertEquals("Nadia Kusuma", people.get(0).name);
        assertTrue("the demo set is written so it can be edited", demoFile().exists());
        assertTrue(
                "and remembered as seeded",
                ctx.getSharedPreferences("jumpa", Context.MODE_PRIVATE).getBoolean("demoSeeded", false));
    }

    @Test
    public void aSecondLoadReadsWhatTheFirstWrote() {
        Store store = new Store(ctx);
        List<Model.Person> first = store.load();
        first.get(0).name = "Renamed";

        store.save(first);
        List<Model.Person> second = store.load();

        assertEquals("Renamed", second.get(0).name);
    }

    @Test
    public void theDemoOnlyStoreNeverTouchesTheDisk() {
        Store store = Store.demoOnly(ctx);

        List<Model.Person> people = store.load();

        assertEquals("the demo people are handed over", 3, people.size());
        assertFalse("and nothing is written", demoFile().exists());
        assertTrue("a demo-only store stays in demo mode even after it is turned off",
                store.demoMode());
        store.setDemoMode(false);
        assertTrue(store.demoMode());
    }

    @Test
    public void theRealStoreStartsEmptyAndSaysSo() {
        Store store = new Store(ctx);
        store.setDemoMode(false);

        assertFalse(store.demoMode());
        assertTrue("no file, no people", store.load().isEmpty());
        assertFalse(demoFile().exists());
    }

    @Test
    public void aBrokenFileIsLeftAloneAndReadsAsEmpty() throws Exception {
        Store store = new Store(ctx);
        store.setDemoMode(false);
        try (FileOutputStream out = new FileOutputStream(realFile())) {
            out.write("{not json".getBytes(StandardCharsets.UTF_8));
        }

        assertTrue("a broken file must not wipe the data", store.load().isEmpty());
        assertTrue("and the file is still there", realFile().exists());
    }

    @Test
    public void aBrokenDemoFileIsAnErrorRatherThanSilence() throws Exception {
        try (FileOutputStream out = new FileOutputStream(demoFile())) {
            out.write("{not json".getBytes(StandardCharsets.UTF_8));
        }

        try {
            Store.demoOnly(ctx).load();
            fail("a demo store that cannot read its people has to say so");
        } catch (IllegalStateException e) {
            assertEquals("demo store could not be read", e.getMessage());
        }
    }

    @Test
    public void savingToAPlaceThatWillNotTakeTheRenameFailsLoudly() {
        Store store = new Store(ctx);
        store.setDemoMode(false);
        assertTrue("a directory where the file goes", realFile().mkdirs());

        try {
            store.save(new ArrayList<>());
            fail("a save that cannot land must not report success");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().startsWith("could not save people: "));
        }
    }

    @Test
    public void savingDemoPeopleMarksThemSeeded() {
        Store store = new Store(ctx);
        store.setDemoMode(true);

        store.save(new ArrayList<>());

        assertTrue(
                "a save in demo mode records the seed",
                ctx.getSharedPreferences("jumpa", Context.MODE_PRIVATE).getBoolean("demoSeeded", false));
    }

    @Test
    public void findReturnsThePersonOrNull() {
        List<Model.Person> people = new ArrayList<>();
        Model.Person p = new Model.Person();
        p.id = "abc";
        people.add(p);

        assertSame(p, Store.find(people, "abc"));
        assertNull(Store.find(people, "missing"));
    }

    @Test
    public void aFileWithNoPeopleArrayReadsAsEmpty() throws Exception {
        Store store = new Store(ctx);
        store.setDemoMode(false);
        try (FileOutputStream out = new FileOutputStream(realFile())) {
            out.write("{\"version\":1}".getBytes(StandardCharsets.UTF_8));
        }

        assertTrue("no people key, no people", store.load().isEmpty());
    }

    @Test
    public void savingRealPeopleDoesNotMarkTheDemoSetSeeded() {
        Store store = new Store(ctx);
        store.setDemoMode(false);

        store.save(new ArrayList<>());

        assertFalse(
                "the demo seed is only recorded when the demo set is written",
                ctx.getSharedPreferences("jumpa", Context.MODE_PRIVATE).getBoolean("demoSeeded", false));
    }
}
