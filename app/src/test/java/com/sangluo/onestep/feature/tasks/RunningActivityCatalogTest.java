package com.sangluo.onestep.feature.tasks;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RunningActivityCatalogTest {
    @Test
    public void extractsActivitiesWithTaskAndDisplayInDumpOrder() {
        String dump = "ACTIVITY MANAGER ACTIVITIES (dumpsys activity activities)\n"
                + "Display #0 (activities from top to bottom):\n"
                + "  * Task{1a2b3c #10 type=standard A=10001:com.example.alpha}\n"
                + "    topResumedActivity=ActivityRecord{abc123 u0 com.example.alpha/.DetailActivity t10}\n"
                + "    * Hist  #0: ActivityRecord{abc123 u0 com.example.alpha/.DetailActivity t10}\n"
                + "    * Hist  #1: ActivityRecord{def456 u0 com.example.alpha/com.example.alpha.MainActivity t10}\n"
                + "  mResumedActivity: ActivityRecord{abc123 u0 com.example.alpha/.DetailActivity t10}\n"
                + "  resultTo=ActivityRecord{999 u0 com.example.alpha/.DetailActivity t-1}\n"
                + "Display #7 (activities from top to bottom):\n"
                + "  * Task{4d5e6f #11 type=standard A=10002:com.example.beta}\n"
                + "    * Hist  #0: ActivityRecord{789abc u0 com.example.beta/.Main t11}\n";

        List<RunningActivityCatalog.ActivityEntry> activities =
                RunningActivityCatalog.activitiesFromDump(dump);

        assertEquals(3, activities.size());
        assertEquals("com.example.alpha", activities.get(0).packageName);
        assertEquals("com.example.alpha.DetailActivity", activities.get(0).className);
        assertEquals(10, activities.get(0).taskId);
        assertEquals(0, activities.get(0).displayId);
        assertEquals("com.example.alpha.MainActivity", activities.get(1).className);
        assertEquals(10, activities.get(1).taskId);
        assertEquals("com.example.beta", activities.get(2).packageName);
        assertEquals("com.example.beta.Main", activities.get(2).className);
        assertEquals(11, activities.get(2).taskId);
        assertEquals(7, activities.get(2).displayId);
    }

    @Test
    public void groupsActivitiesByPackage() {
        String dump = "Display #0 (activities from top to bottom):\n"
                + "* Hist #0: ActivityRecord{abc123 u0 com.example.alpha/.A t10}\n"
                + "* Hist #1: ActivityRecord{def456 u0 com.example.beta/.B t11}\n"
                + "* Hist #2: ActivityRecord{789abc u0 com.example.alpha/.C t10}\n";

        Map<String, List<RunningActivityCatalog.ActivityEntry>> grouped =
                RunningActivityCatalog.activitiesByPackage(dump);

        assertEquals(Arrays.asList("com.example.alpha", "com.example.beta"),
                Arrays.asList(grouped.keySet().toArray(new String[0])));
        assertEquals(2, grouped.get("com.example.alpha").size());
        assertEquals("com.example.alpha.A", grouped.get("com.example.alpha").get(0).className);
        assertEquals("com.example.alpha.C", grouped.get("com.example.alpha").get(1).className);
        assertEquals(1, grouped.get("com.example.beta").size());
    }

    @Test
    public void ignoresEmptyAndUnrelatedDumps() {
        assertTrue(RunningActivityCatalog.activitiesFromDump("").isEmpty());
        assertTrue(RunningActivityCatalog.activitiesFromDump(null).isEmpty());
        assertTrue(RunningActivityCatalog.activitiesFromDump(
                "mResumedActivity=null\n  * Task{1 #2}\n").isEmpty());
        assertTrue(RunningActivityCatalog.activitiesFromDump(
                "* Hist #0: ActivityRecord{abc123 u0 com.example.alpha/.A t-1}\n").isEmpty());
    }
}
