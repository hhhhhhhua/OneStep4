package com.sangluo.onestep.feature.screenshot;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class SurfaceFlingerDisplayParserTest {
    private static final String DUMP =
            "Display 4630946756802996883 (HWC display 0): port=147 pnpId=QCM "
                    + "screenPartStatus=UNSUPPORTED displayName=\"\"\n"
                    + "Display 11529215046970049598 (Virtual display): "
                    + "displayName=\"StarCore Extended Desktop\"\n"
                    + "Display 11529215046945199102 (Virtual display): "
                    + "displayName=\"OneStepSlot-0/P19723/G1\"\n";

    @Test
    public void findsVirtualDisplayTokenByName() {
        assertEquals("11529215046970049598",
                SurfaceFlingerDisplayParser.tokenFor(DUMP, "StarCore Extended Desktop"));
        assertEquals("11529215046945199102",
                SurfaceFlingerDisplayParser.tokenFor(DUMP, "OneStepSlot-0/P19723/G1"));
    }

    @Test
    public void returnsNullForUnknownOrMissingInput() {
        assertNull(SurfaceFlingerDisplayParser.tokenFor(DUMP, "Missing display"));
        assertNull(SurfaceFlingerDisplayParser.tokenFor(DUMP, ""));
        assertNull(SurfaceFlingerDisplayParser.tokenFor(null, "StarCore Extended Desktop"));
    }

    @Test
    public void readsPhysicalTokenFromTheDisplayUniqueId() {
        assertEquals("4632668804419695893",
                SurfaceFlingerDisplayParser.tokenForUniqueId("local:4632668804419695893"));
        assertNull(SurfaceFlingerDisplayParser.tokenForUniqueId(
                "virtual:android,0,OneStepSlot-0/P24188/G1,8"));
        assertNull(SurfaceFlingerDisplayParser.tokenForUniqueId("local:"));
        assertNull(SurfaceFlingerDisplayParser.tokenForUniqueId("local:abc"));
        assertNull(SurfaceFlingerDisplayParser.tokenForUniqueId(null));
    }

    @Test
    public void readsPhysicalTokenFromTheDisplayInfoListing() {
        String displayInfo = "Displays:\n"
                + "Display id 0: DisplayInfo{\"内置屏幕\", displayId 0, type INTERNAL, "
                + "uniqueId \"local:4630946756802996883\", app 1080 x 2376, isValid=true\n"
                + "Display id 14: DisplayInfo{\"HDMI 屏幕\", displayId 14, type EXTERNAL, "
                + "uniqueId \"local:4632668804419695893\", app 2560 x 1600, isValid=true\n"
                + "Display id 16: DisplayInfo{\"OneStepSlot-0/P24188/G1\", displayId 16, "
                + "type VIRTUAL, uniqueId \"virtual:android,0,OneStepSlot-0/P24188/G1,8\"}\n";

        assertEquals("4632668804419695893",
                SurfaceFlingerDisplayParser.tokenForDisplayId(displayInfo, 14));
        assertEquals("4630946756802996883",
                SurfaceFlingerDisplayParser.tokenForDisplayId(displayInfo, 0));
        assertNull(SurfaceFlingerDisplayParser.tokenForDisplayId(displayInfo, 16));
        assertNull(SurfaceFlingerDisplayParser.tokenForDisplayId(displayInfo, 1));
        assertNull(SurfaceFlingerDisplayParser.tokenForDisplayId(null, 14));
    }

    @Test
    public void ignoresLinesThatAreNotDisplayEntries() {
        String dump = "  displayName=\"Fake\" inside another line\n"
                + "Display 42 (Virtual display): displayName=\"Fake\"\n";

        assertEquals("42", SurfaceFlingerDisplayParser.tokenFor(dump, "Fake"));
    }
}
