package com.xlythe.hex;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;

public class HexLinksInstrumentedTest {
    @Test public void installedManifestMatchesTheGameAndRulesOnly() {
        assertRoute("https://hex.xlythe.com", true, false);
        assertRoute("https://hex.xlythe.com/", true, false);
        assertRoute("https://hex.xlythe.com/rules", true, true);
        assertRoute("https://hex.xlythe.com/.well-known/assetlinks.json", false, false);
        assertRoute("https://hex.xlythe.com/rules-extra", false, false);
        assertRoute("https://example.org/rules", false, false);
        assertRoute("http://hex.xlythe.com/rules", false, false);
    }

    private void assertRoute(String url, boolean handled, boolean rules) {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addCategory(Intent.CATEGORY_BROWSABLE).setPackage(context.getPackageName());
        assertEquals(url, handled, context.getPackageManager().resolveActivity(intent,
                PackageManager.MATCH_DEFAULT_ONLY) != null);
        assertEquals(url, rules, HexLinks.opensRules(intent));
    }
}
